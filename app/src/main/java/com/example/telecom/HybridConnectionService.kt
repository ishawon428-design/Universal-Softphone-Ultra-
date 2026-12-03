package com.example.telecom

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import com.example.security.RedactingLogger

/**
 * Self-managed Android Telecom ConnectionService for SIP/VoIP calls so system audio,
 * Bluetooth routing, and call state coordination work cleanly alongside cellular calls.
 */
class HybridConnectionService : ConnectionService() {
    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        return createSipConnection(request, isIncoming = false)
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        return createSipConnection(request, isIncoming = true)
    }

    private fun createSipConnection(request: ConnectionRequest, isIncoming: Boolean): Connection {
        return object : Connection() {
            init {
                setAddress(request.address, TelecomManager.PRESENTATION_ALLOWED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    connectionProperties = PROPERTY_SELF_MANAGED
                }
                connectionCapabilities = CAPABILITY_HOLD or CAPABILITY_SUPPORT_HOLD or CAPABILITY_MUTE
                if (isIncoming) setRinging() else setDialing()
            }

            override fun onAnswer() {
                setActive()
            }

            override fun onReject() {
                setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
                destroy()
            }

            override fun onDisconnect() {
                setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
                destroy()
            }

            override fun onHold() {
                setOnHold()
            }

            override fun onUnhold() {
                setActive()
            }
        }
    }

    companion object {
        private const val ACCOUNT_ID = "universal_softphone_sip_account"

        fun getSipPhoneAccountHandle(context: Context): PhoneAccountHandle {
            return PhoneAccountHandle(
                ComponentName(context, HybridConnectionService::class.java),
                ACCOUNT_ID
            )
        }

        fun registerSelfManagedPhoneAccount(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val telecomManager = context.getSystemService(TelecomManager::class.java) ?: return
            val handle = getSipPhoneAccountHandle(context)
            runCatching {
                val account = PhoneAccount.builder(handle, "Universal Softphone SIP")
                    .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                    .addSupportedUriScheme(PhoneAccount.SCHEME_SIP)
                    .build()
                telecomManager.registerPhoneAccount(account)
            }.onFailure {
                RedactingLogger.w("HybridConnSvc", "Could not register self-managed PhoneAccount: ${it.message}")
            }
        }
    }
}
