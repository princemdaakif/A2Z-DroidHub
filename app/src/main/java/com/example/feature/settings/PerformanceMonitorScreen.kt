package com.example.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.example.core.perf.PerformanceMonitor
import com.example.core.ui.DsEmptyState
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerformanceMonitorScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf(PerformanceMonitor.snapshot()) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Performance Monitor", style = DsType.screenTitle) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("perf_monitor_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("perf_monitor_list"),
            contentPadding = PaddingValues(DsSpace.lg),
            verticalArrangement = Arrangement.spacedBy(DsSpace.md)
        ) {
            if (snapshot.hasSlowScreenWarning) {
                item(key = "perf_warning") {
                    DsSurfaceCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = "Slow screen warning",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Slow screen or elevated latency detected (${String.format(Locale.US, "%.1f", snapshot.slowFramePercent)}% slow frames, p95 ${snapshot.p95RequestLatencyMs}ms).",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            item(key = "perf_summary") {
                DsSurfaceCard {
                    Text("On-Device Runtime Telemetry", style = DsType.sectionTitle)
                    Spacer(Modifier.height(DsSpace.sm))
                    PerfMetricRow(
                        label = "Cold startup time",
                        value = if (snapshot.coldStartMs > 0L) "${snapshot.coldStartMs} ms" else "Measuring"
                    )
                    PerfMetricRow(
                        label = "Slow frames (JankStats)",
                        value = "${snapshot.slowFrames}/${snapshot.totalFrames} (${String.format(Locale.US, "%.1f", snapshot.slowFramePercent)}%)"
                    )
                    PerfMetricRow(
                        label = "HTTP median latency",
                        value = "${snapshot.medianRequestLatencyMs} ms (${snapshot.totalNetworkRequests} reqs)"
                    )
                    PerfMetricRow(
                        label = "HTTP p95 latency",
                        value = "${snapshot.p95RequestLatencyMs} ms"
                    )
                    Spacer(Modifier.height(DsSpace.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val report = snapshot.toFormattedReport()
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("A2Z DroidHub Perf Report", report))
                                Toast.makeText(context, "Performance report copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("perf_copy_report_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy report")
                        }
                        OutlinedButton(
                            onClick = { snapshot = PerformanceMonitor.snapshot() },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("perf_refresh_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Refresh")
                        }
                    }
                }
            }

            item(key = "perf_routes_header") {
                DsSectionHeader(
                    title = "Screen frame timings",
                    subtitle = "100% local on-device JankStats breakdown"
                )
            }

            if (snapshot.allRouteStats.isEmpty()) {
                item(key = "perf_routes_empty") {
                    DsEmptyState(
                        icon = Icons.Rounded.Speed,
                        message = "Navigate across a few screens to gather local frame statistics.",
                        actionLabel = "Refresh stats",
                        onAction = { snapshot = PerformanceMonitor.snapshot() }
                    )
                }
            } else {
                items(snapshot.allRouteStats, key = { it.route }) { routeStat ->
                    val jankPct = if (routeStat.totalFrames > 0) {
                        routeStat.jankFrames * 100f / routeStat.totalFrames
                    } else 0f
                    DsSurfaceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = routeStat.route.ifBlank { "dashboard" },
                                    style = DsType.body.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = "${routeStat.totalFrames} frames · max ${routeStat.maxFrameMs}ms",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${String.format(Locale.US, "%.1f", jankPct)}% slow",
                                style = DsType.label.copy(fontWeight = FontWeight.Bold),
                                color = if (jankPct > 10f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerfMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = DsType.bodySecondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
