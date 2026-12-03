package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.PhoneMissed
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.CallLogEntity
import com.example.domain.model.CallTransport
import com.example.domain.model.CallType
import com.example.domain.model.NetworkQualityRating
import com.example.ui.components.GlassCard
import com.example.ui.components.NetworkQualityBadge
import com.example.ui.components.TransportBadge
import com.example.ui.components.formatDuration
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSoftphoneColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class RecentFilter(val label: String) {
    ALL("All"),
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
    MISSED("Missed"),
    SIM("SIM"),
    SIP("SIP")
}

@Composable
fun RecentsScreen(
    callLogs: List<CallLogEntity>,
    onSyncSystemCallLog: () -> Unit,
    onRedial: (String) -> Unit,
    onUpdateNote: (Long, String) -> Unit,
    onScheduleReminder: (String, String, String, Int) -> Unit,
    onDeleteLog: (Long) -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalSoftphoneColors.current
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(RecentFilter.ALL) }
    var noteTarget by remember { mutableStateOf<CallLogEntity?>(null) }
    var reminderTarget by remember { mutableStateOf<CallLogEntity?>(null) }

    val callLogPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onSyncSystemCallLog()
    }

    val filtered = remember(callLogs, searchQuery, filter) {
        callLogs.filter { log ->
            val matchesFilter = when (filter) {
                RecentFilter.ALL -> true
                RecentFilter.INCOMING -> log.callType == CallType.INCOMING.name
                RecentFilter.OUTGOING -> log.callType == CallType.OUTGOING.name
                RecentFilter.MISSED -> log.callType == CallType.MISSED.name || log.callType == CallType.REJECTED.name
                RecentFilter.SIM -> log.transport == CallTransport.SIM.name
                RecentFilter.SIP -> log.transport == CallTransport.SIP.name
            }
            val matchesQuery = searchQuery.isBlank() ||
                log.number.contains(searchQuery, ignoreCase = true) ||
                log.contactName.contains(searchQuery, ignoreCase = true) ||
                log.note.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("recents_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Call History (${callLogs.size})", style = MaterialTheme.typography.headlineSmall)
                OutlinedButton(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.READ_CALL_LOG
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) onSyncSystemCallLog()
                        else callLogPermLauncher.launch(Manifest.permission.READ_CALL_LOG)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("sync_call_log_button")
                ) {
                    Icon(Icons.Rounded.Sync, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import Log")
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search number, contact, or note") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("recents_search_input")
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecentFilter.entries.forEach { itemFilter ->
                    FilterChip(
                        selected = filter == itemFilter,
                        onClick = { filter = itemFilter },
                        label = { Text(itemFilter.label) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                GlassCard {
                    Text("No calls match this filter", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Place a call or tap Import Log to pull Android carrier history.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { log ->
                val type = runCatching { CallType.valueOf(log.callType) }.getOrDefault(CallType.OUTGOING)
                val transport = runCatching { CallTransport.valueOf(log.transport) }.getOrDefault(CallTransport.SIM)
                val rating = runCatching { NetworkQualityRating.valueOf(log.qualityRating) }.getOrDefault(NetworkQualityRating.GOOD)
                val typeIcon = when (type) {
                    CallType.INCOMING -> Icons.AutoMirrored.Rounded.CallReceived
                    CallType.OUTGOING -> Icons.AutoMirrored.Rounded.CallMade
                    CallType.MISSED, CallType.REJECTED -> Icons.Rounded.PhoneMissed
                }
                val isMissed = type == CallType.MISSED || type == CallType.REJECTED

                GlassCard(onClick = { onRedial(log.number) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = type.name,
                            tint = if (isMissed) semantic.crimson else MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = log.contactName.ifBlank { log.number },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isMissed) semantic.crimson else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${log.number} • ${dateFmt.format(Date(log.timestampMs))}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TransportBadge(transport = transport, label = log.accountLabel)
                                Text(
                                    text = formatDuration(log.durationSeconds),
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (log.rttMs > 0) {
                                    NetworkQualityBadge(rating = rating, rttMs = log.rttMs)
                                }
                            }
                            if (log.note.isNotBlank()) {
                                Text(
                                    text = "Note: ${log.note}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            IconButton(
                                onClick = { onRedial(log.number) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Call, contentDescription = "Redial")
                            }
                            Row {
                                IconButton(
                                    onClick = { noteTarget = log },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.EditNote, contentDescription = "Add call note")
                                }
                                IconButton(
                                    onClick = { reminderTarget = log },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.AlarmAdd, contentDescription = "Remind to call back")
                                }
                                IconButton(
                                    onClick = { onDeleteLog(log.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete log", tint = semantic.crimson)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    noteTarget?.let { log ->
        var noteText by remember(log.id) { mutableStateOf(log.note) }
        AlertDialog(
            onDismissRequest = { noteTarget = null },
            title = { Text("Call Note") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note for ${log.contactName.ifBlank { log.number }}") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateNote(log.id, noteText)
                    noteTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { noteTarget = null }) { Text("Cancel") }
            }
        )
    }

    reminderTarget?.let { log ->
        var delayMins by remember { mutableStateOf("15") }
        var remNote by remember { mutableStateOf("Call back ${log.contactName.ifBlank { log.number }}") }
        AlertDialog(
            onDismissRequest = { reminderTarget = null },
            title = { Text("Schedule Call Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = delayMins,
                        onValueChange = { delayMins = it.filter { c -> c.isDigit() } },
                        label = { Text("Remind me in (minutes)") }
                    )
                    OutlinedTextField(
                        value = remNote,
                        onValueChange = { remNote = it },
                        label = { Text("Reminder Note") }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val mins = delayMins.toIntOrNull()?.coerceAtLeast(1) ?: 15
                    onScheduleReminder(log.number, log.contactName, remNote, mins)
                    reminderTarget = null
                }) { Text("Schedule") }
            },
            dismissButton = {
                TextButton(onClick = { reminderTarget = null }) { Text("Cancel") }
            }
        )
    }
}
