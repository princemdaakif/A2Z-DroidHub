package com.example.feature.store

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GetApp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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

@Composable
fun StoreScreen(
    viewModel: StoreViewModel,
    focusUpdates: Boolean = false,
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
    var isBatteryRestricted by remember { mutableStateOf(isBatteryOptimizationRestricted(context)) }
    var showNotifRationale by remember { mutableStateOf(false) }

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
        isBatteryRestricted = isBatteryOptimizationRestricted(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onScreenResumed()
        hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        isNotifBlocked = isNotificationsBlockedOrMuted(context)
        isBatteryRestricted = isBatteryOptimizationRestricted(context)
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
            listState.animateScrollToItem(3)
        }
    }

    val installPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onReturnedFromInstallPermissionSettings()
    }

    val isOnlineQueryActive = state.searchQuery.trim().length >= 2

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().testTag("apps_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top Search Bar (searches curated catalog + simultaneous GitHub & F-Droid at 2+ chars)
        item(key = "apps_search") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().testTag("apps_search_field"),
                placeholder = { Text("Search GitHub & F-Droid apps") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.cd_search))
                },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear))
                        }
                    } else {
                        IconButton(onClick = { viewModel.syncReleases(force = true) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh catalog")
                        }
                    }
                }
            )
        }

        // 2. Filter Chips Row
        item(key = "apps_filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.filters, key = { it }) { chip ->
                    FilterChip(
                        selected = state.selectedFilter == chip,
                        onClick = { viewModel.selectFilter(chip) },
                        label = { Text(chip) },
                        modifier = Modifier.testTag("apps_filter_$chip")
                    )
                }
            }
        }

        // 2b. Last checked status + "Check now" button
        item(key = "apps_check_status") {
            CleanCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.testTag("apps_check_status_bar")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Last checked: ${formatLastChecked(state.lastUpdateCheckMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (state.isSyncing) {
                                "Checking GitHub releases and pre-releases..."
                            } else {
                                "Checks at app start, on Wi-Fi connect, and every 6 hours"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    FilledTonalButton(
                        onClick = { viewModel.checkNow() },
                        enabled = !state.isSyncing,
                        modifier = Modifier.testTag("apps_check_now_btn")
                    ) {
                        if (state.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Checking")
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Check now")
                        }
                    }
                }
            }
        }

        // 2c. Notification / Battery Optimization Warning Card
        if (isNotifBlocked || isBatteryRestricted) {
            item(key = "apps_checks_warning") {
                val issueText = when {
                    isNotifBlocked && isBatteryRestricted ->
                        "Notifications are disabled and battery optimization may delay background update checks."
                    isNotifBlocked ->
                        "App update notifications are blocked, so new release alerts won't appear."
                    else ->
                        "Battery optimization is restricting background update checks."
                }
                CleanCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.testTag("apps_warning_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Update checks restricted",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = issueText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = {
                                when {
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm -> {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    isNotifBlocked -> {
                                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        }
                                        runCatching { settingsLauncher.launch(intent) }
                                    }
                                    else -> {
                                        val batteryIntent = Intent(
                                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        runCatching { settingsLauncher.launch(batteryIntent) }
                                            .onFailure { runCatching { settingsLauncher.launch(fallback) } }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("apps_warning_fix_btn")
                        ) {
                            Text("Fix")
                        }
                    }
                }
            }
        }

        // Pro option: Skip the install scan for this install (only when user expands/toggles or Shizuku available)
        if (ShizukuManager.isShizukuInstalled(context) || state.skipInstallScanPro) {
            item(key = "pro_skip_scan_card") {
                CleanCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.testTag("store_pro_skip_scan_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Skip the install scan for this install (Pro)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Uses Shizuku to turn off scan only during install, then restores your exact setting immediately afterward. Lowers protection for that install.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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

        // ONLINE SEARCH RESULTS SECTION (2+ characters, debounced 400ms, GitHub + F-Droid merged)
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
                        SubtleShimmerBox(Modifier.fillMaxWidth().height(76.dp))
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
                    item(key = "online_results_card") {
                        CleanCard {
                            state.onlineSearch.results.forEachIndexed { idx, app ->
                                OnlineSearchAppRow(
                                    app = app,
                                    isSaved = app.id in state.savedAppIds,
                                    download = state.downloads[app.id],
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
                                if (idx < state.onlineSearch.results.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Top "Updates available" Section with count badge & "Update all" Button (hidden when 0)
        if (!isOnlineQueryActive && state.totalUpdatesCount > 0) {
            item(key = "apps_updates_section") {
                val allNames = state.updatesAvailable.map { it.entity.name } +
                    state.savedUpdatesAvailable.map { it.entity.name }
                CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Updates available",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                DsUpdateBadge(
                                    count = state.totalUpdatesCount,
                                    modifier = Modifier.testTag("apps_updates_badge")
                                )
                            }
                            Text(
                                text = allNames.joinToString(", "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Button(
                            onClick = viewModel::updateAll,
                            modifier = Modifier.testTag("apps_update_all_btn")
                        ) {
                            Text("Update all")
                        }
                    }
                    if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Spacer(Modifier.height(8.dp))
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
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Get notified when app updates arrive",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

        // MY APPS (User's saved online apps tracked for background updates)
        if ((state.selectedFilter == "My apps" || (state.selectedFilter == "All" && !isOnlineQueryActive)) &&
            state.savedApps.isNotEmpty()
        ) {
            item(key = "header_my_apps") {
                SectionHeader("My apps")
            }
            item(key = "card_my_apps") {
                CleanCard {
                    state.savedApps.forEachIndexed { idx, saved ->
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
                        if (idx < state.savedApps.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                        }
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
            items(5) { SubtleShimmerBox(Modifier.fillMaxWidth().height(76.dp)) }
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
                    subtitle = "Try a different search term or switch back to All."
                )
            }
        } else if (state.selectedFilter != "My apps") {
            // 4. MICROG GROUP — AT THE TOP ABOVE ESSENTIALS
            if (state.microGApps.isNotEmpty()) {
                item(key = "header_microg") {
                    SectionHeader("MicroG")
                }

                item(key = "card_microg_group") {
                    CleanCard(modifier = Modifier.testTag("apps_microg_group")) {
                        state.microGApps.forEachIndexed { idx, app ->
                            CompactAppRow(
                                item = app,
                                download = state.downloads[app.entity.id],
                                showBuildDate = false,
                                showDescriptionLine = true,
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
                            if (idx < state.microGApps.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            }
                        }
                    }
                }

                item(key = "microg_info_note") {
                    Text(
                        text = "MicroG is needed for patched YouTube apps to sign in.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // 5. YOUTUBE GROUP (Pre-patched ReVanced YouTube & Morphe YouTube)
            if (state.youtubeApps.isNotEmpty()) {
                item(key = "header_youtube") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SectionHeader("YouTube")
                        Text(
                            text = "Community-built patched APK. Installed from GitHub releases only.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                item(key = "card_youtube_group") {
                    CleanCard {
                        state.youtubeApps.forEachIndexed { idx, app ->
                            CompactAppRow(
                                item = app,
                                download = state.downloads[app.entity.id],
                                showBuildDate = true,
                                showDescriptionLine = false,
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
                            if (idx < state.youtubeApps.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            }
                        }
                    }
                }
            }

            // 6. ESSENTIALS GROUP
            if (state.essentialApps.isNotEmpty()) {
                item(key = "header_essentials") {
                    SectionHeader("Essentials")
                }

                item(key = "card_essentials_group") {
                    CleanCard {
                        state.essentialApps.forEachIndexed { idx, app ->
                            CompactAppRow(
                                item = app,
                                download = state.downloads[app.entity.id],
                                showBuildDate = false,
                                showDescriptionLine = false,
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
                            if (idx < state.essentialApps.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            }
                        }
                    }
                }
            }
        }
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

    // Install Help Dialog (opened from timeout or install failures)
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
private fun OnlineSearchAppRow(
    app: OnlineSearchAppResult,
    isSaved: Boolean,
    download: DownloadTaskState?,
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
    Column(modifier = Modifier.fillMaxWidth().testTag("online_app_row_${app.id}")) {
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    SubtleStatusChip(app.source.label)
                }
                Text(
                    text = app.description,
                    style = MaterialTheme.typography.bodyMedium,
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
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("online_install_${app.id}")
                    ) {
                        Text("Install")
                    }
                }
            }
        }
        DownloadProgressFooter(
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
    Column(modifier = Modifier.fillMaxWidth().testTag("saved_app_row_${item.entity.id}")) {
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    SubtleStatusChip(sourceLabel)
                }
                val ver = buildString {
                    append(item.installedVersion?.let { "v${VersionComparator.normalize(it)}" } ?: "Saved")
                    append(" · Latest ")
                    append(item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—")
                }
                Text(
                    text = ver,
                    style = MaterialTheme.typography.bodyMedium,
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
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(label)
                    }
                }
            }
        }
        DownloadProgressFooter(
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
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = fallbackText,
            style = MaterialTheme.typography.titleMedium,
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
private fun CompactAppRow(
    item: StoreAppItem,
    download: DownloadTaskState?,
    showBuildDate: Boolean,
    showDescriptionLine: Boolean,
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onReleaseNotes,
                onLongClick = { menuExpanded = true }
            )
            .testTag("app_row_${item.entity.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.entity.iconCode,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.entity.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isDevBuildRelease(item)) {
                        SubtleStatusChip("Dev build")
                    }
                }
                if (showDescriptionLine) {
                    Text(
                        text = item.entity.description,
                        style = MaterialTheme.typography.bodyMedium,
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
                            text = item.systemConflictTitle ?: "Google Play Services is installed (not microG)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.systemConflictReason ?: "Cannot be installed next to real Google services",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    item.entity.sourceUnavailable && item.entity.latestVersion == null -> {
                        val offlineText = buildString {
                            append(item.installedVersion?.let { "v${VersionComparator.normalize(it)} · " } ?: "")
                            append("Source unavailable")
                        }
                        Text(
                            text = offlineText,
                            style = if (showDescriptionLine) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    item.status == AppInstallStatus.VERSION_UNKNOWN -> {
                        val unknownLine = buildString {
                            append("Version unknown · Installed ")
                            append(item.installedVersion ?: "?")
                            append(" · Latest ")
                            append(item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—")
                        }
                        Text(
                            text = unknownLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    isPatchedGroup -> {
                        val remoteAppVer = item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—"
                        val remoteTag = item.entity.remoteBuildTag?.let { VersionComparator.normalize(it) }
                        val remoteSummary = buildString {
                            append("App ")
                            append(remoteAppVer)
                            if (!remoteTag.isNullOrBlank()) {
                                append(" · Build ")
                                append(remoteTag)
                            }
                            if (buildDate != null) {
                                append(" · ")
                                append(buildDate)
                            }
                            if (item.isMuted) append(" · Muted")
                            else if (item.isVersionIgnored) append(" · Ignored")
                        }
                        if (item.installedVersion != null) {
                            val instBuild = item.installedBuildTag?.let { VersionComparator.normalize(it) }
                            val installedSummary = buildString {
                                append("Installed: App ")
                                append(VersionComparator.normalize(item.installedVersion))
                                if (!instBuild.isNullOrBlank()) {
                                    append(" · Build ")
                                    append(instBuild)
                                }
                                item.installedBuildDate?.takeIf { it.isNotBlank() }?.let { d ->
                                    append(" · ")
                                    append(d)
                                }
                            }
                            Text(
                                text = installedSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (item.installedVersion != null) "Latest: $remoteSummary" else remoteSummary,
                            style = MaterialTheme.typography.labelSmall,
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
                        val versionLine = buildString {
                            append(item.installedVersion?.let { "v${VersionComparator.normalize(it)}" } ?: "Not installed")
                            append(" · Latest ")
                            append(item.entity.latestVersion?.let { VersionComparator.normalize(it) } ?: "—")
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
                            style = if (showDescriptionLine) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("app_action_${item.entity.id}")
                            ) {
                                Text("Install")
                            }
                        }
                        AppInstallStatus.UPDATE_AVAILABLE -> {
                            if (!item.isMuted && !item.isVersionIgnored) {
                                Button(
                                    onClick = onPrimaryClick,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("app_action_${item.entity.id}")
                                ) {
                                    Text("Update")
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = onPrimaryClick,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("app_action_${item.entity.id}")
                                ) {
                                    Text("Update")
                                }
                            }
                        }
                        AppInstallStatus.VERSION_UNKNOWN -> {
                            FilledTonalButton(
                                onClick = onPrimaryClick,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("app_action_${item.entity.id}")
                            ) {
                                Text("Reinstall latest")
                            }
                        }
                        AppInstallStatus.INSTALLED -> {
                            FilledTonalButton(
                                onClick = onPrimaryClick,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("app_action_${item.entity.id}")
                            ) {
                                Text("Open")
                            }
                        }
                        AppInstallStatus.NOT_INSTALLED -> {
                            FilledTonalButton(
                                onClick = onPrimaryClick,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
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
        DownloadProgressFooter(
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
private fun DownloadProgressFooter(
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

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun isDevBuildRelease(item: StoreAppItem): Boolean {
    if (item.entity.isPrerelease) return true
    val raw = (item.entity.remoteBuildTag ?: item.entity.latestVersion).orEmpty().lowercase()
    return raw.contains("-dev") || raw.contains("-alpha") || raw.contains("-beta") || raw.contains("-rc")
}

private fun formatLastChecked(epochMs: Long): String {
    if (epochMs <= 0L) return "Never"
    val diffSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86400L -> DateFormat.format("HH:mm", epochMs).toString()
        else -> DateFormat.format("MMM d, HH:mm", epochMs).toString()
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

private fun isBatteryOptimizationRestricted(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return !pm.isIgnoringBatteryOptimizations(context.packageName)
}

