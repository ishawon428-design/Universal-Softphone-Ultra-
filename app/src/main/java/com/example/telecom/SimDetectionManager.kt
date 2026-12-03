package com.example.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.domain.model.SimSlotInfo
import com.example.security.RedactingLogger

class SimDetectionManager(private val context: Context) {
    private val telecomManager = context.getSystemService(TelecomManager::class.java)
    private val subscriptionManager = context.getSystemService(SubscriptionManager::class.java)
    private val telephonyManager = context.getSystemService(TelephonyManager::class.java)

    fun isDefaultDialer(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
        } else {
            telecomManager?.defaultDialerPackage == context.packageName
        }
    }

    fun createRequestDefaultDialerIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            } else null
        } else {
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
            }
        }
    }

    fun hasPhonePermissions(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCallPhonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun detectActiveSims(): List<SimSlotInfo> {
        if (!hasPhonePermissions()) return emptyList()
        val results = mutableListOf<SimSlotInfo>()
        runCatching {
            val activeSubs: List<SubscriptionInfo> = subscriptionManager?.activeSubscriptionInfoList.orEmpty()
            for (sub in activeSubs) {
                val number = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching { subscriptionManager?.getPhoneNumber(sub.subscriptionId) }.getOrNull().orEmpty()
                } else {
                    @Suppress("DEPRECATION")
                    sub.number.orEmpty()
                }
                val mccMnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "${sub.mccString.orEmpty()}${sub.mncString.orEmpty()}"
                } else {
                    @Suppress("DEPRECATION")
                    "${sub.mcc}${sub.mnc}"
                }
                val simStateReady = telephonyManager?.createForSubscriptionId(sub.subscriptionId)?.simState ==
                    TelephonyManager.SIM_STATE_READY || activeSubs.isNotEmpty()
                results += SimSlotInfo(
                    subscriptionId = sub.subscriptionId,
                    slotIndex = sub.simSlotIndex,
                    displayName = sub.displayName?.toString()?.ifBlank { "SIM ${sub.simSlotIndex + 1}" }
                        ?: "SIM ${sub.simSlotIndex + 1}",
                    carrierName = sub.carrierName?.toString()?.ifBlank { "Carrier ${sub.simSlotIndex + 1}" }
                        ?: "Carrier ${sub.simSlotIndex + 1}",
                    phoneNumber = number,
                    countryIso = sub.countryIso.orEmpty().uppercase(),
                    isRoaming = subscriptionManager?.isNetworkRoaming(sub.subscriptionId) == true,
                    mccMnc = mccMnc,
                    isAvailable = simStateReady
                )
            }
        }.onFailure {
            RedactingLogger.w("SimDetection", "Unable to read SIM subscriptions: ${it.message}")
        }
        return results.sortedBy { it.slotIndex }
    }

    fun getDefaultVoiceSubscriptionId(): Int {
        val defaultId = SubscriptionManager.getDefaultVoiceSubscriptionId()
        return if (defaultId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) -1 else defaultId
    }

    @SuppressLint("MissingPermission")
    fun findPhoneAccountHandleForSubId(subscriptionId: Int?): PhoneAccountHandle? {
        if (!hasPhonePermissions() || telecomManager == null) return null
        val handles = runCatching { telecomManager.callCapablePhoneAccounts }.getOrNull().orEmpty()
        if (handles.isEmpty()) return null
        if (subscriptionId == null || subscriptionId < 0) return handles.firstOrNull()
        return handles.firstOrNull { handle ->
            handle.id.contains(subscriptionId.toString())
        } ?: handles.firstOrNull()
    }
}
