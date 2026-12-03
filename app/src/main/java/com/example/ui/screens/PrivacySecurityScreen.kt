package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.UserSettings
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSoftphoneColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySecurityScreen(
    settings: UserSettings,
    onBack: () -> Unit,
    onSetPinLock: (String) -> Unit,
    onDisablePinLock: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleMaskCallerId: (Boolean) -> Unit,
    onToggleRedactLogs: (Boolean) -> Unit,
    onWipeAllData: () -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalSoftphoneColors.current
    var showPinSetup by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    val perms = remember {
        listOf(
            "CALL_PHONE" to Manifest.permission.CALL_PHONE,
            "READ_PHONE_STATE" to Manifest.permission.READ_PHONE_STATE,
            "RECORD_AUDIO" to Manifest.permission.RECORD_AUDIO,
            "READ_CONTACTS" to Manifest.permission.READ_CONTACTS,
            "READ_CALL_LOG" to Manifest.permission.READ_CALL_LOG
        ).map { (label, perm) ->
            label to (ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Privacy & Security") },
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
                .testTag("privacy_security_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GlassCard(accentBorder = semantic.emerald.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.VerifiedUser, null, tint = semantic.emerald)
                        Text("Android Keystore AES-256-GCM Vault", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "SIP passwords and TURN credentials are encrypted in hardware-backed Android Keystore and masked in all UI views and logs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary)
                        Text("App Lock & Biometric Auth", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("PIN Lock Status: ${if (settings.pinLockEnabled) "Enabled" else "Off"}")
                        if (settings.pinLockEnabled) {
                            OutlinedButton(onClick = onDisablePinLock, modifier = Modifier.testTag("disable_pin_button")) {
                                Text("Disable PIN")
                            }
                        } else {
                            Button(onClick = { showPinSetup = true }, modifier = Modifier.testTag("enable_pin_button")) {
                                Text("Set PIN Lock")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Fingerprint, null)
                            Column {
                                Text("Biometric Unlock", style = MaterialTheme.typography.titleSmall)
                                Text("Use fingerprint/face when PIN is set", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(
                            checked = settings.biometricEnabled,
                            enabled = settings.pinLockEnabled,
                            onCheckedChange = onToggleBiometric
                        )
                    }
                }
            }

            item {
                GlassCard {
                    Text("Privacy Controls", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mask Caller ID on Lock Screen", style = MaterialTheme.typography.titleSmall)
                            Text("Hide caller name/number on incoming lockscreen notifications", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.maskCallerIdOnLockScreen, onCheckedChange = onToggleMaskCallerId)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Redact Sensitive Diagnostics", style = MaterialTheme.typography.titleSmall)
                            Text("Strip SIP URIs and phone numbers from logs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.redactLogsEnabled, onCheckedChange = onToggleRedactLogs)
                    }
                }
            }

            item {
                GlassCard {
                    Text("Permission Audit", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    perms.forEach { (name, granted) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, style = MaterialTheme.typography.bodySmall)
                            StatusPill(
                                text = if (granted) "Granted" else "Not Granted",
                                color = if (granted) semantic.emerald else semantic.amber
                            )
                        }
                    }
                }
            }

            item {
                GlassCard(accentBorder = semantic.crimson.copy(alpha = 0.6f)) {
                    Text("User-Controlled Data Deletion", style = MaterialTheme.typography.titleMedium, color = semantic.crimson)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Permanently wipe all SIP accounts, Keystore encryption keys, contacts, call history, notes, and settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { showWipeConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = semantic.crimson),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wipe_all_data_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, null)
                        Text(" Wipe All Local Data")
                    }
                }
            }
        }
    }

    if (showPinSetup) {
        var pin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinSetup = false },
            title = { Text("Configure 4-6 Digit App PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text("New PIN (4-6 digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.testTag("pin_setup_input")
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text("Confirm PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.testTag("pin_confirm_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSetPinLock(pin)
                        showPinSetup = false
                    },
                    enabled = pin.length in 4..6 && pin == confirmPin,
                    modifier = Modifier.testTag("pin_save_button")
                ) { Text("Save PIN") }
            },
            dismissButton = {
                TextButton(onClick = { showPinSetup = false }) { Text("Cancel") }
            }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text("Wipe All Local Data?") },
            text = { Text("This action cannot be undone. All SIP credentials, Keystore keys, call logs, and preferences will be erased.") },
            confirmButton = {
                Button(
                    onClick = {
                        onWipeAllData()
                        showWipeConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = semantic.crimson)
                ) { Text("Confirm Wipe") }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
