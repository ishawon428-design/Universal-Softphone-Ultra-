package com.example.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CallQualityRecordEntity
import com.example.domain.model.CallStatsSummary
import com.example.domain.model.NetworkQualityRating
import com.example.ui.components.GlassCard
import com.example.ui.components.NetworkQualityBadge
import com.example.ui.components.formatDuration
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSoftphoneColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class StatsWindow(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallStatisticsScreen(
    stats: CallStatsSummary,
    qualityRecords: List<CallQualityRecordEntity>,
    onBack: () -> Unit
) {
    val semantic = LocalSoftphoneColors.current
    var window by remember { mutableStateOf(StatsWindow.WEEKLY) }
    val fmt = remember { SimpleDateFormat("MMM d HH:mm", Locale.getDefault()) }

    val activeTotal = when (window) {
        StatsWindow.DAILY -> stats.todayCalls
        StatsWindow.WEEKLY -> stats.weekCalls
        StatsWindow.MONTHLY -> stats.monthCalls
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Call Analytics & Quality") },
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
                .testTag("call_statistics_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatsWindow.entries.forEach { w ->
                        FilterChip(
                            selected = window == w,
                            onClick = { window = w },
                            label = { Text(w.label) }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlassCard(modifier = Modifier.weight(1f)) {
                        Text("${window.label} Calls", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$activeTotal", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    }
                    GlassCard(modifier = Modifier.weight(1f)) {
                        Text("Total Talk Time", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatDuration(stats.totalDurationSeconds), style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                    }
                }
            }

            item {
                GlassCard {
                    Text("Direction & Transport Breakdown", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Incoming: ${stats.incomingCount}", style = MaterialTheme.typography.bodySmall)
                        Text("Outgoing: ${stats.outgoingCount}", style = MaterialTheme.typography.bodySmall)
                        Text("Missed: ${stats.missedCount}", style = MaterialTheme.typography.bodySmall, color = semantic.crimson)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("SIM Calls: ${stats.simCount}", style = MaterialTheme.typography.bodySmall, color = semantic.simAccent)
                        Text("SIP Calls: ${stats.sipCount}", style = MaterialTheme.typography.bodySmall, color = semantic.sipAccent)
                        Text("SIP Failures: ${stats.registrationFailures}", style = MaterialTheme.typography.bodySmall, color = semantic.amber)
                    }
                }
            }

            item {
                GlassCard {
                    Text("7-Day Activity (SIM vs SIP vs Missed)", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    val simColor = semantic.simAccent
                    val sipColor = semantic.sipAccent
                    val missedColor = semantic.crimson
                    val maxBar = (stats.dailyBars.maxOfOrNull { it.simCount + it.sipCount + it.missedCount } ?: 1).coerceAtLeast(1)

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                    ) {
                        val barGroupWidth = size.width / stats.dailyBars.size.coerceAtLeast(1)
                        val barWidth = (barGroupWidth * 0.5f).coerceAtMost(36f)
                        stats.dailyBars.forEachIndexed { idx, day ->
                            val x = idx * barGroupWidth + (barGroupWidth - barWidth) / 2f
                            val total = (day.simCount + day.sipCount + day.missedCount).toFloat()
                            val totalH = (total / maxBar) * (size.height - 16f)
                            var currentY = size.height

                            val simH = (day.simCount / maxBar.toFloat()) * (size.height - 16f)
                            if (simH > 0f) {
                                currentY -= simH
                                drawRect(simColor, topLeft = Offset(x, currentY), size = Size(barWidth, simH))
                            }
                            val sipH = (day.sipCount / maxBar.toFloat()) * (size.height - 16f)
                            if (sipH > 0f) {
                                currentY -= sipH
                                drawRect(sipColor, topLeft = Offset(x, currentY), size = Size(barWidth, sipH))
                            }
                            val missH = (day.missedCount / maxBar.toFloat()) * (size.height - 16f)
                            if (missH > 0f) {
                                currentY -= missH
                                drawRect(missedColor, topLeft = Offset(x, currentY), size = Size(barWidth, missH))
                            }
                            if (totalH == 0f) {
                                drawRect(
                                    simColor.copy(alpha = 0.2f),
                                    topLeft = Offset(x, size.height - 4f),
                                    size = Size(barWidth, 4f)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        stats.dailyBars.forEach { bar ->
                            Text(bar.dayLabel, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            item {
                Text("Call Quality History", style = MaterialTheme.typography.titleMedium)
            }

            if (qualityRecords.isEmpty()) {
                item {
                    GlassCard {
                        Text("No quality history recorded yet", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                items(qualityRecords.take(20), key = { it.id }) { rec ->
                    val rating = runCatching { NetworkQualityRating.valueOf(rec.rating) }.getOrDefault(NetworkQualityRating.GOOD)
                    GlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "${rec.transport} • ${if (rec.isLiveRtp) "Live RTP" else "Probe Estimate"}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${fmt.format(Date(rec.timestampMs))} • RTT ${rec.rttMs}ms • Jitter ${String.format("%.1f", rec.jitterMs)}ms",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            NetworkQualityBadge(rating, rec.rttMs)
                        }
                    }
                }
            }
        }
    }
}
