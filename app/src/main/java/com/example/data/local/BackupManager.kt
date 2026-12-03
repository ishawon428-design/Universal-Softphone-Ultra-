package com.example.data.local

import com.example.domain.model.CallingMethod
import com.example.security.KeystoreCryptoManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupSipAccount(
    val label: String,
    val username: String,
    val authId: String,
    val domain: String,
    val registrar: String,
    val outboundProxy: String,
    val port: Int,
    val transport: String,
    val stunServer: String,
    val turnServer: String,
    val turnUsername: String,
    val srtpEnabled: Boolean,
    val iceEnabled: Boolean,
    val keepAliveSeconds: Int,
    val codecPriority: String,
    val isEnabled: Boolean,
    val isDefault: Boolean,
    val passwordOmitted: Boolean = true
)

@Serializable
data class BackupSpamRule(
    val pattern: String,
    val label: String,
    val isBlocked: Boolean
)

@Serializable
data class BackupContactPref(
    val displayName: String,
    val primaryNumber: String,
    val normalizedNumber: String,
    val groupName: String,
    val isFavorite: Boolean,
    val speedDialSlot: Int?,
    val preferredMethod: String,
    val notes: String,
    val isBlocked: Boolean
)

@Serializable
data class SoftphoneBackupArchive(
    val schemaVersion: Int = 1,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val displayName: String,
    val statusTitle: String,
    val defaultCountryCode: String,
    val callingMethod: String,
    val askBeforeCalling: Boolean,
    val opusPreferred: Boolean,
    val pcmuEnabled: Boolean,
    val pcmaEnabled: Boolean,
    val adaptiveJitterBuffer: Boolean,
    val echoCancellation: Boolean,
    val noiseSuppression: Boolean,
    val autoGainControl: Boolean,
    val vibrateOnRing: Boolean,
    val optionsKeepAliveSec: Int,
    val autoReconnectOnNetworkChange: Boolean,
    val defaultStunServer: String,
    val maskCallerIdOnLockScreen: Boolean,
    val redactLogsEnabled: Boolean,
    val themePreference: String,
    val languageTag: String,
    val sipAccounts: List<BackupSipAccount>,
    val spamRules: List<BackupSpamRule>,
    val contactPreferences: List<BackupContactPref>
)

data class RestoreSummary(
    val sipAccountsRestored: Int,
    val contactsRestored: Int,
    val spamRulesRestored: Int,
    val note: String
)

/**
 * Exports and restores encrypted softphone settings and sanitized SIP configurations.
 * Never exports plaintext SIP passwords or PIN hashes.
 */
class BackupManager(private val crypto: KeystoreCryptoManager) {
    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
    }

    fun createEncryptedBackup(
        passphrase: String,
        settings: UserSettings,
        sipAccounts: List<SipAccountEntity>,
        contacts: List<ContactEntity>,
        spamRules: List<SpamRuleEntity>
    ): String {
        require(passphrase.length >= 6) { "Backup passphrase must be at least 6 characters" }
        val archive = SoftphoneBackupArchive(
            displayName = settings.displayName,
            statusTitle = settings.statusTitle,
            defaultCountryCode = settings.defaultCountryCode,
            callingMethod = settings.callingMethod.name,
            askBeforeCalling = settings.askBeforeCalling,
            opusPreferred = settings.opusPreferred,
            pcmuEnabled = settings.pcmuEnabled,
            pcmaEnabled = settings.pcmaEnabled,
            adaptiveJitterBuffer = settings.adaptiveJitterBuffer,
            echoCancellation = settings.echoCancellation,
            noiseSuppression = settings.noiseSuppression,
            autoGainControl = settings.autoGainControl,
            vibrateOnRing = settings.vibrateOnRing,
            optionsKeepAliveSec = settings.optionsKeepAliveSec,
            autoReconnectOnNetworkChange = settings.autoReconnectOnNetworkChange,
            defaultStunServer = settings.defaultStunServer,
            maskCallerIdOnLockScreen = settings.maskCallerIdOnLockScreen,
            redactLogsEnabled = settings.redactLogsEnabled,
            themePreference = settings.themePreference.name,
            languageTag = settings.languageTag,
            sipAccounts = sipAccounts.map {
                BackupSipAccount(
                    label = it.label,
                    username = it.username,
                    authId = it.authId,
                    domain = it.domain,
                    registrar = it.registrar,
                    outboundProxy = it.outboundProxy,
                    port = it.port,
                    transport = it.transport,
                    stunServer = it.stunServer,
                    turnServer = it.turnServer,
                    turnUsername = it.turnUsername,
                    srtpEnabled = it.srtpEnabled,
                    iceEnabled = it.iceEnabled,
                    keepAliveSeconds = it.keepAliveSeconds,
                    codecPriority = it.codecPriority,
                    isEnabled = it.isEnabled,
                    isDefault = it.isDefault,
                    passwordOmitted = true
                )
            },
            spamRules = spamRules.map {
                BackupSpamRule(pattern = it.pattern, label = it.label, isBlocked = it.isBlocked)
            },
            contactPreferences = contacts.filter {
                it.isFavorite || it.speedDialSlot != null || it.notes.isNotBlank() ||
                    it.isBlocked || it.preferredMethod != CallingMethod.ASK_EVERY_TIME.name
            }.map {
                BackupContactPref(
                    displayName = it.displayName,
                    primaryNumber = it.primaryNumber,
                    normalizedNumber = it.normalizedNumber,
                    groupName = it.groupName,
                    isFavorite = it.isFavorite,
                    speedDialSlot = it.speedDialSlot,
                    preferredMethod = it.preferredMethod,
                    notes = it.notes,
                    isBlocked = it.isBlocked
                )
            }
        )
        val rawJson = json.encodeToString(archive)
        return crypto.encryptBackupPayload(rawJson, passphrase)
    }

    fun decryptAndValidateBackup(encryptedEnvelope: String, passphrase: String): SoftphoneBackupArchive {
        require(passphrase.isNotBlank()) { "Passphrase is required to decrypt backup" }
        val rawJson = crypto.decryptBackupPayload(encryptedEnvelope, passphrase)
        val archive = json.decodeFromString<SoftphoneBackupArchive>(rawJson)
        require(archive.schemaVersion == 1) {
            "Unsupported backup schema version: ${archive.schemaVersion}"
        }
        return archive
    }
}
