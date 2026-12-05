package com.example.feature.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ui.CleanEmptyState
import com.example.feature.automation.AutomationScreen
import com.example.feature.automation.AutomationSubScreen
import com.example.feature.automation.AutomationViewModel
import com.example.feature.dns.DnsScreen
import com.example.feature.dns.DnsViewModel
import com.example.feature.tools.AppManagerSection
import com.example.feature.tools.ClipboardHistorySection
import com.example.feature.tools.HardwareTestsSection
import com.example.feature.tools.NetworkToolsSection
import com.example.feature.tools.PermissionViewerSection
import com.example.feature.tools.QuickShortcutsSection
import com.example.feature.tools.ToolsViewModel
import com.example.feature.tools.apps.ApkBackupSection
import com.example.feature.tools.apps.ApkLanShareScreen
import com.example.feature.tools.apps.AppLockSection
import com.example.feature.tools.apps.AppTimelineScreen
import com.example.feature.tools.apps.AppsExtendedViewModel
import com.example.feature.tools.apps.BackgroundAppMonitorSection
import com.example.feature.tools.apps.BulkUninstallerScreen
import com.example.feature.tools.apps.DisabledHiddenAppsScreen
import com.example.feature.tools.apps.ScreenTimeStatsScreen
import com.example.feature.tools.apps.SplitApkInstallerSection
import com.example.feature.tools.device.AudioToolsScreen
import com.example.feature.tools.device.BatteryToolsSection
import com.example.feature.tools.device.CameraInfoScreen
import com.example.feature.tools.device.ChargerTesterSection
import com.example.feature.tools.device.DecibelMeterScreen
import com.example.feature.tools.device.DeviceExtendedViewModel
import com.example.feature.tools.device.DisplayInfoAndTestsScreen
import com.example.feature.tools.device.ExportDeviceInfoSection
import com.example.feature.tools.device.LiveOverlayControlSection
import com.example.feature.tools.device.PhoneHealthCheckSection
import com.example.feature.tools.device.SecurityCheckScreen
import com.example.feature.tools.device.SensorCompassLevelScreen
import com.example.feature.tools.device.SignalInfoScreen
import com.example.feature.tools.device.ThermalLogSection
import com.example.feature.tools.device.UsedPhoneCheckerSection
import com.example.feature.tools.network.BluetoothScannerScreen
import com.example.feature.tools.network.DataUsageMonitorScreen
import com.example.feature.tools.network.IpDnsLeakTestScreen
import com.example.feature.tools.network.LocalAdBlockVpnSection
import com.example.feature.tools.network.NetworkExtendedViewModel
import com.example.feature.tools.network.NetworkScannerSection
import com.example.feature.tools.network.TracerouteDnsLookupScreen
import com.example.feature.tools.network.WhoisSslCheckerScreen
import com.example.feature.tools.network.WifiAnalyzerScreen
import com.example.feature.tools.network.WifiInfoSection
import com.example.feature.tools.network.WifiQrShareSection
import com.example.feature.tools.storage.DuplicateFilesFinderSection
import com.example.feature.tools.storage.FileManagerSection
import com.example.feature.tools.storage.ImageCompressorScreen
import com.example.feature.tools.storage.JunkCleanerSection
import com.example.feature.tools.storage.LargeFilesFinderSection
import com.example.feature.tools.storage.LeftoverCleanerScreen
import com.example.feature.tools.storage.PrivateVaultScreen
import com.example.feature.tools.storage.SecureDeleteScreen
import com.example.feature.tools.storage.StorageAnalyzerSection
import com.example.feature.tools.storage.StorageExtendedViewModel
import com.example.feature.tools.storage.VideoCompressorScreen
import com.example.feature.tools.utilities.ClockToolsScreen
import com.example.feature.tools.utilities.ColorPickerScreen
import com.example.feature.tools.utilities.EnhancedQrScreen
import com.example.feature.tools.utilities.FlashlightScreen
import com.example.feature.tools.utilities.PasswordToolsScreen
import com.example.feature.tools.utilities.QuickNotesScreen
import com.example.feature.tools.utilities.ScreenFilterScreen
import com.example.feature.tools.utilities.ScreenMirrorSection
import com.example.feature.tools.utilities.TextScannerOcrScreen
import com.example.feature.tools.utilities.TextToolsScreen
import com.example.feature.tools.utilities.UnitConverterCalcScreen
import com.example.feature.tools.utilities.UtilitiesExtendedViewModel
import com.example.feature.diagnostics.DeviceAccuracyCheckScreen
import com.example.feature.diagnostics.HardwareDiagnosticsSuiteScreen
import com.example.feature.diagnostics.OfflinePhoneSpecsScreen
import com.example.feature.downloader.DownloaderDiagnosticsScreen
import com.example.feature.downloader.DownloaderScreen
import com.example.feature.media.BackgroundRemoverScreen
import com.example.feature.media.DocumentScannerScreen
import com.example.feature.media.GifAndVideoTrimmerScreen
import com.example.feature.pclink.PcLinkScreen
import com.example.feature.settings.PermissionCenterScreen
import com.example.feature.settings.TutorialsScreen
import com.example.feature.shizuku.AppFreezerToolScreen
import com.example.feature.shizuku.DebloaterToolScreen
import com.example.feature.shizuku.FirewallToolScreen
import com.example.feature.shizuku.ShizukuProToolsScreen
import com.example.feature.transfer.TransferDiagnosticsSubScreen
import com.example.feature.transfer.TransferViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolRouteHost(
    toolId: String,
    onBack: () -> Unit,
    onOpenToolRoute: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    toolsViewModel: ToolsViewModel = hiltViewModel()
) {
    if (toolId == "automation_hub" || toolId == "automation_builder" || toolId == "automation_history") {
        val autoVm: AutomationViewModel = hiltViewModel()
        val initial = when (toolId) {
            "automation_builder" -> AutomationSubScreen.BUILDER
            "automation_history" -> AutomationSubScreen.HISTORY
            else -> AutomationSubScreen.HOME
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            AutomationScreen(
                viewModel = autoVm,
                initialSubScreen = initial,
                onBack = onBack,
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
            )
        }
        return
    }
    val entry = remember(toolId) { ToolRegistry.findById(toolId) }
    val state by toolsViewModel.uiState.collectAsStateWithLifecycle()
    val settings by toolsViewModel.settings.collectAsStateWithLifecycle()
    val clipboardEntries by toolsViewModel.clipboardEntries.collectAsStateWithLifecycle()
    val thermalLogs by toolsViewModel.thermalLogs.collectAsStateWithLifecycle()
    val hottestThermalLogs by toolsViewModel.hottestThermalLogs.collectAsStateWithLifecycle()
    val dnsRules by toolsViewModel.dnsRules.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var subRoute by remember(toolId) { mutableStateOf<String?>(null) }
    BackHandler(enabled = subRoute != null) { subRoute = null }

    LaunchedEffect(toolId) {
        when (toolId) {
            "app_manager", "permission_audit", "apk_backup", "app_lock", "local_vpn_blocker" ->
                if (state.apps.isEmpty()) toolsViewModel.refreshApps()
            "network_speed" ->
                if (state.ipInfo == null) toolsViewModel.refreshPublicIp()
            "clipboard" -> toolsViewModel.captureCurrentClipboard()
        }
    }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        toolsViewModel.dismissBanner()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = entry?.name ?: "Tool",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("tool_top_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val contentModifier = Modifier.widthIn(max = 760.dp).fillMaxSize()

            when (toolId) {
                // =============================================================
                // 1. DEVICE (15 tools)
                // =============================================================
                "battery_tools" -> BatteryToolsSection(
                    collector = toolsViewModel.deviceStatsCollector,
                    settings = settings,
                    onUpdateAlerts = toolsViewModel::updateBatteryAlerts,
                    modifier = contentModifier
                )
                "charger_tester" -> ChargerTesterSection(
                    collector = toolsViewModel.deviceStatsCollector,
                    modifier = contentModifier
                )
                "thermal_log" -> ThermalLogSection(
                    logs = thermalLogs,
                    hottestMoments = hottestThermalLogs,
                    settings = settings,
                    onToggleThermalMonitor = toolsViewModel::toggleThermalMonitor,
                    onToggleHighTempAlert = { on -> toolsViewModel.updateBatteryAlerts(null, null, null, on, null) },
                    modifier = contentModifier
                )
                "phone_health" -> PhoneHealthCheckSection(
                    collector = toolsViewModel.deviceStatsCollector,
                    modifier = contentModifier
                )
                "used_phone_checker" -> UsedPhoneCheckerSection(
                    collector = toolsViewModel.deviceStatsCollector,
                    onExportText = toolsViewModel::exportDeviceTextReport,
                    onExportImage = toolsViewModel::exportDeviceImageReport,
                    modifier = contentModifier
                )
                "hardware_tests" -> HardwareTestsSection(modifier = contentModifier)
                "display_info_tests" -> {
                    val vm: DeviceExtendedViewModel = hiltViewModel()
                    DisplayInfoAndTestsScreen(viewModel = vm, modifier = contentModifier)
                }
                "camera_info" -> {
                    val vm: DeviceExtendedViewModel = hiltViewModel()
                    CameraInfoScreen(viewModel = vm, modifier = contentModifier)
                }
                "audio_tools" -> AudioToolsScreen(modifier = contentModifier)
                "decibel_meter" -> {
                    val vm: DeviceExtendedViewModel = hiltViewModel()
                    DecibelMeterScreen(viewModel = vm, modifier = contentModifier)
                }
                "sensor_tools" -> {
                    val vm: DeviceExtendedViewModel = hiltViewModel()
                    SensorCompassLevelScreen(viewModel = vm, modifier = contentModifier)
                }
                "signal_info" -> {
                    val vm: DeviceExtendedViewModel = hiltViewModel()
                    SignalInfoScreen(viewModel = vm, modifier = contentModifier)
                }
                "security_check" -> {
                    val vm: DeviceExtendedViewModel = hiltViewModel()
                    SecurityCheckScreen(viewModel = vm, modifier = contentModifier)
                }
                "live_overlay" -> LiveOverlayControlSection(
                    settings = settings,
                    onToggleOverlay = toolsViewModel::toggleOverlay,
                    onUpdateStyle = toolsViewModel::updateOverlayStyle,
                    modifier = contentModifier
                )
                "export_device" -> ExportDeviceInfoSection(
                    collector = toolsViewModel.deviceStatsCollector,
                    onExportText = toolsViewModel::exportDeviceTextReport,
                    onExportImage = toolsViewModel::exportDeviceImageReport,
                    modifier = contentModifier
                )

                // =============================================================
                // 2. APPS (11 tools)
                // =============================================================
                "app_manager" -> AppManagerSection(state, toolsViewModel, modifier = contentModifier)
                "bulk_uninstaller" -> {
                    val vm: AppsExtendedViewModel = hiltViewModel()
                    BulkUninstallerScreen(viewModel = vm, modifier = contentModifier)
                }
                "app_timeline" -> {
                    val vm: AppsExtendedViewModel = hiltViewModel()
                    AppTimelineScreen(viewModel = vm, modifier = contentModifier)
                }
                "disabled_apps" -> {
                    val vm: AppsExtendedViewModel = hiltViewModel()
                    DisabledHiddenAppsScreen(viewModel = vm, modifier = contentModifier)
                }
                "screen_time" -> {
                    val vm: AppsExtendedViewModel = hiltViewModel()
                    ScreenTimeStatsScreen(viewModel = vm, modifier = contentModifier)
                }
                "permission_audit" -> PermissionViewerSection(state, toolsViewModel, modifier = contentModifier)
                "background_apps" -> BackgroundAppMonitorSection(toolsRepository = toolsViewModel.toolsRepository, modifier = contentModifier)
                "apk_backup" -> ApkBackupSection(apps = state.apps, onNotify = toolsViewModel::postBanner, modifier = contentModifier)
                "split_installer" -> SplitApkInstallerSection(onNotify = toolsViewModel::postBanner, modifier = contentModifier)
                "apk_lan_share" -> {
                    val vm: AppsExtendedViewModel = hiltViewModel()
                    ApkLanShareScreen(viewModel = vm, modifier = contentModifier)
                }
                "app_lock" -> AppLockSection(
                    apps = state.apps,
                    settings = settings,
                    toolsRepository = toolsViewModel.toolsRepository,
                    onUpdateConfig = toolsViewModel::updateAppLockConfig,
                    onNotify = toolsViewModel::postBanner,
                    modifier = contentModifier
                )

                // =============================================================
                // 3. NETWORK (12 tools)
                // =============================================================
                "private_dns" -> {
                    val dnsVm: DnsViewModel = hiltViewModel()
                    DnsScreen(viewModel = dnsVm, modifier = contentModifier)
                }
                "local_vpn_blocker" -> LocalAdBlockVpnSection(
                    settings = settings,
                    rules = dnsRules,
                    installedApps = state.apps,
                    onToggleVpn = toolsViewModel::setVpnEnabled,
                    onAddAllowDomain = toolsViewModel::addAllowDomain,
                    onDeleteRule = toolsViewModel::deleteDnsRule,
                    onUpdateExcludedApps = toolsViewModel::setVpnExcludedApps,
                    modifier = contentModifier
                )
                "network_speed" -> NetworkToolsSection(state, toolsViewModel, modifier = contentModifier)
                "wifi_info" -> WifiInfoSection(modifier = contentModifier)
                "wifi_analyzer" -> {
                    val vm: NetworkExtendedViewModel = hiltViewModel()
                    WifiAnalyzerScreen(viewModel = vm, modifier = contentModifier)
                }
                "wifi_qr" -> WifiQrShareSection(modifier = contentModifier)
                "network_scanner" -> NetworkScannerSection(modifier = contentModifier)
                "data_usage" -> {
                    val vm: NetworkExtendedViewModel = hiltViewModel()
                    DataUsageMonitorScreen(viewModel = vm, modifier = contentModifier)
                }
                "traceroute_dns" -> {
                    val vm: NetworkExtendedViewModel = hiltViewModel()
                    TracerouteDnsLookupScreen(viewModel = vm, modifier = contentModifier)
                }
                "whois_ssl" -> {
                    val vm: NetworkExtendedViewModel = hiltViewModel()
                    WhoisSslCheckerScreen(viewModel = vm, modifier = contentModifier)
                }
                "bluetooth_scanner" -> {
                    val vm: NetworkExtendedViewModel = hiltViewModel()
                    BluetoothScannerScreen(viewModel = vm, modifier = contentModifier)
                }
                "ip_dns_leak" -> {
                    val vm: NetworkExtendedViewModel = hiltViewModel()
                    IpDnsLeakTestScreen(viewModel = vm, modifier = contentModifier)
                }

                // =============================================================
                // 4. STORAGE (10 tools)
                // =============================================================
                "storage_analyzer" -> StorageAnalyzerSection(collector = toolsViewModel.deviceStatsCollector, modifier = contentModifier)
                "junk_cleaner" -> JunkCleanerSection(onNotify = toolsViewModel::postBanner, modifier = contentModifier)
                "leftover_cleaner" -> {
                    val vm: StorageExtendedViewModel = hiltViewModel()
                    LeftoverCleanerScreen(viewModel = vm, modifier = contentModifier)
                }
                "large_files" -> LargeFilesFinderSection(onNotify = toolsViewModel::postBanner, modifier = contentModifier)
                "duplicate_files" -> DuplicateFilesFinderSection(onNotify = toolsViewModel::postBanner, modifier = contentModifier)
                "file_manager" -> FileManagerSection(onNotify = toolsViewModel::postBanner, modifier = contentModifier)
                "image_compressor" -> {
                    val vm: StorageExtendedViewModel = hiltViewModel()
                    ImageCompressorScreen(viewModel = vm, modifier = contentModifier)
                }
                "video_compressor" -> {
                    val vm: StorageExtendedViewModel = hiltViewModel()
                    VideoCompressorScreen(viewModel = vm, modifier = contentModifier)
                }
                "private_vault" -> {
                    val vm: StorageExtendedViewModel = hiltViewModel()
                    PrivateVaultScreen(viewModel = vm, savedPin = settings.appLockPin, modifier = contentModifier)
                }
                "secure_delete" -> {
                    val vm: StorageExtendedViewModel = hiltViewModel()
                    SecureDeleteScreen(viewModel = vm, modifier = contentModifier)
                }

                // =============================================================
                // 5. UTILITIES (13 tools)
                // =============================================================
                "screen_mirror" -> ScreenMirrorSection(onNotify = toolsViewModel::postBanner, modifier = contentModifier)
                "qr_scanner" -> {
                    val vm: UtilitiesExtendedViewModel = hiltViewModel()
                    EnhancedQrScreen(viewModel = vm, modifier = contentModifier)
                }
                "clipboard" -> ClipboardHistorySection(clipboardEntries, toolsViewModel, modifier = contentModifier)
                "flashlight" -> FlashlightScreen(modifier = contentModifier)
                "clock_tools" -> ClockToolsScreen(modifier = contentModifier)
                "unit_converter" -> UnitConverterCalcScreen(modifier = contentModifier)
                "password_tools" -> {
                    val vm: UtilitiesExtendedViewModel = hiltViewModel()
                    PasswordToolsScreen(viewModel = vm, modifier = contentModifier)
                }
                "quick_notes" -> {
                    val vm: UtilitiesExtendedViewModel = hiltViewModel()
                    QuickNotesScreen(viewModel = vm, modifier = contentModifier)
                }
                "ocr_scanner" -> {
                    val vm: UtilitiesExtendedViewModel = hiltViewModel()
                    TextScannerOcrScreen(viewModel = vm, modifier = contentModifier)
                }
                "color_picker" -> {
                    val vm: UtilitiesExtendedViewModel = hiltViewModel()
                    ColorPickerScreen(viewModel = vm, modifier = contentModifier)
                }
                "text_tools" -> {
                    val vm: UtilitiesExtendedViewModel = hiltViewModel()
                    TextToolsScreen(viewModel = vm, modifier = contentModifier)
                }
                "screen_filters" -> {
                    val vm: UtilitiesExtendedViewModel = hiltViewModel()
                    ScreenFilterScreen(viewModel = vm, modifier = contentModifier)
                }
                "quick_shortcuts" -> QuickShortcutsSection(modifier = contentModifier)

                "video_downloader" -> {
                    if (subRoute == "downloader_diagnostics") {
                        DownloaderDiagnosticsScreen(onBack = { subRoute = null }, modifier = contentModifier)
                    } else {
                        DownloaderScreen(
                            onSendToTransfer = { onBack() },
                            onOpenDiagnostics = { subRoute = "downloader_diagnostics" },
                            modifier = contentModifier
                        )
                    }
                }
                "downloader_diagnostics" -> DownloaderDiagnosticsScreen(onBack = onBack, modifier = contentModifier)
                "device_accuracy_check" -> DeviceAccuracyCheckScreen(onBack = onBack, modifier = contentModifier)
                "pc_link" -> PcLinkScreen(modifier = contentModifier)
                "hardware_diagnostics_suite" -> HardwareDiagnosticsSuiteScreen()
                "phone_specs_lookup" -> OfflinePhoneSpecsScreen()
                "shizuku_pro_tools" -> ShizukuProToolsScreen(onOpenToolRoute = onOpenToolRoute)
                "shizuku_debloater" -> DebloaterToolScreen(modifier = contentModifier)
                "shizuku_freezer" -> AppFreezerToolScreen(modifier = contentModifier)
                "shizuku_firewall" -> FirewallToolScreen(
                    onOpenVpnBlocker = { onOpenToolRoute("tool/local_vpn_blocker") },
                    modifier = contentModifier
                )
                "shizuku_component_blocker" -> ShizukuProToolsScreen(
                    initialTab = 1,
                    initialToolKey = "component_blocker",
                    onOpenToolRoute = onOpenToolRoute
                )
                "shizuku_advanced_installer" -> ShizukuProToolsScreen(
                    initialTab = 0,
                    initialToolKey = "advanced_installer",
                    onOpenToolRoute = onOpenToolRoute
                )
                "shizuku_doze_standby" -> ShizukuProToolsScreen(
                    initialTab = 0,
                    initialToolKey = "doze_standby",
                    onOpenToolRoute = onOpenToolRoute
                )
                "shizuku_wakeup_inspector" -> ShizukuProToolsScreen(
                    initialTab = 0,
                    initialToolKey = "wakeup_inspector",
                    onOpenToolRoute = onOpenToolRoute
                )
                "shizuku_job_manager" -> ShizukuProToolsScreen(
                    initialTab = 0,
                    initialToolKey = "job_manager",
                    onOpenToolRoute = onOpenToolRoute
                )
                "permission_center" -> PermissionCenterScreen(
                    onOpenToolRoute = onOpenToolRoute,
                    modifier = contentModifier
                )
                "pro_tutorials" -> TutorialsScreen(
                    onOpenToolRoute = onOpenToolRoute,
                    modifier = contentModifier
                )
                "transfer_diagnostics" -> {
                    val tvm: TransferViewModel = hiltViewModel()
                    TransferDiagnosticsSubScreen(transferLogDao = tvm.transferLogDao, modifier = contentModifier)
                }
                "document_scanner" -> DocumentScannerScreen(modifier = contentModifier)
                "gif_video_trimmer" -> GifAndVideoTrimmerScreen(modifier = contentModifier)
                "bg_remover" -> BackgroundRemoverScreen(modifier = contentModifier)

                else -> CleanEmptyState(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    title = "Tool unavailable",
                    subtitle = "Return to the dashboard to choose a tool.",
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}
