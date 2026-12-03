package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SoftphoneApplication
import com.example.data.local.CallLogEntity
import com.example.data.local.CallQualityRecordEntity
import com.example.data.local.CallReminderEntity
import com.example.data.local.ContactEntity
import com.example.data.local.RestoreSummary
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipEventEntity
import com.example.data.local.SoftphoneRepository
import com.example.data.local.SpamRuleEntity
import com.example.data.local.UserSettings
import com.example.domain.model.ActiveCallSession
import com.example.domain.model.AudioDiagnostics
import com.example.domain.model.AudioRoute
import com.example.domain.model.CallStatsSummary
import com.example.domain.model.CallTransport
import com.example.domain.model.CallingMethod
import com.example.domain.model.DuplicateContactGroup
import com.example.domain.model.NetworkTelemetry
import com.example.domain.model.SimSlotInfo
import com.example.domain.model.SipRuntimeStatus
import com.example.notifications.CallNotificationManager
import com.example.security.RedactingLogger
import com.example.telecom.CallForegroundService
import com.example.telecom.CallLaunchOutcome
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingCallRequest(
    val number: String,
    val contactName: String?,
    val suggestedMethod: CallingMethod,
    val suggestedSimSubId: Int?,
    val suggestedSipAccountId: Long?
)

class SoftphoneViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SoftphoneApplication
    private val container = app.container
    val repository = container.repository
    val simManager = container.simDetectionManager
    val sipEngine = container.sipEngine
    val callController = container.unifiedCallController
    val networkMonitor = container.networkMonitor
    val audioController = container.audioController

    val settings: StateFlow<UserSettings> = repository.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserSettings()
    )

    val sipAccounts: StateFlow<List<SipAccountEntity>> = repository.sipAccountsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val sipStatuses: StateFlow<Map<Long, SipRuntimeStatus>> = sipEngine.accountStatuses

    val contacts: StateFlow<List<ContactEntity>> = repository.contactsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val favoriteContacts: StateFlow<List<ContactEntity>> = repository.favoriteContactsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val speedDialContacts: StateFlow<List<ContactEntity>> = repository.speedDialContactsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val duplicateGroups: StateFlow<List<DuplicateContactGroup>> = contacts
        .map { repository.findDuplicateContacts(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val callLogs: StateFlow<List<CallLogEntity>> = repository.callLogsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val callStats: StateFlow<CallStatsSummary> = repository.callStatsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        CallStatsSummary()
    )

    val reminders: StateFlow<List<CallReminderEntity>> = repository.remindersFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val spamRules: StateFlow<List<SpamRuleEntity>> = repository.spamRulesFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val sipEvents: StateFlow<List<SipEventEntity>> = repository.sipEventsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val qualityRecords: StateFlow<List<CallQualityRecordEntity>> = repository.qualityRecordsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val activeCall: StateFlow<ActiveCallSession?> = callController.activeCall
    val networkTelemetry: StateFlow<NetworkTelemetry> = networkMonitor.telemetry
    val audioDiagnostics: StateFlow<AudioDiagnostics> = audioController.diagnostics

    private val _simSlots = MutableStateFlow<List<SimSlotInfo>>(emptyList())
    val simSlots: StateFlow<List<SimSlotInfo>> = _simSlots.asStateFlow()

    private val _isDefaultDialer = MutableStateFlow(simManager.isDefaultDialer())
    val isDefaultDialer: StateFlow<Boolean> = _isDefaultDialer.asStateFlow()

    private val _dialerDigits = MutableStateFlow("")
    val dialerDigits: StateFlow<String> = _dialerDigits.asStateFlow()

    private val _selectedDialTransport = MutableStateFlow(CallTransport.SIM)
    val selectedDialTransport: StateFlow<CallTransport> = _selectedDialTransport.asStateFlow()

    private val _selectedSimSubId = MutableStateFlow<Int?>(null)
    val selectedSimSubId: StateFlow<Int?> = _selectedSimSubId.asStateFlow()

    private val _selectedSipAccountId = MutableStateFlow<Long?>(null)
    val selectedSipAccountId: StateFlow<Long?> = _selectedSipAccountId.asStateFlow()

    private val _pendingCallRequest = MutableStateFlow<PendingCallRequest?>(null)
    val pendingCallRequest: StateFlow<PendingCallRequest?> = _pendingCallRequest.asStateFlow()

    private val _isAppUnlocked = MutableStateFlow(false)
    val isAppUnlocked: StateFlow<Boolean> = _isAppUnlocked.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    init {
        refreshTelecomEnvironment()
        viewModelScope.launch {
            callController.statusBanner.collect { msg ->
                if (!msg.isNullOrBlank()) {
                    _uiMessage.value = msg
                    callController.clearBanner()
                }
            }
        }
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    fun postUiMessage(msg: String) {
        _uiMessage.value = msg
    }

    fun unlockApp() {
        _isAppUnlocked.value = true
    }

    fun verifyPinAndUnlock(pin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = repository.verifyPin(pin)
            if (ok) _isAppUnlocked.value = true
            onResult(ok)
        }
    }

    fun refreshTelecomEnvironment() {
        _isDefaultDialer.value = simManager.isDefaultDialer()
        val sims = simManager.detectActiveSims()
        _simSlots.value = sims
        if (_selectedSimSubId.value == null && sims.isNotEmpty()) {
            _selectedSimSubId.value = sims.first().subscriptionId
        }
    }

    fun createDefaultDialerIntent(): Intent? = simManager.createRequestDefaultDialerIntent()

    fun setDialerDigits(digits: String) {
        _dialerDigits.value = digits
    }

    fun appendDialDigit(char: Char) {
        _dialerDigits.value += char
    }

    fun backspaceDialDigit() {
        if (_dialerDigits.value.isNotEmpty()) {
            _dialerDigits.value = _dialerDigits.value.dropLast(1)
        }
    }

    fun selectDialTransport(transport: CallTransport, simSubId: Int? = null, sipAccountId: Long? = null) {
        _selectedDialTransport.value = transport
        if (simSubId != null) _selectedSimSubId.value = simSubId
        if (sipAccountId != null) _selectedSipAccountId.value = sipAccountId
    }

    fun initiateCall(rawNumber: String, explicitOverrideTransport: CallTransport? = null) {
        val cleaned = rawNumber.trim()
        if (cleaned.isBlank()) {
            _uiMessage.value = "Enter a phone number or SIP URI"
            return
        }
        viewModelScope.launch {
            val s = settings.value
            val contact = repository.findContactByNumber(cleaned)
            val contactMethod = contact?.let {
                runCatching { CallingMethod.valueOf(it.preferredMethod) }.getOrNull()
            }

            if (explicitOverrideTransport != null) {
                executeCall(
                    number = cleaned,
                    transport = explicitOverrideTransport,
                    simSubId = _selectedSimSubId.value,
                    sipAccountId = _selectedSipAccountId.value
                )
                return@launch
            }

            val effectiveMethod = when {
                contactMethod != null && contactMethod != CallingMethod.ASK_EVERY_TIME -> contactMethod
                s.askBeforeCalling || s.callingMethod == CallingMethod.ASK_EVERY_TIME -> CallingMethod.ASK_EVERY_TIME
                else -> s.callingMethod
            }

            when (effectiveMethod) {
                CallingMethod.ASK_EVERY_TIME -> {
                    _pendingCallRequest.value = PendingCallRequest(
                        number = cleaned,
                        contactName = contact?.displayName,
                        suggestedMethod = effectiveMethod,
                        suggestedSimSubId = contact?.preferredSimSubId ?: _selectedSimSubId.value,
                        suggestedSipAccountId = contact?.preferredSipAccountId ?: _selectedSipAccountId.value
                    )
                }
                CallingMethod.ALWAYS_SIM -> executeCall(cleaned, CallTransport.SIM, _selectedSimSubId.value, null)
                CallingMethod.SIM_1 -> executeCall(
                    cleaned,
                    CallTransport.SIM,
                    simSlots.value.getOrNull(0)?.subscriptionId,
                    null
                )
                CallingMethod.SIM_2 -> executeCall(
                    cleaned,
                    CallTransport.SIM,
                    simSlots.value.getOrNull(1)?.subscriptionId ?: simSlots.value.firstOrNull()?.subscriptionId,
                    null
                )
                CallingMethod.ALWAYS_SIP, CallingMethod.SPECIFIC_SIP -> {
                    executeCall(
                        cleaned,
                        CallTransport.SIP,
                        null,
                        contact?.preferredSipAccountId ?: _selectedSipAccountId.value
                    )
                }
            }
        }
    }

    fun confirmPendingCall(transport: CallTransport, simSubId: Int? = null, sipAccountId: Long? = null) {
        val pending = _pendingCallRequest.value ?: return
        _pendingCallRequest.value = null
        viewModelScope.launch {
            executeCall(pending.number, transport, simSubId, sipAccountId)
        }
    }

    fun dismissPendingCall() {
        _pendingCallRequest.value = null
    }

    private suspend fun executeCall(
        number: String,
        transport: CallTransport,
        simSubId: Int?,
        sipAccountId: Long?
    ) {
        val formattedNumber = if (transport == CallTransport.SIM && !number.startsWith("+") &&
            !number.startsWith("*") && !number.startsWith("#") && number.length == 10 &&
            settings.value.defaultCountryCode.isNotBlank()
        ) {
            "${settings.value.defaultCountryCode}$number"
        } else number

        val outcome = if (transport == CallTransport.SIM) {
            callController.placeSimCall(formattedNumber, simSubId)
        } else {
            callController.placeSipCall(number, sipAccountId)
        }
        when (outcome) {
            is CallLaunchOutcome.Launched -> Unit
            is CallLaunchOutcome.NeedsPermissionOrDialerFallback -> _uiMessage.value = outcome.message
            is CallLaunchOutcome.BlockedOrError -> _uiMessage.value = outcome.message
        }
    }

    // Active Call Controls
    fun answerActiveCall() = callController.answerCall()
    fun endOrRejectActiveCall() = callController.rejectOrEndCall()
    fun toggleMute() = callController.toggleMute()
    fun toggleHold() = callController.toggleHold()
    fun selectAudioRoute(route: AudioRoute) = callController.selectAudioRoute(route)
    fun sendDtmf(digit: Char) = callController.sendDtmf(digit)
    fun transferCall(target: String) = callController.transferSipCall(target)

    // Contacts & Logs Sync
    fun syncAndroidContacts() {
        viewModelScope.launch {
            val count = repository.syncAndroidContacts()
            _uiMessage.value = if (count > 0) "Synced $count contacts from Android" else "Contacts are up to date"
        }
    }

    fun syncAndroidCallLog() {
        viewModelScope.launch {
            val count = repository.syncAndroidCallLog()
            _uiMessage.value = if (count > 0) "Imported $count call log records" else "Call history is up to date"
        }
    }

    fun saveContact(
        id: Long = 0L,
        name: String,
        number: String,
        secondary: String,
        group: String,
        favorite: Boolean,
        speedDialSlot: Int?,
        preferredMethod: CallingMethod,
        notes: String
    ) {
        viewModelScope.launch {
            repository.addOrUpdateContact(
                id = id,
                displayName = name,
                primaryNumber = number,
                secondaryNumber = secondary,
                groupName = group,
                isFavorite = favorite,
                speedDialSlot = speedDialSlot,
                preferredMethod = preferredMethod,
                notes = notes
            )
            _uiMessage.value = "Contact saved"
        }
    }

    fun toggleFavorite(id: Long, favorite: Boolean) {
        viewModelScope.launch { repository.toggleFavorite(id, favorite) }
    }

    fun setContactRouting(id: Long, method: CallingMethod, simSubId: Int?, sipAccountId: Long?) {
        viewModelScope.launch { repository.setContactRouting(id, method, simSubId, sipAccountId) }
    }

    fun toggleBlockContact(id: Long, blocked: Boolean) {
        viewModelScope.launch { repository.setContactBlocked(id, blocked) }
    }

    fun deleteContact(id: Long) {
        viewModelScope.launch { repository.deleteContact(id) }
    }

    fun updateCallNote(callId: Long, note: String) {
        viewModelScope.launch {
            repository.updateCallNote(callId, note)
            _uiMessage.value = "Call note updated"
        }
    }

    fun deleteCallLog(callId: Long) {
        viewModelScope.launch { repository.deleteCallLog(callId) }
    }

    // SIP Account Management
    fun saveSipAccount(
        existingId: Long = 0L,
        label: String,
        username: String,
        authId: String,
        domain: String,
        registrar: String,
        outboundProxy: String,
        port: Int,
        transport: String,
        password: String?,
        stunServer: String,
        turnServer: String,
        turnUsername: String,
        turnPassword: String?,
        srtpEnabled: Boolean,
        iceEnabled: Boolean,
        keepAliveSeconds: Int,
        codecPriority: String,
        isEnabled: Boolean,
        isDefault: Boolean,
        autoRegister: Boolean = true
    ) {
        viewModelScope.launch {
            val savedId = repository.saveSipAccount(
                existingId = existingId,
                label = label,
                username = username,
                authId = authId,
                domain = domain,
                registrar = registrar,
                outboundProxy = outboundProxy,
                port = port,
                transport = transport,
                plainPassword = password,
                stunServer = stunServer,
                turnServer = turnServer,
                turnUsername = turnUsername,
                plainTurnPassword = turnPassword,
                srtpEnabled = srtpEnabled,
                iceEnabled = iceEnabled,
                keepAliveSeconds = keepAliveSeconds,
                codecPriority = codecPriority,
                isEnabled = isEnabled,
                isDefault = isDefault
            )
            if (autoRegister && isEnabled) {
                repository.getSipAccountById(savedId)?.let { sipEngine.registerAccount(it) }
            }
            _uiMessage.value = "SIP account saved securely via Android Keystore"
        }
    }

    fun registerSipAccount(account: SipAccountEntity) = sipEngine.registerAccount(account)
    fun unregisterSipAccount(accountId: Long) = sipEngine.unregisterAccount(accountId)
    fun setDefaultSipAccount(accountId: Long) {
        viewModelScope.launch { repository.setDefaultSipAccount(accountId) }
    }

    fun deleteSipAccount(accountId: Long) {
        sipEngine.unregisterAccount(accountId)
        viewModelScope.launch { repository.deleteSipAccount(accountId) }
    }

    // Network Probe
    fun runNetworkProbe() {
        val defaultSip = sipAccounts.value.firstOrNull { it.isDefault } ?: sipAccounts.value.firstOrNull()
        networkMonitor.runProbe(
            stunServer = settings.value.defaultStunServer,
            sipHost = defaultSip?.domain,
            sipPort = defaultSip?.port ?: 5060
        )
        _uiMessage.value = "Running STUN/TCP latency probe..."
    }

    // Reminders & Spam
    fun addCallReminder(number: String, contactName: String, note: String, delayMinutes: Int) {
        viewModelScope.launch {
            val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
            val id = repository.addCallReminder(number, contactName, note, triggerAt)
            CallNotificationManager.scheduleReminderNotification(
                context = app,
                reminderId = id,
                contactName = contactName,
                number = number,
                note = note,
                triggerAtMs = triggerAt
            )
            _uiMessage.value = "Reminder set for $delayMinutes min"
        }
    }

    fun completeReminder(id: Long, completed: Boolean) {
        viewModelScope.launch { repository.completeReminder(id, completed) }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch { repository.deleteReminder(id) }
    }

    fun addSpamRule(pattern: String, label: String, blocked: Boolean) {
        viewModelScope.launch {
            repository.addSpamRule(pattern, label, blocked)
            _uiMessage.value = "Spam rule added"
        }
    }

    fun deleteSpamRule(id: Long) {
        viewModelScope.launch { repository.deleteSpamRule(id) }
    }

    // Settings, Security & Backup
    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch {
            repository.updateSettings(transform)
            val updated = settings.value
            RedactingLogger.redactionEnabled = updated.redactLogsEnabled
            if (updated.backgroundSipListener) {
                CallForegroundService.startForSipListener(app, "Listening for incoming SIP invites")
            } else if (activeCall.value == null) {
                CallForegroundService.stop(app)
            }
        }
    }

    fun setThemePreference(pref: ThemePreference) = updateSettings { it.copy(themePreference = pref) }

    fun configurePinLock(pin: String) {
        viewModelScope.launch {
            repository.setPinLock(pin)
            _isAppUnlocked.value = true
            _uiMessage.value = "PIN App Lock enabled"
        }
    }

    fun disablePinLock() {
        viewModelScope.launch {
            repository.disablePinLock()
            _uiMessage.value = "PIN App Lock disabled"
        }
    }

    suspend fun createEncryptedBackup(passphrase: String): Result<String> = runCatching {
        repository.exportEncryptedBackup(passphrase)
    }

    suspend fun restoreEncryptedBackup(envelope: String, passphrase: String): Result<RestoreSummary> = runCatching {
        repository.restoreEncryptedBackup(envelope, passphrase)
    }

    fun wipeAllData() {
        viewModelScope.launch {
            sipAccounts.value.forEach { sipEngine.unregisterAccount(it.id) }
            repository.wipeAllLocalData()
            _uiMessage.value = "All local data and Keystore keys wiped"
        }
    }
}
