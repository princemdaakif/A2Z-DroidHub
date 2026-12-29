package com.example.feature.store

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.R
import com.example.core.ui.CleanEmptyState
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
    val dynamicBundle = state.selectedDynamicDetail?.takeIf { it.item.entity.id == appId }
    val item = state.findCatalogAppById(appId) ?: dynamicBundle?.item
    val isDynamicOnline = dynamicBundle != null
    val isSavedOnline = item != null && item.entity.id in state.savedAppIds

    var menuExpanded by remember { mutableStateOf(false) }
    var expandNotes by rememberSaveable(appId) { mutableStateOf(true) }
    var expandAbout by rememberSaveable(appId) { mutableStateOf(false) }
    var expandVersionsAndVariants by rememberSaveable(appId) { mutableStateOf(false) }
    var viewerScreenshotIndex by rememberSaveable(appId) { mutableIntStateOf(-1) }

    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasPromptedNotifPermOnDownload by rememberSaveable { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
    }

    val installPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onReturnedFromInstallPermissionSettings()
    }

    val triggerDirectInstall: (StoreAppItem) -> Unit = { target ->
        viewModel.onPrimaryAction(target)
    }

    val isDownloadingAny = remember(state.downloads) {
        state.downloads.values.any { it.phase == DownloadPhase.DOWNLOADING }
    }
    LaunchedEffect(isDownloadingAny, state.showInstallPermissionDialog) {
        if (isDownloadingAny &&
            !state.showInstallPermissionDialog &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasNotifPerm &&
            !hasPromptedNotifPermOnDownload
        ) {
            hasPromptedNotifPermOnDownload = true
            runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onScreenResumed()
        hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(appId, item?.entity?.id) {
        viewModel.loadDynamicDetail(appId)
        item?.let {
            viewModel.loadApkAssetsForDetail(it)
            viewModel.loadCatalogScreenshots(it)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.consumeAndLaunchPendingConfirmIntent(context)
            viewModel.pendingActivityIntents.collect { intent ->
                viewModel.launchConfirmIntent(context, intent)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = PlayStoreColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = item?.entity?.name ?: "App details",
                        style = MaterialTheme.typography.titleMedium,
                        color = PlayStoreColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_btn")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = PlayStoreColors.TextPrimary
                        )
                    }
                },
                actions = {
                    if (item != null) {
                        val isStarred = if (isDynamicOnline) isSavedOnline else item.entity.isFavorite
                        IconButton(
                            onClick = {
                                val onlineRes = dynamicBundle?.onlineResult
                                if (onlineRes != null) {
                                    viewModel.toggleSaveOnlineApp(onlineRes)
                                } else {
                                    viewModel.toggleFavorite(item)
                                }
                            },
                            modifier = Modifier.testTag("detail_favorite_btn")
                        ) {
                            Icon(
                                imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = if (isStarred) "Remove from favorites" else "Add to favorites",
                                tint = if (isStarred) PlayStoreColors.PrimaryBlue else PlayStoreColors.TextSecondary
                            )
                        }
                        IconButton(
                            onClick = {
                                val repoUrl = dynamicBundle?.sourceUrl?.takeIf { it.isNotBlank() }
                                    ?: item.entity.releaseHtmlUrl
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
                            Icon(Icons.Rounded.Share, contentDescription = "Share link", tint = PlayStoreColors.TextSecondary)
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("detail_more_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_options),
                                    tint = PlayStoreColors.TextSecondary
                                )
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                if (!isDynamicOnline && !item.entity.latestVersion.isNullOrBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(if (item.isVersionIgnored) "Unignore this version" else "Ignore this version") },
                                        onClick = {
                                            menuExpanded = false
                                            viewModel.ignoreCurrentVersion(item)
                                        }
                                    )
                                }
                                if (!isDynamicOnline) {
                                    DropdownMenuItem(
                                        text = { Text(if (item.isMuted) "Unmute updates" else "Mute updates") },
                                        onClick = {
                                            menuExpanded = false
                                            viewModel.toggleMuteUpdates(item)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Check for updates") },
                                    onClick = {
                                        menuExpanded = false
                                        viewModel.checkNow()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Download & update history") },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenUpdateLog()
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PlayStoreColors.Background)
            )
        },
        snackbarHost = {
            state.snackbarMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PlayStoreColors.SurfaceElevated,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("detail_snackbar_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = PlayStoreColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::dismissSnackbar) {
                            Text("Dismiss", color = PlayStoreColors.PrimaryBlue)
                        }
                    }
                }
            }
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
                if (state.isLoadingDynamicDetail) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = PlayStoreColors.PrimaryBlue)
                        Text(
                            text = "Loading app details...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PlayStoreColors.TextSecondary
                        )
                    }
                } else {
                    CleanEmptyState(
                        icon = Icons.Rounded.Download,
                        title = "App not found",
                        subtitle = "Go back to App Store to refresh the catalog."
                    )
                }
            }
            return@Scaffold
        }

        val downloadFlow = remember(item.entity.id) { viewModel.observeDownload(item.entity.id) }
        val download by downloadFlow.collectAsStateWithLifecycle(initialValue = state.downloads[item.entity.id])
        val buildDate = remember(item.entity.releasePublishedAt) {
            VersionComparator.formatBuildDate(item.entity.releasePublishedAt)
        }
        val categoryLabel = remember(item.entity.id, item.entity.category, dynamicBundle) {
            dynamicBundle?.categories?.firstOrNull()?.takeIf { it.isNotBlank() }
                ?: resolvePlayStoreCategory(item)
        }
        val sourceLabel = dynamicBundle?.sourceLabel ?: when (item.entity.group) {
            AppSource.FDROID.name -> "F-Droid"
            AppSource.IZZYONDROID.name -> "IzzyOnDroid"
            else -> "GitHub"
        }
        val screenshots = remember(dynamicBundle?.screenshots, state.catalogScreenshotsByAppId, item.entity.id) {
            dynamicBundle?.screenshots?.takeIf { it.isNotEmpty() }
                ?: state.catalogScreenshotsByAppId[item.entity.id].orEmpty()
        }
        val packageBetaEnabled = item.entity.packageName in state.storeBetaOptInPackages
        val effectiveAllowBeta = state.storeIncludeBetaDev || packageBetaEnabled
        val cleanedNotes = remember(item.entity.releaseNotes) {
            ReleaseChannelFilter.cleanChangelogText(item.entity.releaseNotes)
        }
        val developerLabel = remember(item.entity.githubRepo, sourceLabel) {
            if (item.entity.githubRepo.contains("/")) {
                item.entity.githubRepo.substringBefore("/")
            } else {
                sourceLabel
            }
        }
        val sourceUrl = dynamicBundle?.sourceUrl?.takeIf { it.isNotBlank() }
            ?: item.entity.releaseHtmlUrl
            ?: if (item.entity.githubRepo.contains("/")) "https://github.com/${item.entity.githubRepo}" else null
        val rankedAssets = state.detailAssetsByAppId[item.entity.id].orEmpty()
        val isLoadingAssets = state.loadingDetailAssetsAppId == item.entity.id

        if (viewerScreenshotIndex >= 0 && screenshots.isNotEmpty()) {
            FullscreenScreenshotViewer(
                screenshots = screenshots,
                initialIndex = viewerScreenshotIndex,
                appName = item.entity.name,
                onDismiss = { viewerScreenshotIndex = -1 }
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(PlayStoreColors.Background)
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .testTag("app_detail_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Play Store App Header (68dp Rounded App Icon, Title, Developer/Source Tag, Verified Badge)
            item(key = "detail_hero") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PlayStoreColors.Surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StoreAnimatedRealIcon(
                                packageName = item.entity.packageName,
                                appName = item.entity.name,
                                downloadState = download,
                                iconUrl = dynamicBundle?.iconUrl,
                                githubRepo = item.entity.githubRepo,
                                size = 76.dp,
                                cornerRadius = 18.dp
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = item.entity.name,
                                    fontSize = 22.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PlayStoreColors.TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(enabled = sourceUrl != null) {
                                            sourceUrl?.let { openUrl(context, it) }
                                        }
                                ) {
                                    Text(
                                        text = developerLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = PlayStoreColors.AccentBlue,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.VerifiedUser,
                                        contentDescription = "Verified source",
                                        tint = PlayStoreColors.AccentEmerald,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (effectiveAllowBeta) PlayStoreColors.AccentAmber.copy(alpha = 0.14f) else PlayStoreColors.AccentEmeraldSoft,
                                        border = BorderStroke(
                                            0.75.dp,
                                            if (effectiveAllowBeta) PlayStoreColors.AccentAmber.copy(alpha = 0.4f) else PlayStoreColors.AccentEmerald.copy(alpha = 0.35f)
                                        )
                                    ) {
                                        Text(
                                            text = if (effectiveAllowBeta) "$sourceLabel • Beta/Dev" else "$sourceLabel • Stable",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (effectiveAllowBeta) PlayStoreColors.AccentAmber else PlayStoreColors.AccentEmerald,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    NeoBrutalistVersionStatusBadge(
                                        status = item.status,
                                        versionText = item.entity.latestVersion ?: item.installedVersion
                                    )
                                }
                            }
                        }

                        // 2. 4-Column Play Store Metrics Strip: Version | Size | License | Source
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = PlayStoreColors.SurfaceHigh.copy(alpha = 0.7f),
                            border = BorderStroke(0.75.dp, PlayStoreColors.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val versionDisplay = item.entity.latestVersion?.let { "v${VersionComparator.normalize(it)}" }
                                    ?: item.installedVersion?.let { "v${VersionComparator.normalize(it)}" }
                                    ?: "Latest"
                                val sizeDisplay = if (item.entity.apkSizeBytes > 0L) {
                                    formatCompactSizeMb(item.entity.apkSizeBytes)
                                } else {
                                    "Auto"
                                }
                                val licenseDisplay = dynamicBundle?.license?.takeIf { it.isNotBlank() }?.take(12) ?: "FOSS"

                                PlayStoreInfoColumn(
                                    value = versionDisplay,
                                    label = if (item.installedVersion != null) "Installed v${VersionComparator.normalize(item.installedVersion)}" else "Version",
                                    modifier = Modifier.weight(1.1f)
                                )
                                Box(Modifier.width(1.dp).height(26.dp).background(PlayStoreColors.Divider))
                                PlayStoreInfoColumn(
                                    value = sizeDisplay,
                                    label = "Size",
                                    modifier = Modifier.weight(0.9f)
                                )
                                Box(Modifier.width(1.dp).height(26.dp).background(PlayStoreColors.Divider))
                                PlayStoreInfoColumn(
                                    value = licenseDisplay,
                                    label = "License",
                                    modifier = Modifier.weight(0.9f)
                                )
                                Box(Modifier.width(1.dp).height(26.dp).background(PlayStoreColors.Divider))
                                PlayStoreInfoColumn(
                                    value = sourceLabel,
                                    label = "Source",
                                    modifier = Modifier.weight(0.9f)
                                )
                            }
                        }

                        // 3. Full-Width Play Store Primary Pill Button (1-Tap Install / Update / Open + Uninstall)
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
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = PlayStoreColors.SurfaceHigh,
                                            contentColor = PlayStoreColors.PrimaryBlue
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("detail_pause_btn")
                                    ) {
                                        Icon(Icons.Rounded.Pause, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Pause")
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.cancelDownload(item.entity.id) },
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, PlayStoreColors.Track),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Cancel", color = PlayStoreColors.PrimaryBlue)
                                    }
                                }
                                DownloadPhase.PAUSED -> {
                                    Button(
                                        onClick = { viewModel.resumeDownload(item.entity.id) },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = PlayStoreColors.PrimaryBlue,
                                            contentColor = PlayStoreColors.OnPrimaryBlue
                                        ),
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
                                        border = BorderStroke(1.dp, PlayStoreColors.Track),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Cancel", color = PlayStoreColors.PrimaryBlue)
                                    }
                                }
                                else -> {
                                    val effectiveInstalled = item.status == AppInstallStatus.INSTALLED ||
                                        download?.phase == DownloadPhase.COMPLETED
                                    val actionLabel = when {
                                        item.status == AppInstallStatus.UPDATE_AVAILABLE && !effectiveInstalled -> "Update"
                                        effectiveInstalled -> "Open"
                                        item.status == AppInstallStatus.VERSION_UNKNOWN -> "Update"
                                        item.status == AppInstallStatus.NOT_INSTALLED -> "Install"
                                        else -> "Unavailable"
                                    }

                                    if (item.installedVersion != null && item.status != AppInstallStatus.SYSTEM_CONFLICT) {
                                        OutlinedButton(
                                            onClick = { viewModel.uninstallApp(item.effectiveInstalledPackageName) },
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, PlayStoreColors.Track),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("detail_uninstall_btn")
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = PlayStoreColors.PrimaryBlue
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Uninstall", color = PlayStoreColors.PrimaryBlue)
                                        }
                                    }

                                    Button(
                                        onClick = { triggerDirectInstall(item) },
                                        enabled = item.status != AppInstallStatus.SYSTEM_CONFLICT,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = PlayStoreColors.PrimaryBlue,
                                            contentColor = PlayStoreColors.OnPrimaryBlue
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("detail_primary_btn")
                                    ) {
                                        Text(
                                            text = actionLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        // 4. Smooth inline progress bar & status while downloading
                        StoreDownloadProgressFooter(
                            download = download,
                            onRetry = { viewModel.retryInstall(item.entity.id) },
                            onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(item.entity.id) },
                            onOpenInstallHelp = { viewModel.openInstallHelp(item.entity.id) },
                            onOpenUnknownSources = {
                                runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                            },
                            onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(item.entity.id, context) }
                        )
                    }
                }
            }

            if (screenshots.isNotEmpty()) {
                item(key = "detail_screenshots") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = PlayStoreColors.Surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Screenshots",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PlayStoreColors.TextPrimary
                                )
                                Text(
                                    text = "Tap to zoom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PlayStoreColors.TextTertiary
                                )
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(
                                    items = screenshots,
                                    key = { idx, shotUrl -> "shot_${idx}_$shotUrl" }
                                ) { idx, shotUrl ->
                                    val shotRequest = remember(shotUrl, context) {
                                        ImageRequest.Builder(context)
                                            .data(shotUrl)
                                            .crossfade(true)
                                            .memoryCachePolicy(CachePolicy.ENABLED)
                                            .diskCachePolicy(CachePolicy.ENABLED)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = shotRequest,
                                        contentDescription = "${item.entity.name} screenshot ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .height(220.dp)
                                            .width(128.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(PlayStoreColors.SurfaceHigh)
                                            .clickable { viewerScreenshotIndex = idx }
                                            .testTag("detail_screenshot_$idx")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. What's new (Release Notes)
            item(key = "detail_notes") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = PlayStoreColors.Surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "What's new",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PlayStoreColors.TextPrimary
                                )
                                if (buildDate != null) {
                                    Text(
                                        text = "Last updated $buildDate",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PlayStoreColors.TextSecondary
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val externalLink = dynamicBundle?.sourceUrl?.takeIf { it.isNotBlank() }
                                    ?: item.entity.releaseHtmlUrl
                                externalLink?.let { url ->
                                    TextButton(onClick = { openUrl(context, url) }) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = PlayStoreColors.PrimaryBlue
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = if (sourceLabel == "GitHub") "GitHub" else "Source",
                                            color = PlayStoreColors.PrimaryBlue
                                        )
                                    }
                                }
                                IconButton(onClick = { expandNotes = !expandNotes }) {
                                    Icon(
                                        imageVector = if (expandNotes) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (expandNotes) "Collapse release notes" else "Expand release notes",
                                        tint = PlayStoreColors.TextSecondary
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(visible = expandNotes) {
                            Text(
                                text = cleanedNotes.ifBlank {
                                    "Verified stable release from $sourceLabel (${item.entity.githubRepo})."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = PlayStoreColors.TextSecondary,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }

            // 3. About this app (Summary + Expandable full description + Category chips)
            item(key = "detail_about") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = PlayStoreColors.Surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandAbout = !expandAbout },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "About this app",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = PlayStoreColors.TextPrimary
                            )
                            Icon(
                                imageVector = if (expandAbout) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (expandAbout) "Show less" else "Show more",
                                tint = PlayStoreColors.TextSecondary
                            )
                        }
                        Text(
                            text = item.entity.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PlayStoreColors.TextSecondary,
                            maxLines = if (expandAbout) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        val tagChips = (dynamicBundle?.categories.orEmpty().ifEmpty { listOf(categoryLabel, "Open Source") })
                            .distinct()
                            .take(4)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            tagChips.forEach { chip ->
                                Surface(
                                    shape = CircleShape,
                                    color = PlayStoreColors.SurfaceHigh,
                                    border = BorderStroke(0.75.dp, PlayStoreColors.Border)
                                ) {
                                    Text(
                                        text = chip,
                                        fontSize = 11.sp,
                                        color = PlayStoreColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. App Info & Controls Card (Exact Package ID, ABI, View Source, Mute, Opt-In Beta/Dev Switch)
            item(key = "detail_info_controls") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = PlayStoreColors.Surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "App Info & Controls",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = PlayStoreColors.TextPrimary
                        )
                        DetailMetadataRow("Package ID", item.entity.packageName)
                        if (item.installedPackageName != null && item.installedPackageName != item.entity.packageName) {
                            DetailMetadataRow("Installed as", item.installedPackageName)
                        }
                        DetailMetadataRow(
                            "Matched ABI",
                            Build.SUPPORTED_ABIS.firstOrNull() ?: "universal"
                        )
                        DetailMetadataRow("Source", "$sourceLabel (${item.entity.githubRepo})")
                        DetailMetadataRow(
                            "Verification",
                            item.entity.expectedSha256?.let { "SHA-256 ${it.take(12)}…${it.takeLast(6)}" }
                                ?: "HTTPS Verified ($sourceLabel)"
                        )
                        sourceUrl?.let { url ->
                            TextButton(
                                onClick = { openUrl(context, url) },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("detail_view_source_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = PlayStoreColors.AccentBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("View Source Code", color = PlayStoreColors.AccentBlue)
                            }
                        }

                        HorizontalDivider(color = PlayStoreColors.Divider)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Include Beta / Nightly / Dev updates",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = PlayStoreColors.TextPrimary
                                )
                                Text(
                                    text = if (state.storeIncludeBetaDev) {
                                        "Enabled globally in Store settings"
                                    } else {
                                        "Off by default — only genuine stable releases are suggested"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PlayStoreColors.TextSecondary
                                )
                            }
                            Switch(
                                checked = packageBetaEnabled,
                                enabled = !state.storeIncludeBetaDev,
                                onCheckedChange = { enabled ->
                                    viewModel.setPackageBetaOptIn(item.entity.packageName, item.entity.name, enabled)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = PlayStoreColors.OnPrimaryBlue,
                                    checkedTrackColor = PlayStoreColors.AccentAmber
                                ),
                                modifier = Modifier.testTag("detail_beta_opt_in_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Mute update notifications",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = PlayStoreColors.TextPrimary
                                )
                                Text(
                                    text = "Hide this app from the Updates tab and alerts",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PlayStoreColors.TextSecondary
                                )
                            }
                            Switch(
                                checked = item.isMuted,
                                onCheckedChange = { viewModel.toggleMuteUpdates(item) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = PlayStoreColors.OnPrimaryBlue,
                                    checkedTrackColor = PlayStoreColors.AccentBlue
                                ),
                                modifier = Modifier.testTag("detail_mute_updates_switch")
                            )
                        }
                    }
                }
            }

            if (item.entity.id == MorpheSettingsPreset.MORPHE_YOUTUBE_APP_ID && item.installedVersion != null) {
                item(key = "detail_morphe_settings") {
                    MorpheYouTubeSettingsPresetCard(
                        isInstalled = true
                    )
                }
            }

            // 4. Collapsible "Versions & Variants" Section (Power-user MicroG variant selector, ABI builds & rollback)
            item(key = "detail_versions_variants") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = PlayStoreColors.Surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { expandVersionsAndVariants = !expandVersionsAndVariants }
                                .testTag("detail_versions_variants_toggle"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Versions & Variants",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PlayStoreColors.TextPrimary
                                )
                                Text(
                                    text = if (item.entity.requiresMicroG || item.entity.isMicroG) {
                                        "MicroG variant selector, ABI assets & older release rollbacks"
                                    } else {
                                        "Individual ABI APK assets & older release rollbacks"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PlayStoreColors.TextSecondary
                                )
                            }
                            IconButton(onClick = { expandVersionsAndVariants = !expandVersionsAndVariants }) {
                                Icon(
                                    imageVector = if (expandVersionsAndVariants) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (expandVersionsAndVariants) "Collapse Versions & Variants" else "Expand Versions & Variants",
                                    tint = PlayStoreColors.PrimaryBlue
                                )
                            }
                        }

                        AnimatedVisibility(visible = expandVersionsAndVariants) {
                            Column(
                                modifier = Modifier.padding(top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // MicroG variant picker for YouTube / MicroG apps
                                if (item.entity.requiresMicroG || item.entity.isMicroG) {
                                    val combined = state.combinedMicroG
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "MicroG companion variant",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PlayStoreColors.TextPrimary
                                        )
                                        Text(
                                            text = combined.reason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = PlayStoreColors.TextSecondary
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val chipColors = FilterChipDefaults.filterChipColors(
                                                containerColor = PlayStoreColors.SurfaceHigh,
                                                labelColor = PlayStoreColors.TextSecondary,
                                                selectedContainerColor = PlayStoreColors.BlueContainer,
                                                selectedLabelColor = PlayStoreColors.OnBlueContainer
                                            )
                                            FilterChip(
                                                selected = combined.selectionMode == "AUTO",
                                                onClick = { viewModel.setMicroGSelection("AUTO", combined.selectedId) },
                                                label = { Text("Auto-match") },
                                                colors = chipColors,
                                                border = null,
                                                modifier = Modifier.testTag("detail_microg_auto")
                                            )
                                            FilterChip(
                                                selected = combined.selectionMode == "MANUAL" && combined.selectedId == MicroGSelector.VANCEDTO_MICROG_ID,
                                                onClick = { viewModel.setMicroGSelection("MANUAL", MicroGSelector.VANCEDTO_MICROG_ID) },
                                                label = { Text("MicroG-RE (v8+)") },
                                                colors = chipColors,
                                                border = null,
                                                modifier = Modifier.testTag("detail_microg_vancedto")
                                            )
                                            FilterChip(
                                                selected = combined.selectionMode == "MANUAL" && combined.selectedId == MicroGSelector.REVANCED_GMSCORE_ID,
                                                onClick = { viewModel.setMicroGSelection("MANUAL", MicroGSelector.REVANCED_GMSCORE_ID) },
                                                label = { Text("MicroG (GmsCore)") },
                                                colors = chipColors,
                                                border = null,
                                                modifier = Modifier.testTag("detail_microg_gmscore")
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = PlayStoreColors.Divider)
                                }

                                // Available ABI APK builds
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Release APK assets (auto-selected by CPU ABI)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PlayStoreColors.TextPrimary
                                    )
                                    IconButton(
                                        onClick = { viewModel.loadApkAssetsForDetail(item) }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Refresh,
                                            contentDescription = "Reload builds",
                                            tint = PlayStoreColors.PrimaryBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                when {
                                    isLoadingAssets -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = PlayStoreColors.PrimaryBlue
                                            )
                                            Text(
                                                "Loading release assets...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = PlayStoreColors.TextSecondary
                                            )
                                        }
                                    }
                                    rankedAssets.isEmpty() -> {
                                        val cachedFile = item.entity.apkFileName
                                        if (!cachedFile.isNullOrBlank()) {
                                            DetailMetadataRow("Default asset", cachedFile)
                                        } else {
                                            Text(
                                                text = "Tap refresh to inspect individual ABI builds.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = PlayStoreColors.TextSecondary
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
                                                            color = PlayStoreColors.TextPrimary,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        if (idx == 0) {
                                                            SubtleStatusChip("Best match")
                                                        }
                                                    }
                                                    Text(
                                                        text = if (asset.sizeBytes > 0L) formatBytes(asset.sizeBytes) else "APK asset",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = PlayStoreColors.TextSecondary
                                                    )
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                FilledTonalButton(
                                                    onClick = { viewModel.installSpecificAsset(item, asset) },
                                                    shape = CircleShape,
                                                    colors = ButtonDefaults.filledTonalButtonColors(
                                                        containerColor = PlayStoreColors.SurfaceHigh,
                                                        contentColor = PlayStoreColors.PrimaryBlue
                                                    ),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                    modifier = Modifier.testTag("detail_install_asset_$idx")
                                                ) {
                                                    Text("Install")
                                                }
                                            }
                                            if (idx < rankedAssets.lastIndex) {
                                                HorizontalDivider(color = PlayStoreColors.Divider)
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = PlayStoreColors.Divider)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "Older releases & rollback",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PlayStoreColors.TextPrimary
                                        )
                                        Text(
                                            text = "Downgrade or install a previous GitHub tag",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PlayStoreColors.TextSecondary
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { viewModel.openVersionRollback(item) },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = PlayStoreColors.SurfaceHigh,
                                            contentColor = PlayStoreColors.PrimaryBlue
                                        ),
                                        modifier = Modifier.testTag("detail_rollback_btn")
                                    ) {
                                        Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Older versions")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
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

    if (state.showMorphePostInstallDialog) {
        MorphePostInstallDialog(
            isInstalled = true,
            onDismiss = viewModel::dismissMorphePostInstallDialog
        )
    }
}

@Composable
private fun PlayStoreInfoColumn(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = PlayStoreColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PlayStoreColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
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
            color = PlayStoreColors.TextSecondary,
            modifier = Modifier.width(120.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = PlayStoreColors.TextPrimary,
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

    val animatedProgress by animateFloatAsState(
        targetValue = download.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "detailProgressBar"
    )

    when (download.phase) {
        DownloadPhase.DOWNLOADING, DownloadPhase.PAUSED -> {
            Spacer(Modifier.height(4.dp))
            if (download.isConnecting || (download.downloadedBytes <= 0L && download.progress <= 0.01f)) {
                LinearProgressIndicator(
                    color = PlayStoreColors.PrimaryBlue,
                    trackColor = PlayStoreColors.Track,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = PlayStoreColors.PrimaryBlue,
                    trackColor = PlayStoreColors.Track,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        DownloadPhase.VERIFYING, DownloadPhase.INSTALLING -> {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                color = PlayStoreColors.PrimaryBlue,
                trackColor = PlayStoreColors.Track,
                modifier = Modifier.fillMaxWidth()
            )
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
            text = formatPlayStoreDownloadSubtitle(download)
                ?: (download.message ?: "${(download.progress * 100).toInt()}%"),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = if (download.phase == DownloadPhase.ERROR) {
                MaterialTheme.colorScheme.error
            } else {
                PlayStoreColors.PrimaryBlue
            },
            modifier = Modifier.weight(1f)
        )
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
                Text("Confirm installation", color = PlayStoreColors.PrimaryBlue)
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
                    val uninstallLabel = download.sharedUserConflictPackage
                        ?.substringAfterLast('.')
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "Uninstall $it" }
                        ?: "Uninstall"
                    FilledTonalButton(
                        onClick = onUninstallAndRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(uninstallLabel)
                    }
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
                InstallFailureType.VERSION_DOWNGRADE -> {
                    FilledTonalButton(
                        onClick = onUninstallAndRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Uninstall & install this version")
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
