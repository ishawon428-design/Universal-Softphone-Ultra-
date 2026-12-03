package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.CallingMethod
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private val Context.softphoneDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "universal_softphone_prefs"
)

@Serializable
data class UserSettings(
    val displayName: String = "Operator",
    val statusTitle: String = "Hybrid Ready",
    val avatarUri: String = "",
    val defaultCountryCode: String = "+1",
    val callingMethod: CallingMethod = CallingMethod.ASK_EVERY_TIME,
    val defaultSimSubscriptionId: Int = -1,
    val defaultSipAccountId: Long = -1L,
    val askBeforeCalling: Boolean = true,
    val opusPreferred: Boolean = true,
    val pcmuEnabled: Boolean = true,
    val pcmaEnabled: Boolean = true,
    val adaptiveJitterBuffer: Boolean = true,
    val echoCancellation: Boolean = true,
    val noiseSuppression: Boolean = true,
    val autoGainControl: Boolean = true,
    val vibrateOnRing: Boolean = true,
    val ringtoneUri: String = "",
    val backgroundSipListener: Boolean = false,
    val optionsKeepAliveSec: Int = 30,
    val autoReconnectOnNetworkChange: Boolean = true,
    val defaultStunServer: String = "stun.l.google.com:19302",
    val pinLockEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val biometricEnabled: Boolean = false,
    val maskCallerIdOnLockScreen: Boolean = false,
    val redactLogsEnabled: Boolean = true,
    val themePreference: ThemePreference = ThemePreference.AMOLED_DARK,
    val languageTag: String = "en"
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val STATUS_TITLE = stringPreferencesKey("status_title")
        val AVATAR_URI = stringPreferencesKey("avatar_uri")
        val DEFAULT_COUNTRY_CODE = stringPreferencesKey("default_country_code")
        val CALLING_METHOD = stringPreferencesKey("calling_method")
        val DEFAULT_SIM_SUB_ID = intPreferencesKey("default_sim_sub_id")
        val DEFAULT_SIP_ACCOUNT_ID = stringPreferencesKey("default_sip_account_id")
        val ASK_BEFORE_CALLING = booleanPreferencesKey("ask_before_calling")
        val OPUS_PREFERRED = booleanPreferencesKey("opus_preferred")
        val PCMU_ENABLED = booleanPreferencesKey("pcmu_enabled")
        val PCMA_ENABLED = booleanPreferencesKey("pcma_enabled")
        val ADAPTIVE_JITTER = booleanPreferencesKey("adaptive_jitter")
        val ECHO_CANCELLATION = booleanPreferencesKey("echo_cancellation")
        val NOISE_SUPPRESSION = booleanPreferencesKey("noise_suppression")
        val AUTO_GAIN_CONTROL = booleanPreferencesKey("auto_gain_control")
        val VIBRATE_ON_RING = booleanPreferencesKey("vibrate_on_ring")
        val RINGTONE_URI = stringPreferencesKey("ringtone_uri")
        val BACKGROUND_SIP_LISTENER = booleanPreferencesKey("background_sip_listener")
        val OPTIONS_KEEPALIVE_SEC = intPreferencesKey("options_keepalive_sec")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val DEFAULT_STUN_SERVER = stringPreferencesKey("default_stun_server")
        val PIN_LOCK_ENABLED = booleanPreferencesKey("pin_lock_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val MASK_CALLER_ID = booleanPreferencesKey("mask_caller_id")
        val REDACT_LOGS = booleanPreferencesKey("redact_logs")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
    }

    val settingsFlow: Flow<UserSettings> = context.softphoneDataStore.data.map { prefs ->
        UserSettings(
            displayName = prefs[Keys.DISPLAY_NAME] ?: "Operator",
            statusTitle = prefs[Keys.STATUS_TITLE] ?: "Hybrid Ready",
            avatarUri = prefs[Keys.AVATAR_URI] ?: "",
            defaultCountryCode = prefs[Keys.DEFAULT_COUNTRY_CODE] ?: "+1",
            callingMethod = prefs[Keys.CALLING_METHOD]?.let {
                runCatching { CallingMethod.valueOf(it) }.getOrNull()
            } ?: CallingMethod.ASK_EVERY_TIME,
            defaultSimSubscriptionId = prefs[Keys.DEFAULT_SIM_SUB_ID] ?: -1,
            defaultSipAccountId = prefs[Keys.DEFAULT_SIP_ACCOUNT_ID]?.toLongOrNull() ?: -1L,
            askBeforeCalling = prefs[Keys.ASK_BEFORE_CALLING] ?: true,
            opusPreferred = prefs[Keys.OPUS_PREFERRED] ?: true,
            pcmuEnabled = prefs[Keys.PCMU_ENABLED] ?: true,
            pcmaEnabled = prefs[Keys.PCMA_ENABLED] ?: true,
            adaptiveJitterBuffer = prefs[Keys.ADAPTIVE_JITTER] ?: true,
            echoCancellation = prefs[Keys.ECHO_CANCELLATION] ?: true,
            noiseSuppression = prefs[Keys.NOISE_SUPPRESSION] ?: true,
            autoGainControl = prefs[Keys.AUTO_GAIN_CONTROL] ?: true,
            vibrateOnRing = prefs[Keys.VIBRATE_ON_RING] ?: true,
            ringtoneUri = prefs[Keys.RINGTONE_URI] ?: "",
            backgroundSipListener = prefs[Keys.BACKGROUND_SIP_LISTENER] ?: false,
            optionsKeepAliveSec = prefs[Keys.OPTIONS_KEEPALIVE_SEC] ?: 30,
            autoReconnectOnNetworkChange = prefs[Keys.AUTO_RECONNECT] ?: true,
            defaultStunServer = prefs[Keys.DEFAULT_STUN_SERVER] ?: "stun.l.google.com:19302",
            pinLockEnabled = prefs[Keys.PIN_LOCK_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            pinSalt = prefs[Keys.PIN_SALT] ?: "",
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            maskCallerIdOnLockScreen = prefs[Keys.MASK_CALLER_ID] ?: false,
            redactLogsEnabled = prefs[Keys.REDACT_LOGS] ?: true,
            themePreference = prefs[Keys.THEME_PREFERENCE]?.let {
                runCatching { ThemePreference.valueOf(it) }.getOrNull()
            } ?: ThemePreference.AMOLED_DARK,
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: "en"
        )
    }

    suspend fun updateSettings(transform: (UserSettings) -> UserSettings) {
        context.softphoneDataStore.edit { prefs ->
            val current = UserSettings(
                displayName = prefs[Keys.DISPLAY_NAME] ?: "Operator",
                statusTitle = prefs[Keys.STATUS_TITLE] ?: "Hybrid Ready",
                avatarUri = prefs[Keys.AVATAR_URI] ?: "",
                defaultCountryCode = prefs[Keys.DEFAULT_COUNTRY_CODE] ?: "+1",
                callingMethod = prefs[Keys.CALLING_METHOD]?.let {
                    runCatching { CallingMethod.valueOf(it) }.getOrNull()
                } ?: CallingMethod.ASK_EVERY_TIME,
                defaultSimSubscriptionId = prefs[Keys.DEFAULT_SIM_SUB_ID] ?: -1,
                defaultSipAccountId = prefs[Keys.DEFAULT_SIP_ACCOUNT_ID]?.toLongOrNull() ?: -1L,
                askBeforeCalling = prefs[Keys.ASK_BEFORE_CALLING] ?: true,
                opusPreferred = prefs[Keys.OPUS_PREFERRED] ?: true,
                pcmuEnabled = prefs[Keys.PCMU_ENABLED] ?: true,
                pcmaEnabled = prefs[Keys.PCMA_ENABLED] ?: true,
                adaptiveJitterBuffer = prefs[Keys.ADAPTIVE_JITTER] ?: true,
                echoCancellation = prefs[Keys.ECHO_CANCELLATION] ?: true,
                noiseSuppression = prefs[Keys.NOISE_SUPPRESSION] ?: true,
                autoGainControl = prefs[Keys.AUTO_GAIN_CONTROL] ?: true,
                vibrateOnRing = prefs[Keys.VIBRATE_ON_RING] ?: true,
                ringtoneUri = prefs[Keys.RINGTONE_URI] ?: "",
                backgroundSipListener = prefs[Keys.BACKGROUND_SIP_LISTENER] ?: false,
                optionsKeepAliveSec = prefs[Keys.OPTIONS_KEEPALIVE_SEC] ?: 30,
                autoReconnectOnNetworkChange = prefs[Keys.AUTO_RECONNECT] ?: true,
                defaultStunServer = prefs[Keys.DEFAULT_STUN_SERVER] ?: "stun.l.google.com:19302",
                pinLockEnabled = prefs[Keys.PIN_LOCK_ENABLED] ?: false,
                pinHash = prefs[Keys.PIN_HASH] ?: "",
                pinSalt = prefs[Keys.PIN_SALT] ?: "",
                biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
                maskCallerIdOnLockScreen = prefs[Keys.MASK_CALLER_ID] ?: false,
                redactLogsEnabled = prefs[Keys.REDACT_LOGS] ?: true,
                themePreference = prefs[Keys.THEME_PREFERENCE]?.let {
                    runCatching { ThemePreference.valueOf(it) }.getOrNull()
                } ?: ThemePreference.AMOLED_DARK,
                languageTag = prefs[Keys.LANGUAGE_TAG] ?: "en"
            )
            val updated = transform(current)
            prefs[Keys.DISPLAY_NAME] = updated.displayName
            prefs[Keys.STATUS_TITLE] = updated.statusTitle
            prefs[Keys.AVATAR_URI] = updated.avatarUri
            prefs[Keys.DEFAULT_COUNTRY_CODE] = updated.defaultCountryCode
            prefs[Keys.CALLING_METHOD] = updated.callingMethod.name
            prefs[Keys.DEFAULT_SIM_SUB_ID] = updated.defaultSimSubscriptionId
            prefs[Keys.DEFAULT_SIP_ACCOUNT_ID] = updated.defaultSipAccountId.toString()
            prefs[Keys.ASK_BEFORE_CALLING] = updated.askBeforeCalling
            prefs[Keys.OPUS_PREFERRED] = updated.opusPreferred
            prefs[Keys.PCMU_ENABLED] = updated.pcmuEnabled
            prefs[Keys.PCMA_ENABLED] = updated.pcmaEnabled
            prefs[Keys.ADAPTIVE_JITTER] = updated.adaptiveJitterBuffer
            prefs[Keys.ECHO_CANCELLATION] = updated.echoCancellation
            prefs[Keys.NOISE_SUPPRESSION] = updated.noiseSuppression
            prefs[Keys.AUTO_GAIN_CONTROL] = updated.autoGainControl
            prefs[Keys.VIBRATE_ON_RING] = updated.vibrateOnRing
            prefs[Keys.RINGTONE_URI] = updated.ringtoneUri
            prefs[Keys.BACKGROUND_SIP_LISTENER] = updated.backgroundSipListener
            prefs[Keys.OPTIONS_KEEPALIVE_SEC] = updated.optionsKeepAliveSec
            prefs[Keys.AUTO_RECONNECT] = updated.autoReconnectOnNetworkChange
            prefs[Keys.DEFAULT_STUN_SERVER] = updated.defaultStunServer
            prefs[Keys.PIN_LOCK_ENABLED] = updated.pinLockEnabled
            prefs[Keys.PIN_HASH] = updated.pinHash
            prefs[Keys.PIN_SALT] = updated.pinSalt
            prefs[Keys.BIOMETRIC_ENABLED] = updated.biometricEnabled
            prefs[Keys.MASK_CALLER_ID] = updated.maskCallerIdOnLockScreen
            prefs[Keys.REDACT_LOGS] = updated.redactLogsEnabled
            prefs[Keys.THEME_PREFERENCE] = updated.themePreference.name
            prefs[Keys.LANGUAGE_TAG] = updated.languageTag
        }
    }

    suspend fun clearAll() {
        context.softphoneDataStore.edit { it.clear() }
    }
}
