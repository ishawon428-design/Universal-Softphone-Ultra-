package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AudioDiagnostics
import com.example.domain.model.NetworkQualityRating
import com.example.domain.model.NetworkTelemetry
import com.example.ui.components.GlassCard
import com.example.ui.components.NetworkQualityBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSoftphoneColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkDashboardScreen(
    telemetry: NetworkTelemetry,
    audioDiagnostics: AudioDiagnostics,
    onBack: () -> Unit,
    onRunProbe: () -> Unit
) {
    val semantic = LocalSoftphoneColors.current
    val scoreColor = when (telemetry.rating) {
        NetworkQualityRating.EXCELLENT -> semantic.emerald
        NetworkQualityRating.GOOD -> MaterialTheme.colorScheme.tertiary
        NetworkQualityRating.FAIR -> semantic.amber
        NetworkQualityRating.POOR -> semantic.crimson
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Network & Audio Quality") },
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
                .testTag("network_dashboard_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                GlassCard(accentBorder = scoreColor.copy(alpha = 0.65f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Connection Stability", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${telemetry.transportLabel} • ${if (telemetry.isMetered) "Metered" else "Unmetered"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        NetworkQualityBadge(telemetry.rating, telemetry.rttMs)
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { (telemetry.stabilityScore / 100f).coerceIn(0f, 1f) },
                        color = scoreColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = if (telemetry.isLiveRtpMeasurement) "Live RTP Measurement" else "Network Probe Estimate",
                            color = if (telemetry.isLiveRtpMeasurement) semantic.emerald else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Score: ${telemetry.stabilityScore}/100",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onRunProbe,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("run_network_probe_button")
                    ) {
                        Icon(Icons.Rounded.Speed, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Run Live STUN / TCP RTT Probe")
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricTile("RTT Latency", "${telemetry.rttMs} ms", Modifier.weight(1f))
                    MetricTile("Jitter", "${String.format("%.1f", telemetry.jitterMs)} ms", Modifier.weight(1f))
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricTile("Packet Loss", "${String.format("%.2f", telemetry.packetLossPercent)}%", Modifier.weight(1f))
                    MetricTile("Interruptions", "${telemetry.interruptionCount}", Modifier.weight(1f))
                }
            }

            if (telemetry.isWifi && telemetry.wifiRssiDbm != null) {
                item {
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.NetworkCheck, null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(8.dp))
                            Text("Wi-Fi Radio Telemetry", style = MaterialTheme.typography.titleSmall)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "RSSI: ${telemetry.wifiRssiDbm} dBm • Link Speed: ${telemetry.wifiLinkSpeedMbps ?: 0} Mbps",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                        Text(
                            text = "Read-only OS measurement; Universal Softphone never alters system radio or carrier settings without authorization.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text("Audio Engine & DSP Diagnostics", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Route: ${audioDiagnostics.activeRoute.label} • Focus: ${audioDiagnostics.audioFocusState}", style = MaterialTheme.typography.bodySmall)
                    Text("Codec: ${audioDiagnostics.activeCodec} • Jitter Buffer: ${audioDiagnostics.jitterBufferDepthMs} ms", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "Hardware AEC: ${if (audioDiagnostics.echoCancelerSupported) "Supported" else "Unavailable"} (${if (audioDiagnostics.echoCancelerActive) "Active" else "Standby"})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Noise Suppression: ${if (audioDiagnostics.noiseSuppressorSupported) "Supported" else "Unavailable"} (${if (audioDiagnostics.noiseSuppressorActive) "Active" else "Standby"})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Auto Gain Control: ${if (audioDiagnostics.agcSupported) "Supported" else "Unavailable"} (${if (audioDiagnostics.agcActive) "Active" else "Standby"})",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    GlassCard(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            )
        )
    }
}
