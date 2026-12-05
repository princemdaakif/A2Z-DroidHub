package com.example.feature.tools

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhonelinkSetup
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shortcut
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.feature.dns.DnsScreen
import com.example.feature.dns.DnsViewModel
import com.example.feature.tools.apps.ApkBackupSection
import com.example.feature.tools.apps.AppLockSection
import com.example.feature.tools.apps.BackgroundAppMonitorSection
import com.example.feature.tools.apps.SplitApkInstallerSection
import com.example.feature.tools.device.BatteryToolsSection
import com.example.feature.tools.device.ChargerTesterSection
import com.example.feature.tools.device.ExportDeviceInfoSection
import com.example.feature.tools.device.LiveOverlayControlSection
import com.example.feature.tools.device.PhoneHealthCheckSection
import com.example.feature.tools.device.SensorViewerSection
import com.example.feature.tools.device.ThermalLogSection
import com.example.feature.tools.device.UsedPhoneCheckerSection
import com.example.feature.tools.network.LocalAdBlockVpnSection
import com.example.feature.tools.network.NetworkScannerSection
import com.example.feature.tools.network.WifiInfoSection
import com.example.feature.tools.network.WifiQrShareSection
import com.example.feature.tools.storage.DuplicateFilesFinderSection
import com.example.feature.tools.storage.FileManagerSection
import com.example.feature.tools.storage.JunkCleanerSection
import com.example.feature.tools.storage.LargeFilesFinderSection
import com.example.feature.tools.storage.StorageAnalyzerSection
import com.example.feature.tools.utilities.ScreenMirrorSection

@Composable
fun ToolsScreen(
    viewModel: ToolsViewModel,
    dnsViewModel: DnsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val clipboardEntries by viewModel.clipboardEntries.collectAsStateWithLifecycle()
    val thermalLogs by viewModel.thermalLogs.collectAsStateWithLifecycle()
    val hottestThermalLogs by viewModel.hottestThermalLogs.collectAsStateWithLifecycle()
    val dnsRules by viewModel.dnsRules.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissBanner()
    }

    if (state.activeSection != ToolSection.HUB) {
        BackHandler { viewModel.navigateBackToHub() }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (state.activeSection != ToolSection.HUB) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = viewModel::navigateBackToHub,
                        modifier = Modifier.testTag("tools_subscreen_back")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Tools")
                    }
                    Column {
                        Text(state.activeSection.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            state.activeSection.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider()
            }

            when (state.activeSection) {
                ToolSection.HUB -> ToolsCategoryHub(
                    searchQuery = state.hubSearchQuery,
                    onSearchChange = viewModel::updateHubSearch,
                    expandedCategoryName = settings.lastExpandedToolCategory,
                    recentToolIds = settings.recentToolIds,
                    onToggleCategory = viewModel::selectExpandedCategory,
                    onOpen = viewModel::openSection
                )
                // 1. DEVICE
                ToolSection.BATTERY_TOOLS -> BatteryToolsSection(
                    collector = viewModel.deviceStatsCollector,
                    settings = settings,
                    onUpdateAlerts = viewModel::updateBatteryAlerts
                )
                ToolSection.CHARGER_TESTER -> ChargerTesterSection(collector = viewModel.deviceStatsCollector)
                ToolSection.THERMAL_LOG -> ThermalLogSection(
                    logs = thermalLogs,
                    hottestMoments = hottestThermalLogs,
                    settings = settings,
                    onToggleThermalMonitor = viewModel::toggleThermalMonitor,
                    onToggleHighTempAlert = { on -> viewModel.updateBatteryAlerts(null, null, null, on, null) }
                )
                ToolSection.PHONE_HEALTH -> PhoneHealthCheckSection(collector = viewModel.deviceStatsCollector)
                ToolSection.USED_PHONE_CHECKER -> UsedPhoneCheckerSection(
                    collector = viewModel.deviceStatsCollector,
                    onExportText = viewModel::exportDeviceTextReport,
                    onExportImage = viewModel::exportDeviceImageReport
                )
                ToolSection.HARDWARE -> HardwareTestsSection()
                ToolSection.SENSOR_VIEWER -> SensorViewerSection(collector = viewModel.deviceStatsCollector)
                ToolSection.LIVE_OVERLAY -> LiveOverlayControlSection(
                    settings = settings,
                    onToggleOverlay = viewModel::toggleOverlay,
                    onUpdateStyle = viewModel::updateOverlayStyle
                )
                ToolSection.EXPORT_DEVICE -> ExportDeviceInfoSection(
                    collector = viewModel.deviceStatsCollector,
                    onExportText = viewModel::exportDeviceTextReport,
                    onExportImage = viewModel::exportDeviceImageReport
                )
                // 2. APPS
                ToolSection.APP_MANAGER -> AppManagerSection(state, viewModel)
                ToolSection.PERMISSIONS -> PermissionViewerSection(state, viewModel)
                ToolSection.BACKGROUND_APPS -> BackgroundAppMonitorSection(toolsRepository = viewModel.toolsRepository)
                ToolSection.APK_BACKUP -> ApkBackupSection(apps = state.apps, onNotify = viewModel::postBanner)
                ToolSection.SPLIT_INSTALLER -> SplitApkInstallerSection(onNotify = viewModel::postBanner)
                ToolSection.APP_LOCK -> AppLockSection(
                    apps = state.apps,
                    settings = settings,
                    toolsRepository = viewModel.toolsRepository,
                    onUpdateConfig = viewModel::updateAppLockConfig,
                    onNotify = viewModel::postBanner
                )
                // 3. NETWORK
                ToolSection.PRIVATE_DNS -> DnsScreen(viewModel = dnsViewModel)
                ToolSection.LOCAL_VPN_BLOCKER -> LocalAdBlockVpnSection(
                    settings = settings,
                    rules = dnsRules,
                    installedApps = state.apps,
                    onToggleVpn = viewModel::setVpnEnabled,
                    onAddAllowDomain = viewModel::addAllowDomain,
                    onDeleteRule = viewModel::deleteDnsRule,
                    onUpdateExcludedApps = viewModel::setVpnExcludedApps
                )
                ToolSection.NETWORK -> NetworkToolsSection(state, viewModel)
                ToolSection.WIFI_INFO -> WifiInfoSection()
                ToolSection.WIFI_QR -> WifiQrShareSection()
                ToolSection.NETWORK_SCANNER -> NetworkScannerSection()
                // 4. STORAGE
                ToolSection.STORAGE_ANALYZER -> StorageAnalyzerSection(collector = viewModel.deviceStatsCollector)
                ToolSection.JUNK_CLEANER -> JunkCleanerSection(onNotify = viewModel::postBanner)
                ToolSection.LARGE_FILES -> LargeFilesFinderSection(onNotify = viewModel::postBanner)
                ToolSection.DUPLICATE_FILES -> DuplicateFilesFinderSection(onNotify = viewModel::postBanner)
                ToolSection.FILE_MANAGER -> FileManagerSection(onNotify = viewModel::postBanner)
                // 5. UTILITIES
                ToolSection.SCREEN_MIRROR -> ScreenMirrorSection(onNotify = viewModel::postBanner)
                ToolSection.QR_SCANNER -> QrScannerGeneratorSection(state, viewModel)
                ToolSection.CLIPBOARD -> ClipboardHistorySection(clipboardEntries, viewModel)
                ToolSection.SHORTCUTS -> QuickShortcutsSection()
            }
        }
    }
}

@Composable
private fun ToolsCategoryHub(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    expandedCategoryName: String,
    recentToolIds: List<String>,
    onToggleCategory: (ToolCategory) -> Unit,
    onOpen: (ToolSection) -> Unit
) {
    val allTools = remember { ToolSection.entries.filter { it.category != null } }
    val recentTools = remember(recentToolIds) {
        recentToolIds.mapNotNull { id -> runCatching { ToolSection.valueOf(id) }.getOrNull() }
            .filter { it.category != null }
            .take(5)
    }
    val trimmedQuery = searchQuery.trim().lowercase()
    val searchResults = remember(trimmedQuery) {
        if (trimmedQuery.isBlank()) emptyList()
        else allTools.filter {
            it.title.lowercase().contains(trimmedQuery) ||
                it.subtitle.lowercase().contains(trimmedQuery) ||
                it.category?.title?.lowercase()?.contains(trimmedQuery) == true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("tools_hub_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Search bar at the top
        item(key = "tools_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search tools (DNS, charger, mirror, zip…)") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("tools_search_input")
            )
        }

        // Recent chips row (5 most recently used tools)
        if (trimmedQuery.isBlank() && recentTools.isNotEmpty()) {
            item(key = "tools_recent") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader("Recent")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recentTools, key = { "rec_${it.name}" }) { tool ->
                            AssistChip(
                                onClick = { onOpen(tool) },
                                leadingIcon = {
                                    Icon(iconForTool(tool), contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(tool.title) },
                                modifier = Modifier.testTag("recent_tool_${tool.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        if (trimmedQuery.isNotBlank()) {
            if (searchResults.isEmpty()) {
                item(key = "tools_search_empty") {
                    CleanEmptyState(
                        icon = Icons.Default.Search,
                        title = "No matching tools",
                        subtitle = "Try searching for battery, DNS, Wi-Fi, backup, cleaner, or mirror."
                    )
                }
            } else {
                item(key = "tools_search_results") {
                    CleanCard {
                        searchResults.forEachIndexed { idx, tool ->
                            ToolCompactRow(tool = tool, onOpen = { onOpen(tool) })
                            if (idx < searchResults.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            }
                        }
                    }
                }
            }
        } else {
            // 5 Collapsible categories remembering the last-expanded category in DataStore
            ToolCategory.entries.forEach { category ->
                val toolsInCategory = allTools.filter { it.category == category }
                val expanded = expandedCategoryName.equals(category.name, ignoreCase = true)

                item(key = "cat_${category.name}") {
                    CleanCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleCategory(category) }
                                .padding(vertical = 4.dp)
                                .testTag("tool_cat_${category.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = iconForCategory(category),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = category.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            SubtleStatusChip("${toolsInCategory.size}")
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (expanded) "Collapse ${category.title}" else "Expand ${category.title}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(
                            visible = expanded,
                            enter = fadeIn(tween(180)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                            exit = fadeOut(tween(140)) + shrinkVertically(spring(stiffness = Spring.StiffnessMedium))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                                toolsInCategory.forEachIndexed { idx, tool ->
                                    ToolCompactRow(tool = tool, onOpen = { onOpen(tool) })
                                    if (idx < toolsInCategory.lastIndex) {
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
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

@Composable
private fun ToolCompactRow(
    tool: ToolSection,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .padding(vertical = 10.dp)
            .testTag("tool_row_${tool.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = iconForTool(tool),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open ${tool.title}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun iconForCategory(category: ToolCategory): ImageVector = when (category) {
    ToolCategory.TRANSFER_SHARE -> Icons.Default.SwapHoriz
    ToolCategory.APPS_PACKAGES -> Icons.Default.Apps
    ToolCategory.NETWORK_PRIVACY -> Icons.Default.Wifi
    ToolCategory.DEVICE_HEALTH -> Icons.Default.Devices
    ToolCategory.BATTERY_POWER -> Icons.Default.BatteryChargingFull
    ToolCategory.STORAGE_CLEANER -> Icons.Default.Storage
    ToolCategory.MEDIA_DOWNLOADER -> Icons.Default.PhonelinkSetup
    ToolCategory.AUTOMATION_GAMING -> Icons.Rounded.AutoAwesome
    ToolCategory.PRO_SHIZUKU -> Icons.Default.Security
    ToolCategory.CUSTOMIZE -> Icons.Default.Palette
    ToolCategory.UTILITIES -> Icons.Default.Build
}

private fun iconForTool(section: ToolSection): ImageVector = when (section) {
    ToolSection.BATTERY_TOOLS -> Icons.Default.BatteryChargingFull
    ToolSection.CHARGER_TESTER -> Icons.Default.Speed
    ToolSection.THERMAL_LOG -> Icons.Default.Thermostat
    ToolSection.PHONE_HEALTH -> Icons.Default.HealthAndSafety
    ToolSection.USED_PHONE_CHECKER -> Icons.Default.VerifiedUser
    ToolSection.HARDWARE -> Icons.Default.PhonelinkSetup
    ToolSection.SENSOR_VIEWER -> Icons.Default.Sensors
    ToolSection.LIVE_OVERLAY -> Icons.Default.Layers
    ToolSection.EXPORT_DEVICE -> Icons.Default.Share
    ToolSection.APP_MANAGER -> Icons.Default.Apps
    ToolSection.PERMISSIONS -> Icons.Default.Security
    ToolSection.BACKGROUND_APPS -> Icons.Default.Memory
    ToolSection.APK_BACKUP -> Icons.Default.Backup
    ToolSection.SPLIT_INSTALLER -> Icons.Default.InstallMobile
    ToolSection.APP_LOCK -> Icons.Default.Lock
    ToolSection.PRIVATE_DNS -> Icons.Default.Dns
    ToolSection.LOCAL_VPN_BLOCKER -> Icons.Default.Shield
    ToolSection.NETWORK -> Icons.Default.NetworkCheck
    ToolSection.WIFI_INFO -> Icons.Default.Wifi
    ToolSection.WIFI_QR -> Icons.Default.QrCode2
    ToolSection.NETWORK_SCANNER -> Icons.Default.Lan
    ToolSection.STORAGE_ANALYZER -> Icons.Default.Storage
    ToolSection.JUNK_CLEANER -> Icons.Default.CleaningServices
    ToolSection.LARGE_FILES -> Icons.Default.Folder
    ToolSection.DUPLICATE_FILES -> Icons.Default.ContentCopy
    ToolSection.FILE_MANAGER -> Icons.Default.Folder
    ToolSection.SCREEN_MIRROR -> Icons.Default.Cast
    ToolSection.QR_SCANNER -> Icons.Default.QrCodeScanner
    ToolSection.CLIPBOARD -> Icons.Default.ContentPaste
    ToolSection.SHORTCUTS -> Icons.Default.Shortcut
    ToolSection.HUB -> Icons.Default.Build
}
