package com.example.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.example.audio.AudioRoutingController
import com.example.data.local.CallLogEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.SoftphoneRepository
import com.example.domain.model.ActiveCallSession
import com.example.domain.model.AudioRoute
import com.example.domain.model.CallState
import com.example.domain.model.CallTransport
import com.example.domain.model.CallType
import com.example.domain.model.NetworkQualityRating
import com.example.network.NetworkQualityMonitor
import com.example.notifications.CallNotificationManager
import com.example.security.RedactingLogger
import com.example.sip.SipCallEvent
import com.example.sip.SipEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

sealed class CallLaunchOutcome {
    data object Launched : CallLaunchOutcome()
    data class NeedsPermissionOrDialerFallback(val message: String) : CallLaunchOutcome()
    data class BlockedOrError(val message: String) : CallLaunchOutcome()
}

/**
 * Coordinates both Native SIM Telecom calls and SIP/VoIP calls under one reactive ActiveCallSession state.
 */
class UnifiedCallController(
    private val context: Context,
    private val repository: SoftphoneRepository,
    private val simDetectionManager: SimDetectionManager,
    private val sipEngine: SipEngine,
    private val audioController: AudioRoutingController,
    private val networkMonitor: NetworkQualityMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val telecomManager = context.getSystemService(TelecomManager::class.java)

    private val _activeCall = MutableStateFlow<ActiveCallSession?>(null)
    val activeCall: StateFlow<ActiveCallSession?> = _activeCall.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var activeSystemCall: Call? = null
    private var durationTimerJob: Job? = null
    private var rtpMonitorJob: Job? = null
    private var callLoggedForId: String? = null

    init {
        observeSipEvents()
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    @SuppressLint("MissingPermission")
    suspend fun placeSimCall(rawNumber: String, subscriptionId: Int? = null): CallLaunchOutcome {
        val number = rawNumber.trim()
        if (number.isBlank()) return CallLaunchOutcome.BlockedOrError("Enter a phone number first.")

        val (isSpam, spamLabel) = repository.checkSpamOrBlocked(number)
        if (isSpam) {
            return CallLaunchOutcome.BlockedOrError("Blocked by privacy rule ($spamLabel).")
        }

        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCallPhone) {
            // Safely open system dialer via ACTION_DIAL instead of placing unauthorized call
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            runCatching { context.startActivity(dialIntent) }
            return CallLaunchOutcome.NeedsPermissionOrDialerFallback(
                "CALL_PHONE permission not granted. Opened system dialer for confirmation."
            )
        }

        val sims = simDetectionManager.detectActiveSims()
        val chosenSim = sims.firstOrNull { it.subscriptionId == subscriptionId } ?: sims.firstOrNull()
        val handle = simDetectionManager.findPhoneAccountHandleForSubId(chosenSim?.subscriptionId ?: subscriptionId)
        val simLabel = chosenSim?.let { "SIM ${it.slotIndex + 1} • ${it.carrierName}" } ?: "SIM"

        val contact = repository.findContactByNumber(number)
        val callId = "sim-${UUID.randomUUID().toString().take(8)}"
        val uri = Uri.fromParts("tel", number, null)
        val extras = Bundle().apply {
            if (handle != null) {
                putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
            }
        }

        val placed = runCatching {
            telecomManager?.placeCall(uri, extras)
            true
        }.onFailure {
            RedactingLogger.e("UnifiedCall", "TelecomManager.placeCall failed", it)
        }.getOrDefault(false)

        if (!placed) {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            runCatching { context.startActivity(dialIntent) }
            return CallLaunchOutcome.NeedsPermissionOrDialerFallback(
                "Device Telecom rejected direct placement. Opened system dialer."
            )
        }

        if (simDetectionManager.isDefaultDialer()) {
            _activeCall.value = ActiveCallSession(
                callId = callId,
                number = number,
                displayName = contact?.displayName ?: number,
                transport = CallTransport.SIM,
                accountLabel = simLabel,
                simSubscriptionId = chosenSim?.subscriptionId,
                state = CallState.DIALING,
                isIncoming = false,
                availableRoutes = audioController.discoverAvailableRoutes(),
                activeCodec = "Carrier Voice"
            )
        } else {
            // If not default dialer, Android hands off UI to preloaded dialer, so log outgoing attempt locally
            repository.recordCallLog(
                CallLogEntity(
                    number = number,
                    normalizedNumber = SoftphoneRepository.normalizePhoneNumber(number),
                    contactName = contact?.displayName.orEmpty(),
                    callType = CallType.OUTGOING.name,
                    transport = CallTransport.SIM.name,
                    accountLabel = simLabel,
                    qualityRating = networkMonitor.telemetry.value.rating.name
                )
            )
        }
        return CallLaunchOutcome.Launched
    }

    suspend fun placeSipCall(rawTarget: String, sipAccountId: Long? = null): CallLaunchOutcome {
        val target = rawTarget.trim()
        if (target.isBlank()) return CallLaunchOutcome.BlockedOrError("Enter a number or SIP URI first.")

        val (isSpam, spamLabel) = repository.checkSpamOrBlocked(target)
        if (isSpam) {
            return CallLaunchOutcome.BlockedOrError("Blocked by privacy rule ($spamLabel).")
        }

        val accounts = repository.getAllSipAccountsOnce()
        val account: SipAccountEntity = accounts.firstOrNull { it.id == sipAccountId }
            ?: accounts.firstOrNull { it.isDefault && it.isEnabled }
            ?: accounts.firstOrNull { it.isEnabled }
            ?: return CallLaunchOutcome.BlockedOrError("No SIP account configured. Add one in SIP Accounts.")

        val settings = repository.settingsFlow.first()
        val contact = repository.findContactByNumber(target)

        audioController.requestCallAudioFocus { interrupted ->
            val current = _activeCall.value
            if (current != null && current.transport == CallTransport.SIP) {
                if (interrupted && current.state == CallState.ACTIVE) {
                    toggleHold()
                }
            }
        }

        val callId = sipEngine.startOutgoingCall(
            account = account,
            targetNumber = target,
            enableAec = settings.echoCancellation,
            enableNs = settings.noiseSuppression,
            enableAgc = settings.autoGainControl,
            adaptiveJitter = settings.adaptiveJitterBuffer
        )

        val session = ActiveCallSession(
            callId = callId,
            number = target,
            displayName = contact?.displayName ?: target,
            transport = CallTransport.SIP,
            accountLabel = "${account.label} (${account.transport})",
            sipAccountId = account.id,
            state = CallState.DIALING,
            isIncoming = false,
            availableRoutes = audioController.discoverAvailableRoutes(),
            activeCodec = account.codecPriority.substringBefore(","),
            srtpActive = account.srtpEnabled,
            canTransfer = true
        )
        _activeCall.value = session
        CallForegroundService.startForCall(
            context = context,
            title = session.displayName,
            subtitle = "SIP Dialing • ${account.label}",
            isIncoming = false
        )
        startRtpMetricsObserver()
        openActiveCallActivity()
        return CallLaunchOutcome.Launched
    }

    fun answerCall() {
        val current = _activeCall.value ?: return
        if (current.transport == CallTransport.SIM) {
            HybridInCallService.activeService?.answerCurrentCall()
        } else {
            scope.launch {
                val settings = repository.settingsFlow.first()
                audioController.requestCallAudioFocus { interrupted ->
                    if (interrupted && _activeCall.value?.state == CallState.ACTIVE) {
                        toggleHold()
                    }
                }
                sipEngine.answerIncomingCall(
                    callId = current.callId,
                    enableAec = settings.echoCancellation,
                    enableNs = settings.noiseSuppression,
                    enableAgc = settings.autoGainControl,
                    adaptiveJitter = settings.adaptiveJitterBuffer
                )
                markCallActive(current.callId)
            }
        }
    }

    fun rejectOrEndCall() {
        val current = _activeCall.value ?: return
        if (current.transport == CallTransport.SIM) {
            if (current.state == CallState.INCOMING) {
                HybridInCallService.activeService?.rejectCurrentCall()
            } else {
                HybridInCallService.activeService?.disconnectCurrentCall()
            }
        } else {
            val wasConnected = current.connectedTimeMs != null
            if (current.state == CallState.INCOMING) {
                sipEngine.rejectIncomingCall(current.callId)
                finalizeSession(current, CallType.REJECTED, null)
            } else {
                sipEngine.endCall(current.callId, wasConnected)
                val type = if (current.isIncoming && !wasConnected) CallType.MISSED else if (current.isIncoming) CallType.INCOMING else CallType.OUTGOING
                finalizeSession(current, type, null)
            }
        }
    }

    fun toggleMute() {
        val current = _activeCall.value ?: return
        val nextMuted = !current.isMuted
        if (current.transport == CallTransport.SIM) {
            HybridInCallService.activeService?.setSystemMuted(nextMuted)
        } else {
            sipEngine.rtpEngine.setMuted(nextMuted)
        }
        _activeCall.value = current.copy(isMuted = nextMuted)
    }

    fun toggleHold() {
        val current = _activeCall.value ?: return
        val nextHold = !current.isOnHold
        if (current.transport == CallTransport.SIM) {
            HybridInCallService.activeService?.toggleHoldCurrentCall(nextHold)
        } else {
            sipEngine.setHold(current.callId, nextHold)
            _activeCall.value = current.copy(
                isOnHold = nextHold,
                state = if (nextHold) CallState.HOLDING else CallState.ACTIVE
            )
        }
    }

    fun selectAudioRoute(route: AudioRoute) {
        val current = _activeCall.value ?: return
        if (current.transport == CallTransport.SIM) {
            HybridInCallService.activeService?.setSystemAudioRoute(route)
        } else {
            audioController.setAudioRoute(route)
        }
        _activeCall.value = current.copy(
            audioRoute = route,
            isSpeaker = route == AudioRoute.SPEAKER
        )
    }

    fun sendDtmf(digit: Char) {
        val current = _activeCall.value ?: return
        if (current.transport == CallTransport.SIM) {
            HybridInCallService.activeService?.playDtmf(digit)
        } else {
            sipEngine.sendDtmf(current.callId, digit)
        }
        _activeCall.value = current.copy(dtmfHistory = (current.dtmfHistory + digit).takeLast(24))
    }

    fun transferSipCall(targetExtensionOrUri: String) {
        val current = _activeCall.value ?: return
        if (current.transport == CallTransport.SIP && targetExtensionOrUri.isNotBlank()) {
            sipEngine.transferCall(current.callId, targetExtensionOrUri.trim())
            _statusBanner.value = "SIP call transfer initiated to $targetExtensionOrUri"
        }
    }

    // Callbacks from HybridInCallService (Native SIM)
    fun onSystemCallUpdated(
        call: Call,
        number: String,
        displayName: String,
        accountLabel: String,
        state: CallState,
        totalCalls: Int
    ) {
        activeSystemCall = call
        val existing = _activeCall.value
        val isIncoming = state == CallState.INCOMING || (existing?.isIncoming == true)
        val connectedAt = when {
            state == CallState.ACTIVE && existing?.connectedTimeMs == null -> System.currentTimeMillis()
            else -> existing?.connectedTimeMs
        }
        val session = ActiveCallSession(
            callId = existing?.callId ?: "sim-${call.hashCode()}",
            number = number.ifBlank { existing?.number.orEmpty() },
            displayName = displayName.ifBlank { existing?.displayName ?: number.ifBlank { "Unknown" } },
            transport = CallTransport.SIM,
            accountLabel = accountLabel,
            state = state,
            isIncoming = isIncoming,
            startTimeMs = existing?.startTimeMs ?: System.currentTimeMillis(),
            connectedTimeMs = connectedAt,
            durationSeconds = existing?.durationSeconds ?: 0L,
            isMuted = existing?.isMuted ?: false,
            isOnHold = state == CallState.HOLDING,
            isSpeaker = existing?.isSpeaker ?: false,
            audioRoute = existing?.audioRoute ?: AudioRoute.EARPIECE,
            availableRoutes = existing?.availableRoutes ?: audioController.discoverAvailableRoutes(),
            dtmfHistory = existing?.dtmfHistory.orEmpty(),
            activeCodec = "Carrier Voice",
            callWaitingCount = (totalCalls - 1).coerceAtLeast(0)
        )
        _activeCall.value = session
        if (state == CallState.ACTIVE && durationTimerJob == null) {
            startDurationTimer()
        }
        if (state == CallState.DISCONNECTED) {
            val type = when {
                isIncoming && connectedAt == null -> CallType.MISSED
                isIncoming -> CallType.INCOMING
                else -> CallType.OUTGOING
            }
            finalizeSession(session, type, null)
        }
    }

    fun onSystemCallRemoved(call: Call, remainingCalls: Int) {
        if (activeSystemCall === call && remainingCalls == 0) {
            val current = _activeCall.value
            if (current != null && current.transport == CallTransport.SIM) {
                val type = when {
                    current.isIncoming && current.connectedTimeMs == null -> CallType.MISSED
                    current.isIncoming -> CallType.INCOMING
                    else -> CallType.OUTGOING
                }
                finalizeSession(current, type, null)
            }
            activeSystemCall = null
        }
    }

    fun onSystemAudioStateChanged(muted: Boolean, route: AudioRoute, available: List<AudioRoute>) {
        val current = _activeCall.value ?: return
        if (current.transport == CallTransport.SIM) {
            _activeCall.value = current.copy(
                isMuted = muted,
                audioRoute = route,
                isSpeaker = route == AudioRoute.SPEAKER,
                availableRoutes = available
            )
        }
    }

    private fun observeSipEvents() {
        scope.launch {
            sipEngine.callEvents.collect { event ->
                when (event) {
                    is SipCallEvent.OutgoingProgress -> {
                        val current = _activeCall.value
                        if (current != null && current.callId == event.callId) {
                            when (event.state) {
                                CallState.ACTIVE -> markCallActive(event.callId, event.codec, event.srtpActive)
                                CallState.FAILED -> finalizeSession(current, CallType.OUTGOING, event.reason)
                                else -> _activeCall.value = current.copy(state = event.state)
                            }
                        }
                    }
                    is SipCallEvent.IncomingCall -> {
                        val settings = repository.settingsFlow.first()
                        val contact = repository.findContactByNumber(event.callerNumber)
                        val (isSpam, _) = repository.checkSpamOrBlocked(event.callerNumber)
                        if (isSpam) {
                            sipEngine.rejectIncomingCall(event.callId)
                            repository.recordCallLog(
                                CallLogEntity(
                                    number = event.callerNumber,
                                    normalizedNumber = SoftphoneRepository.normalizePhoneNumber(event.callerNumber),
                                    contactName = contact?.displayName.orEmpty(),
                                    callType = CallType.REJECTED.name,
                                    transport = CallTransport.SIP.name,
                                    accountLabel = event.accountLabel,
                                    sipAccountId = event.accountId,
                                    isSpam = true
                                )
                            )
                            return@collect
                        }

                        val displayName = contact?.displayName ?: event.callerNumber
                        val session = ActiveCallSession(
                            callId = event.callId,
                            number = event.callerNumber,
                            displayName = displayName,
                            transport = CallTransport.SIP,
                            accountLabel = event.accountLabel,
                            sipAccountId = event.accountId,
                            state = CallState.INCOMING,
                            isIncoming = true,
                            availableRoutes = audioController.discoverAvailableRoutes(),
                            activeCodec = event.sdpOffer?.codecs?.firstOrNull() ?: "PCMU",
                            srtpActive = event.sdpOffer?.srtpCryptoLine != null,
                            canTransfer = true
                        )
                        _activeCall.value = session
                        if (settings.vibrateOnRing) triggerRingVibration()
                        CallForegroundService.startForCall(
                            context = context,
                            title = if (settings.maskCallerIdOnLockScreen) "Incoming SIP Call" else displayName,
                            subtitle = event.accountLabel,
                            isIncoming = true
                        )
                        openActiveCallActivity()
                    }
                    is SipCallEvent.RemoteTerminated -> {
                        val current = _activeCall.value
                        if (current != null && current.callId == event.callId) {
                            val type = when {
                                current.isIncoming && current.connectedTimeMs == null -> CallType.MISSED
                                current.isIncoming -> CallType.INCOMING
                                else -> CallType.OUTGOING
                            }
                            finalizeSession(current, type, null)
                        }
                    }
                }
            }
        }
    }

    private fun markCallActive(callId: String, codec: String? = null, srtp: Boolean? = null) {
        val current = _activeCall.value ?: return
        if (current.callId != callId) return
        _activeCall.value = current.copy(
            state = CallState.ACTIVE,
            connectedTimeMs = current.connectedTimeMs ?: System.currentTimeMillis(),
            activeCodec = codec ?: current.activeCodec,
            srtpActive = srtp ?: current.srtpActive
        )
        startDurationTimer()
        if (current.transport == CallTransport.SIP) {
            CallForegroundService.startForCall(
                context = context,
                title = current.displayName,
                subtitle = "Active SIP Call • ${current.accountLabel}",
                isIncoming = false
            )
        }
    }

    private fun startDurationTimer() {
        durationTimerJob?.cancel()
        durationTimerJob = scope.launch {
            while (isActive) {
                val current = _activeCall.value ?: break
                val connMs = current.connectedTimeMs
                if (connMs != null && (current.state == CallState.ACTIVE || current.state == CallState.HOLDING)) {
                    val secs = ((System.currentTimeMillis() - connMs) / 1000L).coerceAtLeast(0L)
                    _activeCall.value = current.copy(durationSeconds = secs)
                }
                delay(1000L)
            }
        }
    }

    private fun startRtpMetricsObserver() {
        rtpMonitorJob?.cancel()
        rtpMonitorJob = scope.launch {
            sipEngine.rtpEngine.metrics.collect { rtp ->
                val current = _activeCall.value ?: return@collect
                if (current.transport != CallTransport.SIP) return@collect
                val sipRtt = current.sipAccountId?.let { sipEngine.accountStatuses.value[it]?.lastRttMs } ?: 0
                networkMonitor.applyLiveRtpMetrics(rtp, sipRtt)
                audioController.updateActiveDiagnostics(
                    isMuted = current.isMuted,
                    aecActive = rtp.echoCancelerActive,
                    nsActive = rtp.noiseSuppressorActive,
                    agcActive = rtp.agcActive,
                    codec = current.activeCodec,
                    jitterBufferMs = rtp.jitterBufferDepthMs
                )
                _activeCall.value = current.copy(
                    rttMs = sipRtt,
                    jitterMs = rtp.jitterMs,
                    packetLossPercent = rtp.packetLossPercent
                )
            }
        }
    }

    private fun finalizeSession(session: ActiveCallSession, callType: CallType, failureReason: String?) {
        durationTimerJob?.cancel()
        durationTimerJob = null
        rtpMonitorJob?.cancel()
        rtpMonitorJob = null
        if (session.transport == CallTransport.SIP) {
            audioController.releaseAudioFocus()
            CallForegroundService.stop(context)
        }
        CallNotificationManager.cancelCallNotification(context)

        if (!failureReason.isNullOrBlank()) {
            _statusBanner.value = failureReason
        }

        if (callLoggedForId != session.callId) {
            callLoggedForId = session.callId
            val telemetry = networkMonitor.telemetry.value
            val duration = session.connectedTimeMs?.let {
                ((System.currentTimeMillis() - it) / 1000L).coerceAtLeast(0L)
            } ?: session.durationSeconds

            scope.launch(Dispatchers.IO) {
                repository.recordCallLog(
                    CallLogEntity(
                        number = session.number,
                        normalizedNumber = SoftphoneRepository.normalizePhoneNumber(session.number),
                        contactName = if (session.displayName == session.number) "" else session.displayName,
                        callType = callType.name,
                        transport = session.transport.name,
                        accountLabel = session.accountLabel,
                        sipAccountId = session.sipAccountId,
                        timestampMs = session.startTimeMs,
                        durationSeconds = duration,
                        qualityRating = telemetry.rating.name,
                        rttMs = if (session.rttMs > 0) session.rttMs else telemetry.rttMs,
                        jitterMs = if (session.jitterMs > 0f) session.jitterMs else telemetry.jitterMs,
                        packetLossPercent = if (session.packetLossPercent > 0f) session.packetLossPercent else telemetry.packetLossPercent,
                        codecUsed = session.activeCodec,
                        failureReason = failureReason
                    )
                )
            }
        }
        _activeCall.value = null
    }

    private fun openActiveCallActivity() {
        val intent = Intent(context, ActiveCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        runCatching { context.startActivity(intent) }
    }

    private fun triggerRingVibration() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(350, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(350)
            }
        }
    }
}
