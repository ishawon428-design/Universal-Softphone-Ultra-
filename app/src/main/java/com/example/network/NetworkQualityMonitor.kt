package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.domain.model.NetworkQualityRating
import com.example.domain.model.NetworkTelemetry
import com.example.sip.RtpMetrics
import com.example.sip.StunClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs

/**
 * Monitors real Android ConnectivityManager transitions, Wi-Fi/Cellular capabilities,
 * real STUN/TCP RTT probes, and live RTP jitter/packet-loss telemetry during SIP calls.
 */
class NetworkQualityMonitor(
    private val context: Context,
    private val stunClient: StunClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
    private val wifiManager = context.applicationContext.getSystemService(WifiManager::class.java)

    private val _telemetry = MutableStateFlow(NetworkTelemetry())
    val telemetry: StateFlow<NetworkTelemetry> = _telemetry.asStateFlow()

    private var onNetworkRecovered: (() -> Unit)? = null
    private var interruptionCount = 0
    private var lastConnectedState = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshNetworkState()
            if (!lastConnectedState) {
                lastConnectedState = true
                onNetworkRecovered?.invoke()
            }
        }

        override fun onLost(network: Network) {
            interruptionCount++
            lastConnectedState = false
            _telemetry.value = _telemetry.value.copy(
                isConnected = false,
                transportLabel = "Disconnected",
                rating = NetworkQualityRating.POOR,
                stabilityScore = 0,
                interruptionCount = interruptionCount,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            updateFromCapabilities(networkCapabilities)
        }
    }

    fun startMonitoring(onRecovered: () -> Unit) {
        onNetworkRecovered = onRecovered
        refreshNetworkState()
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
    }

    fun stopMonitoring() {
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
    }

    fun refreshNetworkState() {
        val active = connectivityManager?.activeNetwork
        val caps = if (active != null) connectivityManager.getNetworkCapabilities(active) else null
        if (caps != null) {
            updateFromCapabilities(caps)
        } else {
            _telemetry.value = _telemetry.value.copy(
                isConnected = false,
                transportLabel = "Offline",
                rating = NetworkQualityRating.POOR,
                stabilityScore = 0,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun runProbe(stunServer: String = "stun.l.google.com:19302", sipHost: String? = null, sipPort: Int = 5060) {
        scope.launch {
            refreshNetworkState()
            val samples = mutableListOf<Int>()
            repeat(3) {
                val stunRtt = stunClient.discoverMappedAddress(stunServer, timeoutMs = 1500)?.rttMs
                if (stunRtt != null) {
                    samples += stunRtt
                } else if (!sipHost.isNullOrBlank()) {
                    val tcpRtt = probeTcpRtt(sipHost, sipPort)
                    if (tcpRtt != null) samples += tcpRtt
                }
            }
            if (samples.isNotEmpty()) {
                val avgRtt = samples.average().toInt()
                val jitter = if (samples.size >= 2) {
                    samples.zipWithNext { a, b -> abs(a - b) }.average().toFloat()
                } else 0f
                val current = _telemetry.value
                val score = computeScore(current.isConnected, avgRtt, jitter, 0f, current.wifiRssiDbm)
                _telemetry.value = current.copy(
                    rttMs = avgRtt,
                    jitterMs = jitter,
                    packetLossPercent = 0f,
                    stabilityScore = score,
                    rating = scoreToRating(score),
                    isLiveRtpMeasurement = false,
                    lastUpdatedMs = System.currentTimeMillis()
                )
            }
        }
    }

    fun applyLiveRtpMetrics(rtp: RtpMetrics, sipRttMs: Int) {
        val current = _telemetry.value
        val rtt = if (sipRttMs > 0) sipRttMs else current.rttMs
        val score = computeScore(current.isConnected, rtt, rtp.jitterMs, rtp.packetLossPercent, current.wifiRssiDbm)
        _telemetry.value = current.copy(
            rttMs = rtt,
            jitterMs = rtp.jitterMs,
            packetLossPercent = rtp.packetLossPercent,
            stabilityScore = score,
            rating = scoreToRating(score),
            isLiveRtpMeasurement = true,
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    private fun updateFromCapabilities(caps: NetworkCapabilities) {
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val isCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        val label = when {
            !validated -> "No Internet"
            isWifi -> "Wi-Fi"
            isCellular -> "Mobile Data"
            isEthernet -> "Ethernet"
            else -> "Connected"
        }

        var rssi: Int? = null
        var linkSpeed: Int? = null
        if (isWifi) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val info = caps.transportInfo as? WifiInfo
                if (info != null && info.rssi != -127) {
                    rssi = info.rssi
                    linkSpeed = info.linkSpeed
                }
            }
            if (rssi == null) {
                @Suppress("DEPRECATION")
                val info = wifiManager?.connectionInfo
                if (info != null && info.rssi != -127 && info.rssi != 0) {
                    rssi = info.rssi
                    linkSpeed = info.linkSpeed
                }
            }
        }

        val current = _telemetry.value
        val score = computeScore(validated, current.rttMs, current.jitterMs, current.packetLossPercent, rssi)
        lastConnectedState = validated
        _telemetry.value = current.copy(
            transportLabel = label,
            isConnected = validated,
            isWifi = isWifi,
            isCellular = isCellular,
            isMetered = isMetered,
            wifiRssiDbm = rssi,
            wifiLinkSpeedMbps = linkSpeed,
            stabilityScore = score,
            rating = scoreToRating(score),
            interruptionCount = interruptionCount,
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    private fun probeTcpRtt(host: String, port: Int): Int? {
        return runCatching {
            val start = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 1500)
            }
            (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
        }.getOrNull()
    }

    companion object {
        fun computeScore(
            connected: Boolean,
            rttMs: Int,
            jitterMs: Float,
            lossPct: Float,
            wifiRssiDbm: Int?
        ): Int {
            if (!connected) return 0
            var score = 100
            if (rttMs > 250) score -= 35 else if (rttMs > 150) score -= 20 else if (rttMs > 80) score -= 8
            if (jitterMs > 40f) score -= 25 else if (jitterMs > 20f) score -= 12 else if (jitterMs > 10f) score -= 5
            if (lossPct > 3f) score -= 35 else if (lossPct > 1f) score -= 15 else if (lossPct > 0.2f) score -= 5
            if (wifiRssiDbm != null) {
                if (wifiRssiDbm < -82) score -= 20 else if (wifiRssiDbm < -72) score -= 8
            }
            return score.coerceIn(10, 100)
        }

        fun scoreToRating(score: Int): NetworkQualityRating = when {
            score >= 85 -> NetworkQualityRating.EXCELLENT
            score >= 65 -> NetworkQualityRating.GOOD
            score >= 40 -> NetworkQualityRating.FAIR
            else -> NetworkQualityRating.POOR
        }
    }
}
