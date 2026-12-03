package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class CallingMethod {
    ASK_EVERY_TIME,
    ALWAYS_SIM,
    ALWAYS_SIP,
    SIM_1,
    SIM_2,
    SPECIFIC_SIP
}

@Serializable
enum class CallType {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED
}

@Serializable
enum class CallTransport {
    SIM,
    SIP
}

enum class CallState {
    IDLE,
    DIALING,
    RINGING,
    INCOMING,
    ACTIVE,
    HOLDING,
    DISCONNECTING,
    DISCONNECTED,
    FAILED
}

@Serializable
enum class SipTransport {
    UDP,
    TCP,
    TLS
}

enum class SipRegistrationState {
    UNREGISTERED,
    REGISTERING,
    REGISTERED,
    RECONNECTING,
    ERROR
}

enum class NetworkQualityRating(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    FAIR("Fair"),
    POOR("Poor")
}

enum class AudioRoute(val label: String) {
    EARPIECE("Earpiece"),
    SPEAKER("Speaker"),
    BLUETOOTH("Bluetooth"),
    WIRED_HEADSET("Headset")
}

data class SimSlotInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val phoneNumber: String,
    val countryIso: String,
    val isRoaming: Boolean,
    val mccMnc: String,
    val isAvailable: Boolean = true
)

data class NetworkTelemetry(
    val transportLabel: String = "Offline",
    val isConnected: Boolean = false,
    val isWifi: Boolean = false,
    val isCellular: Boolean = false,
    val isMetered: Boolean = false,
    val wifiRssiDbm: Int? = null,
    val wifiLinkSpeedMbps: Int? = null,
    val rttMs: Int = 0,
    val jitterMs: Float = 0f,
    val packetLossPercent: Float = 0f,
    val stabilityScore: Int = 0,
    val rating: NetworkQualityRating = NetworkQualityRating.POOR,
    val isLiveRtpMeasurement: Boolean = false,
    val interruptionCount: Int = 0,
    val lastUpdatedMs: Long = System.currentTimeMillis()
)

data class AudioDiagnostics(
    val activeRoute: AudioRoute = AudioRoute.EARPIECE,
    val availableRoutes: List<AudioRoute> = listOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER),
    val isMuted: Boolean = false,
    val echoCancelerSupported: Boolean = false,
    val echoCancelerActive: Boolean = false,
    val noiseSuppressorSupported: Boolean = false,
    val noiseSuppressorActive: Boolean = false,
    val agcSupported: Boolean = false,
    val agcActive: Boolean = false,
    val activeCodec: String = "PCMU/8000",
    val jitterBufferDepthMs: Int = 40,
    val audioFocusState: String = "Idle"
)

data class ActiveCallSession(
    val callId: String,
    val number: String,
    val displayName: String,
    val transport: CallTransport,
    val accountLabel: String,
    val simSubscriptionId: Int? = null,
    val sipAccountId: Long? = null,
    val state: CallState = CallState.DIALING,
    val isIncoming: Boolean = false,
    val startTimeMs: Long = System.currentTimeMillis(),
    val connectedTimeMs: Long? = null,
    val durationSeconds: Long = 0L,
    val isMuted: Boolean = false,
    val isOnHold: Boolean = false,
    val isSpeaker: Boolean = false,
    val audioRoute: AudioRoute = AudioRoute.EARPIECE,
    val availableRoutes: List<AudioRoute> = listOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER),
    val dtmfHistory: String = "",
    val activeCodec: String = "G.711 PCMU",
    val srtpActive: Boolean = false,
    val rttMs: Int = 0,
    val jitterMs: Float = 0f,
    val packetLossPercent: Float = 0f,
    val canTransfer: Boolean = false,
    val callWaitingCount: Int = 0,
    val failureReason: String? = null
)

data class DailyCallBar(
    val dayLabel: String,
    val simCount: Int,
    val sipCount: Int,
    val missedCount: Int
)

data class CallStatsSummary(
    val todayCalls: Int = 0,
    val weekCalls: Int = 0,
    val monthCalls: Int = 0,
    val incomingCount: Int = 0,
    val outgoingCount: Int = 0,
    val missedCount: Int = 0,
    val simCount: Int = 0,
    val sipCount: Int = 0,
    val totalDurationSeconds: Long = 0L,
    val registrationFailures: Int = 0,
    val avgRttMs: Int = 0,
    val dailyBars: List<DailyCallBar> = emptyList()
)

data class DuplicateContactGroup(
    val normalizedNumber: String,
    val contactNames: List<String>,
    val contactIds: List<Long>
)

data class SipRuntimeStatus(
    val accountId: Long,
    val state: SipRegistrationState,
    val statusDetail: String,
    val lastRttMs: Int? = null,
    val publicMappedAddress: String? = null,
    val lastUpdatedMs: Long = System.currentTimeMillis()
)
