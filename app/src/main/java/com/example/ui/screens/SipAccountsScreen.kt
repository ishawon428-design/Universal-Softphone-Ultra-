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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipEventEntity
import com.example.domain.model.SipRegistrationState
import com.example.domain.model.SipRuntimeStatus
import com.example.domain.model.SipTransport
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSoftphoneColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SipAccountsScreen(
    accounts: List<SipAccountEntity>,
    runtimeStatuses: Map<Long, SipRuntimeStatus>,
    sipEvents: List<SipEventEntity>,
    onBack: () -> Unit,
    onSaveAccount: (
        existingId: Long,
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
        isDefault: Boolean
    ) -> Unit,
    onRegister: (SipAccountEntity) -> Unit,
    onUnregister: (Long) -> Unit,
    onSetDefault: (Long) -> Unit,
    onDelete: (Long) -> Unit
) {
    val semantic = LocalSoftphoneColors.current
    var showEditor by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<SipAccountEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SIP / VoIP Accounts") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingAccount = null
                    showEditor = true
                },
                modifier = Modifier.testTag("add_sip_account_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add SIP Account")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("sip_accounts_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GlassCard(accentBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) {
                    Text(
                        text = "Built-In RFC 3261 SIP Engine & Keystore Vault",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Passwords are encrypted in Android Keystore (AES-256-GCM) and never stored in plaintext. " +
                            "Supports UDP/TCP/TLS signaling, Digest MD5/SHA-256 auth, OPTIONS keepalive, STUN NAT discovery, " +
                            "SDES-SRTP SDP negotiation, and real-time G.711 PCMU/PCMA RTP audio. " +
                            "Note: Full native Opus/DTLS-SRTP/TURN media relay requires bundling a compiled PJSIP NDK library (libpjsua2.so) and an external SIP/TURN server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (accounts.isEmpty()) {
                item {
                    GlassCard {
                        Text("No SIP accounts configured", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Tap + to add your SIP trunk, PBX extension, or VoIP provider credentials.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(accounts, key = { it.id }) { acc ->
                    val status = runtimeStatuses[acc.id]
                    val state = status?.state ?: runCatching {
                        SipRegistrationState.valueOf(acc.lastRegistrationState)
                    }.getOrDefault(SipRegistrationState.UNREGISTERED)

                    val stateColor = when (state) {
                        SipRegistrationState.REGISTERED -> semantic.emerald
                        SipRegistrationState.REGISTERING, SipRegistrationState.RECONNECTING -> semantic.amber
                        SipRegistrationState.ERROR -> semantic.crimson
                        SipRegistrationState.UNREGISTERED -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    GlassCard(accentBorder = if (acc.isDefault) semantic.sipAccent.copy(alpha = 0.7f) else null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(acc.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    if (acc.isDefault) {
                                        StatusPill("Default", semantic.sipAccent, Icons.Rounded.Star)
                                    }
                                    if (acc.srtpEnabled) {
                                        StatusPill("SRTP", semantic.emerald, Icons.Rounded.Lock)
                                    }
                                }
                                Text(
                                    text = "${acc.username}@${acc.domain}:${acc.port} (${acc.transport})",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(state.name, stateColor)
                        }

                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = status?.statusDetail ?: acc.lastRegistrationMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        status?.publicMappedAddress?.let { mapped ->
                            Text(
                                text = "STUN Public IP: $mapped",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (state == SipRegistrationState.REGISTERED) {
                                OutlinedButton(
                                    onClick = { onUnregister(acc.id) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Unregister") }
                            } else {
                                Button(
                                    onClick = { onRegister(acc) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Refresh, null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Register")
                                }
                            }
                            if (!acc.isDefault) {
                                OutlinedButton(onClick = { onSetDefault(acc.id) }) {
                                    Text("Set Default")
                                }
                            }
                            IconButton(
                                onClick = {
                                    editingAccount = acc
                                    showEditor = true
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit account")
                            }
                            IconButton(
                                onClick = { onDelete(acc.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete account", tint = semantic.crimson)
                            }
                        }
                    }
                }
            }

            if (sipEvents.isNotEmpty()) {
                item {
                    Text(
                        "Recent SIP Signaling Events",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(sipEvents.take(10), key = { it.id }) { ev ->
                    GlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${ev.accountLabel} • ${ev.eventType}", style = MaterialTheme.typography.labelLarge)
                            ev.rttMs?.let {
                                Text("${it}ms", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text(
                            text = ev.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        SipAccountEditorDialog(
            initial = editingAccount,
            onDismiss = { showEditor = false },
            onSave = { label, user, authId, domain, registrar, proxy, port, transport, pass, stun, turn, turnUser, turnPass, srtp, ice, keepalive, codecs, enabled, isDefault ->
                onSaveAccount(
                    editingAccount?.id ?: 0L,
                    label, user, authId, domain, registrar, proxy, port, transport, pass,
                    stun, turn, turnUser, turnPass, srtp, ice, keepalive, codecs, enabled, isDefault
                )
                showEditor = false
            }
        )
    }
}

@Composable
private fun SipAccountEditorDialog(
    initial: SipAccountEntity?,
    onDismiss: () -> Unit,
    onSave: (
        String, String, String, String, String, String, Int, String, String?,
        String, String, String, String?, Boolean, Boolean, Int, String, Boolean, Boolean
    ) -> Unit
) {
    var label by remember { mutableStateOf(initial?.label ?: "Office SIP") }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var authId by remember { mutableStateOf(initial?.authId.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf(initial?.domain.orEmpty()) }
    var registrar by remember { mutableStateOf(initial?.registrar.orEmpty()) }
    var outboundProxy by remember { mutableStateOf(initial?.outboundProxy.orEmpty()) }
    var portText by remember { mutableStateOf((initial?.port ?: 5060).toString()) }
    var transport by remember { mutableStateOf(initial?.transport ?: SipTransport.UDP.name) }
    var stunServer by remember { mutableStateOf(initial?.stunServer ?: "stun.l.google.com:19302") }
    var turnServer by remember { mutableStateOf(initial?.turnServer.orEmpty()) }
    var turnUsername by remember { mutableStateOf(initial?.turnUsername.orEmpty()) }
    var turnPassword by remember { mutableStateOf("") }
    var srtp by remember { mutableStateOf(initial?.srtpEnabled ?: false) }
    var ice by remember { mutableStateOf(initial?.iceEnabled ?: true) }
    var keepAlive by remember { mutableStateOf((initial?.keepAliveSeconds ?: 30).toString()) }
    var codecPriority by remember { mutableStateOf(initial?.codecPriority ?: "PCMU,PCMA,OPUS") }
    var isEnabled by remember { mutableStateOf(initial?.isEnabled ?: true) }
    var isDefault by remember { mutableStateOf(initial?.isDefault ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add SIP Account" else "Edit SIP Account") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Account Label") }, singleLine = true, modifier = Modifier.testTag("sip_label_input"))
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("SIP Username / Extension") }, singleLine = true, modifier = Modifier.testTag("sip_username_input"))
                OutlinedTextField(value = authId, onValueChange = { authId = it }, label = { Text("Auth ID (optional)") }, singleLine = true)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (initial == null) "SIP Password" else "New Password (leave blank to keep)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.testTag("sip_password_input")
                )
                OutlinedTextField(value = domain, onValueChange = { domain = it }, label = { Text("SIP Domain / Host") }, singleLine = true, modifier = Modifier.testTag("sip_domain_input"))
                OutlinedTextField(value = registrar, onValueChange = { registrar = it }, label = { Text("Registrar (optional)") }, singleLine = true)
                OutlinedTextField(value = outboundProxy, onValueChange = { outboundProxy = it }, label = { Text("Outbound Proxy (optional)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { c -> c.isDigit() } },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = keepAlive,
                        onValueChange = { keepAlive = it.filter { c -> c.isDigit() } },
                        label = { Text("Keepalive (s)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Transport Protocol", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SipTransport.entries.forEach { tr ->
                        FilterChip(
                            selected = transport == tr.name,
                            onClick = {
                                transport = tr.name
                                if (tr == SipTransport.TLS && portText == "5060") portText = "5061"
                                else if (tr != SipTransport.TLS && portText == "5061") portText = "5060"
                            },
                            label = { Text(tr.name) }
                        )
                    }
                }
                OutlinedTextField(value = stunServer, onValueChange = { stunServer = it }, label = { Text("STUN Server") }, singleLine = true)
                OutlinedTextField(value = turnServer, onValueChange = { turnServer = it }, label = { Text("TURN Server (optional)") }, singleLine = true)
                if (turnServer.isNotBlank()) {
                    OutlinedTextField(value = turnUsername, onValueChange = { turnUsername = it }, label = { Text("TURN Username") }, singleLine = true)
                    OutlinedTextField(value = turnPassword, onValueChange = { turnPassword = it }, label = { Text("TURN Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                }
                OutlinedTextField(value = codecPriority, onValueChange = { codecPriority = it }, label = { Text("Codec Priority") }, singleLine = true)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("ICE / STUN NAT Traversal")
                    Switch(checked = ice, onCheckedChange = { ice = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("SRTP Media Encryption Offer")
                    Switch(checked = srtp, onCheckedChange = { srtp = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Account Enabled")
                    Switch(checked = isEnabled, onCheckedChange = { isEnabled = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Default SIP Account")
                    Switch(checked = isDefault, onCheckedChange = { isDefault = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        label.ifBlank { domain },
                        username,
                        authId,
                        domain,
                        registrar,
                        outboundProxy,
                        portText.toIntOrNull() ?: 5060,
                        transport,
                        password.ifBlank { null },
                        stunServer,
                        turnServer,
                        turnUsername,
                        turnPassword.ifBlank { null },
                        srtp,
                        ice,
                        keepAlive.toIntOrNull() ?: 30,
                        codecPriority,
                        isEnabled,
                        isDefault
                    )
                },
                enabled = username.isNotBlank() && domain.isNotBlank(),
                modifier = Modifier.testTag("sip_save_button")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
