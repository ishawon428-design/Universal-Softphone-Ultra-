package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PhoneCallback
import androidx.compose.material.icons.rounded.PhoneMissed
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiCalling3
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.UserSettings
import com.example.domain.model.CallStatsSummary
import com.example.domain.model.CallTransport
import com.example.domain.model.CallType
import com.example.domain.model.NetworkTelemetry
import com.example.domain.model.SimSlotInfo
import com.example.domain.model.SipRegistrationState
import com.example.domain.model.SipRuntimeStatus
import com.example.ui.components.ContactAvatar
import com.example.ui.components.GlassCard
import com.example.ui.components.NetworkQualityBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.TransportBadge
import com.example.ui.components.formatDuration
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSoftphoneColors
import java.util.Calendar

@Composable
fun HomeScreen(
    settings: UserSettings,
    simSlots: List<SimSlotInfo>,
    isDefaultDialer: Boolean,
    sipAccounts: List<SipAccountEntity>,
    sipStatuses: Map<Long, SipRuntimeStatus>,
    networkTelemetry: NetworkTelemetry,
    stats: CallStatsSummary,
    favorites: List<ContactEntity>,
    speedDial: List<ContactEntity>,
    recentLogs: List<CallLogEntity>,
    onRequestDefaultDialer: () -> Unit,
    onRefreshTelecom: () -> Unit,
    onQuickCall: (String) -> Unit,
    onOpenDialer: () -> Unit,
    onOpenSipAccounts: () -> Unit,
    onOpenNetworkDashboard: () -> Unit,
    onOpenCallStats: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalSoftphoneColors.current
    val phonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefreshTelecom()
    }

    val hasReadPhoneState = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_PHONE_STATE
    ) == PackageManager.PERMISSION_GRANTED

    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val registeredCount = sipAccounts.count { acc ->
        sipStatuses[acc.id]?.state == SipRegistrationState.REGISTERED
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Command Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_network_hero),
                    contentDescription = "Universal Softphone Command Banner",
                    modifier = Modifier
                        .matchParentSize(),
                    contentScale = ContentScale.Crop,
                    alpha = 0.42f
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$greeting, ${settings.displayName}",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = settings.statusTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Open Settings",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NetworkQualityBadge(
                            rating = networkTelemetry.rating,
                            rttMs = networkTelemetry.rttMs
                        )
                        StatusPill(
                            text = if (isDefaultDialer) "Default Dialer" else "Companion Mode",
                            color = if (isDefaultDialer) semantic.emerald else semantic.amber,
                            icon = Icons.Rounded.VerifiedUser
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onOpenDialer,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("home_quick_dial_button")
                        ) {
                            Icon(Icons.Rounded.Dialpad, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Quick Dial")
                        }
                        OutlinedButton(
                            onClick = onOpenSipAccounts,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("home_sip_button")
                        ) {
                            Icon(Icons.Rounded.WifiCalling3, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("SIP ($registeredCount/${sipAccounts.size})")
                        }
                    }
                }
            }
        }

        // Default Dialer / Phone Permission Prompt if not yet granted
        if (!isDefaultDialer || !hasReadPhoneState) {
            item {
                GlassCard(accentBorder = semantic.amber.copy(alpha = 0.6f)) {
                    Text(
                        text = "Native SIM Telecom Readiness",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (!hasReadPhoneState) {
                            "Grant phone permissions to detect SIM 1 / SIM 2 carriers and place Telecom calls."
                        } else {
                            "Set Universal Softphone as Default Phone App to handle incoming & outgoing SIM calls directly."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hasReadPhoneState) {
                            Button(
                                onClick = {
                                    phonePermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_PHONE_STATE,
                                            Manifest.permission.CALL_PHONE,
                                            Manifest.permission.READ_PHONE_NUMBERS
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grant_phone_permissions_button")
                            ) {
                                Text("Grant SIM Access")
                            }
                        }
                        if (!isDefaultDialer) {
                            OutlinedButton(
                                onClick = onRequestDefaultDialer,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("set_default_dialer_button")
                            ) {
                                Text("Set Default Dialer")
                            }
                        }
                    }
                }
            }
        }

        // SIM Status + SIP Registration Summary Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassCard(
                    modifier = Modifier.weight(1f),
                    accentBorder = semantic.simAccent.copy(alpha = 0.4f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.SimCard,
                            contentDescription = null,
                            tint = semantic.simAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("SIM Status", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    if (simSlots.isEmpty()) {
                        Text(
                            text = if (hasReadPhoneState) "No active SIM detected" else "Permission required",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        simSlots.take(2).forEach { sim ->
                            Text(
                                text = "SIM ${sim.slotIndex + 1}: ${sim.carrierName}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                GlassCard(
                    modifier = Modifier.weight(1f),
                    onClick = onOpenSipAccounts,
                    accentBorder = semantic.sipAccent.copy(alpha = 0.4f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.WifiCalling3,
                            contentDescription = null,
                            tint = semantic.sipAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("SIP Lines", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "$registeredCount registered",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (registeredCount > 0) semantic.emerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${sipAccounts.size} configured",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Network Quality & Call Statistics Telemetry Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_network_card"),
                    onClick = onOpenNetworkDashboard
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.NetworkCheck,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Network", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = networkTelemetry.transportLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${networkTelemetry.rttMs}ms • ${String.format("%.1f", networkTelemetry.jitterMs)}ms jitter",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_stats_card"),
                    onClick = onOpenCallStats
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Analytics,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Call Stats", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${stats.todayCalls} today / ${stats.weekCalls} wk",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Total ${formatDuration(stats.totalDurationSeconds)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Speed Dial / Favorites Strip
        val quickContacts = (speedDial + favorites).distinctBy { it.id }.take(10)
        if (quickContacts.isNotEmpty()) {
            item {
                Text(
                    text = "Speed Dial & Favorites",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(quickContacts, key = { it.id }) { contact ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(72.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onQuickCall(contact.primaryNumber) }
                                .padding(vertical = 6.dp)
                        ) {
                            Box {
                                ContactAvatar(contact.displayName, contact.photoUri, size = 50.dp)
                                if (contact.speedDialSlot != null) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(18.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = contact.speedDialSlot.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White
                                            )
                                        }
                                    }
                                } else if (contact.isFavorite) {
                                    Icon(
                                        Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = semantic.amber,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(16.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = contact.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Recent Calls Preview
        item {
            Text(
                text = "Recent Calls",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (recentLogs.isEmpty()) {
            item {
                GlassCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_calls),
                            contentDescription = "No recent calls illustration",
                            modifier = Modifier
                                .height(130.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No call activity yet",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Place a Native SIM or SIP/VoIP call from the Smart Dialer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(recentLogs.take(5), key = { it.id }) { log ->
                val isMissed = log.callType == CallType.MISSED.name
                val transport = runCatching { CallTransport.valueOf(log.transport) }.getOrDefault(CallTransport.SIM)
                GlassCard(onClick = { onQuickCall(log.number) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isMissed) Icons.Rounded.PhoneMissed else Icons.Rounded.PhoneCallback,
                            contentDescription = log.callType,
                            tint = if (isMissed) semantic.crimson else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = log.contactName.ifBlank { log.number },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isMissed) semantic.crimson else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TransportBadge(transport = transport, label = log.accountLabel)
                                Text(
                                    text = formatDuration(log.durationSeconds),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { onQuickCall(log.number) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = "Redial ${log.number}")
                        }
                    }
                }
            }
        }
    }
}
