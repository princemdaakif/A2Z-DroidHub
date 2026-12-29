package com.example.feature.store

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GetApp
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WifiOff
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsEmptyState
import com.example.core.ui.DsErrorState
import com.example.core.ui.DsSkeletonList
import com.example.core.ui.RememberAdaptiveLayoutSpec
import com.example.core.ui.SubtleShimmerBox
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.ui.theme.SyncModalSystemBars
import kotlinx.coroutines.flow.Flow

internal enum class PlayStoreMainTab(val id: String, val label: String) {
    FOR_YOU("For you", "For you"),
    TOP_CHARTS("Top charts", "Top charts"),
    CATEGORIES("Categories", "Categories"),
    UPDATES("Updates", "Updates")
}

private data class PlayStoreCategoryInfo(
    val name: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color
)

private val PLAY_STORE_CATEGORIES = listOf(
    PlayStoreCategoryInfo(
        name = "Browsers",
        subtitle = "Fast, private browsing",
        icon = Icons.Rounded.Language,
        accent = Color(0xFFF59E0B)
    ),
    PlayStoreCategoryInfo(
        name = "Media & Video",
        subtitle = "Video, streaming & players",
        icon = Icons.Rounded.VideoLibrary,
        accent = Color(0xFFFB7185)
    ),
    PlayStoreCategoryInfo(
        name = "Privacy & Security",
        subtitle = "Vaults, 2FA & privacy",
        icon = Icons.Rounded.Security,
        accent = Color(0xFF60A5FA)
    ),
    PlayStoreCategoryInfo(
        name = "Tools & Utilities",
        subtitle = "FOSS clients & utilities",
        icon = Icons.Rounded.Build,
        accent = Color(0xFF34D399)
    ),
    PlayStoreCategoryInfo(
        name = "Messaging",
        subtitle = "Private chat & SMS",
        icon = Icons.Rounded.NotificationsActive,
        accent = Color(0xFF38BDF8)
    ),
    PlayStoreCategoryInfo(
        name = "Reading",
        subtitle = "News, RSS & eBooks",
        icon = Icons.Rounded.Explore,
        accent = Color(0xFFA78BFA)
    ),
    PlayStoreCategoryInfo(
        name = "System & Core",
        subtitle = "MicroG & frameworks",
        icon = Icons.Rounded.Memory,
        accent = Color(0xFF2DD4BF)
    ),
    PlayStoreCategoryInfo(
        name = "Social & Media",
        subtitle = "Patched social clients",
        icon = Icons.Rounded.Apps,
        accent = Color(0xFFF472B6)
    ),
    PlayStoreCategoryInfo(
        name = "Games",
        subtitle = "Open-source games",
        icon = Icons.Rounded.Apps,
        accent = Color(0xFFE879F9)
    )
)

internal fun resolvePlayStoreCategory(item: StoreAppItem): String {
    val raw = item.entity.category.trim()
    val id = item.entity.id.lowercase()
    return when {
        raw.equals("Media & Video", ignoreCase = true) -> "Media & Video"
        raw.equals("Music & Audio", ignoreCase = true) -> "Music & Audio"
        raw.equals("Social & Media", ignoreCase = true) -> "Social & Media"
        raw.equals("Privacy & Security", ignoreCase = true) -> "Privacy & Security"
        raw.equals("Tools & Utilities", ignoreCase = true) -> "Tools & Utilities"
        raw.equals("System & Core", ignoreCase = true) -> "System & Core"
        raw.equals("Browsers", ignoreCase = true) -> "Browsers"
        raw.equals("Messaging", ignoreCase = true) || id.contains("telegram") || id.contains("signal") || id.contains("discord") || id.contains("messenger") -> "Messaging"
        raw.equals("Reading", ignoreCase = true) || id.contains("mihon") || id.contains("reader") || id.contains("rss") -> "Reading"
        raw.equals("Games", ignoreCase = true) || raw.contains("game", ignoreCase = true) -> "Games"
        id.contains("music") -> "Music & Audio"
        item.entity.isMicroG || item.entity.group == "MICROG" || id.contains("microg") || id.contains("gmscore") -> "System & Core"
        id == "brave" || id == "vancedto-firefox" -> "Browsers"
        raw.equals("YOUTUBE", ignoreCase = true) || raw.equals("MEDIA", ignoreCase = true) -> "Media & Video"
        raw.equals("PRIVACY", ignoreCase = true) -> "Privacy & Security"
        else -> "Tools & Utilities"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoreScreen(
    viewModel: StoreViewModel,
    focusUpdates: Boolean = false,
    showBackButton: Boolean = true,
    onBack: () -> Unit = {},
    onOpenAppDetail: (String) -> Unit = {},
    onOpenUpdateLog: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()

    var selectedTab by rememberSaveable {
        mutableStateOf(if (focusUpdates) PlayStoreMainTab.UPDATES else PlayStoreMainTab.FOR_YOU)
    }
    var topChartsFilter by rememberSaveable { mutableStateOf("Top open source") }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedDownloaderCategory by rememberSaveable { mutableStateOf(AppDownloaderCategory.ALL) }
    var vancedManagerFilter by rememberSaveable { mutableStateOf("All") }
    var updatesFilter by rememberSaveable { mutableStateOf("Updates") }
    var showStoreSettingsDialog by rememberSaveable { mutableStateOf(false) }

    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasPromptedNotifPermOnDownload by rememberSaveable { mutableStateOf(false) }
    var isNotifBlocked by remember { mutableStateOf(isNotificationsBlockedOrMuted(context)) }
    var isOnline by remember { mutableStateOf(isDeviceOnline(context)) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var topMenuExpanded by remember { mutableStateOf(false) }
    var showDownloadsQueueSheet by rememberSaveable { mutableStateOf(false) }
    var adaptiveGridColumns by remember { mutableIntStateOf(2) }
    var rankedVisibleLimit by rememberSaveable(topChartsFilter) { mutableIntStateOf(30) }
    var updatesVisibleLimit by rememberSaveable(updatesFilter) { mutableIntStateOf(30) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
        isNotifBlocked = isNotificationsBlockedOrMuted(context)
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        isNotifBlocked = isNotificationsBlockedOrMuted(context)
    }

    val installPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onReturnedFromInstallPermissionSettings()
    }

    // Never launch POST_NOTIFICATIONS simultaneously with install actions — it pauses the Activity
    // and can swallow the unknown-sources dialog or PackageInstaller confirmation prompt.
    val startDirectInstall: (StoreAppItem) -> Unit = { item ->
        viewModel.onPrimaryAction(item)
    }

    val startOnlineDirectInstall: (OnlineSearchAppResult) -> Unit = { onlineApp ->
        viewModel.installOnlineApp(onlineApp)
    }

    val hasActiveDownload = remember(state.downloads) {
        state.downloads.values.any { it.phase == DownloadPhase.DOWNLOADING }
    }
    LaunchedEffect(hasActiveDownload, state.showInstallPermissionDialog) {
        if (hasActiveDownload &&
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
        isNotifBlocked = isNotificationsBlockedOrMuted(context)
        isOnline = isDeviceOnline(context)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        viewModel.ensureNotificationChannel()
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Deliver any confirmation intent that arrived while the Activity was paused/transitioning
            viewModel.consumeAndLaunchPendingConfirmIntent(context)
            viewModel.pendingActivityIntents.collect { intent ->
                viewModel.launchConfirmIntent(context, intent)
            }
        }
    }

    LaunchedEffect(focusUpdates) {
        if (focusUpdates) {
            selectedTab = PlayStoreMainTab.UPDATES
        }
    }

    val isSearchActive = state.searchQuery.trim().isNotEmpty()
    val isOnlineQueryActive = state.searchQuery.trim().length >= 2

    // Unified catalog list (all apps including YouTube, YouTube Music, MicroG, Bitwarden, Droid-ify, etc.)
    val unifiedApps = remember(state.allCatalogItems, state.searchQuery) {
        val q = state.searchQuery.trim()
        if (q.isEmpty()) {
            state.allCatalogItems
        } else {
            state.allCatalogItems.filter { item ->
                item.entity.name.contains(q, ignoreCase = true) ||
                    item.entity.description.contains(q, ignoreCase = true) ||
                    item.entity.packageName.contains(q, ignoreCase = true) ||
                    item.entity.githubRepo.contains(q, ignoreCase = true) ||
                    resolvePlayStoreCategory(item).contains(q, ignoreCase = true)
            }
        }
    }

    val filteredCatalog = remember(unifiedApps, selectedDownloaderCategory) {
        if (selectedDownloaderCategory == AppDownloaderCategory.ALL) emptyList()
        else unifiedApps.filter { matchesAppDownloaderCategory(it, selectedDownloaderCategory) }
    }
    val filteredOnline = remember(state.fossDiscoveryApps, selectedDownloaderCategory) {
        if (selectedDownloaderCategory == AppDownloaderCategory.ALL) emptyList()
        else state.fossDiscoveryApps.filter { matchesOnlineAppDownloaderCategory(it, selectedDownloaderCategory) }
    }
    val vancedToApps = remember(unifiedApps) {
        val vancedToOrder = listOf(
            "vancedto-manager-plus",
            "vancedto-microg-re",
            "revanced-gmscore",
            "morphe-youtube",
            "morphe-youtube-music",
            "revanced-youtube",
            "revanced-youtube-music",
            "anddea-youtube",
            "anddea-youtube-music",
            "reseam-youtube",
            "reseam-youtube-music",
            "vancedto-smarttube",
            "morphe-reddit",
            "reseam-instagram-clone",
            "piko-instagram",
            "reseam-threads",
            "vancedto-twitter",
            "vancedto-tiktok",
            "reseam-twitch",
            "reseam-messenger",
            "vancedto-google-photos",
            "vancedto-discord",
            "vancedto-maps",
            "vancedto-solid-explorer",
            "vancedto-firefox"
        )
        unifiedApps
            .filter {
                it.entity.githubRepo.equals("vancedto/vanced.to", ignoreCase = true) ||
                    it.entity.isMicroG ||
                    it.entity.group.equals("MICROG", ignoreCase = true)
            }
            .sortedBy { item ->
                val idx = vancedToOrder.indexOf(item.entity.id)
                if (idx >= 0) idx else 999
            }
    }
    val filteredVancedApps = remember(vancedToApps, vancedManagerFilter) {
        when (vancedManagerFilter) {
            "MicroG" -> vancedToApps.filter {
                it.entity.isMicroG || it.entity.group.equals("MICROG", ignoreCase = true) ||
                    it.entity.id == "vancedto-manager-plus"
            }
            "YouTube & TV" -> vancedToApps.filter {
                val id = it.entity.id.lowercase()
                id.contains("youtube") || id.contains("smarttube") || id.contains("twitch")
            }
            "Social" -> vancedToApps.filter {
                val cat = it.entity.category
                cat.equals("Social & Media", ignoreCase = true) ||
                    cat.equals("Messaging", ignoreCase = true)
            }
            "Tools" -> vancedToApps.filter {
                val cat = it.entity.category
                it.entity.id == "vancedto-manager-plus" ||
                    it.entity.id == "vancedto-google-photos" ||
                    cat.equals("Tools & Utilities", ignoreCase = true) ||
                    cat.equals("Browsers", ignoreCase = true)
            }
            else -> vancedToApps
        }
    }
    val openSourceApps = remember(unifiedApps) {
        unifiedApps.filterNot {
            it.entity.githubRepo.equals("vancedto/vanced.to", ignoreCase = true) ||
                it.entity.isMicroG ||
                it.entity.group.equals("MICROG", ignoreCase = true)
        }
    }
    val essentialShelf = remember(openSourceApps) {
        val priorityIds = listOf(
            "brave", "bitwarden", "aegis", "droidify", "obtainium",
            "newpipe", "vlc", "seal", "termux", "fdroid", "libretube", "telegram-foss"
        )
        val pickedEssentials = priorityIds.mapNotNull { id -> openSourceApps.firstOrNull { it.entity.id == id } }
        (pickedEssentials + openSourceApps).distinctBy { it.entity.id }.take(12)
    }
    val browsersPrivacyShelf = remember(openSourceApps) {
        openSourceApps.filter {
            val cat = resolvePlayStoreCategory(it)
            cat == "Browsers" || cat == "Privacy & Security" || cat == "Messaging"
        }
    }
    val mediaShelf = remember(openSourceApps) {
        openSourceApps.filter {
            val cat = resolvePlayStoreCategory(it)
            cat == "Media & Video" || cat == "Music & Audio"
        }
    }
    val toolsShelf = remember(openSourceApps) {
        openSourceApps.filter {
            val cat = resolvePlayStoreCategory(it)
            cat == "Tools & Utilities" || cat == "System & Core"
        }
    }
    val rankedList = remember(unifiedApps, topChartsFilter) {
        when (topChartsFilter) {
            "Trending" -> unifiedApps.sortedByDescending { it.entity.releasePublishedAt.orEmpty() }
            "Installed" -> unifiedApps.filter {
                it.installedVersion != null && it.status != AppInstallStatus.SYSTEM_CONFLICT
            }
            else -> unifiedApps.sortedWith(
                compareByDescending<StoreAppItem> { it.entity.featured }
                    .thenByDescending { it.installedVersion != null }
                    .thenBy { it.entity.name.lowercase() }
            )
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = PlayStoreColors.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            PlayStoreTopChrome(
                query = state.searchQuery,
                onQueryChange = viewModel::onQueryChange,
                isSyncing = state.isSyncing,
                selectedTab = selectedTab,
                totalUpdatesCount = state.totalUpdatesCount,
                activeDownloadQueueCount = state.activeDownloadQueueCount,
                topMenuExpanded = topMenuExpanded,
                onTopMenuExpandedChange = { topMenuExpanded = it },
                showBackButton = showBackButton,
                onBack = onBack,
                onCheckNow = { viewModel.checkNow() },
                onOpenDownloadsQueue = { showDownloadsQueueSheet = true },
                onOpenUpdateLog = onOpenUpdateLog,
                onOpenStoreSettings = { showStoreSettingsDialog = true },
                onSelectTab = { tab ->
                    selectedTab = tab
                    if (tab != PlayStoreMainTab.CATEGORIES) {
                        selectedCategoryName = null
                    }
                    viewModel.selectFilter(if (tab == PlayStoreMainTab.UPDATES) "Updates" else "All")
                }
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
                        .testTag("store_snackbar_banner")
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
        RememberAdaptiveLayoutSpec { layoutSpec ->
            SideEffect {
                val targetCols = layoutSpec.gridColumns.coerceAtLeast(2)
                if (adaptiveGridColumns != targetCols) {
                    adaptiveGridColumns = targetCols
                }
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(PlayStoreColors.Background)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .then(if (showBackButton) Modifier.imePadding() else Modifier)
                .testTag("apps_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isOnline || state.syncError != null) {
                item(key = "store_connectivity_error_banner") {
                    StoreOfflineOrErrorBanner(
                        isOffline = !isOnline,
                        errorMessage = state.syncError,
                        isSyncing = state.isSyncing,
                        onRetry = {
                            isOnline = isDeviceOnline(context)
                            viewModel.checkNow()
                        }
                    )
                }
            }

            // If user is typing a search query, show unified catalog matches + live GitHub/F-Droid results
            if (isSearchActive) {
                if (unifiedApps.isNotEmpty()) {
                    item(key = "search_catalog_header") {
                        Box(Modifier.padding(top = 4.dp, bottom = 2.dp)) {
                            PlayStoreSectionTitle("Store catalog (${unifiedApps.size})")
                        }
                    }
                    items(unifiedApps, key = { "search_cat_${it.entity.id}" }) { app ->
                        PlayStoreAppRow(
                            item = app,
                            downloadFlow = remember(app.entity.id) { viewModel.observeDownload(app.entity.id) },
                            onOpenDetail = { onOpenAppDetail(app.entity.id) },
                            onPrimaryClick = { startDirectInstall(app) },
                            onPause = { viewModel.pauseDownload(app.entity.id) },
                            onResume = { viewModel.resumeDownload(app.entity.id) },
                            onCancel = { viewModel.cancelDownload(app.entity.id) },
                            onRetry = { viewModel.retryInstall(app.entity.id) },
                            onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.entity.id) },
                            onOpenInstallHelp = { viewModel.openInstallHelp(app.entity.id) },
                            onOpenUnknownSources = {
                                runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                            },
                            onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.entity.id, context) },
                            onUninstall = { viewModel.uninstallApp(app.effectiveInstalledPackageName) },
                            onReleaseNotes = { viewModel.showReleaseNotes(app) },
                            onVersionRollback = { viewModel.openVersionRollback(app) },
                            onToggleFavorite = { viewModel.toggleFavorite(app) },
                            onIgnoreVersion = { viewModel.ignoreCurrentVersion(app) },
                            onToggleMute = { viewModel.toggleMuteUpdates(app) }
                        )
                    }
                }

                if (isOnlineQueryActive) {
                    item(key = "online_search_header") {
                        Column(
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PlayStoreSectionTitle("More open-source releases (F-Droid, IzzyOnDroid & GitHub)")
                                if (state.onlineSearch.fromCache) {
                                    SubtleStatusChip("Cached")
                                }
                            }
                            Text(
                                text = "1-tap direct APK download & verification",
                                style = MaterialTheme.typography.labelSmall,
                                color = PlayStoreColors.TextSecondary
                            )
                        }
                    }

                    when {
                        state.onlineSearch.isSearching -> {
                            item(key = "online_shimmer") {
                                DsSkeletonList(count = 4, cardHeight = 76.dp)
                            }
                        }
                        state.onlineSearch.errorMessage != null -> {
                            item(key = "online_error") {
                                DsErrorState(
                                    message = state.onlineSearch.errorMessage!!,
                                    onRetry = viewModel::retryOnlineSearch
                                )
                            }
                        }
                        state.onlineSearch.results.isEmpty() && unifiedApps.isEmpty() -> {
                            item(key = "online_empty") {
                                DsEmptyState(
                                    icon = Icons.Rounded.Search,
                                    message = "No matching APK releases found for \"${state.searchQuery.trim()}\".",
                                    actionLabel = "Clear search",
                                    onAction = { viewModel.onQueryChange("") }
                                )
                            }
                        }
                        else -> {
                            items(state.onlineSearch.results, key = { "online_${it.id}" }) { app ->
                                OnlineSearchAppRow(
                                    app = app,
                                    isSaved = app.id in state.savedAppIds,
                                    downloadFlow = remember(app.id) { viewModel.observeDownload(app.id) },
                                    onOpenDetails = {
                                        viewModel.registerOnlineAppForDetail(app)
                                        onOpenAppDetail(app.id)
                                    },
                                    onInstall = { startOnlineDirectInstall(app) },
                                    onPause = { viewModel.pauseDownload(app.id) },
                                    onResume = { viewModel.resumeDownload(app.id) },
                                    onCancel = { viewModel.cancelDownload(app.id) },
                                    onRetry = { viewModel.retryInstall(app.id) },
                                    onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.id) },
                                    onOpenInstallHelp = { viewModel.openInstallHelp(app.id) },
                                    onOpenUnknownSources = {
                                        runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                    },
                                    onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.id, context) },
                                    onToggleSave = { viewModel.toggleSaveOnlineApp(app) }
                                )
                            }
                        }
                    }
                }
            } else if (state.isLoading) {
                item(key = "store_shimmer") {
                    DsSkeletonList(count = 5, cardHeight = 76.dp)
                }
            } else {
                // =========================================================================
                // TAB 1: FOR YOU (Unified Play Store Home Feed)
                // =========================================================================
                when (selectedTab) {
                    PlayStoreMainTab.FOR_YOU -> {
                        // Clean cobalt-navy pill filter chips (All | Video | Utilities | Open source)
                        item(key = "app_downloader_category_bar_item") {
                            val downloaderCategoryCounts = remember(unifiedApps) {
                                AppDownloaderCategory.entries.associateWith { cat ->
                                    unifiedApps.count { matchesAppDownloaderCategory(it, cat) }
                                }
                            }
                            AppDownloaderCategoryBar(
                                selected = selectedDownloaderCategory,
                                counts = downloaderCategoryCounts,
                                onSelect = { selectedDownloaderCategory = it }
                            )
                        }

                        // Indigo-navy Updates Hero Card — shown ONLY when updates exist
                        if (state.totalUpdatesCount > 0) {
                            item(key = "for_you_updates_pill") {
                                StoreUpdatesHeroBanner(
                                    updatesCount = state.totalUpdatesCount,
                                    onViewUpdates = { selectedTab = PlayStoreMainTab.UPDATES },
                                    onUpdateAll = { viewModel.updateAll() }
                                )
                            }
                        }

                        // Empty / Offline fallback when catalog has no apps yet
                        if (unifiedApps.isEmpty() && !state.isLoading) {
                            item(key = "store_empty_catalog") {
                                if (!isOnline || state.syncError != null) {
                                    DsErrorState(
                                        message = if (!isOnline) {
                                            "You're offline. Connect to the internet to load apps."
                                        } else {
                                            state.syncError ?: "Unable to load apps right now."
                                        },
                                        onRetry = {
                                            isOnline = isDeviceOnline(context)
                                            viewModel.checkNow()
                                        }
                                    )
                                } else {
                                    DsEmptyState(
                                        icon = Icons.Rounded.Apps,
                                        message = "No apps available yet. Pull fresh releases to get started.",
                                        actionLabel = "Retry",
                                        onAction = { viewModel.checkNow() }
                                    )
                                }
                            }
                        }

                        if (selectedDownloaderCategory != AppDownloaderCategory.ALL) {
                            item(key = "filtered_category_header_${selectedDownloaderCategory.id}") {
                                PlayStoreSectionHeader(
                                    title = when (selectedDownloaderCategory) {
                                        AppDownloaderCategory.VIDEO -> "Video & Streaming"
                                        AppDownloaderCategory.UTILITIES -> "Utilities & Tools"
                                        AppDownloaderCategory.OPEN_SOURCE -> "Open Source Apps"
                                        AppDownloaderCategory.ALL -> "All Apps"
                                    },
                                    subtitle = when (selectedDownloaderCategory) {
                                        AppDownloaderCategory.VIDEO -> "vanced.to YouTube/Music & open-source media players"
                                        AppDownloaderCategory.UTILITIES -> "Managers, vaults, browsers, terminals & MicroG-RE"
                                        AppDownloaderCategory.OPEN_SOURCE -> "Verified FOSS apps · search above to filter instantly"
                                        AppDownloaderCategory.ALL -> null
                                    }
                                )
                            }
                            if (filteredCatalog.isEmpty() && filteredOnline.isEmpty()) {
                                item(key = "filtered_category_empty_${selectedDownloaderCategory.id}") {
                                    DsEmptyState(
                                        icon = selectedDownloaderCategory.icon,
                                        message = "No apps found in ${selectedDownloaderCategory.label}.",
                                        actionLabel = "Show all",
                                        onAction = { selectedDownloaderCategory = AppDownloaderCategory.ALL }
                                    )
                                }
                            } else {
                                items(filteredCatalog, key = { "dl_cat_${selectedDownloaderCategory.id}_${it.entity.id}" }) { app ->
                                    PlayStoreAppRow(
                                        item = app,
                                        downloadFlow = remember(app.entity.id) { viewModel.observeDownload(app.entity.id) },
                                        onOpenDetail = { onOpenAppDetail(app.entity.id) },
                                        onPrimaryClick = { startDirectInstall(app) },
                                        onPause = { viewModel.pauseDownload(app.entity.id) },
                                        onResume = { viewModel.resumeDownload(app.entity.id) },
                                        onCancel = { viewModel.cancelDownload(app.entity.id) },
                                        onRetry = { viewModel.retryInstall(app.entity.id) },
                                        onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.entity.id) },
                                        onOpenInstallHelp = { viewModel.openInstallHelp(app.entity.id) },
                                        onOpenUnknownSources = {
                                            runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                        },
                                        onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.entity.id, context) },
                                        onUninstall = { viewModel.uninstallApp(app.effectiveInstalledPackageName) },
                                        onReleaseNotes = { viewModel.showReleaseNotes(app) },
                                        onVersionRollback = { viewModel.openVersionRollback(app) },
                                        onToggleFavorite = { viewModel.toggleFavorite(app) },
                                        onIgnoreVersion = { viewModel.ignoreCurrentVersion(app) },
                                        onToggleMute = { viewModel.toggleMuteUpdates(app) }
                                    )
                                }
                                if (filteredOnline.isNotEmpty()) {
                                    item(key = "filtered_online_header_${selectedDownloaderCategory.id}") {
                                        PlayStoreSectionHeader(
                                            title = "More from F-Droid & IzzyOnDroid",
                                            subtitle = "Filtered for ${selectedDownloaderCategory.label}"
                                        )
                                    }
                                    items(filteredOnline.take(20), key = { "dl_online_${selectedDownloaderCategory.id}_${it.id}" }) { app ->
                                        OnlineSearchAppRow(
                                            app = app,
                                            isSaved = app.id in state.savedAppIds,
                                            downloadFlow = remember(app.id) { viewModel.observeDownload(app.id) },
                                            onOpenDetails = {
                                                viewModel.registerOnlineAppForDetail(app)
                                                onOpenAppDetail(app.id)
                                            },
                                            onInstall = { startOnlineDirectInstall(app) },
                                            onPause = { viewModel.pauseDownload(app.id) },
                                            onResume = { viewModel.resumeDownload(app.id) },
                                            onCancel = { viewModel.cancelDownload(app.id) },
                                            onRetry = { viewModel.retryInstall(app.id) },
                                            onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.id) },
                                            onOpenInstallHelp = { viewModel.openInstallHelp(app.id) },
                                            onOpenUnknownSources = {
                                                runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                            },
                                            onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.id, context) },
                                            onToggleSave = { viewModel.toggleSaveOnlineApp(app) }
                                        )
                                    }
                                }
                            }
                        } else {
                        if (vancedToApps.isNotEmpty()) {
                            item(key = "vancedto_spotlight_header") {
                                PlayStoreSectionHeader(
                                    title = "Vanced, Morphe & MicroG",
                                    subtitle = "All stable vanced.to & GmsCore builds · auto-updates from GitHub"
                                )
                            }
                            item(key = "vancedto_spotlight_card") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = PlayStoreColors.Surface,
                                    border = BorderStroke(1.dp, PlayStoreColors.Border),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("vancedto_spotlight_card")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.VerifiedUser,
                                                    contentDescription = "Verified stable vanced.to and GmsCore sources",
                                                    tint = PlayStoreColors.AccentEmerald,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "vanced.to & GmsCore · Stable Only",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = PlayStoreColors.AccentEmerald
                                                )
                                            }
                                            Text(
                                                text = "${filteredVancedApps.size} apps",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = PlayStoreColors.TextSecondary
                                            )
                                        }
                                        val managerTabs = listOf("All", "MicroG", "YouTube & TV", "Social", "Tools")
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("vancedto_manager_filter_row")
                                        ) {
                                            items(managerTabs, key = { "mgr_tab_$it" }) { tab ->
                                                val isSel = vancedManagerFilter == tab
                                                FilterChip(
                                                    selected = isSel,
                                                    onClick = { vancedManagerFilter = tab },
                                                    label = {
                                                        Text(
                                                            text = tab,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium
                                                        )
                                                    },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        containerColor = PlayStoreColors.SurfaceHigh,
                                                        labelColor = PlayStoreColors.TextSecondary,
                                                        selectedContainerColor = PlayStoreColors.BlueContainer,
                                                        selectedLabelColor = PlayStoreColors.OnBlueContainer
                                                    ),
                                                    border = null,
                                                    modifier = Modifier.testTag("vancedto_filter_${tab.lowercase().replace(" ", "_")}")
                                                )
                                            }
                                        }
                                        filteredVancedApps.forEachIndexed { idx, app ->
                                            if (idx > 0) {
                                                HorizontalDivider(
                                                    color = PlayStoreColors.Divider,
                                                    modifier = Modifier.padding(horizontal = 4.dp)
                                                )
                                            }
                                            PlayStoreAppRow(
                                                item = app,
                                                downloadFlow = remember(app.entity.id) { viewModel.observeDownload(app.entity.id) },
                                                onOpenDetail = { onOpenAppDetail(app.entity.id) },
                                                onPrimaryClick = { startDirectInstall(app) },
                                                onPause = { viewModel.pauseDownload(app.entity.id) },
                                                onResume = { viewModel.resumeDownload(app.entity.id) },
                                                onCancel = { viewModel.cancelDownload(app.entity.id) },
                                                onRetry = { viewModel.retryInstall(app.entity.id) },
                                                onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.entity.id) },
                                                onOpenInstallHelp = { viewModel.openInstallHelp(app.entity.id) },
                                                onOpenUnknownSources = {
                                                    runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                                },
                                                onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.entity.id, context) },
                                                onUninstall = { viewModel.uninstallApp(app.effectiveInstalledPackageName) },
                                                onReleaseNotes = { viewModel.showReleaseNotes(app) },
                                                onVersionRollback = { viewModel.openVersionRollback(app) },
                                                onToggleFavorite = { viewModel.toggleFavorite(app) },
                                                onIgnoreVersion = { viewModel.ignoreCurrentVersion(app) },
                                                onToggleMute = { viewModel.toggleMuteUpdates(app) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (essentialShelf.isNotEmpty()) {
                            item(key = "shelf_essentials_header") {
                                PlayStoreSectionHeader(
                                    title = "Open Source Apps",
                                    subtitle = "Trusted FOSS picks · smooth Play-style updates",
                                    onMoreClick = { selectedTab = PlayStoreMainTab.TOP_CHARTS }
                                )
                            }
                            item(key = "shelf_essentials_row") {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp),
                                    modifier = Modifier.testTag("shelf_essentials_carousel")
                                ) {
                                    items(essentialShelf, key = { "ess_${it.entity.id}" }) { app ->
                                        val dl by remember(app.entity.id) { viewModel.observeDownload(app.entity.id) }
                                            .collectAsStateWithLifecycle(initialValue = null)
                                        PlayStoreShelfCard(
                                            packageName = app.entity.packageName,
                                            name = app.entity.name,
                                            sizeBytes = app.entity.apkSizeBytes,
                                            githubRepo = app.entity.githubRepo,
                                            downloadState = dl,
                                            onClick = { onOpenAppDetail(app.entity.id) }
                                        )
                                    }
                                }
                            }
                        }

                        if (browsersPrivacyShelf.isNotEmpty()) {
                            item(key = "shelf_browsers_header") {
                                PlayStoreSectionHeader(
                                    title = "Browsers & Privacy",
                                    subtitle = "Private browsing, vaults & messaging",
                                    onMoreClick = {
                                        selectedCategoryName = "Privacy & Security"
                                        selectedTab = PlayStoreMainTab.CATEGORIES
                                    }
                                )
                            }
                            item(key = "shelf_browsers_row") {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(browsersPrivacyShelf, key = { "bp_${it.entity.id}" }) { app ->
                                        val dl by remember(app.entity.id) { viewModel.observeDownload(app.entity.id) }
                                            .collectAsStateWithLifecycle(initialValue = null)
                                        PlayStoreShelfCard(
                                            packageName = app.entity.packageName,
                                            name = app.entity.name,
                                            sizeBytes = app.entity.apkSizeBytes,
                                            githubRepo = app.entity.githubRepo,
                                            downloadState = dl,
                                            onClick = { onOpenAppDetail(app.entity.id) }
                                        )
                                    }
                                }
                            }
                        }

                        if (mediaShelf.isNotEmpty()) {
                            item(key = "shelf_media_header") {
                                PlayStoreSectionHeader(
                                    title = "Open Source Media",
                                    subtitle = "Players, downloaders & streaming tools",
                                    onMoreClick = {
                                        selectedCategoryName = "Media & Video"
                                        selectedTab = PlayStoreMainTab.CATEGORIES
                                    }
                                )
                            }
                            item(key = "shelf_media_row") {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(mediaShelf, key = { "med_${it.entity.id}" }) { app ->
                                        val dl by remember(app.entity.id) { viewModel.observeDownload(app.entity.id) }
                                            .collectAsStateWithLifecycle(initialValue = null)
                                        PlayStoreShelfCard(
                                            packageName = app.entity.packageName,
                                            name = app.entity.name,
                                            sizeBytes = app.entity.apkSizeBytes,
                                            githubRepo = app.entity.githubRepo,
                                            downloadState = dl,
                                            onClick = { onOpenAppDetail(app.entity.id) }
                                        )
                                    }
                                }
                            }
                        }

                        if (toolsShelf.isNotEmpty()) {
                            item(key = "shelf_tools_header") {
                                PlayStoreSectionHeader(
                                    title = "Tools & Utilities",
                                    subtitle = "FOSS app stores, package managers & terminal",
                                    onMoreClick = {
                                        selectedCategoryName = "Tools & Utilities"
                                        selectedTab = PlayStoreMainTab.CATEGORIES
                                    }
                                )
                            }
                            item(key = "shelf_tools_row") {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(toolsShelf, key = { "tool_${it.entity.id}" }) { app ->
                                        val dl by remember(app.entity.id) { viewModel.observeDownload(app.entity.id) }
                                            .collectAsStateWithLifecycle(initialValue = null)
                                        PlayStoreShelfCard(
                                            packageName = app.entity.packageName,
                                            name = app.entity.name,
                                            sizeBytes = app.entity.apkSizeBytes,
                                            githubRepo = app.entity.githubRepo,
                                            downloadState = dl,
                                            onClick = { onOpenAppDetail(app.entity.id) }
                                        )
                                    }
                                }
                            }
                        }

                        if (state.fossDiscoveryApps.isNotEmpty()) {
                            item(key = "shelf_foss_header") {
                                PlayStoreSectionHeader(
                                    title = "New & Popular on F-Droid",
                                    subtitle = "Verified open-source apps from F-Droid & IzzyOnDroid",
                                    onMoreClick = {
                                        topChartsFilter = "F-Droid & Izzy"
                                        selectedTab = PlayStoreMainTab.TOP_CHARTS
                                    }
                                )
                            }
                            item(key = "shelf_foss_row") {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp),
                                    modifier = Modifier.testTag("shelf_foss_carousel")
                                ) {
                                    items(state.fossDiscoveryApps.take(16), key = { "foss_shelf_${it.id}" }) { app ->
                                        val dl by remember(app.id) { viewModel.observeDownload(app.id) }
                                            .collectAsStateWithLifecycle(initialValue = null)
                                        PlayStoreShelfCard(
                                            packageName = app.packageName,
                                            name = app.name,
                                            sizeBytes = app.apkSizeBytes,
                                            iconUrl = app.iconUrl,
                                            githubRepo = app.repoOrPkg,
                                            downloadState = dl,
                                            onClick = {
                                                viewModel.registerOnlineAppForDetail(app)
                                                onOpenAppDetail(app.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        }
                    }

                    // =========================================================================
                    // TAB 2: TOP CHARTS (Ranked 1, 2, 3... Play Store List)
                    // =========================================================================
                    PlayStoreMainTab.TOP_CHARTS -> {
                        item(key = "top_charts_chips") {
                            val chartChips = listOf("Top open source", "F-Droid & Izzy", "Trending", "Installed")
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 6.dp)
                            ) {
                                items(chartChips, key = { it }) { chip ->
                                    val isSelected = topChartsFilter == chip
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { topChartsFilter = chip },
                                        label = { Text(chip) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = PlayStoreColors.Surface,
                                            labelColor = PlayStoreColors.TextSecondary,
                                            selectedContainerColor = PlayStoreColors.BlueContainer,
                                            selectedLabelColor = PlayStoreColors.OnBlueContainer
                                        ),
                                        border = null
                                    )
                                }
                            }
                        }

                        if (topChartsFilter == "F-Droid & Izzy") {
                            if (state.fossDiscoveryApps.isEmpty()) {
                                item(key = "top_charts_foss_empty") {
                                    DsEmptyState(
                                        icon = Icons.Rounded.Explore,
                                        message = "Pulling the latest verified F-Droid and IzzyOnDroid packages.",
                                        actionLabel = "Refresh index",
                                        onAction = { viewModel.checkNow() }
                                    )
                                }
                            } else {
                                itemsIndexed(state.fossDiscoveryApps, key = { _, item -> "chart_foss_${item.id}" }) { _, app ->
                                    OnlineSearchAppRow(
                                        app = app,
                                        isSaved = app.id in state.savedAppIds,
                                        downloadFlow = remember(app.id) { viewModel.observeDownload(app.id) },
                                        onOpenDetails = {
                                            viewModel.registerOnlineAppForDetail(app)
                                            onOpenAppDetail(app.id)
                                        },
                                        onInstall = { startOnlineDirectInstall(app) },
                                        onPause = { viewModel.pauseDownload(app.id) },
                                        onResume = { viewModel.resumeDownload(app.id) },
                                        onCancel = { viewModel.cancelDownload(app.id) },
                                        onRetry = { viewModel.retryInstall(app.id) },
                                        onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.id) },
                                        onOpenInstallHelp = { viewModel.openInstallHelp(app.id) },
                                        onOpenUnknownSources = {
                                            runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                        },
                                        onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.id, context) },
                                        onToggleSave = { viewModel.toggleSaveOnlineApp(app) }
                                    )
                                }
                                if (state.hasMoreFossApps || state.isLoadingMoreFoss) {
                                    item(key = "top_charts_foss_load_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (state.isLoadingMoreFoss) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(22.dp),
                                                    strokeWidth = 2.dp,
                                                    color = PlayStoreColors.PrimaryBlue
                                                )
                                            } else {
                                                FilledTonalButton(
                                                    onClick = { viewModel.loadMoreFossApps() },
                                                    shape = CircleShape,
                                                    modifier = Modifier.testTag("store_foss_load_more_btn")
                                                ) {
                                                    Text("Load more F-Droid apps")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            if (rankedList.isEmpty()) {
                                item(key = "top_charts_empty") {
                                    DsEmptyState(
                                        icon = Icons.Rounded.GetApp,
                                        message = "No matching apps are in this chart yet.",
                                        actionLabel = "Top open source",
                                        onAction = { topChartsFilter = "Top open source" }
                                    )
                                }
                            } else {
                                val pagedRankedList = rankedList.take(rankedVisibleLimit)
                                itemsIndexed(pagedRankedList, key = { _, item -> "chart_${item.entity.id}" }) { index, app ->
                                    PlayStoreAppRow(
                                        item = app,
                                        rankNumber = index + 1,
                                        downloadFlow = remember(app.entity.id) { viewModel.observeDownload(app.entity.id) },
                                        onOpenDetail = { onOpenAppDetail(app.entity.id) },
                                        onPrimaryClick = { startDirectInstall(app) },
                                        onPause = { viewModel.pauseDownload(app.entity.id) },
                                        onResume = { viewModel.resumeDownload(app.entity.id) },
                                        onCancel = { viewModel.cancelDownload(app.entity.id) },
                                        onRetry = { viewModel.retryInstall(app.entity.id) },
                                        onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.entity.id) },
                                        onOpenInstallHelp = { viewModel.openInstallHelp(app.entity.id) },
                                        onOpenUnknownSources = {
                                            runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                        },
                                        onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.entity.id, context) },
                                        onUninstall = { viewModel.uninstallApp(app.effectiveInstalledPackageName) },
                                        onReleaseNotes = { viewModel.showReleaseNotes(app) },
                                        onVersionRollback = { viewModel.openVersionRollback(app) },
                                        onToggleFavorite = { viewModel.toggleFavorite(app) },
                                        onIgnoreVersion = { viewModel.ignoreCurrentVersion(app) },
                                        onToggleMute = { viewModel.toggleMuteUpdates(app) }
                                    )
                                }
                                if (rankedList.size > pagedRankedList.size) {
                                    item(key = "top_charts_load_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            FilledTonalButton(
                                                onClick = { rankedVisibleLimit += 30 },
                                                shape = CircleShape,
                                                modifier = Modifier.testTag("store_ranked_load_more_btn")
                                            ) {
                                                Text("Show more (${rankedList.size - pagedRankedList.size} remaining)")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // =========================================================================
                    // TAB 3: CATEGORIES (Play Store Categories & Filtered Category View)
                    // =========================================================================
                    PlayStoreMainTab.CATEGORIES -> {
                        val activeCat = selectedCategoryName
                        if (activeCat == null) {
                            item(key = "categories_intro") {
                                PlayStoreSectionHeader(
                                    title = "Browse categories",
                                    subtitle = "Open-source apps across F-Droid, IzzyOnDroid & GitHub"
                                )
                            }
                            val cols = adaptiveGridColumns.coerceAtLeast(2)
                            val catRows = PLAY_STORE_CATEGORIES.chunked(cols)
                            itemsIndexed(catRows, key = { idx, _ -> "cat_grid_row_${cols}_$idx" }) { _, rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowItems.forEach { catInfo ->
                                        PlayStoreCategoryTile(
                                            title = catInfo.name,
                                            subtitle = catInfo.subtitle,
                                            icon = catInfo.icon,
                                            accent = catInfo.accent,
                                            onClick = { selectedCategoryName = catInfo.name },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat((cols - rowItems.size).coerceAtLeast(0)) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            item(key = "category_selected_bar") {
                                LaunchedEffect(activeCat) {
                                    viewModel.loadFossCategory(activeCat)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = { selectedCategoryName = null },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = PlayStoreColors.Surface,
                                                contentColor = PlayStoreColors.PrimaryBlue
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = "All categories",
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text("All categories", style = MaterialTheme.typography.labelMedium)
                                        }
                                        Text(
                                            text = activeCat,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PlayStoreColors.TextPrimary
                                        )
                                    }
                                }
                            }

                            val categoryApps = unifiedApps.filter { resolvePlayStoreCategory(it) == activeCat }
                            items(categoryApps, key = { "cat_app_${it.entity.id}" }) { app ->
                                PlayStoreAppRow(
                                    item = app,
                                    downloadFlow = remember(app.entity.id) { viewModel.observeDownload(app.entity.id) },
                                    onOpenDetail = { onOpenAppDetail(app.entity.id) },
                                    onPrimaryClick = { startDirectInstall(app) },
                                    onPause = { viewModel.pauseDownload(app.entity.id) },
                                    onResume = { viewModel.resumeDownload(app.entity.id) },
                                    onCancel = { viewModel.cancelDownload(app.entity.id) },
                                    onRetry = { viewModel.retryInstall(app.entity.id) },
                                    onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.entity.id) },
                                    onOpenInstallHelp = { viewModel.openInstallHelp(app.entity.id) },
                                    onOpenUnknownSources = {
                                        runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                    },
                                    onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.entity.id, context) },
                                    onUninstall = { viewModel.uninstallApp(app.effectiveInstalledPackageName) },
                                    onReleaseNotes = { viewModel.showReleaseNotes(app) },
                                    onVersionRollback = { viewModel.openVersionRollback(app) },
                                    onToggleFavorite = { viewModel.toggleFavorite(app) },
                                    onIgnoreVersion = { viewModel.ignoreCurrentVersion(app) },
                                    onToggleMute = { viewModel.toggleMuteUpdates(app) }
                                )
                            }

                            item(key = "cat_foss_header") {
                                PlayStoreSectionHeader(
                                    title = "F-Droid & IzzyOnDroid in $activeCat",
                                    subtitle = "Verified open-source packages"
                                )
                            }
                            if (state.isLoadingFossCategory) {
                                item(key = "cat_foss_shimmer") {
                                    DsSkeletonList(count = 4, cardHeight = 76.dp)
                                }
                            } else if (state.categoryDiscoveryApps.isNotEmpty()) {
                                items(state.categoryDiscoveryApps, key = { "cat_foss_${it.id}" }) { app ->
                                    OnlineSearchAppRow(
                                        app = app,
                                        isSaved = app.id in state.savedAppIds,
                                        downloadFlow = remember(app.id) { viewModel.observeDownload(app.id) },
                                        onOpenDetails = {
                                            viewModel.registerOnlineAppForDetail(app)
                                            onOpenAppDetail(app.id)
                                        },
                                        onInstall = { startOnlineDirectInstall(app) },
                                        onPause = { viewModel.pauseDownload(app.id) },
                                        onResume = { viewModel.resumeDownload(app.id) },
                                        onCancel = { viewModel.cancelDownload(app.id) },
                                        onRetry = { viewModel.retryInstall(app.id) },
                                        onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.id) },
                                        onOpenInstallHelp = { viewModel.openInstallHelp(app.id) },
                                        onOpenUnknownSources = {
                                            runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                        },
                                        onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.id, context) },
                                        onToggleSave = { viewModel.toggleSaveOnlineApp(app) }
                                    )
                                }
                            } else if (categoryApps.isEmpty()) {
                                item(key = "cat_foss_empty") {
                                    DsEmptyState(
                                        icon = Icons.Rounded.Apps,
                                        message = "No packages matched $activeCat in this catalog.",
                                        actionLabel = "All categories",
                                        onAction = { selectedCategoryName = null }
                                    )
                                }
                            }
                        }
                    }

                    // =========================================================================
                    // TAB 4: UPDATES ("Manage apps & device" style)
                    // =========================================================================
                    PlayStoreMainTab.UPDATES -> {
                        item(key = "apps_check_status") {
                            val trackedCount = state.allCatalogItems.size + state.autoTrackedInstalledApps.size
                            val channelLabel = if (state.storeIncludeBetaDev) "Beta/Dev" else "Stable Only"
                            val checkedSubtitle = if (state.isSyncing) {
                                "Checking GitHub, F-Droid & IzzyOnDroid..."
                            } else {
                                "Checked ${formatLastChecked(state.lastUpdateCheckMs)} • $trackedCount apps • $channelLabel"
                            }

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = PlayStoreColors.Surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .testTag("apps_check_status_bar")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = if (state.totalUpdatesCount > 0) {
                                                    "Updates available (${state.totalUpdatesCount})"
                                                } else {
                                                    "All apps up to date"
                                                },
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PlayStoreColors.TextPrimary
                                            )
                                            if (state.totalUpdatesCount > 0) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = PlayStoreColors.BlueContainer,
                                                    modifier = Modifier.testTag("apps_updates_badge")
                                                ) {
                                                    Text(
                                                        text = state.totalUpdatesCount.toString(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = PlayStoreColors.OnBlueContainer,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = checkedSubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = PlayStoreColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Spacer(Modifier.width(12.dp))

                                    if (state.totalUpdatesCount > 0) {
                                        Button(
                                            onClick = {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                    !hasNotifPerm &&
                                                    !hasPromptedNotifPermOnDownload
                                                ) {
                                                    hasPromptedNotifPermOnDownload = true
                                                    runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                                }
                                                viewModel.updateAll()
                                            },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = PlayStoreColors.PrimaryBlue,
                                                contentColor = PlayStoreColors.OnPrimaryBlue
                                            ),
                                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .height(36.dp)
                                                .testTag("apps_update_all_btn")
                                        ) {
                                            Text(
                                                text = "Update all",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    } else {
                                        FilledTonalButton(
                                            onClick = { viewModel.checkNow() },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = PlayStoreColors.SurfaceHigh,
                                                contentColor = PlayStoreColors.PrimaryBlue
                                            ),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            modifier = Modifier.height(36.dp)
                                        ) {
                                            Text("Check now", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                        }

                        if (isNotifBlocked) {
                            item(key = "apps_checks_warning") {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = PlayStoreColors.Surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("apps_warning_card")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            tint = PlayStoreColors.PrimaryBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = "Turn on download & update notifications",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = PlayStoreColors.TextPrimary
                                            )
                                            Text(
                                                text = "See live download progress in the status bar",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = PlayStoreColors.TextSecondary
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(
                                            onClick = {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
                                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                } else {
                                                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                    }
                                                    runCatching { settingsLauncher.launch(intent) }
                                                }
                                            },
                                            modifier = Modifier.testTag("apps_warning_fix_btn")
                                        ) {
                                            Text("Enable", color = PlayStoreColors.PrimaryBlue)
                                        }
                                    }
                                }
                            }
                        }

                        // Filter chips inside Updates tab: Updates | Installed | Saved
                        item(key = "updates_subfilters") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val subChips = listOf("Updates", "Installed", "All tracked")
                                    subChips.forEach { chip ->
                                        FilterChip(
                                            selected = updatesFilter == chip,
                                            onClick = { updatesFilter = chip },
                                            label = { Text(chip) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                containerColor = PlayStoreColors.Surface,
                                                labelColor = PlayStoreColors.TextSecondary,
                                                selectedContainerColor = PlayStoreColors.BlueContainer,
                                                selectedLabelColor = PlayStoreColors.OnBlueContainer
                                            ),
                                            border = null
                                        )
                                    }
                                }

                                Box {
                                    Surface(
                                        onClick = { sortMenuExpanded = true },
                                        shape = CircleShape,
                                        color = PlayStoreColors.Surface,
                                        modifier = Modifier.testTag("apps_sort_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp),
                                                tint = PlayStoreColors.PrimaryBlue
                                            )
                                            Text(
                                                text = state.sortOption.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = PlayStoreColors.TextPrimary
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = sortMenuExpanded,
                                        onDismissRequest = { sortMenuExpanded = false }
                                    ) {
                                        StoreSortOption.entries.forEach { option ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = if (option == state.sortOption) "✓ ${option.label}" else option.label
                                                    )
                                                },
                                                onClick = {
                                                    sortMenuExpanded = false
                                                    viewModel.selectSortOption(option)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val allInstalledTracked = (
                            unifiedApps.filter { it.installedVersion != null && it.status != AppInstallStatus.SYSTEM_CONFLICT } +
                                state.autoTrackedInstalledApps
                            ).distinctBy { it.entity.packageName }
                        val allUpdatesCombined = (state.updatesAvailable + state.autoTrackedUpdates)
                            .distinctBy { it.entity.packageName }
                        val updatesTabApps = when (updatesFilter) {
                            "Installed" -> allInstalledTracked
                            "All tracked" -> (unifiedApps + state.autoTrackedInstalledApps).distinctBy { it.entity.packageName }
                            else -> allUpdatesCombined
                        }

                        if (updatesTabApps.isEmpty() && state.savedUpdatesAvailable.isEmpty() && updatesFilter == "Updates") {
                            item(key = "updates_empty") {
                                DsEmptyState(
                                    icon = Icons.Rounded.VerifiedUser,
                                    message = "All ${allInstalledTracked.size} tracked apps are currently up to date.",
                                    actionLabel = "Check now",
                                    onAction = { viewModel.checkNow() }
                                )
                            }
                        } else if (updatesTabApps.isEmpty() && state.savedApps.isEmpty()) {
                            item(key = "updates_empty_other") {
                                DsEmptyState(
                                    icon = Icons.Rounded.VerifiedUser,
                                    message = "No installed open-source apps are tracked on this device yet.",
                                    actionLabel = "Browse For you",
                                    onAction = { selectedTab = PlayStoreMainTab.FOR_YOU }
                                )
                            }
                        } else {
                            val pagedUpdates = updatesTabApps.take(updatesVisibleLimit)
                            items(pagedUpdates, key = { "upd_${it.entity.id}" }) { app ->
                                PlayStoreAppRow(
                                    item = app,
                                    downloadFlow = remember(app.entity.id) { viewModel.observeDownload(app.entity.id) },
                                    onOpenDetail = { onOpenAppDetail(app.entity.id) },
                                    onPrimaryClick = { startDirectInstall(app) },
                                    onPause = { viewModel.pauseDownload(app.entity.id) },
                                    onResume = { viewModel.resumeDownload(app.entity.id) },
                                    onCancel = { viewModel.cancelDownload(app.entity.id) },
                                    onRetry = { viewModel.retryInstall(app.entity.id) },
                                    onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.entity.id) },
                                    onOpenInstallHelp = { viewModel.openInstallHelp(app.entity.id) },
                                    onOpenUnknownSources = {
                                        runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                    },
                                    onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.entity.id, context) },
                                    onUninstall = { viewModel.uninstallApp(app.effectiveInstalledPackageName) },
                                    onReleaseNotes = { viewModel.showReleaseNotes(app) },
                                    onVersionRollback = { viewModel.openVersionRollback(app) },
                                    onToggleFavorite = { viewModel.toggleFavorite(app) },
                                    onIgnoreVersion = { viewModel.ignoreCurrentVersion(app) },
                                    onToggleMute = { viewModel.toggleMuteUpdates(app) }
                                )
                            }
                            if (updatesTabApps.size > pagedUpdates.size) {
                                item(key = "updates_load_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        FilledTonalButton(
                                            onClick = { updatesVisibleLimit += 30 },
                                            shape = CircleShape,
                                            modifier = Modifier.testTag("store_updates_load_more_btn")
                                        ) {
                                            Text("Show more (${updatesTabApps.size - pagedUpdates.size} remaining)")
                                        }
                                    }
                                }
                            }
                        }

                        if (state.savedApps.isNotEmpty()) {
                            item(key = "header_my_apps") {
                                PlayStoreSectionHeader(
                                    title = "Saved from GitHub, F-Droid & IzzyOnDroid",
                                    subtitle = "Custom repositories you starred"
                                )
                            }
                            items(state.savedApps, key = { "saved_${it.entity.id}" }) { saved ->
                                SavedUserAppRow(
                                    item = saved,
                                    downloadFlow = remember(saved.entity.id) { viewModel.observeDownload(saved.entity.id) },
                                    onOpenDetail = { onOpenAppDetail(saved.entity.id) },
                                    onPrimaryClick = { viewModel.installSavedApp(saved) },
                                    onPause = { viewModel.pauseDownload(saved.entity.id) },
                                    onResume = { viewModel.resumeDownload(saved.entity.id) },
                                    onCancel = { viewModel.cancelDownload(saved.entity.id) },
                                    onRetry = { viewModel.retryInstall(saved.entity.id) },
                                    onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(saved.entity.id) },
                                    onOpenInstallHelp = { viewModel.openInstallHelp(saved.entity.id) },
                                    onOpenUnknownSources = {
                                        runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                    },
                                    onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(saved.entity.id, context) },
                                    onRemove = { viewModel.removeSavedApp(saved.entity.id) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "apps_nav_spacer") {
                Spacer(
                    Modifier
                        .then(if (showBackButton) Modifier.navigationBarsPadding() else Modifier)
                        .height(16.dp)
                )
            }
        }
    }

    // Store Settings Dialog (moved out of main feed into Overflow ⋮ menu)
    if (showStoreSettingsDialog) {
        val combined = state.combinedMicroG
        AlertDialog(
            onDismissRequest = { showStoreSettingsDialog = false },
            title = { Text("App Store settings") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "MicroG companion preference",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = combined.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = combined.selectionMode == "AUTO",
                                onClick = { viewModel.setMicroGSelection("AUTO", combined.selectedId) },
                                label = { Text("Auto-match") },
                                modifier = Modifier.testTag("microg_mode_auto")
                            )
                            FilterChip(
                                selected = combined.selectionMode == "MANUAL" && combined.selectedId == MicroGSelector.VANCEDTO_MICROG_ID,
                                onClick = { viewModel.setMicroGSelection("MANUAL", MicroGSelector.VANCEDTO_MICROG_ID) },
                                label = { Text("MicroG-RE (v8+ Morphe)") },
                                modifier = Modifier.testTag("microg_mode_vancedto")
                            )
                            FilterChip(
                                selected = combined.selectionMode == "MANUAL" && combined.selectedId == MicroGSelector.REVANCED_GMSCORE_ID,
                                onClick = { viewModel.setMicroGSelection("MANUAL", MicroGSelector.REVANCED_GMSCORE_ID) },
                                label = { Text("MicroG (ReVanced GmsCore)") },
                                modifier = Modifier.testTag("microg_mode_gmscore")
                            )
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Include Beta / Nightly / Dev updates",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (state.storeIncludeBetaDev) {
                                    "Showing prereleases across all apps"
                                } else {
                                    "Off — Stable Only (Recommended). Prevents Brave Nightly & dev build noise."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = state.storeIncludeBetaDev,
                            onCheckedChange = { enable -> viewModel.setStoreIncludeBetaDev(enable) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PlayStoreColors.OnPrimaryBlue,
                                checkedTrackColor = PlayStoreColors.AccentAmber
                            ),
                            modifier = Modifier.testTag("store_global_beta_switch")
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Skip install scan (Pro)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Silent background install via Shizuku when connected",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = state.skipInstallScanPro,
                            onCheckedChange = { enable ->
                                if (enable && ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
                                    ShizukuManager.requestPermission()
                                }
                                viewModel.setSkipInstallScanPro(enable)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PlayStoreColors.OnPrimaryBlue,
                                checkedTrackColor = PlayStoreColors.PrimaryBlue
                            ),
                            modifier = Modifier.testTag("store_skip_scan_pro_switch")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStoreSettingsDialog = false }) {
                    Text("Done")
                }
            }
        )
    }

    // Downloads Queue Bottom Sheet
    if (showDownloadsQueueSheet) {
        DownloadsQueueBottomSheet(
            downloadsFlow = viewModel.downloadsFlow,
            onPause = viewModel::pauseDownload,
            onResume = viewModel::resumeDownload,
            onRetry = viewModel::retryInstall,
            onCancel = viewModel::cancelDownload,
            onClearFinished = viewModel::clearFinishedDownloads,
            onDismiss = { showDownloadsQueueSheet = false }
        )
    }

    // Release Notes Dialog
    state.releaseNotesApp?.let { app ->
        AlertDialog(
            onDismissRequest = { viewModel.showReleaseNotes(null) },
            title = { Text(app.entity.name) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = "${app.entity.githubRepo} · ${app.entity.latestVersion ?: "Latest"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = PlayStoreColors.PrimaryBlue
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = app.entity.releaseNotes?.ifBlank { null }
                            ?: "No release notes published for this tag.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.showReleaseNotes(null) }) { Text("Close") }
            },
            dismissButton = {
                app.entity.releaseHtmlUrl?.let { url ->
                    TextButton(onClick = { openUrl(context, url) }) { Text("GitHub") }
                }
            }
        )
    }

    // Friendly REQUEST_INSTALL_PACKAGES Rationale Dialog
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

    // Version Rollback Dialog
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

    // Install Help Dialog
    state.installHelpAppId?.let { helpAppId ->
        val dl = state.downloads[helpAppId]
        AlertDialog(
            onDismissRequest = viewModel::dismissInstallHelp,
            title = { Text("Install help") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "If Android did not finish installing the app, check these common items:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "1. Allow 'Install unknown apps' for A2Z DroidHub in system settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "2. Keep the system install prompt on screen until it completes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "3. If a version with a different signing key is installed, uninstall the existing app first and retry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    dl?.statusDetails?.takeIf { it.isNotBlank() }?.let { raw ->
                        Text(
                            text = "System detail: $raw",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.dismissInstallHelp()
                    viewModel.retryInstall(helpAppId)
                }) {
                    Text("Retry install")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.dismissInstallHelp()
                    runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                }) {
                    Text("Unknown apps settings")
                }
            }
        )
    }

    // Play Protect Blocked Sheet
    state.playProtectBlockedAppId?.let { ppAppId ->
        PlayProtectBlockedSheet(
            title = if (state.playProtectStillBlocked) "This phone still blocks the install" else "Play Protect blocked this install",
            subtitle = state.downloads[ppAppId]?.statusDetails,
            onRetry = { viewModel.retryInstall(ppAppId) },
            onDismiss = viewModel::dismissPlayProtectHelp
        )
    }

    // Post-Installation Morphe YouTube Recommended Settings Instructions
    if (state.showMorphePostInstallDialog) {
        MorphePostInstallDialog(
            isInstalled = true,
            onDismiss = viewModel::dismissMorphePostInstallDialog
        )
    }
}

@Composable
private fun PlayStoreSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = PlayStoreColors.TextPrimary
    )
}

@Composable
private fun PlayStoreSectionHeader(
    title: String,
    subtitle: String? = null,
    onMoreClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            PlayStoreSectionTitle(title)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = PlayStoreColors.TextSecondary
                )
            }
        }
        if (onMoreClick != null) {
            TextButton(
                onClick = onMoreClick,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(
                    text = "See all",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = PlayStoreColors.PrimaryBlue
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayStoreTopChrome(
    query: String,
    onQueryChange: (String) -> Unit,
    isSyncing: Boolean,
    selectedTab: PlayStoreMainTab,
    totalUpdatesCount: Int,
    activeDownloadQueueCount: Int,
    topMenuExpanded: Boolean,
    onTopMenuExpandedChange: (Boolean) -> Unit,
    showBackButton: Boolean = true,
    onBack: () -> Unit,
    onCheckNow: () -> Unit,
    onOpenDownloadsQueue: () -> Unit,
    onOpenUpdateLog: () -> Unit,
    onOpenStoreSettings: () -> Unit,
    onSelectTab: (PlayStoreMainTab) -> Unit
) {
    val isDark = com.example.ui.theme.LocalDroidHubColors.current.isDark
    val searchBg = if (isDark) Color(0xFF151B2C) else PlayStoreColors.Surface
    val searchBorder = if (isDark) Color(0xFF26304B) else PlayStoreColors.Border
    val refreshPillBg = if (isDark) Color(0xFF1E2D52) else PlayStoreColors.AccentBlueSoft
    val refreshTint = if (isDark) Color(0xFF93B4FF) else PlayStoreColors.PrimaryBlue
    val badgeRed = Color(0xFFF43F5E)

    Surface(
        color = PlayStoreColors.Background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        ) {
            // Top bar: App Store title left | Downloads, Refresh pill, More right
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (showBackButton) 6.dp else 16.dp, end = 10.dp, top = 8.dp, bottom = 6.dp)
            ) {
                val fontScale = LocalDensity.current.fontScale
                val wrapActions = maxWidth < 340.dp || fontScale >= 1.45f

                @Composable
                fun TitleGroup() {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showBackButton) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("feature_top_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                    tint = PlayStoreColors.TextPrimary
                                )
                            }
                        }
                        Text(
                            text = "App Store",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 26.sp,
                                letterSpacing = (-0.4).sp
                            ),
                            color = PlayStoreColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("store_header_title")
                        )
                    }
                }

                @Composable
                fun ActionGroup() {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = onOpenDownloadsQueue,
                            modifier = Modifier.testTag("apps_downloads_queue_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = "Downloads queue",
                                    tint = if (activeDownloadQueueCount > 0) PlayStoreColors.PrimaryBlue else PlayStoreColors.TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (activeDownloadQueueCount > 0) {
                                    Surface(
                                        shape = CircleShape,
                                        color = PlayStoreColors.PrimaryBlue,
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Text(
                                            text = activeDownloadQueueCount.coerceAtMost(99).toString(),
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                            fontWeight = FontWeight.Bold,
                                            color = PlayStoreColors.OnPrimaryBlue,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Refresh pill button matching reference screenshot
                        Surface(
                            shape = CircleShape,
                            color = refreshPillBg,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(enabled = !isSyncing, onClick = onCheckNow)
                                .testTag("apps_check_now_btn")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = refreshTint
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = "Refresh releases",
                                        tint = refreshTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { onTopMenuExpandedChange(true) },
                                modifier = Modifier.testTag("apps_top_menu_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_options),
                                    tint = PlayStoreColors.TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = topMenuExpanded,
                                onDismissRequest = { onTopMenuExpandedChange(false) }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Store settings (MicroG & Pro)") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        onTopMenuExpandedChange(false)
                                        onOpenStoreSettings()
                                    },
                                    modifier = Modifier.testTag("apps_menu_store_settings_item")
                                )
                                DropdownMenuItem(
                                    text = { Text("Check for updates now") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        onTopMenuExpandedChange(false)
                                        onCheckNow()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Download & update history") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        onTopMenuExpandedChange(false)
                                        onOpenUpdateLog()
                                    },
                                    modifier = Modifier.testTag("apps_menu_update_log_item")
                                )
                            }
                        }
                    }
                }

                if (wrapActions) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TitleGroup()
                        ActionGroup()
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TitleGroup()
                        ActionGroup()
                    }
                }
            }

            // Full-width clean pill Search Bar
            var isSearchFocused by remember { mutableStateOf(false) }
            val isSearchHighlighted = isSearchFocused || query.isNotEmpty()
            val searchBorderColor by animateColorAsState(
                targetValue = if (isSearchHighlighted) PlayStoreColors.AccentBlue else searchBorder,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                label = "searchBorderColor"
            )
            Surface(
                shape = CircleShape,
                color = searchBg,
                border = BorderStroke(1.dp, searchBorderColor),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search apps and tools",
                        tint = if (isSearchHighlighted) PlayStoreColors.AccentBlue else PlayStoreColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search apps and tools",
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                color = PlayStoreColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = PlayStoreColors.TextPrimary,
                                fontSize = 15.sp
                            ),
                            cursorBrush = SolidColor(PlayStoreColors.AccentBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isSearchFocused = it.isFocused }
                                .testTag("apps_search_field")
                        )
                    }
                    AnimatedVisibility(
                        visible = query.isNotEmpty(),
                        enter = fadeIn(tween(140)) + scaleIn(tween(140)),
                        exit = fadeOut(tween(110)) + scaleOut(tween(110))
                    ) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.testTag("apps_search_clear_btn")
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear),
                                tint = PlayStoreColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // 4-Tab Underline Strip: For you | Top charts | Categories | Updates
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                PlayStoreMainTab.entries.forEach { tab ->
                    val selected = selectedTab == tab
                    val indicatorWidth by animateDpAsState(
                        targetValue = if (selected) 48.dp else 0.dp,
                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                        label = "tabIndicator_${tab.id}"
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                            .clickable { onSelectTab(tab) }
                            .testTag("apps_filter_${if (tab == PlayStoreMainTab.FOR_YOU) "All" else tab.id}")
                    ) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) {
                                        if (isDark) Color(0xFF93B4FF) else PlayStoreColors.PrimaryBlue
                                    } else {
                                        PlayStoreColors.TextSecondary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (tab == PlayStoreMainTab.UPDATES && totalUpdatesCount > 0) {
                                    Surface(
                                        shape = CircleShape,
                                        color = badgeRed,
                                        modifier = Modifier.testTag("updates_tab_badge")
                                    ) {
                                        Text(
                                            text = totalUpdatesCount.coerceAtMost(99).toString(),
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .height(3.dp)
                                .width(indicatorWidth)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(
                                    if (selected) {
                                        if (isDark) Color(0xFF93B4FF) else PlayStoreColors.PrimaryBlue
                                    } else {
                                        Color.Transparent
                                    }
                                )
                        )
                    }
                }
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = PlayStoreColors.Divider
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreUpdatesHeroBanner(
    updatesCount: Int,
    onViewUpdates: () -> Unit,
    onUpdateAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalDroidHubColors.current.isDark
    val gradient = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color(0xFF2B356E), Color(0xFF232B59))
        } else {
            listOf(Color(0xFF254EDB), Color(0xFF3A2978))
        }
    )
    val headline = if (updatesCount == 1) "1 update ready" else "$updatesCount updates ready"

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(gradient)
            .clickable(onClick = onViewUpdates)
            .padding(horizontal = 20.dp, vertical = 18.dp)
            .testTag("for_you_updates_banner")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = headline,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Keep your apps safe and current",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onViewUpdates,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF1F2752)
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 38.dp)
                        .testTag("apps_view_updates_btn")
                ) {
                    Text(
                        text = if (updatesCount == 1) "View update" else "View updates",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = onUpdateAll,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("apps_update_all_btn")
                ) {
                    Text(
                        text = "Update all",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun StoreOfflineOrErrorBanner(
    isOffline: Boolean,
    errorMessage: String?,
    isSyncing: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalDroidHubColors.current.isDark
    val bg = if (isOffline) {
        if (isDark) Color(0xFF2B2416) else Color(0xFFFEF3C7)
    } else {
        if (isDark) Color(0xFF2F1B20) else Color(0xFFFEE2E2)
    }
    val fg = if (isOffline) {
        if (isDark) Color(0xFFFBBF24) else Color(0xFF92400E)
    } else {
        if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        modifier = modifier
            .fillMaxWidth()
            .testTag(if (isOffline) "store_offline_banner" else "store_error_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isOffline) Icons.Rounded.WifiOff else Icons.Rounded.Refresh,
                contentDescription = if (isOffline) "Offline" else "Error",
                tint = fg,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isOffline) "Offline mode" else "Couldn't refresh catalog",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isOffline) {
                        "Showing cached apps. Reconnect to check updates."
                    } else {
                        errorMessage ?: "Network error. Please try again."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = fg.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onRetry,
                enabled = !isSyncing,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("store_retry_btn")
            ) {
                Text(
                    text = "Retry",
                    fontWeight = FontWeight.Bold,
                    color = fg,
                    maxLines = 1
                )
            }
        }
    }
}

private fun isDeviceOnline(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } else {
        @Suppress("DEPRECATION")
        cm.activeNetworkInfo?.isConnected == true
    }
}.getOrDefault(true)

private data class BrandIconStyle(
    val icon: ImageVector,
    val startColor: Color,
    val endColor: Color
)

private fun resolveBrandStyle(item: StoreAppItem): BrandIconStyle {
    val id = item.entity.id.lowercase()
    val category = item.entity.category.lowercase()
    val group = item.entity.group.uppercase()

    return when {
        id.contains("music") -> BrandIconStyle(
            icon = Icons.Rounded.MusicNote,
            startColor = Color(0xFFE91E63),
            endColor = Color(0xFF9C27B0)
        )
        group == "YOUTUBE" || id.contains("youtube") -> BrandIconStyle(
            icon = Icons.Rounded.PlayArrow,
            startColor = Color(0xFFFF1744),
            endColor = Color(0xFFC62828)
        )
        group == "MICROG" || id.contains("microg") || id.contains("gmscore") -> BrandIconStyle(
            icon = Icons.Rounded.VerifiedUser,
            startColor = Color(0xFF00897B),
            endColor = Color(0xFF00BFA5)
        )
        category.contains("privacy") || category.contains("network") || category.contains("browser") -> BrandIconStyle(
            icon = Icons.Rounded.Security,
            startColor = Color(0xFF3949AB),
            endColor = Color(0xFF1E88E5)
        )
        category.contains("media") || category.contains("video") || category.contains("audio") -> BrandIconStyle(
            icon = Icons.Rounded.DownloadForOffline,
            startColor = Color(0xFFEF6C00),
            endColor = Color(0xFFFF8F00)
        )
        category.contains("store") || category.contains("tool") -> BrandIconStyle(
            icon = Icons.Rounded.Explore,
            startColor = Color(0xFF6A1B9A),
            endColor = Color(0xFF00ACC1)
        )
        else -> BrandIconStyle(
            icon = Icons.Rounded.Apps,
            startColor = Color(0xFF1976D2),
            endColor = Color(0xFF26A69A)
        )
    }
}

@Composable
internal fun AppBrandAvatar(
    item: StoreAppItem,
    size: Dp = 52.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    StoreRealAppIcon(
        packageName = item.entity.packageName,
        appName = item.entity.name,
        githubRepo = item.entity.githubRepo,
        size = size,
        cornerRadius = cornerRadius,
        modifier = modifier
    )
}

/**
 * Signature Google Play Store App Icon with Animated Progress Ring.
 * Scopes `download` state observation strictly inside this composable so
 * 100ms progress ticks only recompose the icon ring — never the whole card or LazyColumn.
 */
@Composable
internal fun PlayStoreAnimatedBrandIcon(
    item: StoreAppItem,
    downloadFlow: Flow<DownloadTaskState?>,
    size: Dp = 52.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val download by downloadFlow.collectAsStateWithLifecycle(initialValue = null)
    PlayStoreIconRingContainer(
        download = download,
        size = size,
        modifier = modifier
    ) { scaledModifier ->
        AppBrandAvatar(
            item = item,
            size = size,
            cornerRadius = cornerRadius,
            modifier = scaledModifier
        )
    }
}

@Composable
internal fun PlayStoreAnimatedUrlIcon(
    iconUrl: String?,
    fallbackText: String,
    downloadFlow: Flow<DownloadTaskState?>,
    size: Dp = 52.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val download by downloadFlow.collectAsStateWithLifecycle(initialValue = null)
    PlayStoreIconRingContainer(
        download = download,
        size = size,
        modifier = modifier
    ) { scaledModifier ->
        AppAvatarIcon(
            iconUrl = iconUrl,
            fallbackText = fallbackText,
            size = size,
            cornerRadius = cornerRadius,
            modifier = scaledModifier
        )
    }
}

@Composable
internal fun PlayStoreIconRingContainer(
    download: DownloadTaskState?,
    size: Dp = 52.dp,
    modifier: Modifier = Modifier,
    iconContent: @Composable (Modifier) -> Unit
) {
    val phase = download?.phase ?: DownloadPhase.IDLE
    val isActiveRing = phase == DownloadPhase.DOWNLOADING ||
        phase == DownloadPhase.PAUSED ||
        phase == DownloadPhase.VERIFYING ||
        phase == DownloadPhase.INSTALLING

    val isIndeterminate = (phase == DownloadPhase.DOWNLOADING &&
        (download?.isConnecting == true || (download?.totalBytes ?: 0L) <= 0L || (download?.progress ?: 0f) <= 0.01f)) ||
        phase == DownloadPhase.VERIFYING ||
        phase == DownloadPhase.INSTALLING

    val iconScale by animateFloatAsState(
        targetValue = if (isActiveRing) 0.72f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "playStoreIconScale"
    )

    val rawProgress = (download?.progress ?: 0f).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "playStoreDeterminateRing"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (isActiveRing) {
            if (isIndeterminate) {
                CircularProgressIndicator(
                    modifier = Modifier.fillMaxSize(),
                    color = PlayStoreColors.PrimaryBlue,
                    trackColor = PlayStoreColors.Track,
                    strokeWidth = 2.75.dp,
                    strokeCap = StrokeCap.Round
                )
            } else {
                CircularProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxSize(),
                    color = PlayStoreColors.PrimaryBlue,
                    trackColor = PlayStoreColors.Track,
                    strokeWidth = 2.75.dp,
                    strokeCap = StrokeCap.Round
                )
            }
        }

        iconContent(
            Modifier.graphicsLayer {
                scaleX = iconScale
                scaleY = iconScale
            }
        )
    }
}

internal fun formatPlayStoreDownloadSubtitle(download: DownloadTaskState?): String? {
    if (download == null || download.phase == DownloadPhase.IDLE) return null
    return when (download.phase) {
        DownloadPhase.DOWNLOADING -> {
            val isReDownloading = download.message?.contains("Re-downloading", ignoreCase = true) == true ||
                download.message?.contains("Checksum", ignoreCase = true) == true
            if (download.isConnecting || (download.downloadedBytes <= 0L && download.progress <= 0.01f)) {
                if (isReDownloading) download.message else "Pending..."
            } else {
                val pct = (download.progress * 100f).toInt().coerceIn(0, 100)
                val totalStr = if (download.totalBytes > 0L) {
                    "${formatBytes(download.downloadedBytes)} / ${formatBytes(download.totalBytes)}"
                } else {
                    formatBytes(download.downloadedBytes)
                }
                val speedStr = if (download.speedBytesPerSec > 0L) {
                    " • ${formatBytes(download.speedBytesPerSec)}/s"
                } else {
                    ""
                }
                if (isReDownloading) {
                    "Re-downloading • $pct% • $totalStr$speedStr"
                } else {
                    "Downloading $pct% • $totalStr$speedStr"
                }
            }
        }
        DownloadPhase.PAUSED -> {
            val pct = (download.progress * 100f).toInt().coerceIn(0, 100)
            val total = download.totalBytes.coerceAtLeast(download.downloadedBytes)
            if (total > 0L) {
                "Paused • $pct% of ${formatBytes(total)}"
            } else {
                "Paused"
            }
        }
        DownloadPhase.VERIFYING -> "Verifying..."
        DownloadPhase.INSTALLING -> {
            if (download.awaitingUninstallRetry) {
                "Uninstall existing version to continue..."
            } else {
                "Installing..."
            }
        }
        DownloadPhase.COMPLETED -> "Installed"
        DownloadPhase.ERROR -> download.message ?: "Install failed"
    }
}

@Composable
private fun PlayStoreLiveSubtitle(
    downloadFlow: Flow<DownloadTaskState?>,
    idleText: String,
    isUpdateAvailable: Boolean
) {
    val download by downloadFlow.collectAsStateWithLifecycle(initialValue = null)
    val liveText = formatPlayStoreDownloadSubtitle(download)
    if (liveText != null) {
        val color = when (download?.phase) {
            DownloadPhase.ERROR -> MaterialTheme.colorScheme.error
            DownloadPhase.DOWNLOADING,
            DownloadPhase.VERIFYING,
            DownloadPhase.INSTALLING -> PlayStoreColors.PrimaryBlue
            else -> PlayStoreColors.TextSecondary
        }
        Text(
            text = liveText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    } else {
        Text(
            text = idleText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isUpdateAvailable) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isUpdateAvailable) PlayStoreColors.PrimaryBlue else PlayStoreColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PlayStoreRowActionControls(
    appId: String,
    status: AppInstallStatus,
    isMutedOrIgnored: Boolean,
    downloadFlow: Flow<DownloadTaskState?>,
    onPrimaryClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onOpenConfirmPrompt: () -> Unit,
    actionTestTag: String = "app_action_$appId"
) {
    val download by downloadFlow.collectAsStateWithLifecycle(initialValue = null)
    when (download?.phase) {
        DownloadPhase.DOWNLOADING -> {
            val activeDl = download
            val progressValue = (activeDl?.progress ?: 0f).coerceIn(0f, 1f)
            val totalBytes = activeDl?.totalBytes ?: 0L
            val pct = (progressValue * 100f).toInt().coerceIn(0, 100)
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (totalBytes > 0L) "$pct%" else "…",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = PlayStoreColors.PrimaryBlue,
                        maxLines = 1
                    )
                    IconButton(
                        onClick = onPause
                    ) {
                        Icon(
                            Icons.Rounded.Pause,
                            contentDescription = "Pause download",
                            tint = PlayStoreColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, PlayStoreColors.Track),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 36.dp)
                            .testTag(actionTestTag)
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelMedium,
                            color = PlayStoreColors.PrimaryBlue,
                            maxLines = 1
                        )
                    }
                }
                if (totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { progressValue },
                        modifier = Modifier
                            .width(104.dp)
                            .height(3.dp)
                            .clip(CircleShape),
                        color = PlayStoreColors.PrimaryBlue,
                        trackColor = PlayStoreColors.Track
                    )
                }
            }
        }
        DownloadPhase.PAUSED -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onCancel
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Cancel download",
                        tint = PlayStoreColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                OutlinedButton(
                    onClick = onResume,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, PlayStoreColors.PrimaryBlue.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(36.dp)
                        .testTag(actionTestTag)
                ) {
                    Text(
                        text = "Resume",
                        style = MaterialTheme.typography.labelMedium,
                        color = PlayStoreColors.PrimaryBlue
                    )
                }
            }
        }
        DownloadPhase.VERIFYING,
        DownloadPhase.INSTALLING -> {
            if (download?.confirmIntent != null) {
                Button(
                    onClick = onOpenConfirmPrompt,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PlayStoreColors.PrimaryBlue,
                        contentColor = PlayStoreColors.OnPrimaryBlue
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(36.dp)
                        .testTag(actionTestTag)
                ) {
                    Text("Confirm", style = MaterialTheme.typography.labelMedium)
                }
            } else {
                OutlinedButton(
                    onClick = {},
                    enabled = false,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, PlayStoreColors.Track),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(36.dp)
                        .testTag(actionTestTag)
                ) {
                    Text(
                        text = "Installing",
                        style = MaterialTheme.typography.labelMedium,
                        color = PlayStoreColors.TextSecondary
                    )
                }
            }
        }
        else -> {
            val effectiveInstalled = status == AppInstallStatus.INSTALLED || download?.phase == DownloadPhase.COMPLETED
            when {
                status == AppInstallStatus.SYSTEM_CONFLICT -> {
                    OutlinedButton(
                        onClick = onPrimaryClick,
                        enabled = false,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(36.dp)
                            .testTag(actionTestTag)
                    ) {
                        Text("Install", style = MaterialTheme.typography.labelMedium)
                    }
                }
                status == AppInstallStatus.UPDATE_AVAILABLE && !effectiveInstalled -> {
                    if (!isMutedOrIgnored) {
                        Button(
                            onClick = onPrimaryClick,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PlayStoreColors.PrimaryBlue,
                                contentColor = PlayStoreColors.OnPrimaryBlue
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(36.dp)
                                .testTag(actionTestTag)
                        ) {
                            Text(
                                text = "Update",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = onPrimaryClick,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, PlayStoreColors.Track),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(36.dp)
                                .testTag(actionTestTag)
                        ) {
                            Text(
                                text = "Update",
                                style = MaterialTheme.typography.labelMedium,
                                color = PlayStoreColors.TextSecondary
                            )
                        }
                    }
                }
                effectiveInstalled -> {
                    FilledTonalButton(
                        onClick = onPrimaryClick,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = PlayStoreColors.SurfaceHigh,
                            contentColor = PlayStoreColors.PrimaryBlue
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(36.dp)
                            .testTag(actionTestTag)
                    ) {
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                status == AppInstallStatus.VERSION_UNKNOWN -> {
                    OutlinedButton(
                        onClick = onPrimaryClick,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, PlayStoreColors.Track),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(36.dp)
                            .testTag(actionTestTag)
                    ) {
                        Text(
                            text = "Update",
                            style = MaterialTheme.typography.labelMedium,
                            color = PlayStoreColors.PrimaryBlue
                        )
                    }
                }
                else -> {
                    FilledTonalButton(
                        onClick = onPrimaryClick,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = PlayStoreColors.SurfaceHigh,
                            contentColor = PlayStoreColors.PrimaryBlue
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(36.dp)
                            .testTag(actionTestTag)
                    ) {
                        Text(
                            text = "Install",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayStoreErrorActionStrip(
    downloadFlow: Flow<DownloadTaskState?>,
    onRetry: () -> Unit,
    onUninstallAndRetry: () -> Unit,
    onOpenInstallHelp: () -> Unit,
    onOpenUnknownSources: () -> Unit
) {
    val download by downloadFlow.collectAsStateWithLifecycle(initialValue = null)
    if (download == null || download?.phase != DownloadPhase.ERROR) return
    val dl = download ?: return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        if (!dl.statusDetails.isNullOrBlank()) {
            Text(
                text = "Reason: ${dl.statusDetails}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("install_error_detail_${dl.appId}")
            )
            Spacer(Modifier.height(4.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (dl.failureType) {
                InstallFailureType.CONFLICT -> {
                    val uninstallLabel = dl.sharedUserConflictPackage
                        ?.substringAfterLast('.')
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "Uninstall $it" }
                        ?: "Uninstall"
                    FilledTonalButton(
                        onClick = onUninstallAndRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(uninstallLabel, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onRetry) {
                        Text("Retry", style = MaterialTheme.typography.labelSmall, color = PlayStoreColors.PrimaryBlue)
                    }
                }
                InstallFailureType.VERSION_DOWNGRADE -> {
                    FilledTonalButton(
                        onClick = onUninstallAndRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Uninstall & install", style = MaterialTheme.typography.labelSmall)
                    }
                }
                InstallFailureType.PERMISSION_REQUIRED -> {
                    FilledTonalButton(
                        onClick = onOpenUnknownSources,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Open settings", style = MaterialTheme.typography.labelSmall)
                    }
                }
                InstallFailureType.PLAY_PROTECT_BLOCKED -> {
                    FilledTonalButton(
                        onClick = onOpenInstallHelp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(32.dp)
                            .testTag("play_protect_help_btn")
                    ) {
                        Text("Fix Play Protect block", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onRetry) {
                        Text("Retry", style = MaterialTheme.typography.labelSmall, color = PlayStoreColors.PrimaryBlue)
                    }
                }
                else -> {
                    FilledTonalButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Retry", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onOpenInstallHelp) {
                        Text("Install help", style = MaterialTheme.typography.labelSmall, color = PlayStoreColors.PrimaryBlue)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedAppCard(
    item: StoreAppItem,
    downloadFlow: Flow<DownloadTaskState?>,
    onOpenDetail: () -> Unit,
    onPrimaryAction: () -> Unit
) {
    val download by downloadFlow.collectAsStateWithLifecycle(initialValue = null)
    val categoryLabel = remember(item.entity.id, item.entity.category) {
        resolvePlayStoreCategory(item)
    }

    Surface(
        modifier = Modifier
            .width(282.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenDetail)
            .testTag("featured_card_${item.entity.id}"),
        shape = RoundedCornerShape(16.dp),
        color = PlayStoreColors.Surface,
        border = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PlayStoreAnimatedBrandIcon(
                    item = item,
                    downloadFlow = downloadFlow,
                    size = 52.dp,
                    cornerRadius = 12.dp
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.entity.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = PlayStoreColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = categoryLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = PlayStoreColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = item.entity.description,
                style = MaterialTheme.typography.bodySmall,
                color = PlayStoreColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val version = item.entity.latestVersion?.let { "v${VersionComparator.normalize(it)}" } ?: "Latest"
                val sizeStr = if (item.entity.apkSizeBytes > 0L) "${formatBytes(item.entity.apkSizeBytes)} • " else ""
                Box(Modifier.weight(1f)) {
                    PlayStoreLiveSubtitle(
                        downloadFlow = downloadFlow,
                        idleText = "$sizeStr$version",
                        isUpdateAvailable = item.status == AppInstallStatus.UPDATE_AVAILABLE
                    )
                }
                Spacer(Modifier.width(8.dp))
                val phase = download?.phase
                val ctaLabel = when {
                    phase == DownloadPhase.DOWNLOADING -> "${((download?.progress ?: 0f) * 100).toInt()}%"
                    phase == DownloadPhase.VERIFYING || phase == DownloadPhase.INSTALLING -> "Installing"
                    item.status == AppInstallStatus.UPDATE_AVAILABLE -> "Update"
                    item.status == AppInstallStatus.INSTALLED || phase == DownloadPhase.COMPLETED -> "Open"
                    item.status == AppInstallStatus.VERSION_UNKNOWN -> "Update"
                    else -> "Install"
                }
                FilledTonalButton(
                    onClick = onPrimaryAction,
                    enabled = phase != DownloadPhase.DOWNLOADING &&
                        phase != DownloadPhase.VERIFYING &&
                        phase != DownloadPhase.INSTALLING,
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (item.status == AppInstallStatus.UPDATE_AVAILABLE) {
                            PlayStoreColors.PrimaryBlue
                        } else {
                            PlayStoreColors.SurfaceHigh
                        },
                        contentColor = if (item.status == AppInstallStatus.UPDATE_AVAILABLE) {
                            PlayStoreColors.OnPrimaryBlue
                        } else {
                            PlayStoreColors.PrimaryBlue
                        }
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(36.dp)
                ) {
                    Text(ctaLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun RecentReleaseCard(
    item: StoreAppItem,
    onOpenDetail: () -> Unit
) {
    val date = remember(item.entity.releasePublishedAt) {
        VersionComparator.formatBuildDate(item.entity.releasePublishedAt) ?: "Recent"
    }
    Surface(
        modifier = Modifier
            .width(196.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenDetail)
            .testTag("recent_card_${item.entity.id}"),
        shape = RoundedCornerShape(14.dp),
        color = PlayStoreColors.Surface,
        border = null
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppBrandAvatar(item = item, size = 44.dp, cornerRadius = 10.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.entity.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = PlayStoreColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.entity.latestVersion?.let { "v${VersionComparator.normalize(it)}" } ?: "—",
                    style = MaterialTheme.typography.labelSmall,
                    color = PlayStoreColors.PrimaryBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = date,
                    style = MaterialTheme.typography.labelSmall,
                    color = PlayStoreColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun OnlineSearchAppRow(
    app: OnlineSearchAppResult,
    isSaved: Boolean,
    downloadFlow: Flow<DownloadTaskState?>,
    onOpenDetails: () -> Unit,
    onInstall: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onUninstallAndRetry: () -> Unit,
    onOpenInstallHelp: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onOpenConfirmPrompt: () -> Unit,
    onToggleSave: () -> Unit
) {
    val meta = buildString {
        append(app.source.label)
        if (app.apkSizeBytes > 0L) {
            append(" • ")
            append(formatBytes(app.apkSizeBytes))
        }
        append(" • v")
        append(VersionComparator.normalize(app.latestVersion))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenDetails)
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag("online_app_row_${app.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val onlineDl by downloadFlow.collectAsStateWithLifecycle(initialValue = null)
            StoreAnimatedRealIcon(
                packageName = app.packageName,
                appName = app.name,
                downloadState = onlineDl,
                iconUrl = app.iconUrl,
                githubRepo = app.repoOrPkg,
                size = 52.dp,
                cornerRadius = 12.dp
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = PlayStoreColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayStoreColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                PlayStoreLiveSubtitle(
                    downloadFlow = downloadFlow,
                    idleText = meta,
                    isUpdateAvailable = false
                )
            }
            IconButton(
                onClick = onToggleSave,
                modifier = Modifier.testTag("online_save_${app.id}")
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = if (isSaved) "Remove from My apps" else "Save to my list",
                    tint = if (isSaved) PlayStoreColors.PrimaryBlue else PlayStoreColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            PlayStoreRowActionControls(
                appId = app.id,
                status = AppInstallStatus.NOT_INSTALLED,
                isMutedOrIgnored = false,
                downloadFlow = downloadFlow,
                onPrimaryClick = onInstall,
                onPause = onPause,
                onResume = onResume,
                onCancel = onCancel,
                onOpenConfirmPrompt = onOpenConfirmPrompt,
                actionTestTag = "online_install_${app.id}"
            )
        }
        PlayStoreErrorActionStrip(
            downloadFlow = downloadFlow,
            onRetry = onRetry,
            onUninstallAndRetry = onUninstallAndRetry,
            onOpenInstallHelp = onOpenInstallHelp,
            onOpenUnknownSources = onOpenUnknownSources
        )
    }
}

@Composable
private fun SavedUserAppRow(
    item: SavedUserAppItem,
    downloadFlow: Flow<DownloadTaskState?>,
    onOpenDetail: () -> Unit,
    onPrimaryClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onUninstallAndRetry: () -> Unit,
    onOpenInstallHelp: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onOpenConfirmPrompt: () -> Unit,
    onRemove: () -> Unit
) {
    val sourceLabel = when (item.entity.source) {
        AppSource.FDROID.name -> "F-Droid"
        AppSource.IZZYONDROID.name -> "IzzyOnDroid"
        else -> "GitHub"
    }
    val ver = buildString {
        append(sourceLabel)
        append(" • ")
        append(item.installedVersion?.let { "Installed v${VersionComparator.normalize(it)}" } ?: "Saved")
        append(" • Latest v")
        append(item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenDetail)
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag("saved_app_row_${item.entity.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val savedDl by downloadFlow.collectAsStateWithLifecycle(initialValue = null)
            StoreAnimatedRealIcon(
                packageName = item.entity.packageName,
                appName = item.entity.name,
                downloadState = savedDl,
                iconUrl = item.entity.iconUrl,
                githubRepo = item.entity.repoOrPkg,
                size = 52.dp,
                cornerRadius = 12.dp
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.entity.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = PlayStoreColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                PlayStoreLiveSubtitle(
                    downloadFlow = downloadFlow,
                    idleText = ver,
                    isUpdateAvailable = item.status == AppInstallStatus.UPDATE_AVAILABLE
                )
                NeoBrutalistVersionStatusBadge(
                    status = item.status,
                    versionText = item.entity.latestVersion ?: item.installedVersion,
                    compact = true,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
            IconButton(
                onClick = onRemove
            ) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove from My apps",
                    tint = PlayStoreColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            PlayStoreRowActionControls(
                appId = item.entity.id,
                status = item.status,
                isMutedOrIgnored = false,
                downloadFlow = downloadFlow,
                onPrimaryClick = onPrimaryClick,
                onPause = onPause,
                onResume = onResume,
                onCancel = onCancel,
                onOpenConfirmPrompt = onOpenConfirmPrompt
            )
        }
        PlayStoreErrorActionStrip(
            downloadFlow = downloadFlow,
            onRetry = onRetry,
            onUninstallAndRetry = onUninstallAndRetry,
            onOpenInstallHelp = onOpenInstallHelp,
            onOpenUnknownSources = onOpenUnknownSources
        )
    }
}

@Composable
private fun AppAvatarIcon(
    iconUrl: String?,
    fallbackText: String,
    size: Dp = 52.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageRequest = remember(iconUrl, context) {
        iconUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .crossfade(true)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(PlayStoreColors.SurfaceHigh),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = fallbackText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = DesignTokens.WeightStrong,
            color = PlayStoreColors.PrimaryBlue
        )
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayStoreAppRow(
    item: StoreAppItem,
    rankNumber: Int? = null,
    downloadFlow: Flow<DownloadTaskState?>,
    onOpenDetail: () -> Unit,
    onPrimaryClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onUninstallAndRetry: () -> Unit,
    onOpenInstallHelp: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onOpenConfirmPrompt: () -> Unit,
    onUninstall: () -> Unit,
    onReleaseNotes: () -> Unit,
    onVersionRollback: () -> Unit,
    onToggleFavorite: () -> Unit,
    onIgnoreVersion: () -> Unit,
    onToggleMute: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val categoryLabel = remember(item.entity.id, item.entity.category) {
        resolvePlayStoreCategory(item)
    }

    val idleSubtitle = remember(
        item.status,
        item.installedVersion,
        item.entity.latestVersion,
        item.entity.apkSizeBytes,
        item.entity.sourceUnavailable,
        item.isMuted,
        item.isVersionIgnored,
        categoryLabel
    ) {
        buildPlayStoreMetadataLine(item, categoryLabel)
    }

    val isDark = com.example.ui.theme.LocalDroidHubColors.current.isDark
    val cardBg = if (isDark) Color(0xFF151B2C) else PlayStoreColors.Surface
    val cardBorder = if (isDark) Color(0xFF232C46) else PlayStoreColors.Border

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onOpenDetail,
                onLongClick = { menuExpanded = true }
            )
            .testTag("app_row_${item.entity.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rankNumber != null) {
                Text(
                    text = rankNumber.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = PlayStoreColors.TextSecondary,
                    modifier = Modifier.width(26.dp)
                )
            }
            PlayStoreAnimatedBrandIcon(
                item = item,
                downloadFlow = downloadFlow,
                size = 52.dp,
                cornerRadius = 12.dp
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.entity.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = PlayStoreColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.entity.isFavorite) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = "Favorite",
                            tint = PlayStoreColors.PrimaryBlue,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    if (isDevBuildRelease(item)) {
                        SubtleStatusChip("Dev")
                    }
                }

                PlayStoreLiveSubtitle(
                    downloadFlow = downloadFlow,
                    idleText = idleSubtitle,
                    isUpdateAvailable = item.status == AppInstallStatus.UPDATE_AVAILABLE
                )
                NeoBrutalistVersionStatusBadge(
                    status = item.status,
                    versionText = item.entity.latestVersion ?: item.installedVersion,
                    compact = true,
                    modifier = Modifier.padding(top = 3.dp)
                )
                if (item.entity.isMicroG &&
                    item.status == AppInstallStatus.NOT_INSTALLED &&
                    !item.versionParseReason.isNullOrBlank()
                ) {
                    Text(
                        text = item.versionParseReason,
                        style = MaterialTheme.typography.labelSmall,
                        color = PlayStoreColors.AccentAmber,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))

            PlayStoreRowActionControls(
                appId = item.entity.id,
                status = item.status,
                isMutedOrIgnored = item.isMuted || item.isVersionIgnored,
                downloadFlow = downloadFlow,
                onPrimaryClick = onPrimaryClick,
                onPause = onPause,
                onResume = onResume,
                onCancel = onCancel,
                onOpenConfirmPrompt = onOpenConfirmPrompt
            )

            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("App details & variants") },
                    onClick = {
                        menuExpanded = false
                        onOpenDetail()
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (item.entity.isFavorite) "Remove from favorites" else "Add to favorites") },
                    onClick = {
                        menuExpanded = false
                        onToggleFavorite()
                    }
                )
                DropdownMenuItem(
                    text = { Text("What's new") },
                    onClick = {
                        menuExpanded = false
                        onReleaseNotes()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Older versions") },
                    onClick = {
                        menuExpanded = false
                        onVersionRollback()
                    }
                )
                if (!item.entity.latestVersion.isNullOrBlank()) {
                    DropdownMenuItem(
                        text = { Text(if (item.isVersionIgnored) "Unignore this version" else "Ignore this version") },
                        onClick = {
                            menuExpanded = false
                            onIgnoreVersion()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (item.isMuted) "Unmute updates" else "Mute updates") },
                    onClick = {
                        menuExpanded = false
                        onToggleMute()
                    }
                )
                if (item.installedVersion != null && item.status != AppInstallStatus.SYSTEM_CONFLICT) {
                    DropdownMenuItem(
                        text = { Text("Uninstall") },
                        onClick = {
                            menuExpanded = false
                            onUninstall()
                        }
                    )
                }
            }
        }

        PlayStoreErrorActionStrip(
            downloadFlow = downloadFlow,
            onRetry = onRetry,
            onUninstallAndRetry = onUninstallAndRetry,
            onOpenInstallHelp = onOpenInstallHelp,
            onOpenUnknownSources = onOpenUnknownSources
        )
        }
    }
}

private fun buildPlayStoreMetadataLine(
    item: StoreAppItem,
    categoryLabel: String
): String {
    if (item.status == AppInstallStatus.SYSTEM_CONFLICT) {
        return item.systemConflictTitle ?: "System services present"
    }
    val sizePart = if (item.entity.apkSizeBytes > 0L) "${formatBytes(item.entity.apkSizeBytes)}" else null
    val instVer = item.installedVersion?.let { VersionComparator.normalize(it) }
    val remoteVer = item.entity.latestVersion?.let { VersionComparator.normalize(it) }

    val base = when {
        instVer != null && remoteVer != null && item.status == AppInstallStatus.UPDATE_AVAILABLE ->
            listOfNotNull(categoryLabel, sizePart, "v$instVer → v$remoteVer").joinToString(" • ")
        instVer != null ->
            listOfNotNull(categoryLabel, sizePart, "Installed v$instVer").joinToString(" • ")
        remoteVer != null ->
            listOfNotNull(categoryLabel, sizePart, "v$remoteVer").joinToString(" • ")
        else ->
            listOfNotNull(categoryLabel, sizePart).joinToString(" • ")
    }
    return buildString {
        append(base)
        if (item.isMuted) {
            append(" • Muted")
        } else if (item.isVersionIgnored) {
            append(" • Ignored")
        }
    }
}

private fun isNotificationsBlockedOrMuted(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        return true
    }
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !nm.areNotificationsEnabled()) return true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val ch = nm.getNotificationChannel(AppUpdateNotificationManager.CHANNEL_ID)
        return ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE
    }
    return false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadsQueueBottomSheet(
    downloadsFlow: Flow<Map<String, DownloadTaskState>>,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onClearFinished: () -> Unit,
    onDismiss: () -> Unit
) {
    val downloadsMap by downloadsFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
    val tasks = remember(downloadsMap) {
        downloadsMap.values
            .filter { it.phase != DownloadPhase.IDLE }
            .sortedWith(
                compareBy<DownloadTaskState> {
                    when (it.phase) {
                        DownloadPhase.DOWNLOADING -> 0
                        DownloadPhase.INSTALLING, DownloadPhase.VERIFYING -> 1
                        DownloadPhase.PAUSED -> 2
                        DownloadPhase.ERROR -> 3
                        DownloadPhase.COMPLETED -> 4
                        DownloadPhase.IDLE -> 5
                    }
                }.thenBy { it.appName.lowercase() }
            )
    }
    val hasFinished = tasks.any { it.phase == DownloadPhase.COMPLETED || it.phase == DownloadPhase.ERROR }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = PlayStoreColors.Surface,
        contentColor = PlayStoreColors.TextPrimary
    ) {
        SyncModalSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Downloads & Install Queue",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = PlayStoreColors.TextPrimary
                )
                if (hasFinished) {
                    TextButton(
                        onClick = onClearFinished,
                        modifier = Modifier.testTag("queue_clear_finished_btn")
                    ) {
                        Icon(
                            Icons.Rounded.ClearAll,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = PlayStoreColors.PrimaryBlue
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Clear finished", color = PlayStoreColors.PrimaryBlue)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    DsEmptyState(
                        icon = Icons.Rounded.Download,
                        message = "Active, paused, and completed APK downloads appear here.",
                        actionLabel = "Close",
                        onAction = onDismiss
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(tasks, key = { "queue_${it.appId}" }) { task ->
                        val subtitle = formatPlayStoreDownloadSubtitle(task) ?: task.message.orEmpty()
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = PlayStoreColors.Background,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = task.appName.ifBlank { task.appId },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PlayStoreColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = subtitle.ifBlank { task.phase.name },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (task.phase == DownloadPhase.ERROR) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                PlayStoreColors.TextSecondary
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    when (task.phase) {
                                        DownloadPhase.DOWNLOADING -> {
                                            IconButton(onClick = { onPause(task.appId) }) {
                                                Icon(
                                                    Icons.Rounded.Pause,
                                                    contentDescription = "Pause ${task.appName}",
                                                    tint = PlayStoreColors.PrimaryBlue
                                                )
                                            }
                                            IconButton(onClick = { onCancel(task.appId) }) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "Cancel ${task.appName}",
                                                    tint = PlayStoreColors.TextSecondary
                                                )
                                            }
                                        }
                                        DownloadPhase.PAUSED -> {
                                            FilledTonalButton(
                                                onClick = { onResume(task.appId) },
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                                modifier = Modifier.height(34.dp)
                                            ) {
                                                Text("Resume", style = MaterialTheme.typography.labelMedium)
                                            }
                                            IconButton(onClick = { onCancel(task.appId) }) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "Cancel ${task.appName}",
                                                    tint = PlayStoreColors.TextSecondary
                                                )
                                            }
                                        }
                                        DownloadPhase.ERROR -> {
                                            FilledTonalButton(
                                                onClick = { onRetry(task.appId) },
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                                modifier = Modifier.height(34.dp)
                                            ) {
                                                Text("Retry", style = MaterialTheme.typography.labelMedium)
                                            }
                                            IconButton(onClick = { onCancel(task.appId) }) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "Dismiss ${task.appName}",
                                                    tint = PlayStoreColors.TextSecondary
                                                )
                                            }
                                        }
                                        else -> {}
                                    }
                                }
                                if (task.phase == DownloadPhase.DOWNLOADING || task.phase == DownloadPhase.PAUSED) {
                                    if (task.totalBytes > 0L) {
                                        LinearProgressIndicator(
                                            progress = { task.progress.coerceIn(0f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(CircleShape),
                                            color = if (task.phase == DownloadPhase.PAUSED) {
                                                PlayStoreColors.TextSecondary
                                            } else {
                                                PlayStoreColors.PrimaryBlue
                                            },
                                            trackColor = PlayStoreColors.Track
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(CircleShape),
                                            color = PlayStoreColors.PrimaryBlue,
                                            trackColor = PlayStoreColors.Track
                                        )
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

