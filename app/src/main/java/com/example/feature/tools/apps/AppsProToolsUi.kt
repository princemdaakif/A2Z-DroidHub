package com.example.feature.tools.apps

import android.app.PendingIntent
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubErrorState
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubProgressCard
import com.example.core.ui.DroidHubSearchBar
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubSwitchRow
import com.example.core.ui.DroidHubToolHeaderCard
import com.example.core.ui.DroidHubType
import com.example.core.ui.PermissionRationaleDialog
import com.example.core.ui.SectionHeader
import com.example.core.ui.droidHubTokens
import com.example.data.local.UserSettings
import com.example.feature.home.formatBytes
import com.example.feature.home.formatDurationShort
import com.example.feature.store.InstallResultReceiver
import com.example.feature.tools.InstalledAppRecord
import com.example.feature.tools.ToolsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// -----------------------------------------------------------------------------
// 1. BACKGROUND APP MONITOR (UsageStats + appStandbyBucket)
// -----------------------------------------------------------------------------
private data class BackgroundAppEntry(
    val name: String,
    val packageName: String,
    val foregroundMs: Long,
    val lastUsedMs: Long,
    val standbyBucketLabel: String
)

@Composable
fun BackgroundAppMonitorSection(
    toolsRepository: ToolsRepository,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    var hasPermission by remember { mutableStateOf(toolsRepository.hasUsageStatsPermission()) }
    var showRationale by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<BackgroundAppEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }

    fun refresh() {
        hasPermission = toolsRepository.hasUsageStatsPermission()
        if (!hasPermission) return
        scope.launch {
            isLoading = true
            loadError = null
            runCatching {
                withContext(Dispatchers.IO) {
                    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                        ?: return@withContext emptyList()
                    val pm = context.packageManager
                    val end = System.currentTimeMillis()
                    val start = end - 24L * 3600_000L
                    val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
                    val currentBucket = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        bucketLabel(usm.appStandbyBucket)
                    } else "Standard"
                    stats.groupBy { it.packageName }
                        .mapNotNull { (pkg, list) ->
                            val fg = list.sumOf { it.totalTimeInForeground }
                            val last = list.maxOfOrNull { it.lastTimeUsed } ?: 0L
                            if (fg <= 0L && last <= 0L) return@mapNotNull null
                            val label = runCatching {
                                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                            }.getOrDefault(pkg)
                            val bucket = if (pkg == context.packageName) currentBucket else "Monitored"
                            BackgroundAppEntry(label, pkg, fg, last, bucket)
                        }
                        .sortedByDescending { it.foregroundMs }
                        .take(40)
                }
            }.onSuccess { entries = it }
                .onFailure { loadError = it.localizedMessage ?: "Could not read usage statistics." }
            isLoading = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = toolsRepository.hasUsageStatsPermission()
                val changed = granted != hasPermission
                hasPermission = granted
                if (granted && (changed || entries.isEmpty())) {
                    refresh()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) { refresh() }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_bg_app_monitor"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "bg_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.Refresh,
                title = "Background Monitor",
                description = "See active apps from the last 24 hours and tap any app to open App Info or Force Stop.",
                primaryButtonLabel = if (hasPermission) {
                    if (isLoading) "Refreshing…" else "Refresh activity"
                } else {
                    "Grant Usage Access"
                },
                primaryButtonIcon = if (hasPermission) Icons.Rounded.Refresh else null,
                primaryButtonLoading = isLoading,
                onPrimaryClick = {
                    if (hasPermission) refresh() else showRationale = true
                }
            )
        }

        when {
            !hasPermission -> {
                item(key = "bg_perm_card") {
                    DroidHubCard {
                        Text("Usage Access required", style = DroidHubType.cardTitle, color = t.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Android protects usage stats behind Usage Access. Turn it on so A2Z DroidHub can show foreground usage, last-active times, and standby limits locally.",
                            style = DroidHubType.body,
                            color = t.textSecondary
                        )
                    }
                }
            }
            loadError != null -> {
                item(key = "bg_error") {
                    DroidHubErrorState(
                        message = loadError ?: "Could not read usage statistics.",
                        onRetry = ::refresh
                    )
                }
            }
            isLoading && entries.isEmpty() -> {
                item(key = "bg_loading") {
                    DroidHubProgressCard(
                        title = "Reading 24-hour activity…",
                        subtitle = "Checking app usage and Android standby buckets locally."
                    )
                }
            }
            entries.isEmpty() -> {
                item(key = "bg_empty") {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.Refresh,
                        title = "No recent app activity",
                        description = "Android has not recorded active apps in the last 24 hours yet."
                    )
                }
            }
            else -> {
                item(key = "bg_count") {
                    Text(
                        text = "${entries.size} active apps in the last 24 hours",
                        style = DroidHubType.sectionLabel,
                        color = t.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                items(entries, key = { it.packageName }) { item ->
                    DroidHubCard(onClick = { openAppDetails(context, item.packageName) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = item.name,
                                    style = DroidHubType.itemTitle,
                                    color = t.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Active ${formatDurationShort(item.foregroundMs)} · Last used ${if (item.lastUsedMs > 0) timeFmt.format(Date(item.lastUsedMs)) else "—"}",
                                    style = DroidHubType.caption,
                                    color = t.textSecondary
                                )
                            }
                            Surface(
                                shape = DroidHubShapes.Pill,
                                color = t.accent.copy(alpha = t.iconBoxAlpha)
                            ) {
                                Text(
                                    text = item.standbyBucketLabel,
                                    style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = t.accent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Icon(
                                Icons.Rounded.OpenInNew,
                                contentDescription = "Open App Info",
                                modifier = Modifier.size(18.dp),
                                tint = t.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRationale) {
        DroidHubDialog(
            title = "Usage Access permission",
            onDismissRequest = { showRationale = false },
            confirmLabel = "Open settings",
            onConfirm = {
                showRationale = false
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
            },
            dismissLabel = "Cancel"
        ) {
            Text(
                text = "Android protects app usage statistics behind Usage Access. DroidHub reads these stats strictly on-device to show active background and foreground apps.",
                style = DroidHubType.body,
                color = t.textSecondary
            )
        }
    }
}

private fun bucketLabel(bucket: Int): String = when (bucket) {
    UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "Active"
    UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "Working set"
    UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "Frequent"
    UsageStatsManager.STANDBY_BUCKET_RARE -> "Rare"
    else -> "Restricted"
}

// -----------------------------------------------------------------------------
// 2. APK BACKUP (BASE + SPLIT APKS -> .APK / .APKS + RESTORE)
// -----------------------------------------------------------------------------
@Composable
fun ApkBackupSection(
    apps: List<InstalledAppRecord>,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    val backupDir = remember {
        File(context.getExternalFilesDir("apk_backups") ?: context.filesDir, "saved").apply { mkdirs() }
    }
    var backups by remember { mutableStateOf<List<File>>(emptyList()) }
    var isLoadingBackups by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var debouncedSearch by remember { mutableStateOf("") }
    var busyPkg by remember { mutableStateOf<String?>(null) }
    var restoringName by remember { mutableStateOf<String?>(null) }

    fun reloadBackups() {
        scope.launch {
            isLoadingBackups = true
            loadError = null
            runCatching {
                withContext(Dispatchers.IO) {
                    backupDir.mkdirs()
                    backupDir.listFiles()
                        ?.filter { it.isFile && (it.name.endsWith(".apk") || it.name.endsWith(".apks")) }
                        ?.sortedByDescending { it.lastModified() }
                        .orEmpty()
                }
            }.onSuccess { backups = it }
                .onFailure { loadError = it.localizedMessage ?: "Could not read saved APK backups." }
            isLoadingBackups = false
        }
    }

    LaunchedEffect(Unit) { reloadBackups() }

    LaunchedEffect(search) {
        val q = search.trim()
        if (q.isEmpty()) {
            debouncedSearch = ""
        } else {
            delay(400L)
            debouncedSearch = q
        }
    }

    val userApps = remember(apps, debouncedSearch) {
        val q = debouncedSearch.lowercase()
        apps.filter {
            !it.isSystemApp && (q.isBlank() || it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q))
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_apk_backup"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "bak_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.Backup,
                title = "APK Backup",
                description = "Save base and split APKs locally so you can reinstall your apps anytime.",
                primaryButtonLabel = if (isLoadingBackups) "Refreshing…" else "Refresh backups",
                primaryButtonIcon = Icons.Rounded.Refresh,
                primaryButtonLoading = isLoadingBackups,
                onPrimaryClick = ::reloadBackups
            )
        }

        item(key = "bak_saved_hdr") {
            Text(
                text = "Saved backups (${backups.size})",
                style = DroidHubType.sectionLabel,
                color = t.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        when {
            loadError != null -> {
                item(key = "bak_error") {
                    DroidHubErrorState(
                        message = loadError ?: "Could not load backups.",
                        onRetry = ::reloadBackups
                    )
                }
            }
            isLoadingBackups && backups.isEmpty() -> {
                item(key = "bak_loading") {
                    DroidHubProgressCard(
                        title = "Reading saved backups…",
                        subtitle = "Scanning your local APK backup folder."
                    )
                }
            }
            backups.isEmpty() -> {
                item(key = "bak_none") {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.Backup,
                        title = "No APK backups yet",
                        description = "Back up any app below. Split APKs are saved together as a single .apks file."
                    )
                }
            }
            else -> {
                items(backups, key = { it.absolutePath }) { file ->
                    DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = file.name,
                                    style = DroidHubType.itemTitle,
                                    color = t.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatBytes(file.length()),
                                    style = DroidHubType.caption,
                                    color = t.textSecondary
                                )
                            }
                            DroidHubSecondaryButton(
                                label = if (restoringName == file.name) "Opening…" else "Restore",
                                icon = Icons.Rounded.Restore,
                                enabled = restoringName == null,
                                contentColor = t.accent,
                                onClick = {
                                    scope.launch {
                                        restoringName = file.name
                                        val res = installApkOrBundleFile(context, file)
                                        restoringName = null
                                        onNotify(res.getOrElse { "Restore failed: ${it.localizedMessage}" })
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        item(key = "bak_apps_hdr") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Installed user apps (${userApps.size})",
                    style = DroidHubType.sectionLabel,
                    color = t.textSecondary,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                )
                DroidHubSearchBar(
                    query = search,
                    onQueryChange = { search = it },
                    placeholder = "Search apps to back up",
                    testTag = "apk_backup_search"
                )
            }
        }

        if (userApps.isEmpty()) {
            item(key = "bak_apps_empty") {
                DroidHubEmptyState(
                    icon = Icons.Rounded.Search,
                    title = "No matching apps",
                    description = if (apps.isEmpty()) "App list is still loading." else "Try a different search word.",
                    actionLabel = if (search.isNotEmpty()) "Clear search" else null,
                    onAction = if (search.isNotEmpty()) ({ search = "" }) else null
                )
            }
        } else {
            items(userApps, key = { it.packageName }) { app ->
                DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = app.name,
                                style = DroidHubType.itemTitle,
                                color = t.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "v${app.versionName} · ${formatBytes(app.apkSizeBytes)}",
                                style = DroidHubType.caption,
                                color = t.textSecondary
                            )
                        }
                        DroidHubSecondaryButton(
                            label = if (busyPkg == app.packageName) "Saving…" else "Back up",
                            icon = Icons.Rounded.Backup,
                            enabled = busyPkg == null,
                            contentColor = t.accent,
                            onClick = {
                                scope.launch {
                                    busyPkg = app.packageName
                                    val result = withContext(Dispatchers.IO) { backupAppWithSplits(context, app, backupDir) }
                                    busyPkg = null
                                    reloadBackups()
                                    result.onSuccess { f -> onNotify("Backed up ${app.name} -> ${f.name}") }
                                        .onFailure { e -> onNotify("Backup failed: ${e.localizedMessage}") }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun backupAppWithSplits(context: Context, app: InstalledAppRecord, backupDir: File): Result<File> = runCatching {
    val appInfo = context.packageManager.getApplicationInfo(app.packageName, 0)
    val baseApk = File(appInfo.sourceDir)
    val splits = appInfo.splitSourceDirs?.map { File(it) }?.filter { it.exists() }.orEmpty()
    val safeName = "${app.name}_${app.versionName}".replace(Regex("[^a-zA-Z0-9._-]"), "_")
    if (splits.isEmpty()) {
        val dest = File(backupDir, "$safeName.apk")
        baseApk.copyTo(dest, overwrite = true)
        dest
    } else {
        val dest = File(backupDir, "$safeName.apks")
        ZipOutputStream(FileOutputStream(dest)).use { zos ->
            (listOf(baseApk) + splits).forEach { part ->
                zos.putNextEntry(ZipEntry(part.name))
                FileInputStream(part).use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        dest
    }
}

// -----------------------------------------------------------------------------
// 3. LOCAL APK / SPLIT APK (.apk, .apks, .xapk) INSTALLER
// -----------------------------------------------------------------------------
@Composable
fun SplitApkInstallerSection(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    var selectedName by remember { mutableStateOf<String?>(null) }
    var stagedFile by remember { mutableStateOf<File?>(null) }
    var innerApkNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var isInstalling by remember { mutableStateOf(false) }
    var isStaging by remember { mutableStateOf(false) }
    var stageError by remember { mutableStateOf<String?>(null) }
    var showInstallPermDialog by remember { mutableStateOf(false) }
    var skipScanPro by remember { mutableStateOf(false) }
    var showPlayProtectSheet by remember { mutableStateOf(false) }
    var playProtectStillBlocked by remember { mutableStateOf(false) }
    var playProtectSubtitle by remember { mutableStateOf<String?>(null) }
    var runInstallTrigger by remember { mutableStateOf<(() -> Unit)?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isStaging = true
            stageError = null
            runCatching {
                withContext(Dispatchers.IO) {
                    val displayName = resolveDisplayName(context, uri) ?: "package.apk"
                    val stagingDir = File(context.cacheDir, "split_installer").apply {
                        deleteRecursively()
                        mkdirs()
                    }
                    val target = File(stagingDir, displayName)
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: error("Could not read the selected file.")
                    stream.use { inp ->
                        FileOutputStream(target).use { out -> inp.copyTo(out) }
                    }
                    val discovered = if (displayName.lowercase().endsWith(".apk")) {
                        listOf(displayName)
                    } else {
                        val found = mutableListOf<String>()
                        ZipInputStream(FileInputStream(target)).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory && entry.name.lowercase().endsWith(".apk")) {
                                    found += entry.name.substringAfterLast('/')
                                }
                                entry = zis.nextEntry
                            }
                        }
                        found
                    }
                    Triple(displayName, target, discovered)
                }
            }.onSuccess { (name, file, parts) ->
                selectedName = name
                stagedFile = file
                innerApkNames = parts
                if (parts.isEmpty()) {
                    stageError = "No APK files were found inside $name."
                }
            }.onFailure { err ->
                stageError = err.localizedMessage ?: "Failed to open the selected archive."
            }
            isStaging = false
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_split_installer"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "split_pick_card") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.FolderOpen,
                title = "APK / Split Installer",
                description = "Install local .apk, .apks, and .xapk app bundles using Android's installer.",
                primaryButtonLabel = if (isStaging) "Reading file…" else "Choose .apk / .apks / .xapk",
                primaryButtonIcon = Icons.Rounded.FolderOpen,
                primaryButtonLoading = isStaging,
                primaryButtonTestTag = "pick_split_apk_btn",
                onPrimaryClick = { picker.launch(arrayOf("*/*")) }
            )
        }

        stageError?.let { err ->
            item(key = "split_stage_error") {
                DroidHubErrorState(
                    title = "Could not load file",
                    message = err,
                    retryLabel = "Pick another file",
                    onRetry = { picker.launch(arrayOf("*/*")) }
                )
            }
        }

        val file = stagedFile
        if (file == null && !isStaging && stageError == null) {
            item(key = "split_empty") {
                DroidHubEmptyState(
                    icon = Icons.Rounded.InstallMobile,
                    title = "No bundle selected",
                    description = "Pick an .apk, .apks, or .xapk file from storage to preview and install it."
                )
            }
        } else if (file != null) {
            item(key = "split_staged") {
                DroidHubCard {
                    Text(
                        text = selectedName ?: file.name,
                        style = DroidHubType.cardTitle,
                        color = t.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${formatBytes(file.length())} · ${innerApkNames.size} APK part(s)",
                        style = DroidHubType.caption,
                        color = t.textSecondary
                    )
                    if (innerApkNames.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        innerApkNames.take(8).forEach { part ->
                            Text(
                                text = "• $part",
                                style = DroidHubType.caption,
                                color = t.textSecondary
                            )
                        }
                        if (innerApkNames.size > 8) {
                            Text(
                                text = "• +${innerApkNames.size - 8} more parts",
                                style = DroidHubType.caption,
                                color = t.textMuted
                            )
                        }
                    }
                    var rowInstallStatus by remember(file.absolutePath) { mutableStateOf<String?>(null) }
                    LaunchedEffect(file.absolutePath) {
                        com.example.feature.store.StandaloneInstallEventBus.events.collect { ev ->
                            rowInstallStatus = if (ev.success) ev.detail else "Install error: ${ev.detail}"
                            if (!ev.success && ev.isPlayProtectBlocked) {
                                playProtectStillBlocked = false
                                playProtectSubtitle = ev.detail
                                showPlayProtectSheet = true
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    DroidHubSwitchRow(
                        title = "Skip the install scan (Pro)",
                        subtitle = "Uses Shizuku to pause the install verifier only for this install, then restores it. Lowers protection briefly.",
                        checked = skipScanPro,
                        switchTestTag = "split_skip_scan_pro_switch",
                        onCheckedChange = { enable ->
                            if (enable && com.example.feature.shizuku.ShizukuManager.refreshStatus(context) != com.example.feature.shizuku.ShizukuStatus.READY) {
                                com.example.feature.shizuku.ShizukuManager.requestPermission()
                            }
                            skipScanPro = enable
                        }
                    )

                    val doInstall = {
                        scope.launch {
                            isInstalling = true
                            rowInstallStatus = null
                            if (skipScanPro) {
                                val parts = withContext(Dispatchers.IO) {
                                    val dir = File(context.cacheDir, "shizuku_bundle_${System.currentTimeMillis()}").apply { mkdirs() }
                                    if (file.name.lowercase().endsWith(".apk")) {
                                        listOf(file)
                                    } else {
                                        val out = mutableListOf<File>()
                                        runCatching {
                                            ZipInputStream(FileInputStream(file)).use { zis ->
                                                var e = zis.nextEntry
                                                var idx = 0
                                                while (e != null) {
                                                    if (!e.isDirectory && e.name.lowercase().endsWith(".apk")) {
                                                        val f = File(dir, "part_${idx++}.apk")
                                                        FileOutputStream(f).use { fos -> zis.copyTo(fos) }
                                                        out += f
                                                    }
                                                    e = zis.nextEntry
                                                }
                                            }
                                        }
                                        out
                                    }
                                }
                                val res = com.example.feature.store.ShizukuInstallerHelper.installWithShizuku(
                                    context = context,
                                    apkFiles = parts,
                                    skipInstallScanPro = true
                                )
                                isInstalling = false
                                rowInstallStatus = res.message
                                onNotify(res.message)
                                if (!res.success && res.stillBlockedByPlayProtect) {
                                    playProtectStillBlocked = true
                                    playProtectSubtitle = res.commandLogs.lastOrNull()
                                    showPlayProtectSheet = true
                                }
                            } else {
                                val res = installApkOrBundleFile(context, file)
                                isInstalling = false
                                val msg = res.getOrElse { "Install failed: ${it.message ?: it.javaClass.simpleName}" }
                                rowInstallStatus = msg
                                onNotify(msg)
                            }
                        }
                    }
                    runInstallTrigger = { doInstall() }

                    Spacer(Modifier.height(14.dp))
                    DroidHubPrimaryButton(
                        label = if (isInstalling) "Installing…" else "Install bundle",
                        icon = Icons.Rounded.InstallMobile,
                        loading = isInstalling,
                        enabled = innerApkNames.isNotEmpty(),
                        onClick = {
                            if (!skipScanPro && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                                showInstallPermDialog = true
                            } else {
                                doInstall()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("commit_split_apk_btn")
                    )

                    rowInstallStatus?.let { statusLine ->
                        Spacer(Modifier.height(10.dp))
                        val isError = statusLine.contains("error", ignoreCase = true) ||
                            statusLine.contains("failed", ignoreCase = true) ||
                            statusLine.contains("block", ignoreCase = true)
                        Text(
                            text = statusLine,
                            style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium),
                            color = if (isError) t.error else t.accent,
                            modifier = Modifier.testTag("split_apk_install_status")
                        )
                        if (isError && com.example.feature.store.PlayProtectHelper.isPlayProtectBlocked(null, statusLine)) {
                            Spacer(Modifier.height(8.dp))
                            DroidHubSecondaryButton(
                                label = "Play Protect help",
                                onClick = {
                                    playProtectStillBlocked = statusLine.contains("still blocks", ignoreCase = true)
                                    playProtectSubtitle = statusLine
                                    showPlayProtectSheet = true
                                },
                                modifier = Modifier.testTag("split_open_play_protect_help_btn")
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPlayProtectSheet) {
        com.example.feature.store.PlayProtectBlockedSheet(
            title = if (playProtectStillBlocked) "This phone still blocks the install" else "Play Protect blocked this install",
            subtitle = playProtectSubtitle,
            onRetry = { runInstallTrigger?.invoke() },
            onDismiss = { showPlayProtectSheet = false }
        )
    }

    if (showInstallPermDialog) {
        DroidHubDialog(
            title = "Allow app installs",
            onDismissRequest = { showInstallPermDialog = false },
            confirmLabel = "Open permission",
            onConfirm = {
                showInstallPermDialog = false
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                            .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
            },
            dismissLabel = "Cancel"
        ) {
            Text(
                text = "Android requires permission for A2Z DroidHub to hand local APK/APKS/XAPK bundles to the system installer.",
                style = DroidHubType.body,
                color = t.textSecondary
            )
        }
    }
}

fun installApkFileBlockingSession(context: Context, file: File): Result<String> = runCatching {
    val unpackDir = File(context.cacheDir, "pkg_session_${System.currentTimeMillis()}").apply { mkdirs() }
    try {
        val apkParts = mutableListOf<File>()
        if (file.name.lowercase().endsWith(".apk")) {
            apkParts += file
        } else {
            ZipInputStream(FileInputStream(file)).use { zis ->
                var entry = zis.nextEntry
                var index = 0
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.lowercase().endsWith(".apk")) {
                        val outFile = File(unpackDir, "split_${index++}_${entry.name.substringAfterLast('/')}")
                        FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        apkParts += outFile
                    }
                    entry = zis.nextEntry
                }
            }
        }
        require(apkParts.isNotEmpty()) { "No APK files found inside selected archive." }

        val installer = context.packageManager.packageInstaller
        val totalSize = apkParts.sumOf { it.length() }.coerceAtLeast(1L)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(totalSize)
            setAppLabel(file.nameWithoutExtension)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
            }
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            apkParts.forEachIndexed { idx, part ->
                session.openWrite("part_$idx.apk", 0, part.length()).use { out ->
                    FileInputStream(part).use { inp -> inp.copyTo(out) }
                    session.fsync(out)
                }
            }
            val intent = Intent(context, InstallResultReceiver::class.java).apply {
                action = InstallResultReceiver.ACTION_INSTALL_RESULT
                setPackage(context.packageName)
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pi = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pi.intentSender)
        } catch (t: Throwable) {
            runCatching { installer.abandonSession(sessionId) }
            throw t
        } finally {
            session.close()
        }
        "Installer session started (${apkParts.size} APK part${if (apkParts.size == 1) "" else "s"})"
    } finally {
        runCatching { unpackDir.deleteRecursively() }
    }
}

suspend fun installApkOrBundleFile(context: Context, file: File): Result<String> = withContext(Dispatchers.IO) {
    installApkFileBlockingSession(context, file)
}

// -----------------------------------------------------------------------------
// 4. APP LOCK WITH FINGERPRINT (BiometricPrompt) + PIN FALLBACK
// -----------------------------------------------------------------------------
@Composable
fun AppLockSection(
    apps: List<InstalledAppRecord>,
    settings: UserSettings,
    toolsRepository: ToolsRepository,
    onUpdateConfig: (enabled: Boolean?, pin: String?, delaySeconds: Int?, lockedPackages: Set<String>?) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pinDraft by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var biometricVerified by remember { mutableStateOf(false) }
    var showUsageRationale by remember { mutableStateOf(false) }
    var showOverlayRationale by remember { mutableStateOf(false) }

    val canBiometric = remember(context) {
        val bm = BiometricManager.from(context)
        bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    val userApps = remember(apps, search) {
        val q = search.trim().lowercase()
        apps.filter {
            it.packageName != context.packageName &&
                !it.isSystemApp &&
                (q.isBlank() || it.name.lowercase().contains(q))
        }
    }

    fun launchBiometricPrompt() {
        val activity = context.findFragmentActivity()
        if (activity == null) {
            onNotify("Biometric prompt requires an active window.")
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    biometricVerified = true
                    onNotify("Biometric authentication verified")
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onNotify(errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Verify App Lock")
            .setSubtitle("Use fingerprint or device credential")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_app_lock"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "applock_master") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("App Lock protection", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${settings.lockedPackages.size} apps locked · Uses Usage Access + Overlay locally",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.appLockEnabled,
                        onCheckedChange = { enable ->
                            if (enable) {
                                when {
                                    settings.appLockPin.isBlank() -> onNotify("Set a 4-6 digit fallback PIN first.")
                                    !toolsRepository.hasUsageStatsPermission() -> showUsageRationale = true
                                    !Settings.canDrawOverlays(context) -> showOverlayRationale = true
                                    else -> {
                                        onUpdateConfig(true, null, null, null)
                                        AppLockService.start(context)
                                    }
                                }
                            } else {
                                onUpdateConfig(false, null, null, null)
                                AppLockService.stop(context)
                            }
                        },
                        modifier = Modifier.testTag("applock_enable_switch")
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = pinDraft,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinDraft = it },
                        label = {
                            Text(
                                if (settings.appLockPin.isNotBlank()) "Change PIN (active · PBKDF2 hashed)"
                                else "Fallback PIN (4–6 digits)"
                            )
                        },
                        placeholder = { if (settings.appLockPin.isNotBlank()) Text("••••") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        enabled = pinDraft.length >= 4,
                        onClick = {
                            onUpdateConfig(null, pinDraft, null, null)
                            pinDraft = ""
                            onNotify("Fallback PIN hashed & saved")
                        }
                    ) {
                        Text("Save PIN")
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Re-lock delay", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.appLockDelaySeconds == 0,
                        onClick = { onUpdateConfig(null, null, 0, null) },
                        label = { Text("Immediately") }
                    )
                    FilterChip(
                        selected = settings.appLockDelaySeconds == 30,
                        onClick = { onUpdateConfig(null, null, 30, null) },
                        label = { Text("After 30 seconds") }
                    )
                }

                if (canBiometric) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = ::launchBiometricPrompt,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (biometricVerified) "Biometric verified ✓" else "Test fingerprint / biometric unlock")
                    }
                }
            }
        }

        item(key = "applock_picker_hdr") {
            SectionHeader("Choose apps to lock")
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Filter apps") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (userApps.isEmpty()) {
            item(key = "applock_empty") {
                CleanEmptyState(Icons.Rounded.Lock, "No apps listed", "No matching user apps found.")
            }
        } else {
            items(userApps, key = { it.packageName }) { app ->
                val locked = app.packageName in settings.lockedPackages
                CleanCard(onClick = {
                    val next = if (locked) settings.lockedPackages - app.packageName else settings.lockedPackages + app.packageName
                    onUpdateConfig(null, null, null, next)
                }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Checkbox(
                            checked = locked,
                            onCheckedChange = { checked ->
                                val next = if (checked) settings.lockedPackages + app.packageName else settings.lockedPackages - app.packageName
                                onUpdateConfig(null, null, null, next)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showUsageRationale) {
        PermissionRationaleDialog(
            title = "Usage Access needed",
            message = "App Lock uses Android Usage Access locally to detect when a locked app opens.",
            confirmLabel = "Open settings",
            onConfirm = {
                showUsageRationale = false
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                }
            },
            onDismiss = { showUsageRationale = false }
        )
    }

    if (showOverlayRationale) {
        PermissionRationaleDialog(
            title = "Appear on top needed",
            message = "App Lock displays the PIN unlock screen over locked apps using the 'Appear on top' permission.",
            confirmLabel = "Open permission",
            onConfirm = {
                showOverlayRationale = false
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
            },
            onDismiss = { showOverlayRationale = false }
        )
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is FragmentActivity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun openAppDetails(context: Context, packageName: String) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()
