package com.example.feature.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.SubtleShimmerBox
import com.example.feature.dashboard.ObsidianPalette

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenChargeGuard: () -> Unit = {},
    onOpenAccuracyCheck: () -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    showCompactHeader: Boolean = true,
    isTabActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tracking by viewModel.batteryTracking.collectAsStateWithLifecycle()
    val liveMonitor by viewModel.liveMonitorEnabled.collectAsStateWithLifecycle()
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val chargeGuard by viewModel.chargeGuardConfig.collectAsStateWithLifecycle()
    val liveSensor by viewModel.liveSensor.collectAsStateWithLifecycle()
    val ramHistory by viewModel.ramHistory.collectAsStateWithLifecycle()
    val rootEnv by viewModel.rootEnv.collectAsStateWithLifecycle()
    val isCheckingRoot by viewModel.isCheckingRoot.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showNotifRationale by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var activeTooltip by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedDetailCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }

    LaunchedEffect(selectedDetailCategoryId) {
        val cat = selectedDetailCategoryId?.let { id ->
            DeviceInfoCategory.entries.firstOrNull { it.id == id }
        }
        viewModel.selectCategory(cat)
    }

    // Pause live telemetry & unregister active sensors when tab is hidden or app is backgrounded
    DisposableEffect(lifecycleOwner, isTabActive) {
        val isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        viewModel.setScreenActive(isTabActive && isResumed)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setScreenActive(isTabActive)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> viewModel.setScreenActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setScreenActive(false)
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.setLiveMonitorEnabled(true)
    }

    if (state.showBatteryHistoryScreen) {
        BackHandler { viewModel.openBatteryHistory(false) }
        BatteryHistoryScreen(
            tracking = tracking,
            onBack = { viewModel.openBatteryHistory(false) },
            modifier = modifier
        )
        return
    }

    val activeDetailReport = remember(state.reports, selectedDetailCategoryId) {
        selectedDetailCategoryId?.let { id -> state.reports.firstOrNull { it.category.id == id } }
    }
    if (activeDetailReport != null) {
        BackHandler {
            viewModel.stopLiveSensor()
            selectedDetailCategoryId = null
        }
        DeviceCategoryDetailContent(
            report = activeDetailReport,
            snapshot = state.snapshot,
            ramHistory = ramHistory,
            liveSensor = liveSensor,
            userSettings = userSettings,
            tracking = tracking,
            onBack = {
                viewModel.stopLiveSensor()
                selectedDetailCategoryId = null
            },
            onCopyRow = { label, value ->
                viewModel.copySingleValue(label, value)
                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
            },
            onShowTooltip = { title, desc -> activeTooltip = title to desc },
            onTapSensor = { type, name -> viewModel.startLiveSensor(type, name) },
            onStopSensor = viewModel::stopLiveSensor,
            onOpenBatteryHistory = { viewModel.openBatteryHistory(true) },
            onSetLevelAlert = viewModel::setBatteryLevelAlert,
            onSetFullAlert = viewModel::setBatteryFullAlert,
            onSetTempAlert = viewModel::setBatteryTempAlert,
            rootEnv = rootEnv,
            isCheckingRoot = isCheckingRoot,
            onRequestRecheckRoot = viewModel::requestOrRecheckRootAccess,
            modifier = modifier
        )
        activeTooltip?.let { (title, description) ->
            AlertDialog(
                onDismissRequest = { activeTooltip = null },
                containerColor = ObsidianPalette.Surface,
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianPalette.TextPrimary
                    )
                },
                text = {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObsidianPalette.TextSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = { activeTooltip = null }) {
                        Text("Got it", color = ObsidianPalette.NavSelected)
                    }
                }
            )
        }
        return
    }

    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(state.searchQuery) {
        val trimmed = state.searchQuery.trim()
        if (trimmed.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(120L)
            debouncedQuery = trimmed
        }
    }
    val query = debouncedQuery
    val searchResults = remember(state.reports, debouncedQuery) {
        if (debouncedQuery.isBlank()) emptyList()
        else state.reports.flatMap { cat ->
            cat.rows.filter {
                it.label.contains(debouncedQuery, ignoreCase = true) ||
                    it.value.contains(debouncedQuery, ignoreCase = true) ||
                    cat.category.title.contains(debouncedQuery, ignoreCase = true)
            }.map { Triple(cat.category, cat.category.title, it) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
    ) {
        if (showCompactHeader) {
            MyDeviceCompactHeader(
                isLiveActive = state.isLiveActive,
                onExportClick = { showExportSheet = true },
                onAccuracyCheckClick = onOpenAccuracyCheck,
                onSettingsClick = onOpenSettings
            )
        }

        if (!state.isLoaded) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SubtleShimmerBox(Modifier.fillMaxWidth().height(152.dp))
                SubtleShimmerBox(Modifier.fillMaxWidth().height(48.dp))
                SubtleShimmerBox(Modifier.fillMaxWidth().height(64.dp))
                SubtleShimmerBox(Modifier.fillMaxWidth().height(72.dp))
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .testTag("home_device_info_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                // 1. Flagship Gradient Hero Device Card (3 circular ring meters, no battery %)
                item(key = "phone_summary_card") {
                    FlagshipDeviceHeroCard(
                        snapshot = state.snapshot,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                // 2. Compact 2-Chip Quick Monitors Row (Charge Guard & Live Status)
                item(key = "home_quick_monitors") {
                    QuickMonitorsStrip(
                        chargeGuardEnabled = chargeGuard.enabled,
                        chargeGuardTargetPct = chargeGuard.targetPct,
                        liveMonitorEnabled = liveMonitor,
                        onOpenChargeGuard = onOpenChargeGuard,
                        onToggleChargeGuard = viewModel::toggleChargeGuard,
                        onToggleLiveMonitor = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val ok = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (ok) viewModel.setLiveMonitorEnabled(true)
                                else showNotifRationale = true
                            } else {
                                viewModel.setLiveMonitorEnabled(enable)
                            }
                        },
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }

                // 3. When searching, keep search bar directly above results; otherwise show Details grid + bottom search pill.
                if (state.searchQuery.isNotBlank() || query.isNotBlank()) {
                    item(key = "home_search_bar") {
                        ObsidianPillSearchBar(
                            query = state.searchQuery,
                            onQueryChange = viewModel::setSearchQuery,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                    }
                    item(key = "search_results_header") {
                        Text(
                            text = "${searchResults.size} matches across all categories",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianPalette.CatTransfer,
                            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                        )
                    }
                    if (searchResults.isEmpty()) {
                        item(key = "search_empty") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = ObsidianPalette.Surface,
                                border = null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No specifications matched \"$query\". Try Widevine, OIS, 5G, Vulkan, cycles, or sensor names.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianPalette.TextSecondary,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = searchResults,
                            key = { idx, (category, _, row) -> "search_${category.id}_${row.label}_$idx" }
                        ) { idx, (category, catTitle, row) ->
                            val isFirst = idx == 0
                            val isLast = idx == searchResults.lastIndex
                            val rowShape = RoundedCornerShape(
                                topStart = if (isFirst) 18.dp else 0.dp,
                                topEnd = if (isFirst) 18.dp else 0.dp,
                                bottomStart = if (isLast) 18.dp else 0.dp,
                                bottomEnd = if (isLast) 18.dp else 0.dp
                            )
                            val accent = deviceCategoryAccent(category)
                            Surface(
                                shape = rowShape,
                                color = ObsidianPalette.Surface,
                                border = null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = 14.dp,
                                            end = 14.dp,
                                            top = if (isFirst) 4.dp else 0.dp,
                                            bottom = if (isLast) 4.dp else 0.dp
                                        )
                                ) {
                                    SpecKeyValueRow(
                                        row = row,
                                        highlightQuery = query,
                                        accent = accent,
                                        categoryTag = catTitle,
                                        onRowTap = {
                                            viewModel.copySingleValue(row.label, row.value)
                                            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                        },
                                        onTooltipTap = row.tooltip?.let { tip ->
                                            { activeTooltip = row.label to tip }
                                        }
                                    )
                                    if (!isLast) {
                                        HorizontalDivider(
                                            thickness = 0.6.dp,
                                            color = ObsidianPalette.InsetDivider
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item(key = "details_section_header") {
                        Text(
                            text = "Details",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            ),
                            color = ObsidianPalette.TextPrimary,
                            modifier = Modifier
                                .padding(bottom = 12.dp)
                                .testTag("my_device_details_header")
                        )
                    }
                    item(key = "device_category_grid") {
                        DeviceCategoryGridTwoColumn(
                            reports = state.reports,
                            onSelectCategory = { cat -> selectedDetailCategoryId = cat.id },
                            modifier = Modifier.padding(bottom = 16.dp)
                        )
                    }
                    item(key = "home_search_bar") {
                        ObsidianPillSearchBar(
                            query = state.searchQuery,
                            onQueryChange = viewModel::setSearchQuery,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    item(key = "bottom_spacer") {
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }

    if (showExportSheet) {
        ExportDeviceReportBottomSheet(
            onDismiss = { showExportSheet = false },
            onExportPdf = {
                viewModel.exportAsPdf { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onExportJson = {
                viewModel.exportAsJson { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onCopyText = {
                viewModel.copyAllReportAsync { ok ->
                    if (ok) Toast.makeText(context, "Copied full device report", Toast.LENGTH_SHORT).show()
                }
            },
            onShareMarkdown = viewModel::shareMarkdownReport,
            onSaveShareSpecCard = viewModel::exportAsImage
        )
    }

    activeTooltip?.let { (title, description) ->
        AlertDialog(
            onDismissRequest = { activeTooltip = null },
            containerColor = ObsidianPalette.Surface,
            title = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianPalette.TextPrimary
                )
            },
            text = {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObsidianPalette.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { activeTooltip = null }) {
                    Text("Got it", color = ObsidianPalette.CatTransfer)
                }
            }
        )
    }

    if (showNotifRationale) {
        AlertDialog(
            onDismissRequest = { showNotifRationale = false },
            containerColor = ObsidianPalette.Surface,
            title = {
                Text(
                    text = "Allow notifications",
                    color = ObsidianPalette.TextPrimary
                )
            },
            text = {
                Text(
                    text = "Notification permission is needed to keep the live battery temperature and RAM monitor visible in your status bar.",
                    color = ObsidianPalette.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showNotifRationale = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }) { Text("Allow", color = ObsidianPalette.CatTransfer) }
            },
            dismissButton = {
                TextButton(onClick = { showNotifRationale = false }) {
                    Text("Not now", color = ObsidianPalette.TextSecondary)
                }
            }
        )
    }
}
