package com.example.feature.tools.multiboot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalDroidHubColors

@Composable
fun MultibootMyIsosContent(
    state: MultibootUiState,
    primaryBg: Color,
    primaryFg: Color,
    onAddIsoClick: () -> Unit,
    onGetIsoClick: () -> Unit,
    onDeleteIso: (IsoEntry) -> Unit,
    onEjectClick: () -> Unit,
    onCancelOperation: () -> Unit,
    onRefresh: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val drive = state.drive
    val freeText = if (drive != null && drive.totalIsoBytes > 0L) {
        "${formatStorageSize(drive.freeIsoBytes)} free of ${formatStorageSize(drive.totalIsoBytes)}"
    } else if (drive != null) {
        formatStorageSize(drive.totalBytes)
    } else {
        "Connect your USB drive"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DriveHeroCard(
                title = drive?.displayName ?: "USB Drive",
                subtitle = when {
                    state.isEjected -> "Safe to unplug"
                    drive?.isVentoyInstalled == true -> "Ready to boot"
                    else -> "Not set up yet"
                },
                showProgress = drive != null && drive.totalIsoBytes > 0L,
                progressFraction = drive?.isoUsageFraction ?: 0f,
                footerText = freeText
            )
            Spacer(Modifier.height(6.dp))
        }

        if (state.activeOperation != null) {
            item {
                ActiveOperationCard(operation = state.activeOperation, onCancel = onCancelOperation)
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "ISO files (${state.isoFiles.size})",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                TextButton(
                    onClick = onGetIsoClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("multiboot_open_get_iso_link")
                ) {
                    Text(
                        text = "Get ISO",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.navSelected
                    )
                }
            }
        }

        if (state.isoFiles.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Album,
                            contentDescription = null,
                            tint = palette.navSelected,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No ISO files yet",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap + Add ISO to copy a file from your phone or download an official Linux ISO.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        } else {
            items(state.isoFiles, key = { it.fileName }) { entry ->
                IsoFileRowCard(
                    entry = entry,
                    onDelete = { onDeleteIso(entry) }
                )
            }
        }

        item {
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onAddIsoClick,
                enabled = state.activeOperation == null && !state.isEjected && drive?.isVentoyInstalled == true,
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryBg, contentColor = primaryFg),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("multiboot_add_iso_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Add ISO",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            Spacer(Modifier.height(4.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(
                    onClick = if (state.isEjected) onRefresh else onEjectClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("multiboot_eject_button")
                ) {
                    Text(
                        text = if (state.isEjected) "Reconnect USB" else "Eject safely",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = palette.navSelected
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun IsoFileRowCard(
    entry: IsoEntry,
    onDelete: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("multiboot_iso_row_${entry.fileName}"),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(palette.navSelected.copy(alpha = if (palette.isDark) 0.16f else 0.11f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = stringResource(R.string.cd_multiboot_iso_disc),
                    tint = palette.navSelected,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.displayTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${entry.fileName}, ${formatBinarySize(entry.sizeBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
            Box {
                IconButton(
                    onClick = { expanded = true },
                    modifier = Modifier.testTag("multiboot_iso_menu_${entry.fileName}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = palette.textSecondary
                    )
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Delete from USB") },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                        onClick = {
                            expanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun MultibootGetIsoContent(
    state: MultibootUiState,
    onCategorySelected: (IsoCategory) -> Unit,
    onRefreshReleases: () -> Unit,
    onOpenMicrosoftPage: (String) -> Unit,
    onGetLinuxIso: (IsoCatalogItem) -> Unit,
    onAddMyIso: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val filtered = remember(state.catalog, state.selectedCategory) {
        if (state.selectedCategory == IsoCategory.ALL) state.catalog
        else state.catalog.filter { it.category == state.selectedCategory }
    }
    val regularItems = filtered.filter { it.actionKind != IsoActionKind.ADD_MY_ISO_ONLY }
    val legacyItem = filtered.firstOrNull { it.actionKind == IsoActionKind.ADD_MY_ISO_ONLY }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IsoCategory.entries.forEach { cat ->
                    val selected = cat == state.selectedCategory
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onCategorySelected(cat) }
                            .testTag("multiboot_filter_${cat.name.lowercase()}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) palette.activeChipBg else palette.surface,
                        border = if (selected) null else BorderStroke(1.dp, palette.border)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cat.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) palette.activeChipText else palette.textPrimary
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onRefreshReleases,
                    modifier = Modifier.testTag("multiboot_refresh_releases")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh official versions",
                        tint = palette.textSecondary
                    )
                }
            }
        }

        items(regularItems, key = { it.id }) { item ->
            CatalogIsoRowCard(
                item = item,
                onAction = {
                    when (item.actionKind) {
                        IsoActionKind.MICROSOFT_PAGE -> onOpenMicrosoftPage(item.officialPageUrl)
                        IsoActionKind.DIRECT_OFFICIAL -> onGetLinuxIso(item)
                        IsoActionKind.ADD_MY_ISO_ONLY -> onAddMyIso()
                    }
                }
            )
        }

        if (legacyItem != null) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = legacyItem.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = legacyItem.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onAddMyIso)
                                .testTag("multiboot_add_legacy_iso_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = palette.surfaceElevated,
                            border = BorderStroke(1.dp, palette.borderStrong)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Add my ISO",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = palette.navSelected
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun CatalogIsoRowCard(
    item: IsoCatalogItem,
    onAction: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val buttonLabel = when (item.actionKind) {
        IsoActionKind.MICROSOFT_PAGE -> "Open"
        IsoActionKind.ADD_MY_ISO_ONLY -> "Add"
        IsoActionKind.DIRECT_OFFICIAL -> when (item.downloadPhase) {
            DownloadPhase.IDLE -> "Get"
            DownloadPhase.FETCHING_INFO -> "Checking"
            DownloadPhase.DOWNLOADING -> "Pause"
            DownloadPhase.PAUSED -> "Resume"
            DownloadPhase.VERIFYING -> "Check"
            DownloadPhase.READY_TO_COPY -> "Copy"
            DownloadPhase.COPYING_TO_USB -> "Copying"
            DownloadPhase.COMPLETED -> "Done"
            DownloadPhase.FAILED -> "Retry"
        }
    }
    val warnTint = if (palette.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("multiboot_catalog_${item.id}"),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(palette.navSelected.copy(alpha = if (palette.isDark) 0.16f else 0.11f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.badgeLetter,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.navSelected
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.statusMessage ?: item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.isSupportEnded) warnTint else palette.textSecondary
                    )
                }
                Spacer(Modifier.width(8.dp))
                val busy = item.isLoadingRelease ||
                    item.downloadPhase == DownloadPhase.FETCHING_INFO ||
                    item.downloadPhase == DownloadPhase.VERIFYING ||
                    item.downloadPhase == DownloadPhase.COPYING_TO_USB
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !busy, onClick = onAction)
                        .testTag("multiboot_catalog_action_${item.id}"),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = palette.navSelected
                            )
                        } else {
                            Text(
                                text = buttonLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textPrimary
                            )
                        }
                    }
                }
            }

            if (item.downloadPhase == DownloadPhase.DOWNLOADING || item.downloadPhase == DownloadPhase.PAUSED) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { item.downloadProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = palette.navSelected,
                    trackColor = palette.progressTrack
                )
            }
        }
    }
}
