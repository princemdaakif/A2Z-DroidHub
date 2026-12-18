package com.example.feature.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes

@Composable
fun AppManagerSection(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val filteredApps = remember(state.apps, state.showSystemApps, state.appSearchQuery) {
        val q = state.appSearchQuery.trim().lowercase()
        state.apps.filter { app ->
            (state.showSystemApps || !app.isSystemApp) &&
                (q.isBlank() || app.name.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tools_app_manager_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "app_mgr_controls") {
            CleanCard {
                OutlinedTextField(
                    value = state.appSearchQuery,
                    onValueChange = viewModel::updateAppSearchQuery,
                    placeholder = { Text("Search installed apps") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("app_manager_search")
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Show system apps", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${filteredApps.size} apps shown",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.showSystemApps,
                        onCheckedChange = viewModel::toggleShowSystemApps,
                        modifier = Modifier.testTag("app_manager_system_switch")
                    )
                }
            }
        }

        if (state.isLoadingApps) {
            item(key = "apps_loading") {
                CleanCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Loading installed packages…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else if (filteredApps.isEmpty()) {
            item(key = "apps_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.Apps,
                    title = "No matching apps",
                    subtitle = "Adjust your search query or enable system apps."
                )
            }
        } else {
            items(filteredApps, key = { it.packageName }) { app ->
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = app.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "v${app.versionName} · ${formatBytes(app.apkSizeBytes)} · API ${app.targetSdk}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (app.isSystemApp) {
                            SubtleStatusChip("System")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.extractApk(app, shareImmediately = false) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Extract")
                        }
                        OutlinedButton(
                            onClick = { viewModel.extractApk(app, shareImmediately = true) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share")
                        }
                        IconButton(onClick = { openAppInfoSettings(context, app.packageName) }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "App info settings")
                        }
                        if (!app.isSystemApp) {
                            IconButton(onClick = { requestUninstall(context, app.packageName) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Uninstall ${app.name}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionViewerSection(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val smsKey = com.example.core.flavor.PlatformBridge.smsPermissionFilterKey
    val filters = listOfNotNull("ALL", "CAMERA", "RECORD_AUDIO", "ACCESS_FINE_LOCATION", "READ_CONTACTS", smsKey)
    val matchingApps = remember(state.apps, state.selectedPermissionFilter) {
        state.apps.filter { app ->
            app.dangerousPermissions.isNotEmpty() && (
                state.selectedPermissionFilter == "ALL" ||
                    state.selectedPermissionFilter in app.dangerousPermissions
                )
        }.sortedByDescending { it.dangerousPermissions.size }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tools_permissions_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "perm_filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items = filters, key = { "perm_filter_$it" }) { f ->
                    FilterChip(
                        selected = state.selectedPermissionFilter == f,
                        onClick = { viewModel.setPermissionFilter(f) },
                        label = {
                            Text(
                                when (f) {
                                    "ALL" -> "All sensitive"
                                    "RECORD_AUDIO" -> "Microphone"
                                    "ACCESS_FINE_LOCATION" -> "Location"
                                    "READ_CONTACTS" -> "Contacts"
                                    smsKey -> "SMS"
                                    else -> "Camera"
                                }
                            )
                        }
                    )
                }
            }
        }

        if (matchingApps.isEmpty()) {
            item(key = "perm_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.Security,
                    title = "No apps found",
                    subtitle = "No installed apps hold this granted permission."
                )
            }
        } else {
            items(matchingApps, key = { it.packageName }) { app ->
                CleanCard(onClick = { openAppInfoSettings(context, app.packageName) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SubtleStatusChip("${app.dangerousPermissions.size} granted")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = app.dangerousPermissions.joinToString(" · ") { it.replace('_', ' ').lowercase() },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun StorageCleanerSection(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    modifier: Modifier = Modifier
) {
    val summary = state.storageSummary

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tools_storage_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "storage_cache_card") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.CleaningServices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("App cache", style = MaterialTheme.typography.titleMedium)
                        Text(
                            formatBytes(summary.appCacheBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = viewModel::clearAppCache,
                        modifier = Modifier.testTag("storage_clear_cache_btn")
                    ) {
                        Text("Clear")
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = viewModel::scanStorage,
                    enabled = !state.isScanningStorage,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.isScanningStorage) "Scanning…" else "Rescan app workspace")
                }
            }
        }

        item(key = "storage_large_header") {
            SectionHeader("Large files (${summary.largeFiles.size})")
        }
        if (summary.largeFiles.isEmpty()) {
            item(key = "storage_no_large") {
                CleanCard {
                    Text(
                        "No large files (> 1 MB) found in app downloads or cache.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(summary.largeFiles, key = { it.file.absolutePath }) { item ->
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                formatBytes(item.sizeBytes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.deleteFile(item.file) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete ${item.file.name}")
                        }
                    }
                }
            }
        }

        item(key = "storage_dup_header") {
            SectionHeader("Duplicate files (${summary.duplicateGroups.size} groups)")
        }
        if (summary.duplicateGroups.isEmpty()) {
            item(key = "storage_no_dups") {
                CleanCard {
                    Text(
                        "No SHA-256 duplicate files detected.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(summary.duplicateGroups, key = { it.first().sha256 ?: it.first().file.absolutePath }) { group ->
                CleanCard {
                    Text(
                        "${group.size} identical copies (${formatBytes(group.first().sizeBytes)} each)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    group.forEach { fileItem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                fileItem.file.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = { viewModel.deleteFile(fileItem.file) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete copy")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openAppInfoSettings(context: Context, packageName: String) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

private fun requestUninstall(context: Context, packageName: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}
