package com.example.feature.shizuku

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes
import com.example.feature.store.PlayProtectBlockedSheet
import com.example.feature.store.ShizukuInstallerHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

data class StagedInstallBundle(
    val displayName: String,
    val archiveFile: File,
    val apkParts: List<File>
)

data class BatchItemResult(
    val name: String,
    val success: Boolean,
    val message: String,
    val logs: List<String>
)

@Composable
fun AdvancedInstallerToolScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shizukuStatus by remember { mutableStateOf(ShizukuManager.refreshStatus(context)) }
    var stagedItems by remember { mutableStateOf<List<StagedInstallBundle>>(emptyList()) }
    var catalogApks by remember { mutableStateOf<List<File>>(emptyList()) }

    var grantAllPermissions by remember { mutableStateOf(false) }
    var replaceKeepData by remember { mutableStateOf(true) }
    var allowDowngrade by remember { mutableStateOf(false) }
    var bypassLowTargetSdk by remember { mutableStateOf(Build.VERSION.SDK_INT >= 34) }
    var currentUserOnly by remember { mutableStateOf(true) }
    var skipInstallScanPro by remember { mutableStateOf(false) }

    var isRunning by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<BatchItemResult>>(emptyList()) }
    var playProtectSheetInfo by remember { mutableStateOf<Pair<String, String?>?>(null) }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        shizukuStatus = ShizukuManager.refreshStatus(context)
        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
            ShizukuManager.requestPermission()
        }
        catalogApks = withContext(Dispatchers.IO) {
            val cacheDir = context.getExternalFilesDir("apks") ?: File(context.cacheDir, "apks")
            cacheDir.listFiles()?.filter {
                it.isFile && (it.name.endsWith(".apk", true) || it.name.endsWith(".apks", true) ||
                    it.name.endsWith(".xapk", true) || it.name.endsWith(".apkm", true))
            }?.sortedByDescending { it.lastModified() }.orEmpty()
        }
    }

    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val unpacked = withContext(Dispatchers.IO) {
                stageUriBundles(context, uris)
            }
            stagedItems = stagedItems + unpacked
        }
    }

    fun runBatchInstall(bundles: List<StagedInstallBundle>) {
        if (bundles.isEmpty()) return
        scope.launch {
            isRunning = true
            val collected = mutableListOf<BatchItemResult>()
            var playProtectDetails: String? = null
            bundles.forEach { bundle ->
                val res = ShizukuInstallerHelper.installWithShizuku(
                    context = context,
                    apkFiles = bundle.apkParts,
                    skipInstallScanPro = skipInstallScanPro,
                    grantAllPermissions = grantAllPermissions,
                    replaceKeepData = replaceKeepData,
                    allowDowngrade = allowDowngrade,
                    bypassLowTargetSdk = bypassLowTargetSdk,
                    currentUserOnly = currentUserOnly
                )
                collected += BatchItemResult(
                    name = bundle.displayName,
                    success = res.success,
                    message = res.message,
                    logs = res.commandLogs
                )
                if (!res.success && res.stillBlockedByPlayProtect) {
                    playProtectDetails = res.commandLogs.lastOrNull() ?: res.message
                }
            }
            results = collected
            isRunning = false
            if (playProtectDetails != null) {
                playProtectSheetInfo = "This phone still blocks the install" to playProtectDetails
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().testTag("advanced_installer_screen")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Advanced Installer", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    SubtleStatusChip("PRO")
                }
                Text(
                    "Batch install .apk, .apks, .xapk & .apkm with Pro flags",
                    style = DsType.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (shizukuStatus != ShizukuStatus.READY) {
                item {
                    DsCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = DsColors.Warning)
                            Text("Authorize Shizuku to run privileged Pro installs.", style = DsType.bodySmall, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = {
                                ShizukuManager.requestPermission()
                                shizukuStatus = ShizukuManager.refreshStatus(context)
                            }) { Text("Authorize") }
                        }
                    }
                }
            }

            item {
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Source files", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { multiPicker.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f).testTag("adv_pick_files_btn")
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Pick APKs / Bundles")
                            }
                            if (stagedItems.isNotEmpty()) {
                                OutlinedButton(onClick = { stagedItems = emptyList() }) {
                                    Text("Clear (${stagedItems.size})")
                                }
                            }
                        }
                        if (catalogApks.isNotEmpty()) {
                            Text("Cached from DroidHub Catalog (${catalogApks.size}):", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            catalogApks.take(5).forEach { apk ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${apk.name} (${formatBytes(apk.length())})", style = DsType.bodySmall, modifier = Modifier.weight(1f))
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            val b = withContext(Dispatchers.IO) { stageFileBundle(context, apk) }
                                            stagedItems = stagedItems + b
                                        }
                                    }) { Text("Queue") }
                                }
                            }
                        }
                    }
                }
            }

            item {
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Pro Install Options", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                        InstallerOptionSwitch("Grant all runtime permissions (-g)", grantAllPermissions) { grantAllPermissions = it }
                        InstallerOptionSwitch("Replace existing and keep data (-r)", replaceKeepData) { replaceKeepData = it }
                        InstallerOptionSwitch("Allow version downgrade (-d)", allowDowngrade) { allowDowngrade = it }
                        InstallerOptionSwitch(
                            "Bypass low target SDK block (Android 14+)",
                            bypassLowTargetSdk,
                            enabled = Build.VERSION.SDK_INT >= 34
                        ) { bypassLowTargetSdk = it }
                        InstallerOptionSwitch("Install for current user only (--user 0)", currentUserOnly) { currentUserOnly = it }
                        InstallerOptionSwitch(
                            "Skip the install scan for this install (Pro)",
                            skipInstallScanPro,
                            subtitle = "Temporarily disables verifier scan and ALWAYS restores exact prior setting right after. Lowers protection for this install."
                        ) { skipInstallScanPro = it }
                    }
                }
            }

            if (stagedItems.isNotEmpty()) {
                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Queued (${stagedItems.size})", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            stagedItems.forEach { item ->
                                Text(
                                    "• ${item.displayName} (${item.apkParts.size} APK part${if (item.apkParts.size == 1) "" else "s"})",
                                    style = DsType.bodySmall
                                )
                            }
                            Button(
                                enabled = !isRunning,
                                onClick = { runBatchInstall(stagedItems) },
                                modifier = Modifier.fillMaxWidth().testTag("adv_install_batch_btn")
                            ) {
                                Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text(if (isRunning) "Installing batch…" else "Install ${stagedItems.size} item(s)")
                            }
                        }
                    }
                }
            }

            if (results.isNotEmpty()) {
                item { DsSectionHeader("Execution Log") }
                itemsIndexed(
                    items = results,
                    key = { idx, item -> "inst_log_${idx}_${item.name}" }
                ) { _, item ->
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.name, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (item.success) "Installed" else "Failed",
                                    style = DsType.labelSmall,
                                    color = if (item.success) DsColors.Success else MaterialTheme.colorScheme.error
                                )
                            }
                            Text(item.message, style = DsType.bodySmall)
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    item.logs.joinToString("\n").ifBlank { "No log output" },
                                    style = DsType.labelSmall,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    playProtectSheetInfo?.let { (title, subtitle) ->
        PlayProtectBlockedSheet(
            title = title,
            subtitle = subtitle,
            onRetry = { runBatchInstall(stagedItems) },
            onDismiss = { playProtectSheetInfo = null }
        )
    }
}

@Composable
private fun InstallerOptionSwitch(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = DsType.bodySmall, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

private fun stageUriBundles(context: Context, uris: List<Uri>): List<StagedInstallBundle> {
    val rootDir = File(context.cacheDir, "adv_installer_${System.currentTimeMillis()}").apply { mkdirs() }
    return uris.mapIndexedNotNull { idx, uri ->
        val name = queryName(context, uri) ?: "package_$idx.apk"
        val dest = File(rootDir, "${idx}_$name")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(dest).use { out -> inp.copyTo(out) }
            }
            dest.exists() && dest.length() > 0L
        }.getOrDefault(false)
        if (!copied) return@mapIndexedNotNull null
        stageFileBundle(context, dest)
    }
}

private fun stageFileBundle(context: Context, file: File): StagedInstallBundle {
    if (file.name.lowercase().endsWith(".apk")) {
        return StagedInstallBundle(file.name, file, listOf(file))
    }
    val unpackDir = File(context.cacheDir, "adv_unpack_${file.nameWithoutExtension}_${System.currentTimeMillis()}").apply { mkdirs() }
    val parts = mutableListOf<File>()
    runCatching {
        ZipInputStream(FileInputStream(file)).use { zis ->
            var e = zis.nextEntry
            var i = 0
            while (e != null) {
                if (!e.isDirectory && e.name.lowercase().endsWith(".apk")) {
                    val out = File(unpackDir, "${i++}_${e.name.substringAfterLast('/')}")
                    FileOutputStream(out).use { fos -> zis.copyTo(fos) }
                    parts += out
                }
                e = zis.nextEntry
            }
        }
    }
    return StagedInstallBundle(file.name, file, parts)
}

private fun queryName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()
