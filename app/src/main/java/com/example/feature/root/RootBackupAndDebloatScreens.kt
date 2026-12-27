package com.example.feature.root

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.shizuku.ProtectedAppsGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class RootInstalledApp(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val sourceDir: String,
    val splitDirs: List<String>,
    val isSystem: Boolean,
    val isEnabled: Boolean,
    val isSuspended: Boolean,
    val apkSizeMb: Float,
    val protectedReason: String?
)

private data class RootBackupArchive(
    val filePath: String,
    val fileName: String,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val sizeBytes: Long,
    val modifiedMs: Long
)

private fun resolveRootBackupDir(context: Context): File {
    val publicDir = runCatching {
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "A2Z-DroidHub/RootBackups"
        )
    }.getOrNull()
    if (publicDir != null && (publicDir.exists() || publicDir.mkdirs())) {
        return publicDir
    }
    return (context.getExternalFilesDir("RootBackups") ?: File(context.filesDir, "RootBackups")).apply {
        if (!exists()) mkdirs()
    }
}

private suspend fun loadDeviceApps(context: Context): List<RootInstalledApp> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val protected = ProtectedAppsGuard.getProtectedPackages(context)
    val pkgs = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_DISABLED_COMPONENTS)
        }
    }.getOrDefault(emptyList())

    pkgs.mapNotNull { info ->
        val ai = info.applicationInfo ?: return@mapNotNull null
        val pkg = info.packageName
        val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg)
        val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        val src = ai.sourceDir.orEmpty()
        val splits = ai.splitSourceDirs?.toList().orEmpty()
        val totalBytes = (listOf(src) + splits).filter { it.isNotBlank() }.sumOf { runCatching { File(it).length() }.getOrDefault(0L) }
        val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 || (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val suspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            (ai.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
        } else false

        RootInstalledApp(
            packageName = pkg,
            appName = label,
            versionName = info.versionName ?: "1.0",
            versionCode = verCode,
            sourceDir = src,
            splitDirs = splits,
            isSystem = isSys,
            isEnabled = ai.enabled,
            isSuspended = suspended,
            apkSizeMb = totalBytes / (1024f * 1024f),
            protectedReason = protected[pkg]
        )
    }.sortedBy { it.appName.lowercase() }
}

@Composable
fun RootAppBackupScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var isCheckingRoot by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<RootInstalledApp>>(emptyList()) }
    var archives by remember { mutableStateOf<List<RootBackupArchive>>(emptyList()) }
    var showSystemApps by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingBackupApp by remember { mutableStateOf<RootInstalledApp?>(null) }
    var pendingRestoreArchive by remember { mutableStateOf<RootBackupArchive?>(null) }
    var pendingDeleteArchive by remember { mutableStateOf<RootBackupArchive?>(null) }

    val backupDir = remember { resolveRootBackupDir(context) }

    suspend fun refreshArchives() {
        val list = withContext(Dispatchers.IO) {
            val dirPath = backupDir.absolutePath
            val cmd = "mkdir -p '$dirPath' && ls -1t '$dirPath'/*.tar.gz 2>/dev/null || true"
            val files = if (RootManager.envState.value.isGranted) {
                RootManager.execRoot(cmd).stdout.lines().filter { it.isNotBlank() }.map { File(it.trim()) }
            } else {
                backupDir.listFiles { f -> f.name.endsWith(".tar.gz") }?.sortedByDescending { it.lastModified() } ?: emptyList()
            }
            files.map { f ->
                val base = f.name.removeSuffix(".tar.gz")
                val pkg = base.substringBeforeLast("_v", base)
                val ver = base.substringAfterLast("_v", "?")
                val sizeRes = if (RootManager.envState.value.isGranted) {
                    RootManager.execRoot("wc -c < '${f.absolutePath}' 2>/dev/null || echo 0").stdout.trim().toLongOrNull() ?: f.length()
                } else f.length()
                RootBackupArchive(
                    filePath = f.absolutePath,
                    fileName = f.name,
                    packageName = pkg,
                    appName = apps.firstOrNull { it.packageName == pkg }?.appName ?: pkg,
                    versionName = ver,
                    sizeBytes = sizeRes,
                    modifiedMs = f.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis()
                )
            }
        }
        archives = list
    }

    fun reloadAll() {
        scope.launch {
            isBusy = true
            if (!rootEnv.isGranted) RootManager.refreshRootStatus(context)
            apps = loadDeviceApps(context)
            refreshArchives()
            isBusy = false
        }
    }

    LaunchedEffect(Unit) { reloadAll() }

    var debouncedAppQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedAppQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedAppQuery = q
        }
    }

    val filteredApps = remember(apps, showSystemApps, debouncedAppQuery) {
        val q = debouncedAppQuery
        apps.filter { app ->
            (showSystemApps || !app.isSystem) &&
                (q.isBlank() || app.appName.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

    pendingBackupApp?.let { app ->
        RootDangerConfirmDialog(
            title = "Back Up ${app.appName} (APK + Data)?",
            message = "Archives APK(s) and private /data/data/${app.packageName} into ${backupDir.absolutePath}/${app.packageName}_v${app.versionCode}.tar.gz.",
            confirmLabel = "Create Backup",
            accentColor = ObsidianPalette.CatBattery,
            onConfirm = {
                pendingBackupApp = null
                scope.launch {
                    isBusy = true
                    val safePkg = app.packageName.replace("'", "")
                    val archivePath = "${backupDir.absolutePath}/${safePkg}_v${app.versionCode}.tar.gz"
                    val stageDir = "${context.cacheDir.absolutePath}/rb_stage_${safePkg}"
                    val splitCopyLines = app.splitDirs.mapIndexed { idx, path ->
                        "cp '${path.replace("'", "")}' '$stageDir/apk/split_$idx.apk' 2>/dev/null || true"
                    }.joinToString("\n")
                    val script = """
                        rm -rf '$stageDir' && mkdir -p '$stageDir/apk' '${backupDir.absolutePath}'
                        cp '${app.sourceDir.replace("'", "")}' '$stageDir/apk/base.apk'
                        $splitCopyLines
                        printf "pkg=%s\nname=%s\nver=%s\n" '$safePkg' '${app.appName.replace("'", "")}' '${app.versionName.replace("'", "")}' > '$stageDir/meta.txt'
                        if [ -d '/data/data/$safePkg' ]; then
                          tar --exclude='cache' --exclude='code_cache' -czf '$stageDir/data.tar.gz' -C /data/data '$safePkg' 2>/dev/null || true
                        fi
                        tar -czf '$archivePath' -C '$stageDir' .
                        rm -rf '$stageDir'
                    """.trimIndent()
                    val res = RootManager.execRoot(script)
                    if (res.isSuccess) {
                        onNotify("Backed up ${app.appName} (APK + Data)")
                        refreshArchives()
                        selectedTab = 1
                    } else {
                        onNotify(res.combinedOutput.ifBlank { "Backup failed" })
                    }
                    isBusy = false
                }
            },
            onDismiss = { pendingBackupApp = null }
        )
    }

    pendingRestoreArchive?.let { arc ->
        RootDangerConfirmDialog(
            title = "Restore ${arc.appName} (APK + Data)?",
            message = "Installs archived APK(s), extracts private app data to /data/data/${arc.packageName}, and restores UID ownership + SELinux context.",
            confirmLabel = "Restore Now",
            accentColor = ObsidianPalette.CatRoot,
            onConfirm = {
                pendingRestoreArchive = null
                scope.launch {
                    isBusy = true
                    val safePkg = arc.packageName.replace("'", "")
                    val stageDir = "${context.cacheDir.absolutePath}/rb_restore_${safePkg}"
                    val script = """
                        rm -rf '$stageDir' && mkdir -p '$stageDir'
                        tar -xzf '${arc.filePath.replace("'", "")}' -C '$stageDir'
                        if ls '$stageDir'/apk/split_*.apk >/dev/null 2>&1; then
                          pm install -r '$stageDir'/apk/*.apk
                        elif [ -f '$stageDir/apk/base.apk' ]; then
                          pm install -r '$stageDir/apk/base.apk'
                        fi
                        if [ -f '$stageDir/data.tar.gz' ]; then
                          am force-stop '$safePkg' 2>/dev/null || true
                          UID_GID=${'$'}(stat -c '%u:%g' '/data/data/$safePkg' 2>/dev/null || true)
                          if [ -z "${'$'}UID_GID" ]; then
                            UID_NUM=${'$'}(dumpsys package '$safePkg' | grep -m1 'userId=' | sed 's/.*userId=\([0-9]*\).*/\1/')
                            [ -n "${'$'}UID_NUM" ] && UID_GID="${'$'}UID_NUM:${'$'}UID_NUM"
                          fi
                          tar -xzf '$stageDir/data.tar.gz' -C /data/data
                          if [ -n "${'$'}UID_GID" ]; then
                            chown -R "${'$'}UID_GID" '/data/data/$safePkg'
                          fi
                          restorecon -R '/data/data/$safePkg' 2>/dev/null || true
                        fi
                        rm -rf '$stageDir'
                    """.trimIndent()
                    val res = RootManager.execRoot(script)
                    if (res.isSuccess) {
                        onNotify("Restored ${arc.appName} + data")
                    } else {
                        onNotify(res.combinedOutput.ifBlank { "Restore encountered an issue" })
                    }
                    isBusy = false
                }
            },
            onDismiss = { pendingRestoreArchive = null }
        )
    }

    pendingDeleteArchive?.let { arc ->
        RootDangerConfirmDialog(
            title = "Delete Backup Archive?",
            message = "Delete ${arc.fileName} permanently?",
            confirmLabel = "Delete",
            onConfirm = {
                pendingDeleteArchive = null
                scope.launch {
                    RootManager.execRoot("rm -f '${arc.filePath.replace("'", "")}'")
                    runCatching { File(arc.filePath).delete() }
                    refreshArchives()
                    onNotify("Backup deleted")
                }
            },
            onDismiss = { pendingDeleteArchive = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RootAccessGuardBanner(
            rootEnv = rootEnv,
            isChecking = isCheckingRoot,
            onRecheckRoot = {
                scope.launch {
                    isCheckingRoot = true
                    RootManager.refreshRootStatus(context, forceNewShell = true)
                    isCheckingRoot = false
                }
            },
            onOpenManager = { RootManager.openRootManagerOrLsposed(context) }
        )

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = ObsidianPalette.Surface,
            contentColor = ObsidianPalette.CatRoot
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Backup Apps (${filteredApps.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Saved Archives (${archives.size})") }
            )
        }

        if (selectedTab == 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed apps...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ObsidianPalette.CatRoot,
                        unfocusedBorderColor = ObsidianPalette.BorderStrong,
                        focusedContainerColor = ObsidianPalette.Surface,
                        unfocusedContainerColor = ObsidianPalette.Surface
                    ),
                    modifier = Modifier.weight(1f).testTag("root_backup_search")
                )
                FilterChip(
                    selected = showSystemApps,
                    onClick = { showSystemApps = !showSystemApps },
                    label = { Text("System") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ObsidianPalette.CatRoot.copy(alpha = 0.2f),
                        selectedLabelColor = ObsidianPalette.CatRoot
                    )
                )
            }

            if (isBusy) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = ObsidianPalette.CatRoot)
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredApps, key = { it.packageName }) { app ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.Border)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.appName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${app.packageName} • v${app.versionName} • ${String.format(Locale.US, "%.1f MB", app.apkSizeMb)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (!rootEnv.isGranted) onNotify("Grant root access first") else pendingBackupApp = app
                                },
                                enabled = !isBusy,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = ObsidianPalette.CatBattery.copy(alpha = 0.18f),
                                    contentColor = ObsidianPalette.CatBattery
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("root_backup_btn_${app.packageName}")
                            ) {
                                Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Backup", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                text = "Folder: ${backupDir.absolutePath}",
                style = MaterialTheme.typography.labelSmall,
                color = ObsidianPalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (archives.isEmpty()) {
                CleanEmptyState(
                    icon = Icons.Rounded.Backup,
                    title = "No Root Backups Yet",
                    subtitle = "Select any app in the Backup Apps tab to archive its APK + /data/data folder.",
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(archives, key = { it.filePath }) { arc ->
                        val dateText = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(arc.modifiedMs))
                        val mb = arc.sizeBytes / (1024f * 1024f)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianPalette.Surface,
                            border = BorderStroke(1.dp, ObsidianPalette.Border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(arc.appName, style = MaterialTheme.typography.titleSmall, color = ObsidianPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${arc.packageName} • ${String.format(Locale.US, "%.1f MB", mb)} • $dateText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianPalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { pendingDeleteArchive = arc },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete archive", tint = ObsidianPalette.TextMuted)
                                }
                                Button(
                                    onClick = {
                                        if (!rootEnv.isGranted) onNotify("Grant root access first") else pendingRestoreArchive = arc
                                    },
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianPalette.CatRoot, contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF0E1220) else Color.White),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Restore", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class DebloatFilter(val label: String) {
    ALL("All"),
    SYSTEM("System"),
    USER("User"),
    DISABLED("Disabled")
}

private enum class DebloatActionKind(val label: String) {
    FREEZE("Freeze"),
    ENABLE("Enable"),
    SUSPEND("Suspend"),
    UNSUSPEND("Unsuspend"),
    UNINSTALL("Uninstall (User 0)"),
    RESTORE("1-Tap Restore")
}

@Composable
fun RootDebloaterScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()

    var isCheckingRoot by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<RootInstalledApp>>(emptyList()) }
    var filter by rememberSaveable { mutableStateOf(DebloatFilter.SYSTEM) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingAction by remember { mutableStateOf<Pair<RootInstalledApp, DebloatActionKind>?>(null) }

    fun reload() {
        scope.launch {
            isLoading = true
            if (!rootEnv.isGranted) RootManager.refreshRootStatus(context)
            apps = loadDeviceApps(context)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    var debouncedDebloatQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedDebloatQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedDebloatQuery = q
        }
    }

    val filtered = remember(apps, filter, debouncedDebloatQuery) {
        val q = debouncedDebloatQuery
        apps.filter { app ->
            val matchFilter = when (filter) {
                DebloatFilter.ALL -> true
                DebloatFilter.SYSTEM -> app.isSystem
                DebloatFilter.USER -> !app.isSystem
                DebloatFilter.DISABLED -> !app.isEnabled || app.isSuspended
            }
            matchFilter && (q.isBlank() || app.appName.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

    pendingAction?.let { (app, action) ->
        RootDangerConfirmDialog(
            title = "${action.label}: ${app.appName}?",
            message = when (action) {
                DebloatActionKind.FREEZE -> "Runs 'pm disable-user --user 0 ${app.packageName}'. App stops running until enabled again."
                DebloatActionKind.ENABLE -> "Runs 'pm enable ${app.packageName}'."
                DebloatActionKind.SUSPEND -> "Runs 'pm suspend ${app.packageName}'. App stays visible but paused."
                DebloatActionKind.UNSUSPEND -> "Runs 'pm unsuspend ${app.packageName}'."
                DebloatActionKind.UNINSTALL -> "Runs 'pm uninstall -k --user 0 ${app.packageName}'. System APK stays safe in /system and can be restored anytime."
                DebloatActionKind.RESTORE -> "Runs 'pm install-existing ${app.packageName} && pm enable ${app.packageName}'."
            },
            confirmLabel = action.label,
            accentColor = if (action == DebloatActionKind.RESTORE || action == DebloatActionKind.ENABLE || action == DebloatActionKind.UNSUSPEND) {
                ObsidianPalette.CatBattery
            } else {
                ObsidianPalette.CatRoot
            },
            onConfirm = {
                pendingAction = null
                scope.launch {
                    val safePkg = app.packageName.replace("'", "")
                    val cmd = when (action) {
                        DebloatActionKind.FREEZE -> "pm disable-user --user 0 '$safePkg'"
                        DebloatActionKind.ENABLE -> "pm enable '$safePkg'"
                        DebloatActionKind.SUSPEND -> "pm suspend '$safePkg'"
                        DebloatActionKind.UNSUSPEND -> "pm unsuspend '$safePkg'"
                        DebloatActionKind.UNINSTALL -> "pm uninstall -k --user 0 '$safePkg'"
                        DebloatActionKind.RESTORE -> "pm install-existing '$safePkg' 2>/dev/null || true; pm enable '$safePkg'"
                    }
                    val res = RootManager.execRoot(cmd)
                    if (res.isSuccess) {
                        onNotify("${action.label} succeeded for ${app.appName}")
                        reload()
                    } else {
                        onNotify(res.combinedOutput.ifBlank { "Command failed" })
                    }
                }
            },
            onDismiss = { pendingAction = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RootAccessGuardBanner(
            rootEnv = rootEnv,
            isChecking = isCheckingRoot,
            onRecheckRoot = {
                scope.launch {
                    isCheckingRoot = true
                    RootManager.refreshRootStatus(context, forceNewShell = true)
                    isCheckingRoot = false
                }
            },
            onOpenManager = { RootManager.openRootManagerOrLsposed(context) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search ${apps.size} packages...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ObsidianPalette.CatRoot,
                    unfocusedBorderColor = ObsidianPalette.BorderStrong,
                    focusedContainerColor = ObsidianPalette.Surface,
                    unfocusedContainerColor = ObsidianPalette.Surface
                ),
                modifier = Modifier.weight(1f).testTag("root_debloat_search")
            )
            IconButton(onClick = { reload() }, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh apps", tint = ObsidianPalette.TextPrimary)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DebloatFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ObsidianPalette.CatRoot.copy(alpha = 0.20f),
                        selectedLabelColor = ObsidianPalette.CatRoot
                    )
                )
            }
        }

        if (isLoading) {
            Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = ObsidianPalette.CatRoot)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.Border)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.appName, style = MaterialTheme.typography.titleSmall, color = ObsidianPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = ObsidianPalette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (app.protectedReason != null) {
                                    RootMiniBadge("Protected", ObsidianPalette.CatBattery)
                                } else {
                                    if (!app.isEnabled) RootMiniBadge("Disabled", ObsidianPalette.CatStorage)
                                    if (app.isSuspended) RootMiniBadge("Suspended", ObsidianPalette.CatPro)
                                    if (app.isSystem) RootMiniBadge("System", ObsidianPalette.CatTransfer)
                                }
                            }

                            if (app.protectedReason != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = ObsidianPalette.CatBattery, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "Protected core component (${app.protectedReason}) — modifications blocked for safety.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianPalette.TextMuted
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val freezeKind = if (app.isEnabled) DebloatActionKind.FREEZE else DebloatActionKind.ENABLE
                                    OutlinedButton(
                                        onClick = {
                                            if (!rootEnv.isGranted) onNotify("Grant root access first") else pendingAction = app to freezeKind
                                        },
                                        border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Rounded.AcUnit, contentDescription = null, modifier = Modifier.size(14.dp), tint = ObsidianPalette.CatTransfer)
                                        Spacer(Modifier.width(4.dp))
                                        Text(freezeKind.label, style = MaterialTheme.typography.labelSmall, color = ObsidianPalette.TextPrimary)
                                    }

                                    val suspendKind = if (app.isSuspended) DebloatActionKind.UNSUSPEND else DebloatActionKind.SUSPEND
                                    OutlinedButton(
                                        onClick = {
                                            if (!rootEnv.isGranted) onNotify("Grant root access first") else pendingAction = app to suspendKind
                                        },
                                        border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(suspendKind.label, style = MaterialTheme.typography.labelSmall, color = ObsidianPalette.CatPro)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            if (!rootEnv.isGranted) onNotify("Grant root access first") else pendingAction = app to DebloatActionKind.UNINSTALL
                                        },
                                        border = BorderStroke(1.dp, ObsidianPalette.CatRoot.copy(alpha = 0.5f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(14.dp), tint = ObsidianPalette.CatRoot)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Uninstall", style = MaterialTheme.typography.labelSmall, color = ObsidianPalette.CatRoot)
                                    }

                                    if (!app.isEnabled) {
                                        OutlinedButton(
                                            onClick = {
                                                if (!rootEnv.isGranted) onNotify("Grant root access first") else pendingAction = app to DebloatActionKind.RESTORE
                                            },
                                            border = BorderStroke(1.dp, ObsidianPalette.CatBattery.copy(alpha = 0.5f)),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(14.dp), tint = ObsidianPalette.CatBattery)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Restore", style = MaterialTheme.typography.labelSmall, color = ObsidianPalette.CatBattery)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
