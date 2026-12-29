package com.example.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ui.AppSymbols
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.data.local.BatteryHistoryEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BatteryHistoryScreen(
    tracking: BatteryTrackingSummary,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var showSevenDays by remember { mutableStateOf(false) }
    val samples = if (showSevenDays) tracking.sevenDaySamples else tracking.todaySamples
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
            .testTag("battery_history_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "bh_top") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("battery_history_back")) {
                    Icon(AppSymbols.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
                Spacer(Modifier.width(4.dp))
                Text("Battery history", style = MaterialTheme.typography.titleLarge)
            }
        }

        // Graph Card (Today vs 7-day)
        item(key = "bh_graph") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Charging graph", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showSevenDays,
                            onClick = { showSevenDays = false },
                            label = { Text("Today") }
                        )
                        FilterChip(
                            selected = showSevenDays,
                            onClick = { showSevenDays = true },
                            label = { Text("7 days") }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                BatteryLineGraph(samples = samples, modifier = Modifier.fillMaxWidth().height(168.dp))
            }
        }

        // Recorded Battery Tracking Metrics
        item(key = "bh_summary") {
            CleanCard {
                Text("Recorded summary", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                InfoKeyValueRow(
                    "Total time charged",
                    if (tracking.totalTimeChargedMs > 0L) formatDurationShort(tracking.totalTimeChargedMs) else "No sessions yet"
                )
                InfoKeyValueRow("Charge sessions", "${tracking.totalChargeSessions}")
                InfoKeyValueRow(
                    "Average charge speed",
                    tracking.averageChargeSpeedMa?.let { "$it mA" } ?: "Collecting data"
                )
                InfoKeyValueRow(
                    "Screen-on since full",
                    if (tracking.screenOnSinceFullMs > 0L) formatDurationShort(tracking.screenOnSinceFullMs) else "0m"
                )
                InfoKeyValueRow(
                    "Min / Max temperature",
                    if (tracking.minTempC != null && tracking.maxTempC != null) {
                        String.format(Locale.US, "%.1f°C / %.1f°C", tracking.minTempC, tracking.maxTempC)
                    } else "Collecting data"
                )
                InfoKeyValueRow(
                    "Highest charging current",
                    tracking.peakChargingCurrentMa?.let { "$it mA" } ?: "Not recorded yet"
                )
            }
        }

        // Charge Sessions List
        item(key = "bh_sessions_header") {
            SectionHeader("Charge sessions (${tracking.sessions.size})")
        }

        if (tracking.sessions.isEmpty()) {
            item(key = "bh_sessions_empty") {
                CleanEmptyState(
                    icon = AppSymbols.Battery,
                    title = "No charge sessions yet",
                    subtitle = "Plug in your charger to automatically record session duration, percentage gained and speed."
                )
            }
        } else {
            items(tracking.sessions, key = { it.id }) { session ->
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${session.startLevelPct}% → ${session.endLevelPct}% (+${session.percentGained}%)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            val startStr = dateFmt.format(Date(session.startTimeMs))
                            val endStr = session.endTimeMs?.let { dateFmt.format(Date(it)) } ?: "Charging now"
                            Text(
                                text = "$startStr – $endStr",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SubtleStatusChip(
                            text = formatDurationShort(session.durationMs)
                        )
                    }
                    if (session.avgCurrentMa > 0 || session.maxTempC > 0f) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${session.plugType} · Avg ${session.avgCurrentMa} mA · Max ${String.format(Locale.US, "%.1f°C", session.maxTempC)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryLineGraph(
    samples: List<BatteryHistoryEntity>,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    if (samples.size < 2) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = "Samples are recorded automatically in the background.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Canvas(modifier = modifier.padding(vertical = 6.dp)) {
        listOf(0.25f, 0.5f, 0.75f, 1f).forEach { level ->
            val y = size.height * (1f - level)
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }

        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        val linePath = Path()
        val fillPath = Path()

        samples.forEachIndexed { idx, s ->
            val x = idx * stepX
            val y = size.height * (1f - (s.percentage.coerceIn(0, 100) / 100f))
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(primary.copy(alpha = 0.25f), primary.copy(alpha = 0.0f))
            )
        )
        drawPath(
            path = linePath,
            color = primary,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
