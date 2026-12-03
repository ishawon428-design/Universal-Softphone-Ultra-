package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.security.BiometricAuthHelper
import com.example.ui.SoftphoneViewModel
import com.example.ui.components.AskBeforeCallingDialog
import com.example.ui.components.FloatingActiveCallBar
import com.example.ui.navigation.BottomNavTab
import com.example.ui.navigation.SoftphoneRoute
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.BackupRestoreScreen
import com.example.ui.screens.CallStatisticsScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.DialerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NetworkDashboardScreen
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RecentsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SipAccountsScreen
import com.example.ui.theme.UniversalSoftphoneTheme

class MainActivity : FragmentActivity() {
    private val viewModel: SoftphoneViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val isUnlocked by viewModel.isAppUnlocked.collectAsStateWithLifecycle()

            UniversalSoftphoneTheme(themePreference = settings.themePreference) {
                if (settings.pinLockEnabled && !isUnlocked) {
                    LaunchedEffect(settings.biometricEnabled) {
                        if (settings.biometricEnabled && BiometricAuthHelper.canAuthenticate(this@MainActivity)) {
                            BiometricAuthHelper.authenticate(
                                activity = this@MainActivity,
                                onSuccess = { viewModel.unlockApp() },
                                onError = { }
                            )
                        }
                    }
                    AppLockScreen(
                        biometricEnabled = settings.biometricEnabled,
                        onVerifyPin = { pin, cb -> viewModel.verifyPinAndUnlock(pin, cb) },
                        onRequestBiometric = {
                            if (BiometricAuthHelper.canAuthenticate(this@MainActivity)) {
                                BiometricAuthHelper.authenticate(
                                    activity = this@MainActivity,
                                    onSuccess = { viewModel.unlockApp() },
                                    onError = { viewModel.postUiMessage(it) }
                                )
                            } else {
                                viewModel.postUiMessage("Biometric authentication unavailable on this device")
                            }
                        }
                    )
                } else {
                    SoftphoneMainApp(
                        viewModel = viewModel,
                        initialStartRoute = resolveStartRoute(intent)
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshTelecomEnvironment()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val telNumber = intent.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
        if (!telNumber.isNullOrBlank()) {
            viewModel.setDialerDigits(telNumber)
        }
    }

    private fun resolveStartRoute(intent: Intent?): SoftphoneRoute {
        return when (intent?.action) {
            "com.aistudio.universalsoftphone.ACTION_OPEN_DIALER",
            Intent.ACTION_DIAL,
            Intent.ACTION_VIEW,
            Intent.ACTION_CALL_BUTTON -> SoftphoneRoute.Dialer
            "com.aistudio.universalsoftphone.ACTION_OPEN_NETWORK" -> SoftphoneRoute.NetworkDashboard
            "com.aistudio.universalsoftphone.ACTION_OPEN_RECENTS" -> SoftphoneRoute.Recents
            else -> SoftphoneRoute.Home
        }
    }
}

@Composable
fun SoftphoneMainApp(
    viewModel: SoftphoneViewModel,
    initialStartRoute: SoftphoneRoute = SoftphoneRoute.Home
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val simSlots by viewModel.simSlots.collectAsStateWithLifecycle()
    val isDefaultDialer by viewModel.isDefaultDialer.collectAsStateWithLifecycle()
    val sipAccounts by viewModel.sipAccounts.collectAsStateWithLifecycle()
    val sipStatuses by viewModel.sipStatuses.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteContacts.collectAsStateWithLifecycle()
    val speedDial by viewModel.speedDialContacts.collectAsStateWithLifecycle()
    val duplicates by viewModel.duplicateGroups.collectAsStateWithLifecycle()
    val callLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val callStats by viewModel.callStats.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val spamRules by viewModel.spamRules.collectAsStateWithLifecycle()
    val sipEvents by viewModel.sipEvents.collectAsStateWithLifecycle()
    val qualityRecords by viewModel.qualityRecords.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val networkTelemetry by viewModel.networkTelemetry.collectAsStateWithLifecycle()
    val audioDiagnostics by viewModel.audioDiagnostics.collectAsStateWithLifecycle()
    val dialerDigits by viewModel.dialerDigits.collectAsStateWithLifecycle()
    val selectedTransport by viewModel.selectedDialTransport.collectAsStateWithLifecycle()
    val selectedSimSubId by viewModel.selectedSimSubId.collectAsStateWithLifecycle()
    val selectedSipAccountId by viewModel.selectedSipAccountId.collectAsStateWithLifecycle()
    val pendingCall by viewModel.pendingCallRequest.collectAsStateWithLifecycle()
    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()

    val defaultDialerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshTelecomEnvironment()
    }

    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val isOnActiveCallScreen = currentDest?.hasRoute<SoftphoneRoute.ActiveCall>() == true

    val showBottomOrRail = currentDest?.let { d ->
        d.hasRoute<SoftphoneRoute.Home>() ||
            d.hasRoute<SoftphoneRoute.Contacts>() ||
            d.hasRoute<SoftphoneRoute.Dialer>() ||
            d.hasRoute<SoftphoneRoute.Recents>() ||
            d.hasRoute<SoftphoneRoute.Profile>()
    } ?: true

    val navigateTab: (BottomNavTab) -> Unit = { tab ->
        val route: SoftphoneRoute = when (tab) {
            BottomNavTab.HOME -> SoftphoneRoute.Home
            BottomNavTab.CONTACTS -> SoftphoneRoute.Contacts
            BottomNavTab.DIALER -> SoftphoneRoute.Dialer
            BottomNavTab.RECENTS -> SoftphoneRoute.Recents
            BottomNavTab.PROFILE -> SoftphoneRoute.Profile
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val tabIcons = mapOf(
        BottomNavTab.HOME to (Icons.Rounded.Home to Icons.Outlined.Home),
        BottomNavTab.CONTACTS to (Icons.Rounded.Contacts to Icons.Outlined.Contacts),
        BottomNavTab.DIALER to (Icons.Rounded.Dialpad to Icons.Outlined.Dialpad),
        BottomNavTab.RECENTS to (Icons.Rounded.History to Icons.Outlined.History),
        BottomNavTab.PROFILE to (Icons.Rounded.Person to Icons.Outlined.Person)
    )

    val isTabSelected: (BottomNavTab) -> Boolean = { tab ->
        when (tab) {
            BottomNavTab.HOME -> currentDest?.hasRoute<SoftphoneRoute.Home>() == true
            BottomNavTab.CONTACTS -> currentDest?.hasRoute<SoftphoneRoute.Contacts>() == true
            BottomNavTab.DIALER -> currentDest?.hasRoute<SoftphoneRoute.Dialer>() == true
            BottomNavTab.RECENTS -> currentDest?.hasRoute<SoftphoneRoute.Recents>() == true
            BottomNavTab.PROFILE -> currentDest?.hasRoute<SoftphoneRoute.Profile>() == true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavRail && showBottomOrRail) {
                    Column {
                        activeCall?.takeIf { !isOnActiveCallScreen }?.let { session ->
                            FloatingActiveCallBar(
                                session = session,
                                onOpenCall = { navController.navigate(SoftphoneRoute.ActiveCall) },
                                onEndCall = { viewModel.endOrRejectActiveCall() }
                            )
                        }
                        NavigationBar(modifier = Modifier.testTag("bottom_navigation_bar")) {
                            BottomNavTab.entries.forEach { tab ->
                                val selected = isTabSelected(tab)
                                val (filled, outlined) = tabIcons.getValue(tab)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTab(tab) },
                                    icon = { Icon(if (selected) filled else outlined, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail && showBottomOrRail) {
                    NavigationRail(modifier = Modifier.testTag("navigation_rail")) {
                        BottomNavTab.entries.forEach { tab ->
                            val selected = isTabSelected(tab)
                            val (filled, outlined) = tabIcons.getValue(tab)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTab(tab) },
                                icon = { Icon(if (selected) filled else outlined, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (useNavRail) {
                        activeCall?.takeIf { !isOnActiveCallScreen }?.let { session ->
                            FloatingActiveCallBar(
                                session = session,
                                onOpenCall = { navController.navigate(SoftphoneRoute.ActiveCall) },
                                onEndCall = { viewModel.endOrRejectActiveCall() },
                                modifier = Modifier.widthIn(max = 760.dp)
                            )
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = initialStartRoute,
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(max = 840.dp)
                    ) {
                        composable<SoftphoneRoute.Home> {
                            HomeScreen(
                                settings = settings,
                                simSlots = simSlots,
                                isDefaultDialer = isDefaultDialer,
                                sipAccounts = sipAccounts,
                                sipStatuses = sipStatuses,
                                networkTelemetry = networkTelemetry,
                                stats = callStats,
                                favorites = favorites,
                                speedDial = speedDial,
                                recentLogs = callLogs,
                                onRequestDefaultDialer = {
                                    viewModel.createDefaultDialerIntent()?.let { defaultDialerLauncher.launch(it) }
                                        ?: viewModel.postUiMessage("Default Dialer role unavailable on this device")
                                },
                                onRefreshTelecom = { viewModel.refreshTelecomEnvironment() },
                                onQuickCall = { viewModel.initiateCall(it) },
                                onOpenDialer = { navigateTab(BottomNavTab.DIALER) },
                                onOpenSipAccounts = { navController.navigate(SoftphoneRoute.SipAccounts) },
                                onOpenNetworkDashboard = { navController.navigate(SoftphoneRoute.NetworkDashboard) },
                                onOpenCallStats = { navController.navigate(SoftphoneRoute.CallStatistics) },
                                onOpenSettings = { navController.navigate(SoftphoneRoute.Settings) }
                            )
                        }

                        composable<SoftphoneRoute.Contacts> {
                            ContactsScreen(
                                contacts = contacts,
                                duplicates = duplicates,
                                simSlots = simSlots,
                                sipAccounts = sipAccounts,
                                onSyncAndroidContacts = { viewModel.syncAndroidContacts() },
                                onCallNumber = { viewModel.initiateCall(it) },
                                onSaveContact = { id, name, num, sec, grp, fav, slot, method, notes ->
                                    viewModel.saveContact(id, name, num, sec, grp, fav, slot, method, notes)
                                },
                                onToggleFavorite = { id, fav -> viewModel.toggleFavorite(id, fav) },
                                onSetContactRouting = { id, method, simId, sipId ->
                                    viewModel.setContactRouting(id, method, simId, sipId)
                                },
                                onToggleBlock = { id, blocked -> viewModel.toggleBlockContact(id, blocked) },
                                onDeleteContact = { viewModel.deleteContact(it) }
                            )
                        }

                        composable<SoftphoneRoute.Dialer> {
                            DialerScreen(
                                digits = dialerDigits,
                                settings = settings,
                                contacts = contacts,
                                speedDial = speedDial,
                                simSlots = simSlots,
                                sipAccounts = sipAccounts,
                                selectedTransport = selectedTransport,
                                selectedSimSubId = selectedSimSubId,
                                selectedSipAccountId = selectedSipAccountId,
                                onAppendDigit = { viewModel.appendDialDigit(it) },
                                onBackspace = { viewModel.backspaceDialDigit() },
                                onClearDigits = { viewModel.setDialerDigits("") },
                                onSelectDigits = { viewModel.setDialerDigits(it) },
                                onCountryCodeSelected = { code ->
                                    viewModel.updateSettings { it.copy(defaultCountryCode = code) }
                                },
                                onToggleAskBeforeCalling = { ask ->
                                    viewModel.updateSettings { it.copy(askBeforeCalling = ask) }
                                },
                                onSelectTransport = { tr, simId, sipId ->
                                    viewModel.selectDialTransport(tr, simId, sipId)
                                },
                                onPlaceCall = { number, overrideTransport ->
                                    viewModel.initiateCall(number, overrideTransport)
                                }
                            )
                        }

                        composable<SoftphoneRoute.Recents> {
                            RecentsScreen(
                                callLogs = callLogs,
                                onSyncSystemCallLog = { viewModel.syncAndroidCallLog() },
                                onRedial = { viewModel.initiateCall(it) },
                                onUpdateNote = { id, note -> viewModel.updateCallNote(id, note) },
                                onScheduleReminder = { num, name, note, mins ->
                                    viewModel.addCallReminder(num, name, note, mins)
                                },
                                onDeleteLog = { viewModel.deleteCallLog(it) }
                            )
                        }

                        composable<SoftphoneRoute.Profile> {
                            ProfileScreen(
                                settings = settings,
                                reminders = reminders,
                                spamRules = spamRules,
                                onUpdateProfile = { name, status ->
                                    viewModel.updateSettings { it.copy(displayName = name, statusTitle = status) }
                                },
                                onUpdateAvatarUri = { uri ->
                                    viewModel.updateSettings { it.copy(avatarUri = uri) }
                                },
                                onCompleteReminder = { id, done -> viewModel.completeReminder(id, done) },
                                onDeleteReminder = { viewModel.deleteReminder(it) },
                                onAddSpamRule = { pat, lbl, blk -> viewModel.addSpamRule(pat, lbl, blk) },
                                onDeleteSpamRule = { viewModel.deleteSpamRule(it) },
                                onOpenSipAccounts = { navController.navigate(SoftphoneRoute.SipAccounts) },
                                onOpenNetworkDashboard = { navController.navigate(SoftphoneRoute.NetworkDashboard) },
                                onOpenCallStats = { navController.navigate(SoftphoneRoute.CallStatistics) },
                                onOpenSettings = { navController.navigate(SoftphoneRoute.Settings) },
                                onOpenPrivacySecurity = { navController.navigate(SoftphoneRoute.PrivacySecurity) },
                                onOpenBackupRestore = { navController.navigate(SoftphoneRoute.BackupRestore) }
                            )
                        }

                        composable<SoftphoneRoute.ActiveCall> {
                            ActiveCallScreen(
                                session = activeCall,
                                maskCallerId = settings.maskCallerIdOnLockScreen,
                                onNavigateBack = { navController.popBackStack() },
                                onAnswer = { viewModel.answerActiveCall() },
                                onEndOrReject = { viewModel.endOrRejectActiveCall() },
                                onToggleMute = { viewModel.toggleMute() },
                                onToggleHold = { viewModel.toggleHold() },
                                onSelectAudioRoute = { viewModel.selectAudioRoute(it) },
                                onSendDtmf = { viewModel.sendDtmf(it) },
                                onTransferSip = { viewModel.transferCall(it) }
                            )
                        }

                        composable<SoftphoneRoute.SipAccounts> {
                            SipAccountsScreen(
                                accounts = sipAccounts,
                                runtimeStatuses = sipStatuses,
                                sipEvents = sipEvents,
                                onBack = { navController.popBackStack() },
                                onSaveAccount = { id, lbl, user, authId, dom, reg, proxy, port, tr, pass, stun, turn, turnU, turnP, srtp, ice, ka, codecs, en, def ->
                                    viewModel.saveSipAccount(
                                        existingId = id, label = lbl, username = user, authId = authId,
                                        domain = dom, registrar = reg, outboundProxy = proxy, port = port,
                                        transport = tr, password = pass, stunServer = stun, turnServer = turn,
                                        turnUsername = turnU, turnPassword = turnP, srtpEnabled = srtp,
                                        iceEnabled = ice, keepAliveSeconds = ka, codecPriority = codecs,
                                        isEnabled = en, isDefault = def
                                    )
                                },
                                onRegister = { viewModel.registerSipAccount(it) },
                                onUnregister = { viewModel.unregisterSipAccount(it) },
                                onSetDefault = { viewModel.setDefaultSipAccount(it) },
                                onDelete = { viewModel.deleteSipAccount(it) }
                            )
                        }

                        composable<SoftphoneRoute.NetworkDashboard> {
                            NetworkDashboardScreen(
                                telemetry = networkTelemetry,
                                audioDiagnostics = audioDiagnostics,
                                onBack = { navController.popBackStack() },
                                onRunProbe = { viewModel.runNetworkProbe() }
                            )
                        }

                        composable<SoftphoneRoute.CallStatistics> {
                            CallStatisticsScreen(
                                stats = callStats,
                                qualityRecords = qualityRecords,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<SoftphoneRoute.Settings> {
                            SettingsScreen(
                                settings = settings,
                                simSlots = simSlots,
                                isDefaultDialer = isDefaultDialer,
                                onBack = { navController.popBackStack() },
                                onUpdateSettings = { viewModel.updateSettings(it) },
                                onRequestDefaultDialer = {
                                    viewModel.createDefaultDialerIntent()?.let { defaultDialerLauncher.launch(it) }
                                },
                                onOpenSipAccounts = { navController.navigate(SoftphoneRoute.SipAccounts) },
                                onOpenPrivacySecurity = { navController.navigate(SoftphoneRoute.PrivacySecurity) }
                            )
                        }

                        composable<SoftphoneRoute.PrivacySecurity> {
                            PrivacySecurityScreen(
                                settings = settings,
                                onBack = { navController.popBackStack() },
                                onSetPinLock = { viewModel.configurePinLock(it) },
                                onDisablePinLock = { viewModel.disablePinLock() },
                                onToggleBiometric = { bio ->
                                    viewModel.updateSettings { it.copy(biometricEnabled = bio) }
                                },
                                onToggleMaskCallerId = { mask ->
                                    viewModel.updateSettings { it.copy(maskCallerIdOnLockScreen = mask) }
                                },
                                onToggleRedactLogs = { red ->
                                    viewModel.updateSettings { it.copy(redactLogsEnabled = red) }
                                },
                                onWipeAllData = { viewModel.wipeAllData() }
                            )
                        }

                        composable<SoftphoneRoute.BackupRestore> {
                            BackupRestoreScreen(
                                onBack = { navController.popBackStack() },
                                onCreateEncryptedBackup = { pass -> viewModel.createEncryptedBackup(pass) },
                                onRestoreEncryptedBackup = { env, pass -> viewModel.restoreEncryptedBackup(env, pass) },
                                onNotify = { viewModel.postUiMessage(it) }
                            )
                        }
                    }
                }
            }
        }

        pendingCall?.let { pending ->
            AskBeforeCallingDialog(
                pending = pending,
                simSlots = simSlots,
                sipAccounts = sipAccounts,
                onSelectSim = { simId ->
                    viewModel.confirmPendingCall(com.example.domain.model.CallTransport.SIM, simSubId = simId)
                },
                onSelectSip = { sipId ->
                    viewModel.confirmPendingCall(com.example.domain.model.CallTransport.SIP, sipAccountId = sipId)
                },
                onDismiss = { viewModel.dismissPendingCall() }
            )
        }
    }
}
