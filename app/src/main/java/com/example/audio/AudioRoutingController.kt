package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import com.example.domain.model.AudioDiagnostics
import com.example.domain.model.AudioRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real Android AudioManager controller handling AudioFocus, interruption recovery,
 * earpiece/speaker/wired/Bluetooth routing, and hardware audio capability reporting.
 */
class AudioRoutingController(context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var focusRequest: AudioFocusRequest? = null
    private var onTransientInterruption: ((Boolean) -> Unit)? = null

    private val _diagnostics = MutableStateFlow(
        AudioDiagnostics(
            echoCancelerSupported = android.media.audiofx.AcousticEchoCanceler.isAvailable(),
            noiseSuppressorSupported = android.media.audiofx.NoiseSuppressor.isAvailable(),
            agcSupported = android.media.audiofx.AutomaticGainControl.isAvailable()
        )
    )
    val diagnostics: StateFlow<AudioDiagnostics> = _diagnostics.asStateFlow()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                _diagnostics.value = _diagnostics.value.copy(audioFocusState = "Granted")
                onTransientInterruption?.invoke(false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                _diagnostics.value = _diagnostics.value.copy(audioFocusState = "Interrupted (Recovering)")
                onTransientInterruption?.invoke(true)
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                _diagnostics.value = _diagnostics.value.copy(audioFocusState = "Lost")
                onTransientInterruption?.invoke(true)
            }
        }
    }

    fun requestCallAudioFocus(onInterruption: (Boolean) -> Unit): Boolean {
        onTransientInterruption = onInterruption
        val am = audioManager ?: return false
        am.mode = AudioManager.MODE_IN_COMMUNICATION

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            )
        }
        val granted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        _diagnostics.value = _diagnostics.value.copy(
            audioFocusState = if (granted) "Granted" else "Denied",
            availableRoutes = discoverAvailableRoutes()
        )
        return granted
    }

    fun releaseAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusListener)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            @Suppress("DEPRECATION")
            am.stopBluetoothSco()
        }
        am.mode = AudioManager.MODE_NORMAL
        _diagnostics.value = _diagnostics.value.copy(
            activeRoute = AudioRoute.EARPIECE,
            audioFocusState = "Idle"
        )
    }

    fun discoverAvailableRoutes(): List<AudioRoute> {
        val am = audioManager ?: return listOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER)
        val routes = mutableListOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER)
        val devices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.availableCommunicationDevices
        } else {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
        ) {
            routes += AudioRoute.WIRED_HEADSET
        }
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        ) {
            routes += AudioRoute.BLUETOOTH
        }
        return routes.distinct()
    }

    fun setAudioRoute(route: AudioRoute) {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val targetType = when (route) {
                AudioRoute.EARPIECE -> AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                AudioRoute.SPEAKER -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                AudioRoute.BLUETOOTH -> AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                AudioRoute.WIRED_HEADSET -> AudioDeviceInfo.TYPE_WIRED_HEADSET
            }
            val device = am.availableCommunicationDevices.firstOrNull { it.type == targetType }
                ?: if (route == AudioRoute.BLUETOOTH) {
                    am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
                } else null
            if (device != null) {
                am.setCommunicationDevice(device)
            }
        } else {
            @Suppress("DEPRECATION")
            when (route) {
                AudioRoute.SPEAKER -> {
                    am.stopBluetoothSco()
                    am.isBluetoothScoOn = false
                    am.isSpeakerphoneOn = true
                }
                AudioRoute.BLUETOOTH -> {
                    am.isSpeakerphoneOn = false
                    am.startBluetoothSco()
                    am.isBluetoothScoOn = true
                }
                AudioRoute.EARPIECE, AudioRoute.WIRED_HEADSET -> {
                    am.stopBluetoothSco()
                    am.isBluetoothScoOn = false
                    am.isSpeakerphoneOn = false
                }
            }
        }
        _diagnostics.value = _diagnostics.value.copy(
            activeRoute = route,
            availableRoutes = discoverAvailableRoutes()
        )
    }

    fun updateActiveDiagnostics(
        isMuted: Boolean,
        aecActive: Boolean,
        nsActive: Boolean,
        agcActive: Boolean,
        codec: String,
        jitterBufferMs: Int
    ) {
        _diagnostics.value = _diagnostics.value.copy(
            isMuted = isMuted,
            echoCancelerActive = aecActive,
            noiseSuppressorActive = nsActive,
            agcActive = agcActive,
            activeCodec = codec,
            jitterBufferDepthMs = jitterBufferMs,
            availableRoutes = discoverAvailableRoutes()
        )
    }
}
