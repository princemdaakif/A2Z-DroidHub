package com.example.feature.tools.storage

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

import androidx.compose.material3.ExperimentalMaterial3Api

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StorageCleanerScreen(
    initialTab: Int = 0,
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: StorageCleanerViewModel = hiltViewModel()
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 4)) }
    var showMediaRationale by remember { mutableStateOf(false) }
    var showUsageRationale by remember { mutableStateOf(false) }
    var pendingConfirmItems by remember { mutableStateOf<List<CleanerCandidateItem>?>(null) }

    val mediaPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.runFullScan()
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.onSafFolderGranted(uri)
    }

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        viewModel.onMediaDeleteResult(res.resultCode == android.app.Activity.RESULT_OK)
    }

    LaunchedEffect(ui.pendingMediaDeleteIntent) {
        val pi = ui.pendingMediaDeleteIntent ?: return@LaunchedEffect
        deleteRequestLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
    }

    LaunchedEffect(ui.bannerMessage) {
        val msg = ui.bannerMessage ?: return@LaunchedEffect
        onNotify(msg)
        viewModel.clearBanner()
    }

    val scan = ui.scanResult
    val breakdown = scan.breakdown
    val selectedItems = remember(scan.items, ui.selectedIds) {
        scan.items.filter { it.id in ui.selectedIds && !it.isKeepOneProtected }
    }
    val selectedBytes = remember(selectedItems) {
        selectedItems
            .distinctBy { it.contentUri?.toString() ?: it.filePath ?: it.docUri?.toString() ?: it.id }
            .sumOf { it.sizeBytes }
    }

    val tabs = listOf("Overview", "Media & WhatsApp", "Duplicates & Large", "APKs & Temp", "Apps")

    Column(modifier = modifier.fillMaxSize().testTag("tool_storage_cleaner")) {
        PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label, maxLines = 1) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!scan.hasMediaPermissions) {
                item(key = "perm_media") {
                    DsSurfaceCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Media access needed for full scan", style = DsType.sectionTitle)
                                Text(
                                    "Grant standard photo, video, and audio access to detect large files, duplicates, old screenshots, and WhatsApp media.",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { showMediaRationale = true },
                            modifier = Modifier.fillMaxWidth().testTag("cleaner_grant_media_btn")
                        ) {
                            Text("Review & Grant Media Access")
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    item(key = "ring_card") {
                        StorageRingSummaryCard(
                            breakdown = breakdown,
                            reclaimableBytes = scan.reclaimableBytes,
                            isScanning = ui.isScanning,
                            onRescan = { viewModel.runFullScan() }
                        )
                    }

                    item(key = "breakdown_card") {
                        StorageBreakdownCard(breakdown = breakdown)
                    }

                    item(key = "smart_clean_preview") {
                        DsSurfaceCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Preview & Confirm Clean", style = DsType.sectionTitle)
                                    Text(
                                        "${selectedItems.size} item(s) selected · ${formatBytes(selectedBytes)} to free",
                                        style = DsType.bodySecondary,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                TextButton(onClick = viewModel::selectSmartCleanSafePreset) {
                                    Text("Safe preset")
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("7-day Recycle Bin (MediaStore Trash)", style = DsType.body)
                                        Text(
                                            "Moves deleted shared photos/videos to system Trash for 7 days instead of permanent delete.",
                                            style = DsType.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = ui.useRecycleBinWhenSupported,
                                        onCheckedChange = viewModel::setUseRecycleBin
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    CleanerItemCategory.APP_CACHE,
                                    CleanerItemCategory.OLD_APK,
                                    CleanerItemCategory.JUNK_TEMP,
                                    CleanerItemCategory.EMPTY_FOLDER,
                                    CleanerItemCategory.DUPLICATE
                                ).forEach { cat ->
                                    val catItems = scan.items.filter { it.category == cat && !it.isKeepOneProtected }
                                    val allSel = catItems.isNotEmpty() && catItems.all { it.id in ui.selectedIds }
                                    FilterChip(
                                        selected = allSel,
                                        onClick = { viewModel.selectCategory(cat, !allSel) },
                                        label = { Text("${cat.label} (${catItems.size})") }
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { if (selectedItems.isNotEmpty()) pendingConfirmItems = selectedItems },
                                enabled = selectedItems.isNotEmpty() && !ui.isCleaning,
                                modifier = Modifier.fillMaxWidth().testTag("cleaner_review_clean_btn")
                            ) {
                                Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Clean ${formatBytes(selectedBytes)} (${selectedItems.size} items)")
                            }
                        }
                    }

                    item(key = "schedule_card") {
                        DsSurfaceCard {
                            Text("Weekly scan & Media Age", style = DsType.sectionTitle)
                            Spacer(Modifier.height(6.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Weekly quick-scan notification", style = DsType.body)
                                    Text("Alerts when reclaimable junk exceeds 25 MB.", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = settings.cleanerWeeklyNotifEnabled,
                                    onCheckedChange = viewModel::setWeeklyNotifEnabled
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Flag screenshots & WhatsApp media older than:", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(30, 90, 180).forEach { days ->
                                    FilterChip(
                                        selected = settings.cleanerAgeThresholdDays == days,
                                        onClick = { viewModel.setAgeThresholdDays(days) },
                                        label = { Text("$days days") }
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item(key = "wa_header") {
                        DsSurfaceCard {
                            Text("Screenshots & WhatsApp Media (> ${settings.cleanerAgeThresholdDays} days)", style = DsType.sectionTitle)
                            Text(
                                "Covers Screenshots plus WhatsApp Images, Video, Documents, Voice Notes, and Status.",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(30, 90, 180).forEach { d ->
                                    FilterChip(
                                        selected = settings.cleanerAgeThresholdDays == d,
                                        onClick = { viewModel.setAgeThresholdDays(d) },
                                        label = { Text("${d}d") }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { safFolderLauncher.launch(null) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (ui.linkedFolderUris.isEmpty()) "Link WhatsApp Media Folder (Optional SAF)"
                                    else "${ui.linkedFolderUris.size} folder(s) linked · Add another"
                                )
                            }
                        }
                    }
                    val agedCats = setOf(
                        CleanerItemCategory.OLD_SCREENSHOT,
                        CleanerItemCategory.WHATSAPP_IMAGES,
                        CleanerItemCategory.WHATSAPP_VIDEO,
                        CleanerItemCategory.WHATSAPP_DOCS,
                        CleanerItemCategory.WHATSAPP_VOICE,
                        CleanerItemCategory.WHATSAPP_STATUS
                    )
                    val agedItems = scan.items.filter { it.category in agedCats }
                    if (agedItems.isEmpty()) {
                        item(key = "wa_empty") {
                            CleanEmptyState(
                                Icons.Rounded.AutoDelete,
                                "No old screenshots or WhatsApp files",
                                "No items older than ${settings.cleanerAgeThresholdDays} days were found in accessible folders."
                            )
                        }
                    } else {
                        item(key = "wa_bar") {
                            SelectionActionBar(
                                count = agedItems.count { it.id in ui.selectedIds },
                                bytes = agedItems.filter { it.id in ui.selectedIds }.sumOf { it.sizeBytes },
                                onSelectAll = { agedCats.forEach { viewModel.selectCategory(it, true) } },
                                onClean = { pendingConfirmItems = agedItems.filter { it.id in ui.selectedIds } }
                            )
                        }
                        items(agedItems, key = { it.id }) { item ->
                            CandidateItemCard(
                                item = item,
                                selected = item.id in ui.selectedIds,
                                onToggle = { viewModel.toggleItemSelected(item.id) }
                            )
                        }
                    }
                }

                2 -> {
                    val dupItems = scan.items.filter { it.category == CleanerItemCategory.DUPLICATE }
                    val largeItems = scan.items.filter { it.category == CleanerItemCategory.LARGE_FILE }
                    item(key = "dup_hdr") {
                        DsSectionHeader("Duplicates (${scan.duplicateGroupCount} groups · Keep One locked)")
                    }
                    if (dupItems.isEmpty()) {
                        item(key = "dup_empty") {
                            CleanEmptyState(Icons.Rounded.ContentCopy, "No duplicate media found", "SHA-256 verification found zero exact duplicates.")
                        }
                    } else {
                        item(key = "dup_bar") {
                            SelectionActionBar(
                                count = dupItems.count { it.id in ui.selectedIds && !it.isKeepOneProtected },
                                bytes = dupItems.filter { it.id in ui.selectedIds && !it.isKeepOneProtected }.sumOf { it.sizeBytes },
                                onSelectAll = { viewModel.selectCategory(CleanerItemCategory.DUPLICATE, true) },
                                onClean = { pendingConfirmItems = dupItems.filter { it.id in ui.selectedIds && !it.isKeepOneProtected } }
                            )
                        }
                        items(dupItems, key = { it.id }) { item ->
                            CandidateItemCard(
                                item = item,
                                selected = item.id in ui.selectedIds,
                                onToggle = { viewModel.toggleItemSelected(item.id) }
                            )
                        }
                    }

                    item(key = "large_hdr") {
                        DsSectionHeader("Large files over 50 MB (${largeItems.size})")
                    }
                    if (largeItems.isEmpty()) {
                        item(key = "large_empty") {
                            CleanEmptyState(Icons.Rounded.CheckCircle, "No files over 50 MB", "All shared media files are under 50 MB.")
                        }
                    } else {
                        items(largeItems, key = { it.id }) { item ->
                            CandidateItemCard(
                                item = item,
                                selected = item.id in ui.selectedIds,
                                onToggle = { viewModel.toggleItemSelected(item.id) }
                            )
                        }
                        val chosenLarge = largeItems.filter { it.id in ui.selectedIds }
                        if (chosenLarge.isNotEmpty()) {
                            item(key = "large_clean_btn") {
                                Button(
                                    onClick = { pendingConfirmItems = chosenLarge },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Delete ${chosenLarge.size} large file(s) (${formatBytes(chosenLarge.sumOf { it.sizeBytes })})")
                                }
                            }
                        }
                    }
                }

                3 -> {
                    val junkCats = setOf(
                        CleanerItemCategory.APP_CACHE,
                        CleanerItemCategory.OLD_APK,
                        CleanerItemCategory.JUNK_TEMP,
                        CleanerItemCategory.EMPTY_FOLDER
                    )
                    val junkItems = scan.items.filter { it.category in junkCats }
                    item(key = "junk_bar") {
                        SelectionActionBar(
                            count = junkItems.count { it.id in ui.selectedIds },
                            bytes = junkItems.filter { it.id in ui.selectedIds }.sumOf { it.sizeBytes },
                            onSelectAll = { junkCats.forEach { viewModel.selectCategory(it, true) } },
                            onClean = { pendingConfirmItems = junkItems.filter { it.id in ui.selectedIds } }
                        )
                    }
                    if (junkItems.isEmpty()) {
                        item(key = "junk_empty") {
                            CleanEmptyState(Icons.Rounded.DeleteSweep, "No temp files or APKs found", "App cache, Downloads APKs, logs, and empty folders are clear.")
                        }
                    } else {
                        items(junkItems, key = { it.id }) { item ->
                            CandidateItemCard(
                                item = item,
                                selected = item.id in ui.selectedIds,
                                onToggle = { viewModel.toggleItemSelected(item.id) }
                            )
                        }
                    }
                }

                4 -> {
                    item(key = "apps_hdr") {
                        DsSurfaceCard {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("Installed Apps Storage", style = DsType.sectionTitle)
                                    Text(
                                        if (scan.hasUsageAccess) "Tap Clear Cache to open each app's system storage page."
                                        else "Grant Usage Access to see app cache, data size & last-used date.",
                                        style = DsType.bodySecondary,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = viewModel::refreshApps) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh apps")
                                }
                            }
                            if (!scan.hasUsageAccess) {
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { showUsageRationale = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Grant Usage Access")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = ui.appSortOrder == AppSortOrder.SIZE,
                                    onClick = { viewModel.setAppSortOrder(AppSortOrder.SIZE) },
                                    label = { Text("Sort: Largest") }
                                )
                                FilterChip(
                                    selected = ui.appSortOrder == AppSortOrder.LAST_USED,
                                    onClick = { viewModel.setAppSortOrder(AppSortOrder.LAST_USED) },
                                    label = { Text("Sort: Least used") }
                                )
                                FilterChip(
                                    selected = ui.showSystemApps,
                                    onClick = { viewModel.setShowSystemApps(!ui.showSystemApps) },
                                    label = { Text("System") }
                                )
                            }
                            if (ShizukuManager.isShizukuInstalled(androidx.compose.ui.platform.LocalContext.current) ||
                                ui.shizukuStatus == ShizukuStatus.READY
                            ) {
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = viewModel::trimAllCachesWithShizuku,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    SubtleStatusChip("PRO")
                                    Spacer(Modifier.width(8.dp))
                                    Text("Trim All App Caches via Shizuku")
                                }
                            }
                        }
                    }

                    val filteredApps = ui.apps
                        .filter { ui.showSystemApps || !it.isSystemApp }
                        .let { list ->
                            when (ui.appSortOrder) {
                                AppSortOrder.SIZE -> list.sortedByDescending { it.totalBytes }
                                AppSortOrder.LAST_USED -> list.sortedBy { it.lastUsedMs }
                            }
                        }

                    if (ui.isLoadingApps) {
                        item(key = "apps_loading") {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    } else {
                        items(filteredApps, key = { it.packageName }) { app ->
                            DsSurfaceCard {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(app.appName, style = DsType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val lastStr = if (app.lastUsedMs > 0L) {
                                            "Last used: " + DateFormat.getDateInstance(DateFormat.SHORT).format(Date(app.lastUsedMs))
                                        } else "Last used: Unknown"
                                        Text(
                                            "${formatBytes(app.totalBytes)} · Cache ${formatBytes(app.cacheBytes)} · $lastStr",
                                            style = DsType.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { viewModel.openAppSystemStoragePage(app.packageName) }) {
                                        Text("Clear cache")
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMediaRationale) {
        AlertDialog(
            onDismissRequest = { showMediaRationale = false },
            title = { Text("Allow Media Access?") },
            text = {
                Text("Storage Cleaner reads photo, video, and audio metadata locally on your device to calculate category sizes, find duplicates via SHA-256, and identify old screenshots and WhatsApp files. Nothing leaves your phone, and files are never deleted without your tap.")
            },
            confirmButton = {
                Button(onClick = {
                    showMediaRationale = false
                    mediaPermLauncher.launch(mediaPermissions)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { showMediaRationale = false }) { Text("Not now") }
            }
        )
    }

    if (showUsageRationale) {
        AlertDialog(
            onDismissRequest = { showUsageRationale = false },
            title = { Text("Usage Access Permission") },
            text = {
                Text("Android requires Usage Access so Storage Cleaner can read per-app storage/cache sizes via StorageStatsManager and sort installed apps by last-used date. DroidHub reads these stats strictly on-device.")
            },
            confirmButton = {
                Button(onClick = {
                    showUsageRationale = false
                    viewModel.openUsageAccessSettings()
                }) { Text("Open Usage Settings") }
            },
            dismissButton = {
                TextButton(onClick = { showUsageRationale = false }) { Text("Cancel") }
            }
        )
    }

    val confirmList = pendingConfirmItems
    if (confirmList != null) {
        val totalToFree = confirmList
            .distinctBy { it.contentUri?.toString() ?: it.filePath ?: it.docUri?.toString() ?: it.id }
            .sumOf { it.sizeBytes }
        AlertDialog(
            onDismissRequest = { pendingConfirmItems = null },
            title = { Text("Confirm Clean (${formatBytes(totalToFree)})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("You are about to remove ${confirmList.size} item(s) freeing ${formatBytes(totalToFree)}.")
                    val sharedCount = confirmList.count { it.contentUri != null }
                    if (sharedCount > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Text(
                            if (ui.useRecycleBinWhenSupported) "$sharedCount shared media item(s) will be moved to Android's 7-day Trash via system prompt."
                            else "$sharedCount shared media item(s) will require Android's delete confirmation prompt.",
                            style = DsType.bodySecondary
                        )
                    }
                    confirmList.take(5).forEach { item ->
                        Text("• ${item.name} (${formatBytes(item.sizeBytes)})", style = DsType.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (confirmList.size > 5) {
                        Text("…and ${confirmList.size - 5} more", style = DsType.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val list = confirmList
                    pendingConfirmItems = null
                    viewModel.executeConfirmedClean(list)
                }, modifier = Modifier.testTag("cleaner_confirm_delete_btn")) {
                    Text("Confirm Clean")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmItems = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StorageRingSummaryCard(
    breakdown: StorageBreakdown,
    reclaimableBytes: Long,
    isScanning: Boolean,
    onRescan: () -> Unit
) {
    val usedRatio = if (breakdown.totalBytes > 0L) {
        (breakdown.usedBytes.toFloat() / breakdown.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val animatedSweep by animateFloatAsState(
        targetValue = usedRatio * 360f,
        animationSpec = tween(durationMillis = 700),
        label = "storage_ring"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary

    DsSurfaceCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                    val stroke = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(trackColor, startAngle = -90f, sweepAngle = 360f, useCenter = false, style = stroke)
                    drawArc(primaryColor, startAngle = -90f, sweepAngle = animatedSweep, useCenter = false, style = stroke)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(usedRatio * 100).roundToInt()}%", style = DsType.titleLarge)
                    Text("used", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Internal Storage", style = DsType.sectionTitle)
                Text("Free: ${formatBytes(breakdown.freeBytes)} / ${formatBytes(breakdown.totalBytes)}", style = DsType.bodySecondary)
                Text("Used: ${formatBytes(breakdown.usedBytes)}", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SubtleStatusChip(
                    if (isScanning) "Scanning…" else "Reclaimable: ${formatBytes(reclaimableBytes)}"
                )
            }
            IconButton(onClick = onRescan, enabled = !isScanning) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan storage")
            }
        }
    }
}

@Composable
private fun StorageBreakdownCard(breakdown: StorageBreakdown) {
    val total = breakdown.totalBytes.coerceAtLeast(1L).toFloat()
    val rows = listOf(
        "Images" to breakdown.imagesBytes,
        "Videos" to breakdown.videosBytes,
        "Audio" to breakdown.audioBytes,
        "Documents" to breakdown.documentsBytes,
        "Downloads" to breakdown.downloadsBytes,
        "APKs" to breakdown.apksBytes,
        "Apps" to breakdown.appsBytes
    )
    DsSurfaceCard {
        Text("Category breakdown", style = DsType.sectionTitle)
        Spacer(Modifier.height(8.dp))
        rows.forEach { (label, bytes) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, style = DsType.bodySecondary)
                Text(formatBytes(bytes), style = DsType.mono)
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { (bytes / total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SelectionActionBar(
    count: Int,
    bytes: Long,
    onSelectAll: () -> Unit,
    onClean: () -> Unit
) {
    DsSurfaceCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("$count selected · ${formatBytes(bytes)}", style = DsType.body.copy(fontWeight = FontWeight.SemiBold))
                Text("Explicit confirm required before deletion.", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onSelectAll) { Text("Select all") }
            Button(onClick = onClean, enabled = count > 0) { Text("Clean") }
        }
    }
}

@Composable
private fun CandidateItemCard(
    item: CleanerCandidateItem,
    selected: Boolean,
    onToggle: () -> Unit
) {
    DsSurfaceCard(modifier = Modifier.clickable(onClick = onToggle)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (item.isKeepOneProtected) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = "Protected Keep One copy",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(10.dp).size(20.dp)
                )
            } else {
                Checkbox(checked = selected, onCheckedChange = { onToggle() })
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.name, style = DsType.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (item.isKeepOneProtected) {
                        SubtleStatusChip("Keep one")
                    }
                }
                Text(
                    "${item.category.label} · ${item.pathOrLabel}",
                    style = DsType.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(formatBytes(item.sizeBytes), style = DsType.mono)
        }
    }
}
