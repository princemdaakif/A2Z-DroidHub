package com.example.feature.store

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ui.CleanCard
import com.example.core.ui.DsEmptyState
import com.example.data.local.UpdateCheckLogEntity
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateCheckLogScreen(
    viewModel: StoreViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val logs by viewModel.updateCheckLogs.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val copyLogs: () -> Unit = {
        val text = buildUpdateCheckLogReport(logs)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("A2Z DroidHub Update Check Log", text))
        scope.launch {
            snackbarHostState.showSnackbar("Update check log copied")
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Update check log", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("update_log_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.checkNow() },
                        enabled = !uiState.isSyncing,
                        modifier = Modifier.testTag("update_log_refresh_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Check now")
                    }
                    IconButton(
                        onClick = copyLogs,
                        enabled = logs.isNotEmpty(),
                        modifier = Modifier.testTag("update_log_copy_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy log")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        if (logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DsEmptyState(
                    icon = Icons.Rounded.History,
                    message = "No update check runs have been recorded yet.",
                    actionLabel = if (uiState.isSyncing) "Checking..." else "Check now",
                    onAction = { if (!uiState.isSyncing) viewModel.checkNow() }
                )
            }
        } else {
            var visibleLimit by rememberSaveable { mutableIntStateOf(30) }
            val pagedLogs = remember(logs, visibleLimit) { logs.take(visibleLimit) }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
                    .testTag("update_check_log_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "a2z_release_notes_card") {
                    val (whatsNew, whatsFixed) = remember {
                        com.example.feature.selfupdate.SelfUpdateVerifier.extractWhatsNewAndFixed(null)
                    }
                    CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "A2Z DroidHub v${com.example.BuildConfig.VERSION_NAME.removePrefix("v")} — Release Notes",
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (whatsNew.isNotEmpty()) {
                                Text(
                                    text = "What's New",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = com.example.core.ui.droidHubTokens().success
                                )
                                whatsNew.forEach { item ->
                                    Text(
                                        text = "• $item",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            if (whatsFixed.isNotEmpty()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "What's Fixed",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = com.example.core.ui.droidHubTokens().accent
                                )
                                whatsFixed.forEach { item ->
                                    Text(
                                        text = "• $item",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "log_summary_bar") {
                    CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                val checkedAt = logs.firstOrNull()?.checkedAtMs?.let {
                                    DateFormat.format("yyyy-MM-dd HH:mm:ss", it).toString()
                                } ?: "—"
                                Text(
                                    text = "${logs.size} catalog apps checked",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Last run: $checkedAt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = copyLogs,
                                modifier = Modifier.testTag("update_log_copy_bar_btn")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Copy")
                            }
                        }
                    }
                }

                items(pagedLogs, key = { it.appId }) { entry ->
                    UpdateCheckLogRow(entry = entry)
                }
                if (logs.size > pagedLogs.size) {
                    item(key = "update_log_show_more") {
                        FilledTonalButton(
                            onClick = { visibleLimit += 30 },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_log_show_more_btn")
                        ) {
                            Text("Show more (${logs.size - pagedLogs.size} remaining)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateCheckLogRow(entry: UpdateCheckLogEntity) {
    var showReleases by rememberSaveable(entry.appId) { mutableStateOf(false) }

    val (badgeContainer, badgeContent) = when (entry.decision) {
        "Update" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "Up to date" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        "Unknown" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    CleanCard(modifier = Modifier.testTag("update_log_row_${entry.appId}")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = entry.appName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                color = badgeContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = entry.decision,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeContent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        LogDetailLine("Installed", entry.installedVersion)
        LogDetailLine("Remote", entry.remoteVersion)
        LogDetailLine("Asset", entry.assetName.ifBlank { "—" }, monospace = true)
        LogDetailLine("Parsed", entry.parsedValues, monospace = true)
        LogDetailLine("Source", entry.sourceUsed.replace(Regex("https?://\\S+"), "").trim().ifBlank { "Release channel" })
        LogDetailLine("Channel", entry.channel)
        LogDetailLine("Reason", entry.reason.replace(Regex("https?://\\S+"), "").trim())

        if (entry.latestFiveDiagnostics.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = { showReleases = !showReleases },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                modifier = Modifier.testTag("update_log_releases_toggle_${entry.appId}")
            ) {
                Text(
                    text = if (showReleases) "Hide latest 5 releases inspected" else "Latest 5 releases inspected",
                    style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (showReleases) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null
                )
            }
            AnimatedVisibility(visible = showReleases) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = entry.latestFiveDiagnostics.replace(Regex("https?://\\S+"), "").trim(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LogDetailLine(label: String, value: String, monospace: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(68.dp)
        )
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun buildUpdateCheckLogReport(logs: List<UpdateCheckLogEntity>): String = buildString {
    appendLine("A2Z DroidHub — Update Check Log")
    appendLine("Entries: ${logs.size}")
    appendLine()
    logs.forEach { entry ->
        appendLine("[${entry.decision}] ${entry.appName} (${entry.packageName})")
        appendLine("  Installed: ${entry.installedVersion}")
        appendLine("  Remote:    ${entry.remoteVersion}")
        appendLine("  Asset:     ${entry.assetName.ifBlank { "—" }}")
        appendLine("  Regex:     ${entry.regexUsed.ifBlank { "—" }}")
        appendLine("  Parsed:    ${entry.parsedValues}")
        appendLine("  Source:    ${entry.sourceUsed}")
        appendLine("  Channel:   ${entry.channel}")
        appendLine("  Reason:    ${entry.reason}")
        if (entry.latestFiveDiagnostics.isNotBlank()) {
            appendLine("  Latest 5 releases:")
            entry.latestFiveDiagnostics.lineSequence().forEach { line ->
                appendLine("    $line")
            }
        }
        appendLine()
    }
}
