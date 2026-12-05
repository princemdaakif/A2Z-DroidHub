package com.example.feature.store

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GetApp
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsErrorState
import com.example.core.ui.DsUpdateBadge
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleShimmerBox
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoreScreen(
    viewModel: StoreViewModel,
    focusUpdates: Boolean = false,
    onBack: () -> Unit = {},
    onOpenAppDetail: (String) -> Unit = {},
    onOpenUpdateLog: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()

    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var isNotifBlocked by remember { mutableStateOf(isNotificationsBlockedOrMuted(context)) }
    var showNotifRationale by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var topMenuExpanded by remember { mutableStateOf(false) }
    var selectedOnlineDetail by remember { mutableStateOf<OnlineSearchAppResult?>(null) }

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

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onScreenResumed()
        hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        isNotifBlocked = isNotificationsBlockedOrMuted(context)
    }

    LaunchedEffect(Unit) {
        viewModel.ensureNotificationChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.pendingActivityIntents.collect { intent ->
            runCatching { context.startActivity(intent) }
        }
    }

    LaunchedEffect(focusUpdates, state.totalUpdatesCount) {
        if (focusUpdates && state.totalUpdatesCount > 0) {
            listState.animateScrollToItem(1)
        }
    }

    val installPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onReturnedFromInstallPermissionSettings()
    }

    val isOnlineQueryActive = state.searchQuery.trim().length >= 2
    val showEditorialShowcases = !isOnlineQueryActive &&
        state.selectedFilter == "All" &&
        state.searchQuery.isBlank()

    val showMicroGSection = state.selectedFilter != "My apps" &&
        state.microGApps.isNotEmpty()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            PlayStoreTopChrome(
                query = state.searchQuery,
                onQueryChange = viewModel::onQueryChange,
                isSyncing = state.isSyncing,
                filters = state.filters,
                selectedFilter = state.selectedFilter,
                totalUpdatesCount = state.totalUpdatesCount,
                topMenuExpanded = topMenuExpanded,
                onTopMenuExpandedChange = { topMenuExpanded = it },
                onBack = onBack,
                onCheckNow = { viewModel.checkNow() },
                onOpenUpdateLog = onOpenUpdateLog,
                onSelectFilter = viewModel::selectFilter
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("apps_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Slim 1-line Sync Telemetry + Sort Selector
            item(key = "apps_check_status") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
                        .testTag("apps_check_status_bar"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.isSyncing) MaterialTheme.colorScheme.primary
                                    else Color(0xFF22C55E)
                                )
                        )
                        Text(
                            text = if (state.isSyncing) {
                                "Syncing releases..."
                            } else {
                                "Checked ${formatLastChecked(state.lastUpdateCheckMs)} · ${state.allCatalogItems.size} apps"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box {
                        Surface(
                            onClick = { sortMenuExpanded = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.testTag("apps_sort_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = state.sortOption.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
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
                                    },
                                    modifier = Modifier.testTag("apps_sort_option_${option.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // 2. Calm Notification Opt-In Prompt (battery diagnostics remain in Settings)
            if (isNotifBlocked) {
                item(key = "apps_checks_warning") {
                    CleanCard(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.testTag("apps_warning_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Turn on update notifications",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Get alerted automatically when new app releases are available.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            FilledTonalButton(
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
                                shape = CircleShape,
                                modifier = Modifier.testTag("apps_warning_fix_btn")
                            ) {
                                Text("Enable")
                            }
                        }
                    }
                }
            }

            // Pro option: Skip the install scan
            if (ShizukuManager.isShizukuInstalled(context) || state.skipInstallScanPro) {
                item(key = "pro_skip_scan_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("store_pro_skip_scan_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Skip install scan (Pro)",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Temporarily disables Play Protect scan via Shizuku, then restores immediately.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Switch(
                                checked = state.skipInstallScanPro,
                                onCheckedChange = { enable ->
                                    if (enable && ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
                                        ShizukuManager.requestPermission()
                                    }
                                    viewModel.setSkipInstallScanPro(enable)
                                },
                                modifier = Modifier.testTag("store_skip_scan_pro_switch")
                            )
                        }
                    }
                }
            }

            // Status / offline message
            state.snackbarMessage?.let { msg ->
                item(key = "apps_banner") {
                    CleanCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                msg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = viewModel::dismissSnackbar) { Text("Dismiss") }
                        }
                    }
                }
            }

            // Active 2-Step MicroG -> YouTube Installation Banner
            state.twoStepFlow?.let { flow ->
                val activeDownloadId = if (flow.step == 1) flow.microGApp.id else flow.targetYouTubeApp.entity.id
                val dl = state.downloads[activeDownloadId]
                item(key = "two_step_banner") {
                    CleanCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.testTag("microg_two_step_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = flow.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            SubtleStatusChip("Step ${flow.step} of 2")
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = dl?.message ?: "Downloading and installing required component...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (dl != null && dl.phase == DownloadPhase.DOWNLOADING) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { dl.progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (flow.step == 1) {
                                FilledTonalButton(onClick = viewModel::continueToStep2Manually) {
                                    Text("Continue to Step 2")
                                }
                            }
                            TextButton(onClick = viewModel::cancelTwoStepFlow) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }

            // ONLINE SEARCH RESULTS SECTION
            if (isOnlineQueryActive) {
                item(key = "online_search_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionHeader("Online search (GitHub & F-Droid)")
                            if (state.onlineSearch.fromCache) {
                                SubtleStatusChip("Cached")
                            }
                        }
                        Text(
                            text = "Apps come from public GitHub and F-Droid sources. Install only apps you trust.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                if (state.onlineSearch.gitHubRateLimited) {
                    item(key = "online_rate_limit") {
                        CleanCard(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
                            Text(
                                text = "GitHub API rate limit reached. Showing cached / F-Droid results. You can add a personal GitHub token in Settings for higher limits.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }

                when {
                    state.onlineSearch.isSearching -> {
                        items(3, key = { "online_shimmer_$it" }) {
                            SubtleShimmerBox(Modifier.fillMaxWidth().height(84.dp))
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
                    state.onlineSearch.results.isEmpty() -> {
                        item(key = "online_empty") {
                            CleanEmptyState(
                                icon = Icons.Rounded.Search,
                                title = "No APK releases found",
                                subtitle = "No matching GitHub APK release or F-Droid package for \"${state.searchQuery.trim()}\"."
                            )
                        }
                    }
                    else -> {
                        items(state.onlineSearch.results, key = { "online_${it.id}" }) { app ->
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(Modifier.padding(14.dp)) {
                                    OnlineSearchAppRow(
                                        app = app,
                                        isSaved = app.id in state.savedAppIds,
                                        download = state.downloads[app.id],
                                        onOpenDetails = { selectedOnlineDetail = app },
                                        onInstall = { viewModel.installOnlineApp(app) },
                                        onPause = { viewModel.pauseDownload(app.id) },
                                        onResume = { viewModel.installOnlineApp(app) },
                                        onRetry = { viewModel.retryInstall(app.id) },
                                        onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.id) },
                                        onOpenInstallHelp = { viewModel.openInstallHelp(app.id) },
                                        onOpenUnknownSources = {
                                            runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                        },
                                        onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.id) },
                                        onToggleSave = { viewModel.toggleSaveOnlineApp(app) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Spotlight Updates Available Banner
            if (!isOnlineQueryActive && state.totalUpdatesCount > 0) {
                item(key = "apps_updates_section") {
                    val allNames = state.updatesAvailable.map { it.entity.name } +
                        state.savedUpdatesAvailable.map { it.entity.name }
                    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
                    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    drawRect(
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                primaryContainer,
                                                tertiaryContainer.copy(alpha = 0.55f)
                                            ),
                                            start = Offset.Zero,
                                            end = Offset(size.width, size.height)
                                        )
                                    )
                                }
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.SystemUpdate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Updates ready",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        DsUpdateBadge(
                                            count = state.totalUpdatesCount,
                                            modifier = Modifier.testTag("apps_updates_badge")
                                        )
                                    }
                                    Text(
                                        text = allNames.joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Button(
                                    onClick = viewModel::updateAll,
                                    shape = CircleShape,
                                    modifier = Modifier.testTag("apps_update_all_btn")
                                ) {
                                    Text("Update all")
                                }
                            }
                            if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Enable alerts for automatic background checks",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    TextButton(onClick = { showNotifRationale = true }) {
                                        Text("Enable")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Play Store Editorial Featured Carousel
            if (showEditorialShowcases && state.featuredApps.isNotEmpty()) {
                item(key = "featured_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SectionHeader("Featured for you")
                        Text(
                            text = "Verified open-source & patched builds",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
                item(key = "featured_carousel") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.testTag("apps_featured_carousel")
                    ) {
                        items(state.featuredApps, key = { "feat_${it.entity.id}" }) { app ->
                            FeaturedAppCard(
                                item = app,
                                onOpenDetail = { onOpenAppDetail(app.entity.id) },
                                onPrimaryAction = { viewModel.onPrimaryAction(app) }
                            )
                        }
                    }
                }
            }

            // 5. Fresh Releases Carousel
            if (showEditorialShowcases && state.recentlyUpdatedApps.isNotEmpty()) {
                item(key = "recent_updates_header") {
                    SectionHeader("Fresh releases")
                }
                item(key = "recent_updates_row") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("apps_recent_carousel")
                    ) {
                        items(state.recentlyUpdatedApps, key = { "rec_${it.entity.id}" }) { app ->
                            RecentReleaseCard(
                                item = app,
                                onOpenDetail = { onOpenAppDetail(app.entity.id) }
                            )
                        }
                    }
                }
            }

            // 6. MY APPS (Individual sculpted cards)
            if ((state.selectedFilter == "My apps" || (state.selectedFilter == "All" && !isOnlineQueryActive)) &&
                state.savedApps.isNotEmpty()
            ) {
                item(key = "header_my_apps") {
                    SectionHeader("My apps")
                }
                items(state.savedApps, key = { "saved_${it.entity.id}" }) { saved ->
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(Modifier.padding(14.dp)) {
                            SavedUserAppRow(
                                item = saved,
                                download = state.downloads[saved.entity.id],
                                onPrimaryClick = { viewModel.installSavedApp(saved) },
                                onPause = { viewModel.pauseDownload(saved.entity.id) },
                                onResume = { viewModel.installSavedApp(saved) },
                                onRetry = { viewModel.retryInstall(saved.entity.id) },
                                onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(saved.entity.id) },
                                onOpenInstallHelp = { viewModel.openInstallHelp(saved.entity.id) },
                                onOpenUnknownSources = {
                                    runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                },
                                onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(saved.entity.id) },
                                onRemove = { viewModel.removeSavedApp(saved.entity.id) }
                            )
                        }
                    }
                }
            } else if (state.selectedFilter == "My apps" && state.savedApps.isEmpty()) {
                item(key = "my_apps_empty") {
                    CleanEmptyState(
                        icon = Icons.Rounded.StarOutline,
                        title = "No saved apps yet",
                        subtitle = "Search GitHub or F-Droid above and tap the star on any app to track updates in My apps."
                    )
                }
            }

            if (state.isLoading) {
                items(5) { SubtleShimmerBox(Modifier.fillMaxWidth().height(84.dp)) }
            } else if (
                state.selectedFilter != "My apps" &&
                !isOnlineQueryActive &&
                state.microGApps.isEmpty() &&
                state.youtubeApps.isEmpty() &&
                state.essentialApps.isEmpty()
            ) {
                item(key = "apps_empty") {
                    CleanEmptyState(
                        icon = Icons.Rounded.GetApp,
                        title = "No apps found",
                        subtitle = "Try a different search term or switch back to For you."
                    )
                }
            } else if (state.selectedFilter != "My apps") {
                // 7. COMBINED MICROG SECTION
                val activeMicroG = state.combinedMicroG.activeItem
                if (showMicroGSection && activeMicroG != null) {
                    item(key = "header_microg") {
                        SectionHeader("MicroG for patched apps")
                    }

                    val gmsMsg = state.combinedMicroG.gmsInfoMessage
                    if (gmsMsg != null) {
                        item(key = "microg_gms_info") {
                            CleanCard(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.testTag("apps_gms_info_banner")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = gmsMsg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    item(key = "card_microg_combined") {
                        CombinedMicroGCard(
                            combined = state.combinedMicroG,
                            active = activeMicroG,
                            download = state.downloads[activeMicroG.entity.id],
                            onSelectMode = { mode, id -> viewModel.setMicroGSelection(mode, id) },
                            onOpenDetail = { onOpenAppDetail(activeMicroG.entity.id) },
                            onPrimaryClick = { viewModel.onPrimaryAction(activeMicroG) },
                            onPause = { viewModel.pauseDownload(activeMicroG.entity.id) },
                            onResume = { viewModel.installOrUpdate(activeMicroG) },
                            onRetry = { viewModel.retryInstall(activeMicroG.entity.id) },
                            onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(activeMicroG.entity.id) },
                            onOpenInstallHelp = { viewModel.openInstallHelp(activeMicroG.entity.id) },
                            onOpenUnknownSources = {
                                runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                            },
                            onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(activeMicroG.entity.id) }
                        )
                    }

                    val standAlone = state.combinedMicroG.standAloneMicroGItem
                    if (!state.combinedMicroG.isGooglePlayServicesPresent && standAlone != null &&
                        state.microGApps.any { it.entity.id == standAlone.entity.id }
                    ) {
                        item(key = "card_microg_standalone") {
                            PlayStoreAppCard(
                                item = standAlone,
                                download = state.downloads[standAlone.entity.id],
                                showBuildDate = false,
                                showDescriptionLine = true,
                                onOpenDetail = { onOpenAppDetail(standAlone.entity.id) },
                                onPrimaryClick = { viewModel.onPrimaryAction(standAlone) },
                                onPause = { viewModel.pauseDownload(standAlone.entity.id) },
                                onResume = { viewModel.installOrUpdate(standAlone) },
                                onCancel = { viewModel.cancelDownload(standAlone.entity.id) },
                                onRetry = { viewModel.retryInstall(standAlone.entity.id) },
                                onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(standAlone.entity.id) },
                                onOpenInstallHelp = { viewModel.openInstallHelp(standAlone.entity.id) },
                                onOpenUnknownSources = {
                                    runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                                },
                                onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(standAlone.entity.id) },
                                onUninstall = { viewModel.uninstallApp(standAlone.entity.packageName) },
                                onReleaseNotes = { viewModel.showReleaseNotes(standAlone) },
                                onVersionRollback = { viewModel.openVersionRollback(standAlone) },
                                onToggleFavorite = { viewModel.toggleFavorite(standAlone) },
                                onIgnoreVersion = { viewModel.ignoreCurrentVersion(standAlone) },
                                onToggleMute = { viewModel.toggleMuteUpdates(standAlone) }
                            )
                        }
                    }
                }

                // 8. YOUTUBE GROUP (Individual sculpted Play Store cards)
                if (state.youtubeApps.isNotEmpty()) {
                    item(key = "header_youtube") {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SectionHeader("YouTube")
                            Text(
                                text = "Tap any app for release notes, build history, and ABI downloads",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }

                    items(state.youtubeApps, key = { "yt_${it.entity.id}" }) { app ->
                        PlayStoreAppCard(
                            item = app,
                            download = state.downloads[app.entity.id],
                            showBuildDate = true,
                            showDescriptionLine = false,
                            onOpenDetail = { onOpenAppDetail(app.entity.id) },
                            onPrimaryClick = { viewModel.onPrimaryAction(app) },
                            onPause = { viewModel.pauseDownload(app.entity.id) },
                            onResume = { viewModel.installOrUpdate(app) },
                            onCancel = { viewModel.cancelDownload(app.entity.id) },
                            onRetry = { viewModel.retryInstall(app.entity.id) },
                            onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.entity.id) },
                            onOpenInstallHelp = { viewModel.openInstallHelp(app.entity.id) },
                            onOpenUnknownSources = {
                                runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                            },
                            onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.entity.id) },
                            onUninstall = { viewModel.uninstallApp(app.entity.packageName) },
                            onReleaseNotes = { viewModel.showReleaseNotes(app) },
                            onVersionRollback = { viewModel.openVersionRollback(app) },
                            onToggleFavorite = { viewModel.toggleFavorite(app) },
                            onIgnoreVersion = { viewModel.ignoreCurrentVersion(app) },
                            onToggleMute = { viewModel.toggleMuteUpdates(app) }
                        )
                    }
                }

                // 9. ESSENTIALS GROUP (Individual sculpted Play Store cards)
                if (state.essentialApps.isNotEmpty()) {
                    item(key = "header_essentials") {
                        SectionHeader("Essentials")
                    }

                    items(state.essentialApps, key = { "ess_${it.entity.id}" }) { app ->
                        PlayStoreAppCard(
                            item = app,
                            download = state.downloads[app.entity.id],
                            showBuildDate = false,
                            showDescriptionLine = false,
                            onOpenDetail = { onOpenAppDetail(app.entity.id) },
                            onPrimaryClick = { viewModel.onPrimaryAction(app) },
                            onPause = { viewModel.pauseDownload(app.entity.id) },
                            onResume = { viewModel.installOrUpdate(app) },
                            onCancel = { viewModel.cancelDownload(app.entity.id) },
                            onRetry = { viewModel.retryInstall(app.entity.id) },
                            onUninstallAndRetry = { viewModel.uninstallAndRetryInstall(app.entity.id) },
                            onOpenInstallHelp = { viewModel.openInstallHelp(app.entity.id) },
                            onOpenUnknownSources = {
                                runCatching { installPermLauncher.launch(viewModel.createInstallPermissionIntent()) }
                            },
                            onOpenConfirmPrompt = { viewModel.relaunchConfirmationPrompt(app.entity.id) },
                            onUninstall = { viewModel.uninstallApp(app.entity.packageName) },
                            onReleaseNotes = { viewModel.showReleaseNotes(app) },
                            onVersionRollback = { viewModel.openVersionRollback(app) },
                            onToggleFavorite = { viewModel.toggleFavorite(app) },
                            onIgnoreVersion = { viewModel.ignoreCurrentVersion(app) },
                            onToggleMute = { viewModel.toggleMuteUpdates(app) }
                        )
                    }
                }
            }

            item(key = "apps_nav_spacer") {
                Spacer(
                    Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .height(16.dp)
                )
            }
        }
    }

    // Online App Detail Dialog
    selectedOnlineDetail?.let { onlineApp ->
        AlertDialog(
            onDismissRequest = { selectedOnlineDetail = null },
            title = { Text(onlineApp.name) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${onlineApp.source.label} · ${onlineApp.repoOrPkg}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = onlineApp.description,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    HorizontalDivider()
                    Text(
                        text = "Version: ${VersionComparator.normalize(onlineApp.latestVersion)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Package: ${onlineApp.packageName}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (onlineApp.apkSizeBytes > 0L) {
                        Text(
                            text = "Size: ${formatBytes(onlineApp.apkSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val target = onlineApp
                    selectedOnlineDetail = null
                    viewModel.installOnlineApp(target)
                }) {
                    Text("Install")
                }
            },
            dismissButton = {
                Row {
                    val saved = onlineApp.id in state.savedAppIds
                    TextButton(onClick = { viewModel.toggleSaveOnlineApp(onlineApp) }) {
                        Text(if (saved) "Saved" else "Save")
                    }
                    TextButton(onClick = { selectedOnlineDetail = null }) {
                        Text("Close")
                    }
                }
            }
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
                        color = MaterialTheme.colorScheme.primary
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

    // Friendly Android 13+ POST_NOTIFICATIONS Rationale Dialog
    if (showNotifRationale && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AlertDialog(
            onDismissRequest = { showNotifRationale = false },
            title = { Text("Allow update notifications") },
            text = {
                Text("DroidHub checks for app updates in the background and shows one clean summary notification only when a new version is available. You can mute individual apps or configure quiet hours anytime in Settings.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showNotifRationale = false
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showNotifRationale = false }) { Text("Not now") }
            }
        )
    }

    // Optional "Ask before install" confirmation dialog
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

    state.confirmOnlineInstall?.let { app ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConfirmInstallDialog,
            title = { Text("Install ${app.name}?") },
            text = {
                Text(
                    "Download ${app.latestVersion} from ${app.source.label} (${app.repoOrPkg})? Install only apps you trust."
                )
            },
            confirmButton = {
                Button(onClick = viewModel::confirmPendingOnlineInstall) { Text("Install") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissConfirmInstallDialog) { Text("Cancel") }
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
                        text = "2. Keep the system install prompt on screen until it completes. On some devices (MIUI/HyperOS/ColorOS), check if a Play Protect or security prompt appeared behind the screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "3. If a version with a different signing key is installed, uninstall the existing app first and retry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "4. Make sure you have enough free storage space for APK extraction.",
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
}

@Composable
private fun PlayStoreTopChrome(
    query: String,
    onQueryChange: (String) -> Unit,
    isSyncing: Boolean,
    filters: List<String>,
    selectedFilter: String,
    totalUpdatesCount: Int,
    topMenuExpanded: Boolean,
    onTopMenuExpandedChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onCheckNow: () -> Unit,
    onOpenUpdateLog: () -> Unit,
    onSelectFilter: (String) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            // Floating Play Store Search Pill
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .height(52.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("feature_top_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search apps, GitHub & F-Droid",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apps_search_field")
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onCheckNow,
                        enabled = !isSyncing,
                        modifier = Modifier.testTag("apps_check_now_btn")
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Check updates",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenUpdateLog,
                        modifier = Modifier.testTag("apps_open_log_btn")
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = "Update check log",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { onTopMenuExpandedChange(true) },
                            modifier = Modifier.testTag("apps_top_menu_btn")
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = topMenuExpanded,
                            onDismissRequest = { onTopMenuExpandedChange(false) }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Check for updates now") },
                                onClick = {
                                    onTopMenuExpandedChange(false)
                                    onCheckNow()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Update check log") },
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

            // Play Store Tab Strip
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(filters, key = { it }) { chip ->
                    val selected = selectedFilter == chip
                    val label = if (chip == "All") "For you" else chip
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                            .clickable { onSelectFilter(chip) }
                            .padding(horizontal = 4.dp)
                            .testTag("apps_filter_$chip")
                    ) {
                        Row(
                            modifier = Modifier.height(44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            if (chip == "Updates" && totalUpdatesCount > 0) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    }
                                ) {
                                    Text(
                                        text = totalUpdatesCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .height(3.dp)
                                .width(if (selected) 28.dp else 0.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                                )
                        )
                    }
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        }
    }
}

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
    size: Dp = 54.dp,
    cornerRadius: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val brand = remember(item.entity.id, item.entity.category, item.entity.group) {
        resolveBrandStyle(item)
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(brand.startColor, brand.endColor),
                        start = Offset.Zero,
                        end = Offset(this.size.width, this.size.height)
                    )
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = brand.icon,
            contentDescription = item.entity.name,
            tint = Color.White,
            modifier = Modifier.size(size * 0.56f)
        )
    }
}

@Composable
private fun FeaturedAppCard(
    item: StoreAppItem,
    onOpenDetail: () -> Unit,
    onPrimaryAction: () -> Unit
) {
    val brand = remember(item.entity.id) { resolveBrandStyle(item) }
    val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        modifier = Modifier
            .width(272.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onOpenDetail)
            .testTag("featured_card_${item.entity.id}"),
        shape = RoundedCornerShape(24.dp),
        color = surfaceLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(brand.startColor.copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(size.width * 0.85f, size.height * 0.15f),
                            radius = size.width * 0.72f
                        )
                    )
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppBrandAvatar(item = item, size = 56.dp, cornerRadius = 16.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = item.entity.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SubtleStatusChip(
                            text = if (item.status == AppInstallStatus.UPDATE_AVAILABLE) "Update"
                            else item.entity.category
                        )
                        if (isDevBuildRelease(item)) {
                            SubtleStatusChip("Dev")
                        }
                    }
                }
            }
            Text(
                text = item.entity.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val version = item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "Latest"
                val sizeStr = if (item.entity.apkSizeBytes > 0L) " · ${formatBytes(item.entity.apkSizeBytes)}" else ""
                Text(
                    text = "$version$sizeStr",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.status == AppInstallStatus.UPDATE_AVAILABLE) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                val ctaLabel = when (item.status) {
                    AppInstallStatus.UPDATE_AVAILABLE -> "Update"
                    AppInstallStatus.INSTALLED -> "Open"
                    AppInstallStatus.VERSION_UNKNOWN -> "Reinstall"
                    else -> "Get"
                }
                if (item.status == AppInstallStatus.UPDATE_AVAILABLE) {
                    Button(
                        onClick = onPrimaryAction,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(ctaLabel, style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    FilledTonalButton(
                        onClick = onPrimaryAction,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(ctaLabel, style = MaterialTheme.typography.labelMedium)
                    }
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
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenDetail)
            .testTag("recent_card_${item.entity.id}"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppBrandAvatar(item = item, size = 40.dp, cornerRadius = 12.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.entity.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = date,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CombinedMicroGCard(
    combined: CombinedMicroGState,
    active: StoreAppItem,
    download: DownloadTaskState?,
    onSelectMode: (String, String) -> Unit,
    onOpenDetail: () -> Unit,
    onPrimaryClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onUninstallAndRetry: () -> Unit,
    onOpenInstallHelp: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onOpenConfirmPrompt: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenDetail)
            .testTag("apps_microg_combined_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppBrandAvatar(item = active, size = 54.dp, cornerRadius = 16.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = active.entity.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isDevBuildRelease(active)) {
                            SubtleStatusChip("Dev build")
                        }
                    }
                    val installedNorm = active.installedVersion?.let { VersionComparator.normalize(it) }
                    val latestNorm = active.entity.latestVersion?.let { VersionComparator.normalize(it) }
                    val versionLine = when {
                        installedNorm != null && latestNorm != null && active.status == AppInstallStatus.UPDATE_AVAILABLE ->
                            "Installed $installedNorm → Latest $latestNorm"
                        installedNorm != null && latestNorm != null ->
                            "Installed $installedNorm · Latest $latestNorm"
                        installedNorm != null ->
                            "Installed $installedNorm"
                        latestNorm != null ->
                            "Latest $latestNorm"
                        else -> "Sync pending · Tap refresh"
                    }
                    Text(
                        text = versionLine,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (active.status == AppInstallStatus.UPDATE_AVAILABLE) FontWeight.Medium else FontWeight.Normal,
                        color = if (active.status == AppInstallStatus.UPDATE_AVAILABLE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = combined.reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                when (download?.phase) {
                    DownloadPhase.DOWNLOADING -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause download")
                        }
                    }
                    DownloadPhase.PAUSED -> {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download")
                        }
                    }
                    else -> {
                        val ctaLabel = when (active.status) {
                            AppInstallStatus.UPDATE_AVAILABLE -> "Update"
                            AppInstallStatus.INSTALLED -> "Open"
                            AppInstallStatus.VERSION_UNKNOWN -> "Reinstall latest"
                            else -> "Install"
                        }
                        if (active.status == AppInstallStatus.UPDATE_AVAILABLE) {
                            Button(
                                onClick = onPrimaryClick,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("app_action_${active.entity.id}")
                            ) { Text(ctaLabel) }
                        } else {
                            FilledTonalButton(
                                onClick = onPrimaryClick,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("app_action_${active.entity.id}")
                            ) { Text(ctaLabel) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = combined.selectionMode == "AUTO",
                    onClick = { onSelectMode("AUTO", combined.selectedId) },
                    label = { Text("Auto") },
                    modifier = Modifier.testTag("microg_mode_auto")
                )
                FilterChip(
                    selected = combined.selectionMode == "MANUAL" && combined.selectedId == "revanced-gmscore",
                    onClick = { onSelectMode("MANUAL", "revanced-gmscore") },
                    label = { Text("ReVanced GmsCore") },
                    modifier = Modifier.testTag("microg_mode_revanced")
                )
                FilterChip(
                    selected = combined.selectionMode == "MANUAL" && combined.selectedId == "morphe-microg-re",
                    onClick = { onSelectMode("MANUAL", "morphe-microg-re") },
                    label = { Text("Morphe MicroG-RE") },
                    modifier = Modifier.testTag("microg_mode_morphe")
                )
            }

            StoreDownloadProgressFooter(
                download = download,
                onRetry = onRetry,
                onUninstallAndRetry = onUninstallAndRetry,
                onOpenInstallHelp = onOpenInstallHelp,
                onOpenUnknownSources = onOpenUnknownSources,
                onOpenConfirmPrompt = onOpenConfirmPrompt
            )
        }
    }
}

@Composable
private fun OnlineSearchAppRow(
    app: OnlineSearchAppResult,
    isSaved: Boolean,
    download: DownloadTaskState?,
    onOpenDetails: () -> Unit,
    onInstall: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onUninstallAndRetry: () -> Unit,
    onOpenInstallHelp: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onOpenConfirmPrompt: () -> Unit,
    onToggleSave: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetails)
            .testTag("online_app_row_${app.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppAvatarIcon(iconUrl = app.iconUrl, fallbackText = app.name.take(2).uppercase())
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    SubtleStatusChip(app.source.label)
                }
                Text(
                    text = app.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    append(VersionComparator.normalize(app.latestVersion))
                    if (app.apkSizeBytes > 0L) {
                        append(" · ")
                        append(formatBytes(app.apkSizeBytes))
                    }
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onToggleSave,
                modifier = Modifier.testTag("online_save_${app.id}")
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = if (isSaved) "Remove from My apps" else "Save to my list",
                    tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when (download?.phase) {
                DownloadPhase.DOWNLOADING -> {
                    IconButton(onClick = onPause) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pause download")
                    }
                }
                DownloadPhase.PAUSED -> {
                    IconButton(onClick = onResume) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download")
                    }
                }
                else -> {
                    FilledTonalButton(
                        onClick = onInstall,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("online_install_${app.id}")
                    ) {
                        Text("Install")
                    }
                }
            }
        }
        StoreDownloadProgressFooter(
            download = download,
            onRetry = onRetry,
            onUninstallAndRetry = onUninstallAndRetry,
            onOpenInstallHelp = onOpenInstallHelp,
            onOpenUnknownSources = onOpenUnknownSources,
            onOpenConfirmPrompt = onOpenConfirmPrompt
        )
    }
}

@Composable
private fun SavedUserAppRow(
    item: SavedUserAppItem,
    download: DownloadTaskState?,
    onPrimaryClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onUninstallAndRetry: () -> Unit,
    onOpenInstallHelp: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onOpenConfirmPrompt: () -> Unit,
    onRemove: () -> Unit
) {
    val sourceLabel = if (item.entity.source == AppSource.FDROID.name) "F-Droid" else "GitHub"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_app_row_${item.entity.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppAvatarIcon(iconUrl = item.entity.iconUrl, fallbackText = item.entity.name.take(2).uppercase())
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.entity.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    SubtleStatusChip(sourceLabel)
                }
                val ver = buildString {
                    append(item.installedVersion?.let { VersionComparator.normalize(it) } ?: "Saved")
                    append(" · Latest ")
                    append(item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—")
                }
                Text(
                    text = ver,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove from My apps",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when (download?.phase) {
                DownloadPhase.DOWNLOADING -> {
                    IconButton(onClick = onPause) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pause download")
                    }
                }
                DownloadPhase.PAUSED -> {
                    IconButton(onClick = onResume) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download")
                    }
                }
                else -> {
                    val label = when (item.status) {
                        AppInstallStatus.INSTALLED -> "Open"
                        AppInstallStatus.UPDATE_AVAILABLE -> "Update"
                        AppInstallStatus.VERSION_UNKNOWN -> "Reinstall latest"
                        AppInstallStatus.SYSTEM_CONFLICT,
                        AppInstallStatus.NOT_INSTALLED -> "Install"
                    }
                    FilledTonalButton(
                        onClick = onPrimaryClick,
                        enabled = item.status != AppInstallStatus.SYSTEM_CONFLICT,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(label)
                    }
                }
            }
        }
        StoreDownloadProgressFooter(
            download = download,
            onRetry = onRetry,
            onUninstallAndRetry = onUninstallAndRetry,
            onOpenInstallHelp = onOpenInstallHelp,
            onOpenUnknownSources = onOpenUnknownSources,
            onOpenConfirmPrompt = onOpenConfirmPrompt
        )
    }
}

@Composable
private fun AppAvatarIcon(iconUrl: String?, fallbackText: String) {
    Box(
        modifier = Modifier
            .size(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = fallbackText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
        if (!iconUrl.isNullOrBlank()) {
            AsyncImage(
                model = iconUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayStoreAppCard(
    item: StoreAppItem,
    download: DownloadTaskState?,
    showBuildDate: Boolean,
    showDescriptionLine: Boolean,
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
    val buildDate = remember(item.entity.releasePublishedAt) {
        VersionComparator.formatBuildDate(item.entity.releasePublishedAt)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = onOpenDetail,
                onLongClick = { menuExpanded = true }
            )
            .testTag("app_row_${item.entity.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppBrandAvatar(item = item, size = 54.dp, cornerRadius = 16.dp)
                Spacer(Modifier.width(12.dp))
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
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.entity.isFavorite) {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = "Favorite",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (isDevBuildRelease(item)) {
                            SubtleStatusChip("Dev build")
                        }
                    }

                    if (showDescriptionLine) {
                        Text(
                            text = item.entity.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = item.entity.category + if (item.entity.apkSizeBytes > 0L) " · ${formatBytes(item.entity.apkSizeBytes)}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val isPatchedGroup = item.entity.group == "YOUTUBE" ||
                        (item.entity.versionSource == "asset_name" && !item.entity.remoteBuildTag.isNullOrBlank())

                    when {
                        item.status == AppInstallStatus.SYSTEM_CONFLICT -> {
                            Text(
                                text = item.systemConflictTitle ?: "System services present",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        item.entity.sourceUnavailable && item.entity.latestVersion == null -> {
                            val offlineText = buildString {
                                append(item.installedVersion?.let { "Installed ${VersionComparator.normalize(it)} · " } ?: "")
                                append("Sync pending · Pull or tap refresh")
                            }
                            Text(
                                text = offlineText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        item.status == AppInstallStatus.VERSION_UNKNOWN -> {
                            val unknownLine = buildString {
                                append("Installed ")
                                append(item.installedVersion ?: "?")
                                append(" → Latest ")
                                append(item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—")
                            }
                            Text(
                                text = unknownLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        isPatchedGroup -> {
                            val remoteAppVer = item.entity.latestVersion?.let { VersionComparator.normalize(it) }
                            val remoteTag = item.entity.remoteBuildTag?.let { VersionComparator.normalize(it) }
                            val instVer = item.installedVersion?.let { VersionComparator.normalize(it) }
                            val instBuild = item.installedBuildTag?.let { VersionComparator.normalize(it) }
                            val versionDiffLine = buildString {
                                if (instVer != null && remoteAppVer != null) {
                                    append(if (item.status == AppInstallStatus.UPDATE_AVAILABLE) "$instVer → $remoteAppVer" else "Installed $instVer · Latest $remoteAppVer")
                                } else if (instVer != null) {
                                    append("Installed $instVer")
                                } else if (remoteAppVer != null) {
                                    append("Latest $remoteAppVer")
                                } else {
                                    append("Sync pending")
                                }
                                if (!remoteTag.isNullOrBlank()) {
                                    append(" · Build $remoteTag")
                                } else if (!instBuild.isNullOrBlank()) {
                                    append(" · Build $instBuild")
                                }
                                if (showBuildDate && buildDate != null) {
                                    append(" · $buildDate")
                                }
                                if (item.isMuted) append(" · Muted")
                                else if (item.isVersionIgnored) append(" · Ignored")
                            }
                            Text(
                                text = versionDiffLine,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (item.status == AppInstallStatus.UPDATE_AVAILABLE) FontWeight.Medium else FontWeight.Normal,
                                color = if (item.status == AppInstallStatus.UPDATE_AVAILABLE) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        else -> {
                            val installedNorm = item.installedVersion?.let { VersionComparator.normalize(it) }
                            val latestNorm = item.entity.latestVersion?.let { VersionComparator.normalize(it) }
                            val versionLine = buildString {
                                when {
                                    installedNorm != null && latestNorm != null && item.status == AppInstallStatus.UPDATE_AVAILABLE ->
                                        append("$installedNorm → $latestNorm")
                                    installedNorm != null && latestNorm != null ->
                                        append("Installed $installedNorm · Latest $latestNorm")
                                    installedNorm != null ->
                                        append("Installed $installedNorm")
                                    latestNorm != null ->
                                        append("Latest $latestNorm")
                                    else ->
                                        append("Sync pending")
                                }
                                if (showBuildDate && buildDate != null) {
                                    append(" · $buildDate")
                                }
                                if (item.isMuted) {
                                    append(" · Muted")
                                } else if (item.isVersionIgnored) {
                                    append(" · Ignored")
                                }
                            }
                            Text(
                                text = versionLine,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (item.status == AppInstallStatus.UPDATE_AVAILABLE) FontWeight.Medium else FontWeight.Normal,
                                color = if (item.status == AppInstallStatus.UPDATE_AVAILABLE) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))

                when (download?.phase) {
                    DownloadPhase.DOWNLOADING -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause download")
                        }
                    }
                    DownloadPhase.PAUSED -> {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download")
                        }
                    }
                    else -> {
                        when (item.status) {
                            AppInstallStatus.SYSTEM_CONFLICT -> {
                                FilledTonalButton(
                                    onClick = onPrimaryClick,
                                    enabled = false,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("app_action_${item.entity.id}")
                                ) {
                                    Text("Install")
                                }
                            }
                            AppInstallStatus.UPDATE_AVAILABLE -> {
                                if (!item.isMuted && !item.isVersionIgnored) {
                                    Button(
                                        onClick = onPrimaryClick,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("app_action_${item.entity.id}")
                                    ) {
                                        Text("Update")
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = onPrimaryClick,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("app_action_${item.entity.id}")
                                    ) {
                                        Text("Update")
                                    }
                                }
                            }
                            AppInstallStatus.VERSION_UNKNOWN -> {
                                FilledTonalButton(
                                    onClick = onPrimaryClick,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("app_action_${item.entity.id}")
                                ) {
                                    Text("Reinstall latest")
                                }
                            }
                            AppInstallStatus.INSTALLED -> {
                                FilledTonalButton(
                                    onClick = onPrimaryClick,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("app_action_${item.entity.id}")
                                ) {
                                    Text("Open")
                                }
                            }
                            AppInstallStatus.NOT_INSTALLED -> {
                                FilledTonalButton(
                                    onClick = onPrimaryClick,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("app_action_${item.entity.id}")
                                ) {
                                    Text("Install")
                                }
                            }
                        }
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("App details") },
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
                            text = { Text("Release notes") },
                            onClick = {
                                menuExpanded = false
                                onReleaseNotes()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Version rollback") },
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
                            text = { Text(if (item.isMuted) "Unmute updates for this app" else "Mute updates for this app") },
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
                        if (download != null && (download.phase == DownloadPhase.DOWNLOADING || download.phase == DownloadPhase.PAUSED)) {
                            DropdownMenuItem(
                                text = { Text("Cancel download") },
                                onClick = {
                                    menuExpanded = false
                                    onCancel()
                                }
                            )
                        }
                    }
                }
            }
            StoreDownloadProgressFooter(
                download = download,
                onRetry = onRetry,
                onUninstallAndRetry = onUninstallAndRetry,
                onOpenInstallHelp = onOpenInstallHelp,
                onOpenUnknownSources = onOpenUnknownSources,
                onOpenConfirmPrompt = onOpenConfirmPrompt
            )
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
    if (!nm.areNotificationsEnabled()) return true
    val ch = nm.getNotificationChannel(AppUpdateNotificationManager.CHANNEL_ID)
    return ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE
}
