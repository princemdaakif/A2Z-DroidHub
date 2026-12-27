package com.example.feature.root

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.store.DownloadPhase
import com.example.feature.store.DownloadTaskState
import java.util.Locale

@Composable
fun RootModuleHubScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RootModuleHubViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val items by viewModel.items.collectAsStateWithLifecycle()
    val apkDownloads by viewModel.apkDownloads.collectAsStateWithLifecycle()
    val rootEnv by viewModel.rootEnv.collectAsStateWithLifecycle()
    val isCheckingRoot by viewModel.isCheckingRoot.collectAsStateWithLifecycle()
    val isSyncingAll by viewModel.isSyncingAll.collectAsStateWithLifecycle()

    var selectedCategory by rememberSaveable { mutableStateOf(HubToolCategory.ALL) }
    var pendingFlashZip by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingRootInstall by remember { mutableStateOf<HubReleaseItemState?>(null) }

    val filteredItems = remember(items, selectedCategory) {
        if (selectedCategory == HubToolCategory.ALL) items
        else items.filter { it.spec.category == selectedCategory }
    }

    pendingFlashZip?.let { (name, zipPath) ->
        RootDangerConfirmDialog(
            title = "Flash $name Module via Root?",
            message = "Runs your root manager's CLI module installer on '$zipPath'. Reboot afterward to activate.",
            confirmLabel = "Flash Module",
            onConfirm = {
                pendingFlashZip = null
                viewModel.flashModuleZipViaRoot(zipPath, onNotify)
            },
            onDismiss = { pendingFlashZip = null }
        )
    }

    pendingRootInstall?.let { item ->
        RootDangerConfirmDialog(
            title = "Silent Root Install: ${item.spec.name}?",
            message = "Downloads the official GitHub APK and installs it silently using 'su -c pm install -r'.",
            confirmLabel = "Install via Root",
            accentColor = ObsidianPalette.CatBattery,
            onConfirm = {
                pendingRootInstall = null
                viewModel.installApkViaRoot(item, onNotify)
            },
            onDismiss = { pendingRootInstall = null }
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
            onRecheckRoot = viewModel::recheckRoot,
            onOpenManager = {
                if (!RootManager.openRootManagerOrLsposed(context)) {
                    onNotify("No root or LSPosed manager installed")
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HubToolCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ObsidianPalette.CatRoot.copy(alpha = 0.22f),
                            selectedLabelColor = ObsidianPalette.CatRoot
                        ),
                        modifier = Modifier.testTag("root_hub_cat_${cat.name}")
                    )
                }
            }
            IconButton(
                onClick = viewModel::syncAll,
                enabled = !isSyncingAll,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("root_hub_sync_btn")
            ) {
                if (isSyncingAll) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ObsidianPalette.CatRoot)
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Sync GitHub releases", tint = ObsidianPalette.TextPrimary)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectedCategory == HubToolCategory.ALL || selectedCategory == HubToolCategory.XPOSED_LSPOSED) {
                item(key = "vector_lsposed_guide") {
                    VectorLsposedCompatibilityCard(
                        rootEnv = rootEnv,
                        onOpenLsposed = {
                            if (!RootManager.openLsposedManager(context)) {
                                onNotify("Open your LSPosed notification or Magisk/KernelSU module list")
                            }
                        }
                    )
                }
            }

            items(filteredItems, key = { it.spec.id }) { item ->
                val dlState = apkDownloads["roothub_${item.spec.id}"]
                HubReleaseCard(
                    item = item,
                    dlState = dlState,
                    isRootGranted = rootEnv.isGranted,
                    onDownloadOrInstallApk = {
                        if (!viewModel.canRequestPackageInstalls()) {
                            onNotify("Allow 'Install unknown apps' first, then tap Install again")
                            runCatching { context.startActivity(viewModel.createInstallPermissionIntent()) }
                        } else {
                            viewModel.installApk(item)
                        }
                    },
                    onInstallViaRoot = { pendingRootInstall = item },
                    onDownloadZip = { viewModel.downloadModuleZip(item, onNotify) },
                    onFlashZip = { path -> pendingFlashZip = item.spec.name to path },
                    onOpenLsposed = {
                        if (!RootManager.openLsposedManager(context)) {
                            onNotify("Install LSPosed / Vector first, then enable WaEnhancer in Modules")
                        }
                    },
                    onOpenGitHub = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(item.releaseHtmlUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun VectorLsposedCompatibilityCard(
    rootEnv: RootEnvironmentInfo,
    onOpenLsposed: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.CatPro.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Extension, contentDescription = null, tint = ObsidianPalette.CatPro, modifier = Modifier.size(20.dp))
                Text(
                    text = "LSPosed / Vector Compatibility Guide",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.CatPro
                )
                Spacer(Modifier.weight(1f))
                RootMiniBadge(
                    label = if (rootEnv.lsposedInstalled) "Active" else "Not Active",
                    accent = if (rootEnv.lsposedInstalled) ObsidianPalette.CatBattery else ObsidianPalette.CatStorage
                )
            }
            Text(
                text = "1. Enable Zygisk in Magisk (or Zygisk Next / ReZygisk on KernelSU & APatch).\n" +
                    "2. Flash LSPosed (JingMatrix) or Vector Zygisk module ZIP and reboot.\n" +
                    "3. Install WaEnhancer APK below, then enable it inside LSPosed -> Modules -> WhatsApp.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                color = ObsidianPalette.TextSecondary
            )
            if (rootEnv.lsposedInstalled) {
                FilledTonalButton(
                    onClick = onOpenLsposed,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = ObsidianPalette.CatPro.copy(alpha = 0.18f),
                        contentColor = ObsidianPalette.CatPro
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("root_hub_open_lsposed_guide_btn")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open ${rootEnv.lsposedVariant}", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun HubReleaseCard(
    item: HubReleaseItemState,
    dlState: DownloadTaskState?,
    isRootGranted: Boolean,
    onDownloadOrInstallApk: () -> Unit,
    onInstallViaRoot: () -> Unit,
    onDownloadZip: () -> Unit,
    onFlashZip: (String) -> Unit,
    onOpenLsposed: () -> Unit,
    onOpenGitHub: () -> Unit
) {
    val spec = item.spec
    val accent = when (spec.category) {
        HubToolCategory.XPOSED_LSPOSED -> ObsidianPalette.CatPro
        HubToolCategory.ROOT_APPS -> ObsidianPalette.CatBattery
        HubToolCategory.ROOT_MANAGERS -> ObsidianPalette.CatRoot
        HubToolCategory.ALL -> ObsidianPalette.CatRoot
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("root_hub_card_${spec.id}"),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = spec.name,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.5.sp
                            ),
                            color = ObsidianPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        RootMiniBadge(spec.badgeText, accent)
                    }
                    Text(
                        text = "${spec.owner}/${spec.repo} • ${spec.requirementNote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianPalette.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.isInstalled) {
                    RootMiniBadge("Installed v${item.installedVersion ?: "?"}", ObsidianPalette.CatBattery)
                }
            }

            Text(
                text = spec.description,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                color = ObsidianPalette.TextSecondary
            )

            spec.noticeBanner?.let { notice ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianPalette.CatStorage.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ObsidianPalette.CatStorage.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = ObsidianPalette.CatStorage, modifier = Modifier.size(16.dp))
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 15.sp),
                            color = ObsidianPalette.CatStorage
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (item.isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = accent)
                    Text("Checking GitHub release...", style = MaterialTheme.typography.labelSmall, color = ObsidianPalette.TextSecondary)
                } else if (!item.latestVersion.isNullOrBlank()) {
                    RootMiniBadge("Latest: ${item.latestVersion}", ObsidianPalette.CatTransfer)
                    item.selectedAsset?.let { a ->
                        val sizeText = if (a.size > 0) String.format(Locale.US, " • %.1f MB", a.size / (1024f * 1024f)) else ""
                        Text(
                            text = "${a.name}$sizeText",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianPalette.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else if (!item.syncError.isNullOrBlank()) {
                    Text(
                        text = item.syncError,
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianPalette.CatRootWarm,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (dlState != null && (dlState.phase == DownloadPhase.DOWNLOADING || dlState.phase == DownloadPhase.VERIFYING || dlState.phase == DownloadPhase.INSTALLING)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { dlState.progress.coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = ObsidianPalette.ProgressTrack,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = dlState.message ?: "${(dlState.progress * 100).toInt()}% • ${dlState.phase.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianPalette.TextSecondary
                    )
                }
            } else if (dlState != null && dlState.phase == DownloadPhase.ERROR && !dlState.message.isNullOrBlank()) {
                Text(
                    text = dlState.message,
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianPalette.CatRoot
                )
            }

            item.zipDownloadProgress?.let { p ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { p.coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = ObsidianPalette.ProgressTrack,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Downloading ZIP ${(p * 100).toInt()}%...",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianPalette.TextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (spec.preferredAssetKind == HubAssetKind.APK) {
                    Button(
                        onClick = onDownloadOrInstallApk,
                        enabled = item.selectedAsset != null && dlState?.phase != DownloadPhase.DOWNLOADING,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF0E1220) else Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("root_hub_install_${spec.id}")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (item.isInstalled) "Update APK" else "Download & Install",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    if (isRootGranted && item.selectedAsset != null) {
                        FilledTonalButton(
                            onClick = onInstallViaRoot,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ObsidianPalette.CatBattery.copy(alpha = 0.16f),
                                contentColor = ObsidianPalette.CatBattery
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("root_hub_root_install_${spec.id}")
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Root Install", maxLines = 1)
                        }
                    }
                } else {
                    Button(
                        onClick = onDownloadZip,
                        enabled = item.selectedAsset != null && item.zipDownloadProgress == null,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF0E1220) else Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("root_hub_download_zip_${spec.id}")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Download Module ZIP", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }

                    if (isRootGranted && !item.downloadedZipPath.isNullOrBlank()) {
                        FilledTonalButton(
                            onClick = { onFlashZip(item.downloadedZipPath) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ObsidianPalette.CatRoot.copy(alpha = 0.18f),
                                contentColor = ObsidianPalette.CatRoot
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("root_hub_flash_zip_${spec.id}")
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Flash via Root", maxLines = 1)
                        }
                    }
                }

                if (spec.id == "waenhancer") {
                    FilledTonalButton(
                        onClick = onOpenLsposed,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ObsidianPalette.CatPro.copy(alpha = 0.18f),
                            contentColor = ObsidianPalette.CatPro
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("root_hub_waenhancer_lsposed_btn")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open LSPosed to Activate", maxLines = 1)
                    }
                }

                OutlinedButton(
                    onClick = onOpenGitHub,
                    border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("root_hub_github_${spec.id}")
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(15.dp), tint = ObsidianPalette.TextSecondary)
                    Spacer(Modifier.width(4.dp))
                    Text("Releases", color = ObsidianPalette.TextSecondary, maxLines = 1)
                }
            }
        }
    }
}
