package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiCalling3
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.CallReminderEntity
import com.example.data.local.SpamRuleEntity
import com.example.data.local.UserSettings
import com.example.ui.components.GlassCard
import com.example.ui.theme.LocalSoftphoneColors

@Composable
fun ProfileScreen(
    settings: UserSettings,
    reminders: List<CallReminderEntity>,
    spamRules: List<SpamRuleEntity>,
    onUpdateProfile: (displayName: String, statusTitle: String) -> Unit,
    onUpdateAvatarUri: (String) -> Unit,
    onCompleteReminder: (Long, Boolean) -> Unit,
    onDeleteReminder: (Long) -> Unit,
    onAddSpamRule: (String, String, Boolean) -> Unit,
    onDeleteSpamRule: (Long) -> Unit,
    onOpenSipAccounts: () -> Unit,
    onOpenNetworkDashboard: () -> Unit,
    onOpenCallStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPrivacySecurity: () -> Unit,
    onOpenBackupRestore: () -> Unit
) {
    val semantic = LocalSoftphoneColors.current
    var showEditProfile by remember { mutableStateOf(false) }
    var showAddSpam by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { onUpdateAvatarUri(it.toString()) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("profile_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            .clickable {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .testTag("profile_avatar_button")
                    ) {
                        if (settings.avatarUri.isNotBlank()) {
                            AsyncImage(
                                model = settings.avatarUri,
                                contentDescription = "User profile avatar",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.img_default_avatar),
                                contentDescription = "Default profile avatar",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(settings.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(settings.statusTitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "Tap avatar to select photo via Android Photo Picker",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { showEditProfile = true },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit profile")
                    }
                }
            }
        }

        item {
            Text("Command Modules", style = MaterialTheme.typography.titleMedium)
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileNavRow("SIP / VoIP Accounts", "Manage extensions, TLS/SRTP, STUN/ICE", Icons.Rounded.WifiCalling3, onOpenSipAccounts, "nav_sip_accounts")
                ProfileNavRow("Network & Audio Quality", "Live RTT, jitter, packet loss & DSP", Icons.Rounded.NetworkCheck, onOpenNetworkDashboard, "nav_network_dashboard")
                ProfileNavRow("Call Statistics", "Daily/weekly/monthly charts & quality log", Icons.Rounded.Analytics, onOpenCallStats, "nav_call_statistics")
                ProfileNavRow("Settings", "Calling, SIM, audio, theme & language", Icons.Rounded.Settings, onOpenSettings, "nav_settings")
                ProfileNavRow("Privacy & Security", "PIN lock, Biometric, Keystore & permissions", Icons.Rounded.Security, onOpenPrivacySecurity, "nav_privacy_security")
                ProfileNavRow("Backup & Restore", "Encrypted settings & config vault", Icons.Rounded.Backup, onOpenBackupRestore, "nav_backup_restore")
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Call Reminders (${reminders.size})", style = MaterialTheme.typography.titleMedium)
            }
        }

        if (reminders.isEmpty()) {
            item {
                GlassCard {
                    Text("No scheduled reminders. Tap the clock icon on any call in Recents.", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            items(reminders, key = { it.id }) { rem ->
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Alarm, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rem.contactName.ifBlank { rem.number }, style = MaterialTheme.typography.titleSmall)
                            Text(rem.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onCompleteReminder(rem.id, !rem.isCompleted) }) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Complete reminder",
                                tint = if (rem.isCompleted) semantic.emerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteReminder(rem.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete reminder", tint = semantic.crimson)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Spam & Block Rules (${spamRules.size})", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { showAddSpam = true }) {
                    Text("Add Rule")
                }
            }
        }

        items(spamRules, key = { it.id }) { rule ->
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Block, null, tint = semantic.crimson)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rule.pattern, style = MaterialTheme.typography.titleSmall)
                        Text(rule.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onDeleteSpamRule(rule.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete spam rule", tint = semantic.crimson)
                    }
                }
            }
        }
    }

    if (showEditProfile) {
        var name by remember { mutableStateOf(settings.displayName) }
        var status by remember { mutableStateOf(settings.statusTitle) }
        AlertDialog(
            onDismissRequest = { showEditProfile = false },
            title = { Text("Edit Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true)
                    OutlinedTextField(value = status, onValueChange = { status = it }, label = { Text("Status Line") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateProfile(name.ifBlank { "Operator" }, status)
                    showEditProfile = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfile = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddSpam) {
        var pattern by remember { mutableStateOf("") }
        var label by remember { mutableStateOf("Spam Caller") }
        AlertDialog(
            onDismissRequest = { showAddSpam = false },
            title = { Text("Add Spam / Block Pattern") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pattern, onValueChange = { pattern = it }, label = { Text("Number Prefix or Digits") }, singleLine = true)
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddSpamRule(pattern, label, true)
                        showAddSpam = false
                    },
                    enabled = pattern.isNotBlank()
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSpam = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ProfileNavRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    GlassCard(onClick = onClick, modifier = Modifier.testTag(testTag)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}
