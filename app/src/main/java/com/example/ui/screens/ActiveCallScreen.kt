package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneForwarded
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.ActiveCallSession
import com.example.domain.model.AudioRoute
import com.example.domain.model.CallState
import com.example.domain.model.CallTransport
import com.example.ui.components.ContactAvatar
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.components.TransportBadge
import com.example.ui.components.formatDuration
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSoftphoneColors

@Composable
fun ActiveCallScreen(
    session: ActiveCallSession?,
    maskCallerId: Boolean,
    onNavigateBack: () -> Unit,
    onAnswer: () -> Unit,
    onEndOrReject: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleHold: () -> Unit,
    onSelectAudioRoute: (AudioRoute) -> Unit,
    onSendDtmf: (Char) -> Unit,
    onTransferSip: (String) -> Unit
) {
    val semantic = LocalSoftphoneColors.current
    var showDtmf by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceContainerLow,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .systemBarsPadding()
            .padding(20.dp)
            .testTag("active_call_screen")
    ) {
        if (session == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("No Active Call", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onNavigateBack) {
                    Text("Return to Softphone")
                }
            }
            return
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Minimize call")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransportBadge(transport = session.transport, label = session.accountLabel)
                    if (session.srtpActive) {
                        StatusPill("SRTP", semantic.emerald, Icons.Rounded.Lock)
                    }
                    if (session.callWaitingCount > 0) {
                        StatusPill("+${session.callWaitingCount} Waiting", semantic.amber)
                    }
                }
            }

            // Caller Info
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ContactAvatar(session.displayName, null, size = 92.dp)
                Text(
                    text = if (maskCallerId && session.state == CallState.INCOMING) "Protected Caller" else session.displayName,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (maskCallerId && session.state == CallState.INCOMING) "•••• ••••" else session.number,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (session.state == CallState.ACTIVE || session.state == CallState.HOLDING) {
                        "${session.state.name} • ${formatDuration(session.durationSeconds)}"
                    } else {
                        session.state.name
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = if (session.state == CallState.ACTIVE) semantic.emerald else MaterialTheme.colorScheme.primary
                )

                // Live Telemetry Strip for SIP or Codec badge
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Codec: ${session.activeCodec}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        if (session.transport == CallTransport.SIP) {
                            Text(
                                text = "RTT ${session.rttMs}ms • Jitter ${String.format("%.1f", session.jitterMs)}ms • Loss ${String.format("%.1f", session.packetLossPercent)}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                        } else {
                            Text(
                                text = "Telecom Audio: ${session.audioRoute.label}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            // Audio Routing Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                session.availableRoutes.forEach { route ->
                    val icon = when (route) {
                        AudioRoute.EARPIECE -> Icons.Rounded.PhoneInTalk
                        AudioRoute.SPEAKER -> Icons.AutoMirrored.Rounded.VolumeUp
                        AudioRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                        AudioRoute.WIRED_HEADSET -> Icons.Rounded.HeadsetMic
                    }
                    FilterChip(
                        selected = session.audioRoute == route,
                        onClick = { onSelectAudioRoute(route) },
                        label = { Text(route.label) },
                        leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // Optional In-Call DTMF Keypad
            if (showDtmf) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (session.dtmfHistory.isNotEmpty()) {
                        Text(
                            text = "DTMF: ${session.dtmfHistory}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    listOf(
                        listOf('1', '2', '3'),
                        listOf('4', '5', '6'),
                        listOf('7', '8', '9'),
                        listOf('*', '0', '#')
                    ).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { digit ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSendDtmf(digit) },
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = digit.toString(),
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Primary Controls
            if (session.state == CallState.INCOMING) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Button(
                        onClick = onEndOrReject,
                        colors = ButtonDefaults.buttonColors(containerColor = semantic.crimson),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(74.dp)
                            .testTag("call_reject_button")
                    ) {
                        Icon(Icons.Rounded.CallEnd, contentDescription = "Decline Call", modifier = Modifier.size(30.dp))
                    }
                    Button(
                        onClick = onAnswer,
                        colors = ButtonDefaults.buttonColors(containerColor = semantic.emerald),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(74.dp)
                            .testTag("call_answer_button")
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = "Answer Call", modifier = Modifier.size(30.dp))
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CallControlPill(
                            icon = if (session.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = if (session.isMuted) "Unmute" else "Mute",
                            active = session.isMuted,
                            onClick = onToggleMute,
                            testTag = "call_mute_button"
                        )
                        CallControlPill(
                            icon = Icons.Rounded.Dialpad,
                            label = "Keypad",
                            active = showDtmf,
                            onClick = { showDtmf = !showDtmf },
                            testTag = "call_dtmf_button"
                        )
                        CallControlPill(
                            icon = if (session.isOnHold) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            label = if (session.isOnHold) "Resume" else "Hold",
                            active = session.isOnHold,
                            onClick = onToggleHold,
                            testTag = "call_hold_button"
                        )
                        if (session.canTransfer) {
                            CallControlPill(
                                icon = Icons.Rounded.PhoneForwarded,
                                label = "Transfer",
                                active = false,
                                onClick = { showTransferDialog = true },
                                testTag = "call_transfer_button"
                            )
                        }
                    }

                    Button(
                        onClick = onEndOrReject,
                        colors = ButtonDefaults.buttonColors(containerColor = semantic.crimson),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(72.dp)
                            .testTag("call_hangup_button")
                    ) {
                        Icon(Icons.Rounded.CallEnd, contentDescription = "End Call", modifier = Modifier.size(30.dp))
                    }
                }
            }
        }
    }

    if (showTransferDialog) {
        var transferTarget by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTransferDialog = false },
            title = { Text("SIP Call Transfer (REFER)") },
            text = {
                OutlinedTextField(
                    value = transferTarget,
                    onValueChange = { transferTarget = it },
                    label = { Text("Target Extension or SIP URI") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onTransferSip(transferTarget)
                        showTransferDialog = false
                    },
                    enabled = transferTarget.isNotBlank()
                ) { Text("Transfer") }
            },
            dismissButton = {
                TextButton(onClick = { showTransferDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CallControlPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(6.dp)
            .testTag(testTag)
    ) {
        Surface(
            shape = CircleShape,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(54.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}
