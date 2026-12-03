package com.example.data.local

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.domain.model.CallStatsSummary
import com.example.domain.model.CallTransport
import com.example.domain.model.CallType
import com.example.domain.model.CallingMethod
import com.example.domain.model.DailyCallBar
import com.example.domain.model.DuplicateContactGroup
import com.example.security.KeystoreCryptoManager
import com.example.security.RedactingLogger
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class SoftphoneRepository(
    private val context: Context,
    private val db: SoftphoneDatabase,
    private val settingsStore: SettingsDataStore,
    private val crypto: KeystoreCryptoManager,
    private val backupManager: BackupManager
) {
    private val sipDao = db.sipAccountDao()
    private val contactDao = db.contactDao()
    private val callLogDao = db.callLogDao()
    private val reminderDao = db.callReminderDao()
    private val spamDao = db.spamRuleDao()
    private val sipEventDao = db.sipEventDao()
    private val qualityDao = db.callQualityDao()

    val settingsFlow: Flow<UserSettings> = settingsStore.settingsFlow
    val sipAccountsFlow: Flow<List<SipAccountEntity>> = sipDao.observeAll()
    val contactsFlow: Flow<List<ContactEntity>> = contactDao.observeAll()
    val favoriteContactsFlow: Flow<List<ContactEntity>> = contactDao.observeFavorites()
    val speedDialContactsFlow: Flow<List<ContactEntity>> = contactDao.observeSpeedDial()
    val callLogsFlow: Flow<List<CallLogEntity>> = callLogDao.observeAll()
    val remindersFlow: Flow<List<CallReminderEntity>> = reminderDao.observeAll()
    val spamRulesFlow: Flow<List<SpamRuleEntity>> = spamDao.observeAll()
    val sipEventsFlow: Flow<List<SipEventEntity>> = sipEventDao.observeRecent()
    val qualityRecordsFlow: Flow<List<CallQualityRecordEntity>> = qualityDao.observeRecent()

    val callStatsFlow: Flow<CallStatsSummary> = combine(
        callLogDao.observeAll(),
        sipEventDao.observeRegistrationFailureCount()
    ) { logs, regFailures ->
        computeStats(logs, regFailures)
    }

    suspend fun updateSettings(transform: (UserSettings) -> UserSettings) {
        settingsStore.updateSettings(transform)
    }

    suspend fun setPinLock(pin: String) {
        val (hash, salt) = crypto.hashPin(pin)
        settingsStore.updateSettings {
            it.copy(pinLockEnabled = true, pinHash = hash, pinSalt = salt)
        }
    }

    suspend fun disablePinLock() {
        settingsStore.updateSettings {
            it.copy(pinLockEnabled = false, pinHash = "", pinSalt = "", biometricEnabled = false)
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val s = settingsFlow.first()
        return crypto.verifyPin(pin, s.pinHash, s.pinSalt)
    }

    // SIP Account CRUD with Keystore-encrypted passwords
    suspend fun saveSipAccount(
        existingId: Long = 0L,
        label: String,
        username: String,
        authId: String,
        domain: String,
        registrar: String,
        outboundProxy: String,
        port: Int,
        transport: String,
        plainPassword: String?,
        stunServer: String,
        turnServer: String,
        turnUsername: String,
        plainTurnPassword: String?,
        srtpEnabled: Boolean,
        iceEnabled: Boolean,
        keepAliveSeconds: Int,
        codecPriority: String,
        isEnabled: Boolean,
        isDefault: Boolean
    ): Long {
        val existing = if (existingId > 0L) sipDao.getById(existingId) else null
        val passwordBlob = when {
            !plainPassword.isNullOrEmpty() -> crypto.encryptSecret(plainPassword)
            existing != null -> com.example.security.EncryptedBlob(existing.encryptedPassword, existing.passwordIv)
            else -> com.example.security.EncryptedBlob("", "")
        }
        val turnBlob = when {
            !plainTurnPassword.isNullOrEmpty() -> crypto.encryptSecret(plainTurnPassword)
            existing != null -> com.example.security.EncryptedBlob(existing.encryptedTurnPassword, existing.turnPasswordIv)
            else -> com.example.security.EncryptedBlob("", "")
        }
        val entity = SipAccountEntity(
            id = existingId,
            label = label.trim(),
            username = username.trim(),
            authId = authId.trim().ifBlank { username.trim() },
            domain = domain.trim(),
            registrar = registrar.trim().ifBlank { domain.trim() },
            outboundProxy = outboundProxy.trim(),
            port = port.coerceIn(1, 65535),
            transport = transport,
            encryptedPassword = passwordBlob.cipherTextBase64,
            passwordIv = passwordBlob.ivBase64,
            stunServer = stunServer.trim(),
            turnServer = turnServer.trim(),
            turnUsername = turnUsername.trim(),
            encryptedTurnPassword = turnBlob.cipherTextBase64,
            turnPasswordIv = turnBlob.ivBase64,
            srtpEnabled = srtpEnabled,
            iceEnabled = iceEnabled,
            keepAliveSeconds = keepAliveSeconds.coerceIn(10, 300),
            codecPriority = codecPriority,
            isEnabled = isEnabled,
            isDefault = isDefault,
            lastRegistrationState = existing?.lastRegistrationState ?: "UNREGISTERED",
            lastRegistrationMessage = existing?.lastRegistrationMessage ?: "Saved (ready to register)",
            lastRegisteredAtMs = existing?.lastRegisteredAtMs ?: 0L,
            createdAtMs = existing?.createdAtMs ?: System.currentTimeMillis()
        )
        val savedId = sipDao.insert(entity)
        if (isDefault) {
            sipDao.setDefaultAccount(savedId)
        }
        return savedId
    }

    fun decryptSipPassword(account: SipAccountEntity): String {
        return crypto.decryptSecret(account.encryptedPassword, account.passwordIv)
    }

    suspend fun getSipAccountById(id: Long): SipAccountEntity? = sipDao.getById(id)

    suspend fun getAllSipAccountsOnce(): List<SipAccountEntity> = sipDao.getAllOnce()

    suspend fun updateSipRegistrationStatus(id: Long, state: String, message: String) {
        sipDao.updateRegistrationStatus(id, state, message, System.currentTimeMillis())
    }

    suspend fun setDefaultSipAccount(id: Long) {
        sipDao.setDefaultAccount(id)
    }

    suspend fun deleteSipAccount(id: Long) {
        sipDao.deleteById(id)
    }

    suspend fun logSipEvent(accountId: Long, accountLabel: String, eventType: String, detail: String, rttMs: Int? = null) {
        sipEventDao.insert(
            SipEventEntity(
                accountId = accountId,
                accountLabel = accountLabel,
                eventType = eventType,
                detail = RedactingLogger.sanitize(detail),
                rttMs = rttMs
            )
        )
    }

    // Contacts & Android ContactsContract Integration
    suspend fun addOrUpdateContact(
        id: Long = 0L,
        displayName: String,
        primaryNumber: String,
        secondaryNumber: String = "",
        groupName: String = "General",
        isFavorite: Boolean = false,
        speedDialSlot: Int? = null,
        preferredMethod: CallingMethod = CallingMethod.ASK_EVERY_TIME,
        preferredSimSubId: Int? = null,
        preferredSipAccountId: Long? = null,
        notes: String = "",
        photoUri: String? = null
    ): Long {
        val normalized = normalizePhoneNumber(primaryNumber)
        val existing = if (id > 0L) contactDao.getById(id) else null
        return contactDao.insert(
            ContactEntity(
                id = id,
                systemContactId = existing?.systemContactId,
                displayName = displayName.trim().ifBlank { primaryNumber.trim() },
                primaryNumber = primaryNumber.trim(),
                secondaryNumber = secondaryNumber.trim(),
                normalizedNumber = normalized,
                photoUri = photoUri ?: existing?.photoUri,
                groupName = groupName.trim().ifBlank { "General" },
                isFavorite = isFavorite,
                speedDialSlot = speedDialSlot,
                preferredMethod = preferredMethod.name,
                preferredSimSubId = preferredSimSubId,
                preferredSipAccountId = preferredSipAccountId,
                notes = notes.trim(),
                isBlocked = existing?.isBlocked ?: false,
                isSpamFlagged = existing?.isSpamFlagged ?: false,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleFavorite(id: Long, favorite: Boolean) = contactDao.setFavorite(id, favorite)

    suspend fun setSpeedDial(id: Long, slot: Int?) = contactDao.setSpeedDialSlot(id, slot)

    suspend fun setContactRouting(id: Long, method: CallingMethod, simSubId: Int?, sipAccountId: Long?) =
        contactDao.setPreferredRouting(id, method.name, simSubId, sipAccountId)

    suspend fun setContactBlocked(id: Long, blocked: Boolean) = contactDao.setBlocked(id, blocked)

    suspend fun deleteContact(id: Long) = contactDao.deleteById(id)

    suspend fun findContactByNumber(number: String): ContactEntity? {
        val norm = normalizePhoneNumber(number)
        if (norm.isBlank()) return null
        return contactDao.findByNormalizedNumber(norm)
    }

    suspend fun syncAndroidContacts(): Int = withContext(Dispatchers.IO) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return@withContext 0

        var imported = 0
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
            ContactsContract.CommonDataKinds.Phone.STARRED
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                val starIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)

                val seen = HashSet<String>()
                while (cursor.moveToNext()) {
                    val sysId = if (idIdx >= 0) cursor.getLong(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val rawNum = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    val photo = if (photoIdx >= 0) cursor.getString(photoIdx) else null
                    val starred = if (starIdx >= 0) cursor.getInt(starIdx) == 1 else false

                    val norm = normalizePhoneNumber(rawNum)
                    if (norm.isBlank() || !seen.add("$sysId:$norm")) continue

                    val existing = (if (sysId != null) contactDao.findBySystemId(sysId) else null)
                        ?: contactDao.findByNormalizedNumber(norm)

                    if (existing == null) {
                        contactDao.insert(
                            ContactEntity(
                                systemContactId = sysId,
                                displayName = name.ifBlank { rawNum },
                                primaryNumber = rawNum.trim(),
                                normalizedNumber = norm,
                                photoUri = photo,
                                isFavorite = starred
                            )
                        )
                        imported++
                    } else {
                        contactDao.update(
                            existing.copy(
                                systemContactId = sysId ?: existing.systemContactId,
                                displayName = name.ifBlank { existing.displayName },
                                photoUri = photo ?: existing.photoUri,
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }.onFailure {
            RedactingLogger.w("SoftphoneRepo", "Contacts sync warning: ${it.message}")
        }
        imported
    }

    suspend fun syncAndroidCallLog(): Int = withContext(Dispatchers.IO) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return@withContext 0

        var imported = 0
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)

                var limit = 150
                while (cursor.moveToNext() && limit-- > 0) {
                    val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    if (number.isBlank()) continue
                    val norm = normalizePhoneNumber(number)
                    val ts = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
                    if (callLogDao.existsNearTimestamp(norm, ts)) continue

                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val rawType = if (typeIdx >= 0) cursor.getInt(typeIdx) else CallLog.Calls.OUTGOING_TYPE
                    val duration = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    val callType = when (rawType) {
                        CallLog.Calls.INCOMING_TYPE -> CallType.INCOMING.name
                        CallLog.Calls.MISSED_TYPE -> CallType.MISSED.name
                        CallLog.Calls.REJECTED_TYPE -> CallType.REJECTED.name
                        else -> CallType.OUTGOING.name
                    }
                    callLogDao.insert(
                        CallLogEntity(
                            number = number,
                            normalizedNumber = norm,
                            contactName = name,
                            callType = callType,
                            transport = CallTransport.SIM.name,
                            accountLabel = "System SIM",
                            timestampMs = ts,
                            durationSeconds = duration
                        )
                    )
                    imported++
                }
            }
        }.onFailure {
            RedactingLogger.w("SoftphoneRepo", "System CallLog sync warning: ${it.message}")
        }
        imported
    }

    suspend fun recordCallLog(log: CallLogEntity): Long {
        val id = callLogDao.insert(log)
        qualityDao.insert(
            CallQualityRecordEntity(
                callLogId = id,
                timestampMs = log.timestampMs,
                transport = log.transport,
                rttMs = log.rttMs,
                jitterMs = log.jitterMs,
                packetLossPercent = log.packetLossPercent,
                rating = log.qualityRating,
                isLiveRtp = log.transport == CallTransport.SIP.name && log.rttMs > 0
            )
        )
        return id
    }

    suspend fun updateCallNote(callId: Long, note: String) = callLogDao.updateNote(callId, note)

    suspend fun deleteCallLog(callId: Long) = callLogDao.deleteById(callId)

    // Reminders & Spam
    suspend fun addCallReminder(number: String, contactName: String, note: String, triggerAtMs: Long): Long =
        reminderDao.insert(
            CallReminderEntity(
                number = number.trim(),
                contactName = contactName.trim(),
                note = note.trim(),
                triggerAtMs = triggerAtMs
            )
        )

    suspend fun completeReminder(id: Long, completed: Boolean) = reminderDao.setCompleted(id, completed)

    suspend fun deleteReminder(id: Long) = reminderDao.deleteById(id)

    suspend fun addSpamRule(pattern: String, label: String, blocked: Boolean): Long =
        spamDao.insert(SpamRuleEntity(pattern = pattern.trim(), label = label.trim(), isBlocked = blocked))

    suspend fun deleteSpamRule(id: Long) = spamDao.deleteById(id)

    suspend fun checkSpamOrBlocked(number: String): Pair<Boolean, String?> {
        val norm = normalizePhoneNumber(number)
        val contact = contactDao.findByNormalizedNumber(norm)
        if (contact?.isBlocked == true) {
            return true to "Blocked contact"
        }
        if (contact?.isSpamFlagged == true) {
            return true to "Flagged as spam"
        }
        val rules = spamDao.getAllOnce()
        val matched = rules.firstOrNull { rule ->
            val p = normalizePhoneNumber(rule.pattern)
            p.isNotBlank() && (norm.startsWith(p) || norm.contains(p) || number.contains(rule.pattern, ignoreCase = true))
        }
        return if (matched != null) true to matched.label else false to null
    }

    fun findDuplicateContacts(contacts: List<ContactEntity>): List<DuplicateContactGroup> {
        return contacts
            .filter { it.normalizedNumber.length >= 6 }
            .groupBy { it.normalizedNumber.takeLast(7) }
            .filter { (_, group) -> group.size > 1 }
            .map { (key, group) ->
                DuplicateContactGroup(
                    normalizedNumber = key,
                    contactNames = group.map { it.displayName },
                    contactIds = group.map { it.id }
                )
            }
    }

    // Encrypted Backup & Restore
    suspend fun exportEncryptedBackup(passphrase: String): String {
        val settings = settingsFlow.first()
        val accounts = sipDao.getAllOnce()
        val contacts = contactDao.getAllOnce()
        val spam = spamDao.getAllOnce()
        return backupManager.createEncryptedBackup(passphrase, settings, accounts, contacts, spam)
    }

    suspend fun restoreEncryptedBackup(envelope: String, passphrase: String): RestoreSummary {
        val archive = backupManager.decryptAndValidateBackup(envelope, passphrase)
        settingsStore.updateSettings { current ->
            current.copy(
                displayName = archive.displayName,
                statusTitle = archive.statusTitle,
                defaultCountryCode = archive.defaultCountryCode,
                callingMethod = runCatching { CallingMethod.valueOf(archive.callingMethod) }
                    .getOrDefault(current.callingMethod),
                askBeforeCalling = archive.askBeforeCalling,
                opusPreferred = archive.opusPreferred,
                pcmuEnabled = archive.pcmuEnabled,
                pcmaEnabled = archive.pcmaEnabled,
                adaptiveJitterBuffer = archive.adaptiveJitterBuffer,
                echoCancellation = archive.echoCancellation,
                noiseSuppression = archive.noiseSuppression,
                autoGainControl = archive.autoGainControl,
                vibrateOnRing = archive.vibrateOnRing,
                optionsKeepAliveSec = archive.optionsKeepAliveSec,
                autoReconnectOnNetworkChange = archive.autoReconnectOnNetworkChange,
                defaultStunServer = archive.defaultStunServer,
                maskCallerIdOnLockScreen = archive.maskCallerIdOnLockScreen,
                redactLogsEnabled = archive.redactLogsEnabled,
                themePreference = runCatching { ThemePreference.valueOf(archive.themePreference) }
                    .getOrDefault(current.themePreference),
                languageTag = archive.languageTag
            )
        }
        var restoredAccounts = 0
        val existingAccounts = sipDao.getAllOnce()
        archive.sipAccounts.forEach { acc ->
            val alreadyExists = existingAccounts.any {
                it.username == acc.username && it.domain == acc.domain
            }
            if (!alreadyExists) {
                sipDao.insert(
                    SipAccountEntity(
                        label = acc.label,
                        username = acc.username,
                        authId = acc.authId,
                        domain = acc.domain,
                        registrar = acc.registrar,
                        outboundProxy = acc.outboundProxy,
                        port = acc.port,
                        transport = acc.transport,
                        stunServer = acc.stunServer,
                        turnServer = acc.turnServer,
                        turnUsername = acc.turnUsername,
                        srtpEnabled = acc.srtpEnabled,
                        iceEnabled = acc.iceEnabled,
                        keepAliveSeconds = acc.keepAliveSeconds,
                        codecPriority = acc.codecPriority,
                        isEnabled = acc.isEnabled,
                        isDefault = acc.isDefault,
                        lastRegistrationMessage = "Restored without password (re-enter credentials)"
                    )
                )
                restoredAccounts++
            }
        }
        var restoredContacts = 0
        archive.contactPreferences.forEach { pref ->
            val existing = contactDao.findByNormalizedNumber(pref.normalizedNumber)
            if (existing == null) {
                contactDao.insert(
                    ContactEntity(
                        displayName = pref.displayName,
                        primaryNumber = pref.primaryNumber,
                        normalizedNumber = pref.normalizedNumber,
                        groupName = pref.groupName,
                        isFavorite = pref.isFavorite,
                        speedDialSlot = pref.speedDialSlot,
                        preferredMethod = pref.preferredMethod,
                        notes = pref.notes,
                        isBlocked = pref.isBlocked
                    )
                )
                restoredContacts++
            }
        }
        var restoredSpam = 0
        val existingSpam = spamDao.getAllOnce()
        archive.spamRules.forEach { rule ->
            if (existingSpam.none { it.pattern == rule.pattern }) {
                spamDao.insert(SpamRuleEntity(pattern = rule.pattern, label = rule.label, isBlocked = rule.isBlocked))
                restoredSpam++
            }
        }
        return RestoreSummary(
            sipAccountsRestored = restoredAccounts,
            contactsRestored = restoredContacts,
            spamRulesRestored = restoredSpam,
            note = "SIP passwords were excluded from backup for security; enter passwords in SIP Accounts to register."
        )
    }

    suspend fun wipeAllLocalData() {
        sipDao.clearAll()
        contactDao.clearAll()
        callLogDao.clearAll()
        reminderDao.clearAll()
        spamDao.clearAll()
        sipEventDao.clearAll()
        qualityDao.clearAll()
        settingsStore.clearAll()
        crypto.deleteMasterKey()
    }

    private fun computeStats(logs: List<CallLogEntity>, regFailures: Int): CallStatsSummary {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfToday = cal.timeInMillis
        val startOfWeek = startOfToday - 6L * 86_400_000L
        val startOfMonth = startOfToday - 29L * 86_400_000L

        val todayLogs = logs.filter { it.timestampMs >= startOfToday }
        val weekLogs = logs.filter { it.timestampMs >= startOfWeek }
        val monthLogs = logs.filter { it.timestampMs >= startOfMonth }

        val dayFormat = SimpleDateFormat("EEE", Locale.US)
        val bars = (6 downTo 0).map { offset ->
            val dayStart = startOfToday - offset * 86_400_000L
            val dayEnd = dayStart + 86_400_000L
            val dayItems = logs.filter { it.timestampMs in dayStart until dayEnd }
            DailyCallBar(
                dayLabel = dayFormat.format(Date(dayStart)),
                simCount = dayItems.count { it.transport == CallTransport.SIM.name },
                sipCount = dayItems.count { it.transport == CallTransport.SIP.name },
                missedCount = dayItems.count { it.callType == CallType.MISSED.name }
            )
        }

        val rtts = logs.mapNotNull { if (it.rttMs > 0) it.rttMs else null }
        return CallStatsSummary(
            todayCalls = todayLogs.size,
            weekCalls = weekLogs.size,
            monthCalls = monthLogs.size,
            incomingCount = logs.count { it.callType == CallType.INCOMING.name },
            outgoingCount = logs.count { it.callType == CallType.OUTGOING.name },
            missedCount = logs.count { it.callType == CallType.MISSED.name || it.callType == CallType.REJECTED.name },
            simCount = logs.count { it.transport == CallTransport.SIM.name },
            sipCount = logs.count { it.transport == CallTransport.SIP.name },
            totalDurationSeconds = logs.sumOf { it.durationSeconds },
            registrationFailures = regFailures,
            avgRttMs = if (rtts.isNotEmpty()) rtts.average().toInt() else 0,
            dailyBars = bars
        )
    }

    companion object {
        fun normalizePhoneNumber(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.contains("@")) return trimmed.lowercase(Locale.US)
            val hasPlus = trimmed.startsWith("+")
            val digits = trimmed.filter { it.isDigit() }
            return if (hasPlus && digits.isNotEmpty()) "+$digits" else digits
        }

        fun matchesT9(contact: ContactEntity, digitsQuery: String): Boolean {
            if (digitsQuery.isBlank()) return true
            if (contact.normalizedNumber.contains(digitsQuery)) return true
            val t9Name = contact.displayName.lowercase(Locale.US).mapNotNull { ch ->
                when (ch) {
                    'a', 'b', 'c' -> '2'
                    'd', 'e', 'f' -> '3'
                    'g', 'h', 'i' -> '4'
                    'j', 'k', 'l' -> '5'
                    'm', 'n', 'o' -> '6'
                    'p', 'q', 'r', 's' -> '7'
                    't', 'u', 'v' -> '8'
                    'w', 'x', 'y', 'z' -> '9'
                    in '0'..'9' -> ch
                    else -> null
                }
            }.joinToString("")
            return t9Name.contains(digitsQuery)
        }
    }
}
