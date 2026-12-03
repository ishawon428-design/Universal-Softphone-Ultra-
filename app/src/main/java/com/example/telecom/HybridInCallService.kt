package com.example.telecom

import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import com.example.SoftphoneApplication
import com.example.domain.model.AudioRoute
import com.example.domain.model.CallState
import com.example.notifications.CallNotificationManager
import com.example.security.RedactingLogger

/**
 * Android Telecom InCallService handling real Native SIM calls when Universal Softphone holds ROLE_DIALER.
 */
class HybridInCallService : InCallService() {
    private val trackedCalls = mutableMapOf<Call, Call.Callback>()

    override fun onCreate() {
        super.onCreate()
        activeService = this
    }

    override fun onDestroy() {
        trackedCalls.forEach { (call, cb) ->
            runCatching { call.unregisterCallback(cb) }
        }
        trackedCalls.clear()
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                syncCallToController(call)
            }

            override fun onDetailsChanged(call: Call, details: Call.Details) {
                syncCallToController(call)
            }
        }
        trackedCalls[call] = callback
        call.registerCallback(callback)
        syncCallToController(call)

        val state = mapTelecomState(call.details.state)
        if (state == CallState.INCOMING || state == CallState.DIALING || state == CallState.RINGING) {
            val number = call.details.handle?.schemeSpecificPart.orEmpty()
            val name = call.details.callerDisplayName ?: number
            CallNotificationManager.showCallNotification(
                context = this,
                title = name.ifBlank { "SIM Call" },
                subtitle = if (state == CallState.INCOMING) "Incoming SIM call" else "Ongoing SIM call",
                isIncoming = state == CallState.INCOMING
            )
            if (state == CallState.INCOMING) {
                val intent = Intent(this, ActiveCallActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                runCatching { startActivity(intent) }
            }
        }
    }

    override fun onCallRemoved(call: Call) {
        trackedCalls.remove(call)?.let { cb ->
            runCatching { call.unregisterCallback(cb) }
        }
        val controller = (application as? SoftphoneApplication)?.container?.unifiedCallController
        controller?.onSystemCallRemoved(call, calls.size)
        if (calls.isEmpty()) {
            CallNotificationManager.cancelCallNotification(this)
        }
        super.onCallRemoved(call)
    }

    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        val controller = (application as? SoftphoneApplication)?.container?.unifiedCallController ?: return
        val route = when (audioState.route) {
            CallAudioState.ROUTE_SPEAKER -> AudioRoute.SPEAKER
            CallAudioState.ROUTE_BLUETOOTH -> AudioRoute.BLUETOOTH
            CallAudioState.ROUTE_WIRED_HEADSET -> AudioRoute.WIRED_HEADSET
            else -> AudioRoute.EARPIECE
        }
        val available = buildList {
            add(AudioRoute.EARPIECE)
            if ((audioState.supportedRouteMask and CallAudioState.ROUTE_SPEAKER) != 0) add(AudioRoute.SPEAKER)
            if ((audioState.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0) add(AudioRoute.BLUETOOTH)
            if ((audioState.supportedRouteMask and CallAudioState.ROUTE_WIRED_HEADSET) != 0) add(AudioRoute.WIRED_HEADSET)
        }.distinct()
        controller.onSystemAudioStateChanged(audioState.isMuted, route, available)
    }

    private fun syncCallToController(call: Call) {
        val controller = (application as? SoftphoneApplication)?.container?.unifiedCallController ?: return
        val number = call.details.handle?.schemeSpecificPart.orEmpty()
        val displayName = call.details.callerDisplayName.orEmpty()
        val state = mapTelecomState(call.details.state)
        val accountLabel = call.details.accountHandle?.id?.let { "SIM ($it)" } ?: "SIM"
        controller.onSystemCallUpdated(
            call = call,
            number = number,
            displayName = displayName,
            accountLabel = accountLabel,
            state = state,
            totalCalls = calls.size
        )
    }

    fun answerCurrentCall() {
        val incoming = calls.firstOrNull { mapTelecomState(it.details.state) == CallState.INCOMING }
        incoming?.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun rejectCurrentCall() {
        val incoming = calls.firstOrNull { mapTelecomState(it.details.state) == CallState.INCOMING }
        incoming?.reject(false, null)
    }

    fun disconnectCurrentCall() {
        val current = calls.firstOrNull()
        current?.disconnect()
    }

    fun toggleHoldCurrentCall(hold: Boolean) {
        val current = calls.firstOrNull() ?: return
        if (hold) current.hold() else current.unhold()
    }

    fun playDtmf(digit: Char) {
        val current = calls.firstOrNull() ?: return
        current.playDtmfTone(digit)
        current.stopDtmfTone()
    }

    fun setSystemMuted(muted: Boolean) {
        runCatching { setMuted(muted) }.onFailure {
            RedactingLogger.w("HybridInCall", "setMuted failed: ${it.message}")
        }
    }

    @Suppress("DEPRECATION")
    fun setSystemAudioRoute(route: AudioRoute) {
        val telecomRoute = when (route) {
            AudioRoute.SPEAKER -> CallAudioState.ROUTE_SPEAKER
            AudioRoute.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
            AudioRoute.WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
            AudioRoute.EARPIECE -> CallAudioState.ROUTE_EARPIECE
        }
        runCatching {
            if (route == AudioRoute.BLUETOOTH && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val btDevice: BluetoothDevice? = callAudioState?.supportedBluetoothDevices?.firstOrNull()
                if (btDevice != null) {
                    requestBluetoothAudio(btDevice)
                    return@runCatching
                }
            }
            setAudioRoute(telecomRoute)
        }
    }

    companion object {
        @Volatile
        var activeService: HybridInCallService? = null

        fun mapTelecomState(state: Int): CallState = when (state) {
            Call.STATE_DIALING, Call.STATE_CONNECTING -> CallState.DIALING
            Call.STATE_RINGING -> CallState.INCOMING
            Call.STATE_ACTIVE -> CallState.ACTIVE
            Call.STATE_HOLDING -> CallState.HOLDING
            Call.STATE_DISCONNECTING -> CallState.DISCONNECTING
            Call.STATE_DISCONNECTED -> CallState.DISCONNECTED
            else -> CallState.RINGING
        }
    }
}
