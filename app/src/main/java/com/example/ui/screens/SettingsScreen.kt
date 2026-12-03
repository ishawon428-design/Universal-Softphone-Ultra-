package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.UserSettings
import com.example.domain.model.CallingMethod
import com.example.domain.model.SimSlotInfo
import com.example.ui.components.GlassCard
import com.example.ui.theme.ThemePreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    simSlots: List<SimSlotInfo>,
    isDefaultDialer: Boolean,
    onBack: () -> Unit,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onOpenSipAccounts: () -> Unit,
    onOpenPrivacySecurity: () -> Unit
) {
    var stunInput by remember(settings.defaultStunServer) { mutableStateOf(settings.defaultStunServer) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("settings_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Calling & Smart Routing
            item {
                GlassCard {
                    Text("Calling & Smart Call Routing", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CallingMethod.entries.forEach { method ->
                            FilterChip(
                                selected = settings.callingMethod == method,
                                onClick = {
                                    onUpdateSettings {
                                        it.copy(
                                            callingMethod = method,
                                            askBeforeCalling = method == CallingMethod.ASK_EVERY_TIME
                                        )
                                    }
                                },
                                label = { Text(method.name.replace("_", " ")) }
                            )
                        }
                    }
                    SettingSwitchRow(
                        title = "Ask before calling",
                        subtitle = "Confirm SIM 1, SIM 2, or SIP before dialing",
                        checked = settings.askBeforeCalling,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(askBeforeCalling = v) } }
                    )
                }
            }

            // SIM & Default Dialer
            item {
                GlassCard {
                    Text("SIM & Telecom Integration", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isDefaultDialer) "Universal Softphone holds ROLE_DIALER" else "Not currently default phone app",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Detected SIM Slots: ${simSlots.size}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!isDefaultDialer) {
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onRequestDefaultDialer) {
                            Text("Request Default Phone App Role")
                        }
                    }
                }
            }

            // SIP & Network
            item {
                GlassCard {
                    Text("SIP & Network Optimization", style = MaterialTheme.typography.titleMedium)
                    SettingSwitchRow(
                        title = "Background SIP Socket Listener",
                        subtitle = "Keep foreground service alive for incoming SIP invites",
                        checked = settings.backgroundSipListener,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(backgroundSipListener = v) } }
                    )
                    SettingSwitchRow(
                        title = "Auto-reconnect on network change",
                        subtitle = "Re-register SIP accounts when switching Wi-Fi / Mobile",
                        checked = settings.autoReconnectOnNetworkChange,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoReconnectOnNetworkChange = v) } }
                    )
                    OutlinedTextField(
                        value = stunInput,
                        onValueChange = { stunInput = it },
                        label = { Text("Default STUN Server") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onUpdateSettings { it.copy(defaultStunServer = stunInput.trim()) } }) {
                            Text("Save STUN")
                        }
                        OutlinedButton(onClick = onOpenSipAccounts) {
                            Text("Manage SIP Accounts")
                        }
                    }
                }
            }

            // Audio & Codecs
            item {
                GlassCard {
                    Text("Audio Optimization & Codecs", style = MaterialTheme.typography.titleMedium)
                    SettingSwitchRow(
                        title = "Prefer Opus (when mutually supported)",
                        subtitle = "Includes G.711 PCMU & PCMA fallback",
                        checked = settings.opusPreferred,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(opusPreferred = v) } }
                    )
                    SettingSwitchRow(
                        title = "Adaptive Jitter Buffer",
                        subtitle = "Dynamically adjusts packet smoothing depth",
                        checked = settings.adaptiveJitterBuffer,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(adaptiveJitterBuffer = v) } }
                    )
                    SettingSwitchRow(
                        title = "Acoustic Echo Cancellation (AEC)",
                        subtitle = "Hardware AEC when available on device",
                        checked = settings.echoCancellation,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(echoCancellation = v) } }
                    )
                    SettingSwitchRow(
                        title = "Noise Suppression & Auto Gain",
                        subtitle = "Hardware NS & AGC speech conditioning",
                        checked = settings.noiseSuppression && settings.autoGainControl,
                        onCheckedChange = { v ->
                            onUpdateSettings { it.copy(noiseSuppression = v, autoGainControl = v) }
                        }
                    )
                    SettingSwitchRow(
                        title = "Vibrate on incoming ring",
                        subtitle = "Haptic ring feedback",
                        checked = settings.vibrateOnRing,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(vibrateOnRing = v) } }
                    )
                }
            }

            // Theme & Language
            item {
                GlassCard {
                    Text("Appearance & Language", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { pref ->
                            FilterChip(
                                selected = settings.themePreference == pref,
                                onClick = { onUpdateSettings { it.copy(themePreference = pref) } },
                                label = { Text(pref.name.replace("_", " ")) },
                                modifier = Modifier.testTag("theme_chip_${pref.name}")
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("en" to "English", "es" to "Español", "de" to "Deutsch").forEach { (tag, name) ->
                            FilterChip(
                                selected = settings.languageTag == tag,
                                onClick = { onUpdateSettings { it.copy(languageTag = tag) } },
                                label = { Text(name) }
                            )
                        }
                    }
                }
            }

            // Security & About
            item {
                GlassCard {
                    Text("Security & Release Information", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Universal Softphone v1.0.0 • Hybrid Android Telecom + RFC 3261 SIP Engine.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "External requirements for production VoIP: SIP server credentials, STUN/TURN relay for symmetric NATs, FCM server-side SIP wake-up push for killed-state ringing, and optional PJSIP NDK build (libpjsua2.so) for Opus/DTLS-SRTP media.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenPrivacySecurity) {
                        Text("Open Privacy & Security")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
