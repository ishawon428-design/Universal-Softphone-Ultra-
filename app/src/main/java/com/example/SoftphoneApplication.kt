package com.example

import android.app.Application
import com.example.audio.AudioRoutingController
import com.example.data.local.BackupManager
import com.example.data.local.SettingsDataStore
import com.example.data.local.SoftphoneDatabase
import com.example.data.local.SoftphoneRepository
import com.example.network.NetworkQualityMonitor
import com.example.notifications.CallNotificationManager
import com.example.security.KeystoreCryptoManager
import com.example.security.RedactingLogger
import com.example.sip.RtpAudioEngine
import com.example.sip.SipEngine
import com.example.sip.StunClient
import com.example.telecom.HybridConnectionService
import com.example.telecom.SimDetectionManager
import com.example.telecom.UnifiedCallController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val cryptoManager = KeystoreCryptoManager()
    val database = SoftphoneDatabase.getInstance(application)
    val settingsStore = SettingsDataStore(application)
    val backupManager = BackupManager(cryptoManager)
    val repository = SoftphoneRepository(
        context = application,
        db = database,
        settingsStore = settingsStore,
        crypto = cryptoManager,
        backupManager = backupManager
    )
    val stunClient = StunClient()
    val rtpAudioEngine = RtpAudioEngine(application)
    val sipEngine = SipEngine(repository, stunClient, rtpAudioEngine)
    val simDetectionManager = SimDetectionManager(application)
    val audioController = AudioRoutingController(application)
    val networkMonitor = NetworkQualityMonitor(application, stunClient)
    val unifiedCallController = UnifiedCallController(
        context = application,
        repository = repository,
        simDetectionManager = simDetectionManager,
        sipEngine = sipEngine,
        audioController = audioController,
        networkMonitor = networkMonitor
    )
}

class SoftphoneApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CallNotificationManager.ensureChannels(this)
        HybridConnectionService.registerSelfManagedPhoneAccount(this)

        appScope.launch {
            val settings = container.repository.settingsFlow.first()
            RedactingLogger.redactionEnabled = settings.redactLogsEnabled
            container.networkMonitor.startMonitoring {
                appScope.launch {
                    val s = container.repository.settingsFlow.first()
                    if (s.autoReconnectOnNetworkChange) {
                        container.sipEngine.reRegisterAllEnabled()
                    }
                }
            }
        }
    }
}
