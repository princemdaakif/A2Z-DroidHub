package com.example.feature.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DsColors
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.feature.home.AccuracyAuditItem
import com.example.feature.home.HomeViewModel
import com.example.feature.home.InfoSource
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceAccuracyCheckScreen(
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val auditItems by produceState<List<AccuracyAuditItem>>(
        initialValue = emptyList(),
        key1 = state.isLoaded
    ) {
        value = viewModel.getAccuracyAuditAsync()
    }

    val matchedCount = auditItems.count { it.matches }
    val differsCount = auditItems.count { it.differsMoreThan5Pct }
    val score = if (auditItems.isNotEmpty()) (matchedCount * 100) / auditItems.size else 100

    Scaffold(
        modifier = modifier.fillMaxSize().testTag("device_accuracy_check_screen"),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Accuracy Check", style = DsType.screenTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("accuracy_check_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.copyAccuracyReportAsync {
                                scope.launch { snackbarHostState.showSnackbar("Accuracy report copied to clipboard.") }
                            }
                        },
                        modifier = Modifier.testTag("accuracy_check_copy_top_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Report")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(DsSpace.md),
            verticalArrangement = Arrangement.spacedBy(DsSpace.md)
        ) {
            // Hero Score Card
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = if (differsCount == 0) DsColors.Success else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                Column {
                                    Text("Two-Source Cross-Check", style = DsType.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "$matchedCount matched · $differsCount hardware/OS variance",
                                        style = DsType.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = DsRadius.shapeSm,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "$score% Score",
                                    style = DsType.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Text(
                            text = "Every hardware metric is audited by comparing Android framework APIs directly against kernel sysfs, /proc filesystem, and low-level system properties. Values differing by >5% are flagged with technical explanations.",
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(Modifier.height(4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    viewModel.copyAccuracyReportAsync {
                                        scope.launch { snackbarHostState.showSnackbar("Accuracy report copied to clipboard.") }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("accuracy_check_copy_report_btn")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy report")
                            }
                            OutlinedButton(
                                onClick = { viewModel.shareFullTextReport() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share report")
                            }
                        }
                    }
                }
            }

            item {
                DsSectionHeader("Audited Metrics (${auditItems.size})")
            }

            // List of audited items
            items(auditItems, key = { it.title }) { item ->
                AccuracyAuditCard(item = item)
            }
        }
    }
}

@Composable
private fun AccuracyAuditCard(item: AccuracyAuditItem) {
    DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Header: Title and Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(item.title, style = DsType.titleSmall, fontWeight = FontWeight.Bold)
                if (item.differsMoreThan5Pct) {
                    Surface(
                        shape = DsRadius.shapeSm,
                        color = DsColors.Warning.copy(alpha = 0.15f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = DsColors.Warning, modifier = Modifier.size(12.dp))
                            Text("Differs >5%", style = DsType.labelSmall, color = DsColors.Warning, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (item.matches) {
                    Surface(
                        shape = DsRadius.shapeSm,
                        color = DsColors.Success.copy(alpha = 0.15f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DsColors.Success, modifier = Modifier.size(12.dp))
                            Text("Matched", style = DsType.labelSmall, color = DsColors.Success, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Surface(
                        shape = DsRadius.shapeSm,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            "Comparable",
                            style = DsType.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            HorizontalDivider()

            // Primary source row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Primary Reading", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(item.primaryValue, style = DsType.bodyMedium, fontWeight = FontWeight.Medium)
                }
                AuditSourceTag(item.primarySource)
            }

            // Secondary source row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Cross-Check", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(item.secondaryValue, style = DsType.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AuditSourceTag(item.secondarySource)
            }

            // Note if differing
            if (!item.differenceNote.isNullOrBlank()) {
                Surface(
                    shape = DsRadius.shapeSm,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = item.differenceNote,
                            style = DsType.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditSourceTag(source: InfoSource) {
    val (containerColor, contentColor) = when (source) {
        InfoSource.ANDROID_API -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        InfoSource.SYSTEM_FILE -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        InfoSource.SHELL -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        InfoSource.ESTIMATED -> DsColors.Warning.copy(alpha = 0.2f) to DsColors.Warning
    }
    Surface(
        shape = DsRadius.shapeSm,
        color = containerColor
    ) {
        Text(
            text = source.label,
            style = DsType.labelSmall,
            fontWeight = if (source == InfoSource.ESTIMATED) FontWeight.Bold else FontWeight.Normal,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
