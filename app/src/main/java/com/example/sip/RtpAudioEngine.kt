package com.example.sip

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import androidx.core.content.ContextCompat
import com.example.security.RedactingLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentSkipListMap
import kotlin.math.abs

data class RtpMetrics(
    val packetsSent: Long = 0L,
    val packetsReceived: Long = 0L,
    val packetsLost: Long = 0L,
    val packetLossPercent: Float = 0f,
    val jitterMs: Float = 0f,
    val jitterBufferDepthMs: Int = 40,
    val echoCancelerActive: Boolean = false,
    val noiseSuppressorActive: Boolean = false,
    val agcActive: Boolean = false
)

/**
 * Real-time G.711 PCMU/PCMA RTP Audio Engine with AudioRecord/AudioTrack,
 * hardware AEC/NS/AGC, adaptive jitter buffer, and RFC 4733 DTMF transmission.
 */
class RtpAudioEngine(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var socket: DatagramSocket? = null
    private var sendJob: Job? = null
    private var recvJob: Job? = null
    private var playJob: Job? = null

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    @Volatile
    private var isMuted = false

    @Volatile
    private var isOnHold = false

    @Volatile
    private var remoteAddress: InetAddress? = null

    @Volatile
    private var remotePort: Int = 0

    @Volatile
    private var payloadType: Int = 0 // 0 = PCMU, 8 = PCMA

    private val jitterBuffer = ConcurrentSkipListMap<Int, ByteArray>()
    private val _metrics = MutableStateFlow(RtpMetrics())
    val metrics: StateFlow<RtpMetrics> = _metrics.asStateFlow()

    private var rtpSeq = 1
    private var rtpTimestamp = 0L
    private val ssrc = (System.currentTimeMillis() and 0x7FFFFFFFL).toInt()

    fun openLocalPort(): Int {
        closeSocketOnly()
        val s = DatagramSocket(0)
        s.soTimeout = 100
        socket = s
        return s.localPort
    }

    @SuppressLint("MissingPermission")
    fun startSession(
        remoteIp: String,
        remoteRtpPort: Int,
        codec: String,
        enableAec: Boolean,
        enableNs: Boolean,
        enableAgc: Boolean,
        adaptiveJitter: Boolean
    ) {
        stopSession(keepSocket = true)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            RedactingLogger.w("RtpAudio", "RECORD_AUDIO not granted; RTP audio capture skipped")
            return
        }

        val activeSocket = socket ?: DatagramSocket(0).also { socket = it }
        remoteAddress = runCatching { InetAddress.getByName(remoteIp) }.getOrNull()
        remotePort = remoteRtpPort
        payloadType = if (codec.contains("PCMA", ignoreCase = true)) 8 else 0

        val sampleRate = 8000
        val frameSamples = 160 // 20ms @ 8kHz
        val minRecBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(frameSamples * 4)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minRecBuf
            )
        }.getOrNull()
        audioRecord = record

        var aecOn = false
        var nsOn = false
        var agcOn = false
        if (record != null) {
            val sessionId = record.audioSessionId
            if (enableAec && AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                aecOn = aec?.enabled == true
            }
            if (enableNs && NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                nsOn = ns?.enabled == true
            }
            if (enableAgc && AutomaticGainControl.isAvailable()) {
                agc = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
                agcOn = agc?.enabled == true
            }
        }

        val minPlayBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(frameSamples * 4)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minPlayBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()
        audioTrack = track

        _metrics.value = RtpMetrics(
            echoCancelerActive = aecOn,
            noiseSuppressorActive = nsOn,
            agcActive = agcOn,
            jitterBufferDepthMs = if (adaptiveJitter) 40 else 20
        )

        val audioManager = context.getSystemService(AudioManager::class.java)
        audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION

        runCatching { record?.startRecording() }
        runCatching { track?.play() }

        sendJob = scope.launch {
            val pcmBuffer = ShortArray(frameSamples)
            val encodedPayload = ByteArray(frameSamples)
            var sentCount = 0L
            while (isActive && record != null) {
                val read = record.read(pcmBuffer, 0, frameSamples)
                if (read > 0 && !isMuted && !isOnHold) {
                    val dest = remoteAddress
                    if (dest != null && remotePort > 0) {
                        for (i in 0 until read) {
                            encodedPayload[i] = if (payloadType == 8) {
                                linearToAlaw(pcmBuffer[i])
                            } else {
                                linearToMulaw(pcmBuffer[i])
                            }
                        }
                        val packet = buildRtpPacket(payloadType, rtpSeq++, rtpTimestamp, ssrc, encodedPayload, read)
                        rtpTimestamp += read
                        runCatching {
                            activeSocket.send(DatagramPacket(packet, packet.size, dest, remotePort))
                            sentCount++
                            _metrics.value = _metrics.value.copy(packetsSent = sentCount)
                        }
                    }
                } else {
                    delay(20)
                }
            }
        }

        recvJob = scope.launch {
            val buf = ByteArray(1500)
            var recvCount = 0L
            var lastSeq = -1
            var lostCount = 0L
            var lastArrivalMs = 0L
            var jitterMs = 0f

            while (isActive) {
                val dp = DatagramPacket(buf, buf.size)
                val received = runCatching {
                    activeSocket.receive(dp)
                    true
                }.getOrDefault(false)
                if (!received || dp.length < 12) continue

                val seq = ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
                val pt = buf[1].toInt() and 0x7F
                val nowMs = System.currentTimeMillis()
                if (lastArrivalMs > 0L) {
                    val transitDelta = abs((nowMs - lastArrivalMs) - 20L).toFloat()
                    jitterMs += (transitDelta - jitterMs) / 16f
                }
                lastArrivalMs = nowMs

                if (lastSeq >= 0 && seq > lastSeq + 1 && (seq - lastSeq) < 100) {
                    lostCount += (seq - lastSeq - 1)
                }
                lastSeq = seq
                recvCount++

                val payload = buf.copyOfRange(12, dp.length)
                if (pt == 0 || pt == 8) {
                    jitterBuffer[seq] = payload
                    while (jitterBuffer.size > 20) {
                        jitterBuffer.pollFirstEntry()
                    }
                }

                val totalExpected = (recvCount + lostCount).coerceAtLeast(1L)
                val lossPct = (lostCount * 100f) / totalExpected
                val targetDepth = if (adaptiveJitter) {
                    (20 + (jitterMs * 2f).toInt()).coerceIn(20, 140)
                } else 20

                _metrics.value = _metrics.value.copy(
                    packetsReceived = recvCount,
                    packetsLost = lostCount,
                    packetLossPercent = lossPct,
                    jitterMs = jitterMs,
                    jitterBufferDepthMs = targetDepth
                )
            }
        }

        playJob = scope.launch {
            val minBufferedPackets = if (adaptiveJitter) 2 else 1
            while (isActive && track != null) {
                if (jitterBuffer.size >= minBufferedPackets && !isOnHold) {
                    val entry = jitterBuffer.pollFirstEntry()
                    if (entry != null) {
                        val encoded = entry.value
                        val pcm = ShortArray(encoded.size) { idx ->
                            if (payloadType == 8) alawToLinear(encoded[idx])
                            else mulawToLinear(encoded[idx])
                        }
                        track.write(pcm, 0, pcm.size)
                    }
                } else {
                    delay(15)
                }
            }
        }
    }

    fun sendDtmfDigit(digit: Char) {
        val code = when (digit) {
            '0' -> 0; '1' -> 1; '2' -> 2; '3' -> 3; '4' -> 4
            '5' -> 5; '6' -> 6; '7' -> 7; '8' -> 8; '9' -> 9
            '*' -> 10; '#' -> 11; 'A' -> 12; 'B' -> 13; 'C' -> 14; 'D' -> 15
            else -> return
        }
        val dest = remoteAddress ?: return
        val s = socket ?: return
        if (remotePort <= 0) return

        scope.launch {
            // RFC 4733 telephone-event packets (start, continuation, end)
            val eventTs = rtpTimestamp
            repeat(3) { idx ->
                val isEnd = idx == 2
                val payload = byteArrayOf(
                    code.toByte(),
                    (if (isEnd) 0x8A else 0x0A).toByte(),
                    0x00,
                    ((idx + 1) * 160).toByte()
                )
                val pkt = buildRtpPacket(101, rtpSeq++, eventTs, ssrc, payload, payload.size)
                runCatching { s.send(DatagramPacket(pkt, pkt.size, dest, remotePort)) }
                delay(20)
            }
        }
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
    }

    fun setHold(hold: Boolean) {
        isOnHold = hold
    }

    fun stopSession(keepSocket: Boolean = false) {
        sendJob?.cancel()
        recvJob?.cancel()
        playJob?.cancel()
        sendJob = null
        recvJob = null
        playJob = null
        jitterBuffer.clear()

        runCatching { aec?.release() }; aec = null
        runCatching { ns?.release() }; ns = null
        runCatching { agc?.release() }; agc = null
        runCatching { audioRecord?.stop(); audioRecord?.release() }; audioRecord = null
        runCatching { audioTrack?.stop(); audioTrack?.release() }; audioTrack = null

        if (!keepSocket) {
            closeSocketOnly()
        }
    }

    private fun closeSocketOnly() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun buildRtpPacket(
        pt: Int,
        seq: Int,
        timestamp: Long,
        ssrc: Int,
        payload: ByteArray,
        payloadLen: Int
    ): ByteArray {
        val pkt = ByteArray(12 + payloadLen)
        pkt[0] = 0x80.toByte() // V=2
        pkt[1] = (pt and 0x7F).toByte()
        pkt[2] = ((seq shr 8) and 0xFF).toByte()
        pkt[3] = (seq and 0xFF).toByte()
        pkt[4] = ((timestamp shr 24) and 0xFF).toByte()
        pkt[5] = ((timestamp shr 16) and 0xFF).toByte()
        pkt[6] = ((timestamp shr 8) and 0xFF).toByte()
        pkt[7] = (timestamp and 0xFF).toByte()
        pkt[8] = ((ssrc shr 24) and 0xFF).toByte()
        pkt[9] = ((ssrc shr 16) and 0xFF).toByte()
        pkt[10] = ((ssrc shr 8) and 0xFF).toByte()
        pkt[11] = (ssrc and 0xFF).toByte()
        System.arraycopy(payload, 0, pkt, 12, payloadLen)
        return pkt
    }

    // ITU-T G.711 μ-law and A-law codec helpers
    private fun linearToMulaw(sample: Short): Byte {
        var pcm = sample.toInt()
        val sign = if (pcm < 0) {
            pcm = -pcm
            0x80
        } else 0x00
        if (pcm > 32635) pcm = 32635
        pcm += 0x84
        var exponent = 7
        var expMask = 0x4000
        while ((pcm and expMask) == 0 && exponent > 0) {
            exponent--
            expMask = expMask shr 1
        }
        val mantissa = (pcm shr (exponent + 3)) and 0x0F
        return ((sign or (exponent shl 4) or mantissa).inv() and 0xFF).toByte()
    }

    private fun mulawToLinear(mulaw: Byte): Short {
        val v = mulaw.toInt().inv() and 0xFF
        val sign = v and 0x80
        val exponent = (v and 0x70) shr 4
        val mantissa = v and 0x0F
        var sample = ((mantissa shl 3) + 0x84) shl exponent
        sample -= 0x84
        return (if (sign != 0) -sample else sample).toShort()
    }

    private fun linearToAlaw(sample: Short): Byte {
        var pcm = sample.toInt()
        val mask: Int
        if (pcm >= 0) {
            mask = 0xD5
        } else {
            mask = 0x55
            pcm = -pcm - 1
        }
        if (pcm > 32767) pcm = 32767
        val seg = when {
            pcm < 256 -> 0
            pcm < 512 -> 1
            pcm < 1024 -> 2
            pcm < 2048 -> 3
            pcm < 4096 -> 4
            pcm < 8192 -> 5
            pcm < 16384 -> 6
            else -> 7
        }
        val aval = if (seg == 0) {
            (pcm shr 4) and 0x0F
        } else {
            (seg shl 4) or ((pcm shr (seg + 3)) and 0x0F)
        }
        return (aval xor mask).toByte()
    }

    private fun alawToLinear(alaw: Byte): Short {
        val v = alaw.toInt() xor 0x55
        var t = (v and 0x0F) shl 4
        val seg = (v and 0x70) shr 4
        when (seg) {
            0 -> t += 8
            1 -> t += 0x108
            else -> {
                t += 0x108
                t = t shl (seg - 1)
            }
        }
        return (if ((v and 0x80) != 0) t else -t).toShort()
    }
}
