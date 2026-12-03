package com.example.telecom

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.SoftphoneViewModel
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.theme.UniversalSoftphoneTheme

class ActiveCallActivity : FragmentActivity() {
    private val viewModel: SoftphoneViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val session by viewModel.activeCall.collectAsStateWithLifecycle()

            UniversalSoftphoneTheme(themePreference = settings.themePreference) {
                ActiveCallScreen(
                    session = session,
                    maskCallerId = settings.maskCallerIdOnLockScreen,
                    onNavigateBack = { finish() },
                    onAnswer = { viewModel.answerActiveCall() },
                    onEndOrReject = {
                        viewModel.endOrRejectActiveCall()
                        finish()
                    },
                    onToggleMute = { viewModel.toggleMute() },
                    onToggleHold = { viewModel.toggleHold() },
                    onSelectAudioRoute = { viewModel.selectAudioRoute(it) },
                    onSendDtmf = { viewModel.sendDtmf(it) },
                    onTransferSip = { viewModel.transferCall(it) }
                )
            }
        }
    }
}
