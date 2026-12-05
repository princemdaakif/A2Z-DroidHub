package com.example.feature.store

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsStatChip
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    appId: String,
    viewModel: StoreViewModel,
    onBack: () -> Unit,
    onOpenUpdateLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val item = state.findCatalogAppById(appId)

    var menuExpanded by remember { mutableStateOf(false) }
    var expandNotes by rememberSaveable(appId) { mutableStateOf(true) }

    val installPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onReturnedFromInstallPermissionSettings()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onScreenResumed()
    }

    LaunchedEffect(appId) {
        item?.let { viewModel.loadApkAssetsForDetail(it) }
    }

    LaunchedEffect(Unit) {
        viewModel.pendingActivityIntents.collect { intent ->
            runCatching { context.startActivity(intent) }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = item?.entity?.name ?: "App details",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_btn")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    if (item != null) {
                        IconButton(
                            onClick = { viewModel.toggleFavorite(item) },
                            modifier = Modifier.testTag("detail_favorite_btn")
                        ) {
                            Icon(
                                imageVector = if (item.entity.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = if (item.entity.isFavorite) "Remove from favorites" else "Add to favorites",
                                tint = if (item.entity.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                val repoUrl = item.entity.releaseHtmlUrl
                                    ?: "https://github.com/${item.entity.effectiveRepo}"
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "${item.entity.name} — $repoUrl")
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(share, "Share ${item.entity.name}"))
                                }
                            },
                            modifier = Modifier.testTag("detail_share_btn")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share link")
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("detail_more_btn")
                            ) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.cd_more_options))
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                if (!item.entity.latestVersion.isNullOrBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(if (item.isVersionIgnored) "Unignore this version" else "Ignore this version") },
                                        onClick = {
                                            menuExpanded = false
                                            viewModel.ignoreCurrentVersion(item)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(if (item.isMuted) "Unmute updates" else "Mute updates") },
                                    onClick = {
                                        menuExpanded = false
                                        viewModel.toggleMuteUpdates(item)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Check for updates") },
                                    onClick = {
                                        menuExpanded = false
                                        viewModel.checkNow()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Update check log") },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenUpdateLog()
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        if (item == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                CleanEmptyState(
                    icon = Icons.Rounded.Download,
                    title = "App not found",
                    subtitle = "Go back to Apps to refresh the catalog."
                )
            }
            return@Scaffold
        }

        val download = state.downloads[item.entity.id]
        val buildDate = remember(item.entity.releasePublishedAt) {
            VersionComparator.formatBuildDate(item.entity.releasePublishedAt)
        }
        val rankedAssets = state.detailAssetsByAppId[item.entity.id].orEmpty()
        val isLoadingAssets = state.loadingDetailAssetsAppId == item.entity.id

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("app_detail_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Play Store-style Hero Header
            item(key = "detail_hero") {
                CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppBrandAvatar(
                            item = item,
                            size = 64.dp,
                            cornerRadius = 18.dp
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = item.entity.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = item.entity.githubRepo,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = item.entity.packageName,
                                style = DsType.monoLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val statusChipLabel = when (item.status) {
                                    AppInstallStatus.UPDATE_AVAILABLE -> "Update available"
                                    AppInstallStatus.INSTALLED -> "Installed"
                                    AppInstallStatus.NOT_INSTALLED -> "Available"
                                    AppInstallStatus.VERSION_UNKNOWN -> "Version unknown"
                                    AppInstallStatus.SYSTEM_CONFLICT -> "System package"
                                }
                                SubtleStatusChip(statusChipLabel)
                                if (isDevBuildRelease(item)) {
                                    SubtleStatusChip("Dev build")
                                }
                                if (item.isMuted) {
                                    SubtleStatusChip("Muted")
                                } else if (item.isVersionIgnored) {
                                    SubtleStatusChip("Ignored")
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = item.entity.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))

                    // Metric strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DsStatChip(
                            label = "Installed",
                            value = item.installedVersion?.let { VersionComparator.normalize(it) } ?: "None",
                            modifier = Modifier.weight(1f)
                        )
                        DsStatChip(
                            label = "Latest",
                            value = item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—",
                            modifier = Modifier.weight(1f)
                        )
                        DsStatChip(
                            label = "Size",
                            value = if (item.entity.apkSizeBytes > 0L) formatBytes(item.entity.apkSizeBytes) else "—",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // Primary Play Store pill CTA row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when (download?.phase) {
                            DownloadPhase.DOWNLOADING -> {
                                FilledTonalButton(
                                    onClick = { viewModel.pauseDownload(item.entity.id) },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_pause_btn")
                                ) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pause download")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.cancelDownload(item.entity.id) },
                                    shape = CircleShape,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                            DownloadPhase.PAUSED -> {
                                Button(
                                    onClick = { viewModel.installOrUpdate(item) },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_resume_btn")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Resume")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.cancelDownload(item.entity.id) },
                                    shape = CircleShape,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                            else -> {
                                val actionLabel = when (item.status) {
                                    AppInstallStatus.UPDATE_AVAILABLE -> "Update"
                                    AppInstallStatus.INSTALLED -> "Open"
                                    AppInstallStatus.VERSION_UNKNOWN -> "Reinstall latest"
                                    AppInstallStatus.NOT_INSTALLED -> "Install"
                                    AppInstallStatus.SYSTEM_CONFLICT -> "Unavailable"
                                }
                                Button(
                                    onClick = { viewModel.onPrimaryAction(item) },
                                    enabled = item.status != AppInstallStatus.SYSTEM_CONFLICT,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_primary_btn")
                                ) {
                                    Text(actionLabel)
                                }
                                if (item.installedVersion != null && item.status != AppInstallStatus.SYSTEM_CONFLICT) {
                                    OutlinedButton(
                                        onClick = { viewModel.uninstallApp(item.entity.packageName) },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("detail_uninstall_btn")
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Uninstall")
                                    }
                                }
                            }
                        }
                    }

                    StoreDownloadProgressFooter(
                        download = download,
                        onRetry = { viewModel.retryInstall(item.entity.id) },
                        onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(item.entity.id) },
                        onOpenInstallHelp = { viewModel.openInstallHelp(item.entity.id) },
                        onOpenUnknownSources = {
                            runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                        },
                        onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(item.entity.id) }
                    )
                }
            }

            // 2. Installed vs Latest Build Metadata Card
            item(key = "detail_versions") {
                CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Text(
                        text = "Version & build info",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    val installedSummary = if (item.installedVersion != null) {
                        buildString {
                            append("App ${VersionComparator.normalize(item.installedVersion)}")
                            item.installedBuildTag?.takeIf { it.isNotBlank() }?.let {
                                append(" · Build ${VersionComparator.normalize(it)}")
                            }
                            item.installedBuildDate?.takeIf { it.isNotBlank() }?.let {
                                append(" · $it")
                            }
                        }
                    } else {
                        "Not installed on this device"
                    }
                    val remoteSummary = buildString {
                        append("App ${item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—"}")
                        item.entity.remoteBuildTag?.takeIf { it.isNotBlank() }?.let {
                            append(" · Build ${VersionComparator.normalize(it)}")
                        }
                        if (buildDate != null) append(" · $buildDate")
                    }
                    DetailMetadataRow("Installed", installedSummary)
                    DetailMetadataRow("Latest release", remoteSummary)
                    DetailMetadataRow("Release channel", item.entity.channel + if (item.entity.isPrerelease) " (prerelease)" else "")
                    DetailMetadataRow("Source detected", item.entity.versionSourceUsed ?: item.entity.versionSource)
                    item.versionParseReason?.takeIf { it.isNotBlank() }?.let {
                        DetailMetadataRow("Comparison", it)
                    }
                }
            }

            // 3. MicroG Companion / Source Picker Card (for MicroG or YouTube apps)
            if (item.entity.requiresMicroG || item.entity.isMicroG) {
                item(key = "detail_microg") {
                    val combined = state.combinedMicroG
                    CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text(
                            text = "MicroG for patched apps",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = combined.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = combined.selectionMode == "AUTO",
                                onClick = { viewModel.setMicroGSelection("AUTO", combined.selectedId) },
                                label = { Text("Auto") },
                                modifier = Modifier.testTag("detail_microg_auto")
                            )
                            FilterChip(
                                selected = combined.selectionMode == "MANUAL" && combined.selectedId == "revanced-gmscore",
                                onClick = { viewModel.setMicroGSelection("MANUAL", "revanced-gmscore") },
                                label = { Text("ReVanced GmsCore") },
                                modifier = Modifier.testTag("detail_microg_revanced")
                            )
                            FilterChip(
                                selected = combined.selectionMode == "MANUAL" && combined.selectedId == "morphe-microg-re",
                                onClick = { viewModel.setMicroGSelection("MANUAL", "morphe-microg-re") },
                                label = { Text("Morphe MicroG-RE") },
                                modifier = Modifier.testTag("detail_microg_morphe")
                            )
                        }
                    }
                }
            }

            // 4. Release Notes Card
            item(key = "detail_notes") {
                CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("What's new", style = MaterialTheme.typography.titleMedium)
                        Row {
                            item.entity.releaseHtmlUrl?.let { url ->
                                TextButton(onClick = { openUrl(context, url) }) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("GitHub")
                                }
                            }
                            IconButton(onClick = { expandNotes = !expandNotes }) {
                                Icon(
                                    imageVector = if (expandNotes) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (expandNotes) "Collapse release notes" else "Expand release notes"
                                )
                            }
                        }
                    }
                    AnimatedVisibility(visible = expandNotes) {
                        Text(
                            text = item.entity.releaseNotes?.takeIf { it.isNotBlank() }
                                ?: "No changelog published for this release.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            // 5. Compatible Builds / APK Variants Card
            item(key = "detail_builds") {
                CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Available APK builds", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Best ABI build is highlighted automatically",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.loadApkAssetsForDetail(item) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reload builds")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    when {
                        isLoadingAssets -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Loading release assets...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        rankedAssets.isEmpty() -> {
                            val cachedFile = item.entity.apkFileName
                            if (!cachedFile.isNullOrBlank()) {
                                DetailMetadataRow("Selected asset", cachedFile)
                            } else {
                                Text(
                                    text = "Connect to Wi-Fi or tap refresh to load individual ABI builds.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        else -> {
                            rankedAssets.forEachIndexed { idx, asset ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = asset.fileName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (idx == 0) {
                                                SubtleStatusChip("Best match")
                                            }
                                        }
                                        Text(
                                            text = if (asset.sizeBytes > 0L) formatBytes(asset.sizeBytes) else "Unknown size",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    FilledTonalButton(
                                        onClick = { viewModel.installSpecificAsset(item, asset) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("detail_install_asset_$idx")
                                    ) {
                                        Text("Install")
                                    }
                                }
                                if (idx < rankedAssets.lastIndex) {
                                    HorizontalDivider()
                                }
                            }
                        }
                    }
                }
            }

            // 6. Security & Rollback Card
            item(key = "detail_security_rollback") {
                CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text("Verification & older versions", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    DetailMetadataRow(
                        "SHA-256",
                        item.entity.expectedSha256?.let { "${it.take(16)}…${it.takeLast(8)}" }
                            ?: "Verified via GitHub TLS transport"
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { viewModel.openVersionRollback(item) },
                            modifier = Modifier.testTag("detail_rollback_btn")
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Older versions")
                        }
                    }
                }
            }
        }
    }

    // Dialogs shared with StoreScreen
    state.confirmInstallApp?.let { app ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConfirmInstallDialog,
            title = { Text("Install ${app.entity.name}?") },
            text = {
                Text(
                    "Download ${app.entity.latestVersion ?: "latest"} from ${app.entity.githubRepo} and verify SHA-256 checksum when available?"
                )
            },
            confirmButton = {
                Button(onClick = viewModel::confirmPendingCatalogInstall) {
                    Text(if (app.status == AppInstallStatus.UPDATE_AVAILABLE) "Update" else "Install")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissConfirmInstallDialog) { Text("Cancel") }
            }
        )
    }

    if (state.showInstallPermissionDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissInstallPermissionDialog,
            title = { Text("Allow app installs") },
            text = {
                Text("A2Z DroidHub downloads APKs directly from GitHub releases and F-Droid, verifying SHA-256 checksums when published. Please allow installing unknown apps to continue.")
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                }) { Text("Open settings") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissInstallPermissionDialog) { Text("Cancel") }
            }
        )
    }

    state.rollbackApp?.let { app ->
        AlertDialog(
            onDismissRequest = viewModel::dismissRollback,
            title = { Text("Version rollback — ${app.entity.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.isLoadingRollback) {
                        Text("Loading GitHub releases…", style = MaterialTheme.typography.bodyMedium)
                    } else if (state.rollbackOptions.isEmpty()) {
                        Text("No older APK releases available.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        state.rollbackOptions.forEach { opt ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(opt.tag, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        listOfNotNull(opt.publishedAt, formatBytes(opt.sizeBytes)).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(onClick = { viewModel.installRollbackOption(app, opt) }) {
                                    Text("Install")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissRollback) { Text("Close") }
            }
        )
    }

    state.playProtectBlockedAppId?.let { ppAppId ->
        PlayProtectBlockedSheet(
            title = if (state.playProtectStillBlocked) "This phone still blocks the install" else "Play Protect blocked this install",
            subtitle = state.downloads[ppAppId]?.statusDetails,
            onRetry = { viewModel.retryInstall(ppAppId) },
            onDismiss = viewModel::dismissPlayProtectHelp
        )
    }
}

@Composable
private fun DetailMetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun StoreDownloadProgressFooter(
    download: DownloadTaskState?,
    onRetry: () -> Unit,
    onUninstallAndRetry: () -> Unit,
    onOpenInstallHelp: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onOpenConfirmPrompt: () -> Unit
) {
    if (download == null || download.phase == DownloadPhase.IDLE) return

    val stepIndex = when (download.phase) {
        DownloadPhase.DOWNLOADING, DownloadPhase.PAUSED -> 0
        DownloadPhase.VERIFYING -> 1
        DownloadPhase.INSTALLING -> 2
        DownloadPhase.COMPLETED -> 3
        DownloadPhase.ERROR -> 3
        DownloadPhase.IDLE -> -1
    }
    val finalLabel = if (download.phase == DownloadPhase.ERROR) "Failed" else "Done"
    val steps = listOf("Downloading", "Verifying", "Installing", finalLabel)

    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { idx, label ->
            val isCurrent = idx == stepIndex
            val isCompleted = idx < stepIndex || (download.phase == DownloadPhase.COMPLETED && idx == 3)
            val tint = when {
                download.phase == DownloadPhase.ERROR && idx == 3 -> MaterialTheme.colorScheme.error
                isCurrent || isCompleted -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            }
            Text(
                text = if (idx < steps.lastIndex) "$label ·" else label,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }

    when (download.phase) {
        DownloadPhase.DOWNLOADING, DownloadPhase.PAUSED -> {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { download.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        DownloadPhase.VERIFYING, DownloadPhase.INSTALLING -> {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        else -> Unit
    }

    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = download.message ?: "${(download.progress * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = if (download.phase == DownloadPhase.ERROR) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.weight(1f)
        )
        if (download.totalBytes > 0L &&
            (download.phase == DownloadPhase.DOWNLOADING || download.phase == DownloadPhase.PAUSED)
        ) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${formatBytes(download.downloadedBytes)} / ${formatBytes(download.totalBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (download.phase == DownloadPhase.ERROR && !download.statusDetails.isNullOrBlank()) {
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Reason: ${download.statusDetails}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("install_error_detail_${download.appId}")
        )
    }

    if (download.phase == DownloadPhase.INSTALLING && download.confirmIntent != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onOpenConfirmPrompt) {
                Text("Open installer prompt")
            }
        }
    } else if (download.phase == DownloadPhase.ERROR) {
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (download.failureType) {
                InstallFailureType.CONFLICT -> {
                    FilledTonalButton(
                        onClick = onUninstallAndRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Uninstall")
                    }
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
                InstallFailureType.VERSION_DOWNGRADE -> {
                    FilledTonalButton(
                        onClick = onUninstallAndRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Uninstall and install this version")
                    }
                }
                InstallFailureType.TIMEOUT -> {
                    FilledTonalButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Retry")
                    }
                    TextButton(onClick = onOpenInstallHelp) {
                        Text("Open install help")
                    }
                }
                InstallFailureType.PERMISSION_REQUIRED -> {
                    FilledTonalButton(
                        onClick = onOpenUnknownSources,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Open settings")
                    }
                }
                InstallFailureType.PLAY_PROTECT_BLOCKED -> {
                    FilledTonalButton(
                        onClick = onOpenInstallHelp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("play_protect_help_btn")
                    ) {
                        Text("Fix Play Protect block")
                    }
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
                InstallFailureType.CANCELLED,
                InstallFailureType.STORAGE -> {
                    FilledTonalButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Retry")
                    }
                }
                else -> {
                    FilledTonalButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Retry")
                    }
                    TextButton(onClick = onOpenInstallHelp) {
                        Text("Open install help")
                    }
                }
            }
        }
    }
}

internal fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

internal fun isDevBuildRelease(item: StoreAppItem): Boolean {
    if (item.entity.isPrerelease) return true
    val raw = (item.entity.remoteBuildTag ?: item.entity.latestVersion).orEmpty().lowercase()
    return raw.contains("-dev") || raw.contains("-alpha") || raw.contains("-beta") || raw.contains("-rc")
}

internal fun formatLastChecked(epochMs: Long): String {
    if (epochMs <= 0L) return "Never"
    val diffSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86400L -> DateFormat.format("HH:mm", epochMs).toString()
        else -> DateFormat.format("MMM d, HH:mm", epochMs).toString()
    }
}
