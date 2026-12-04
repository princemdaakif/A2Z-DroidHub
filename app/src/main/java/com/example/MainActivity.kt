package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.crash.GlobalCrashHandler
import com.example.core.display.RefreshRateManager
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettings
import com.example.feature.automation.AutomationScreen
import com.example.feature.automation.AutomationViewModel
import com.example.feature.dashboard.CategoryToolsScreen
import com.example.feature.dashboard.DashboardScreen
import com.example.feature.dashboard.DashboardViewModel
import com.example.feature.dashboard.ToolRouteHost
import com.example.feature.home.HomeScreen
import com.example.feature.home.HomeViewModel
import com.example.feature.home.widget.WidgetPickerScreen
import com.example.feature.settings.LastCrashReportScreen
import com.example.feature.settings.SettingsScreen
import com.example.feature.settings.SettingsViewModel
import com.example.feature.store.StoreScreen
import com.example.feature.store.StoreViewModel
import com.example.feature.store.UpdateCheckLogScreen
import com.example.feature.tools.ToolCategory
import com.example.feature.transfer.PendingQuickShareHolder
import com.example.feature.transfer.TransferScreen
import com.example.feature.transfer.TransferViewModel
import com.example.ui.theme.DroidHubTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

/**
 * Single-activity Dashboard-Only host for A2Z DroidHub.
 * Every screen's ViewModel is lazy-loaded inside its own composable destination so no sensor,
 * scan, or background collector starts until that screen is actually opened.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var preferencesRepository: PreferencesRepository

    private val pendingRouteFlow = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleIncomingIntent(intent)

        setContent {
            val settings by preferencesRepository.settingsFlow
                .collectAsStateWithLifecycle(initialValue = UserSettings())
            val pendingRoute by pendingRouteFlow.collectAsStateWithLifecycle()

            LaunchedEffect(settings.preferredRefreshRateHz) {
                RefreshRateManager.applyToActivity(this@MainActivity, settings.preferredRefreshRateHz)
            }

            val baseDensity = LocalDensity.current
            val textScaleMultiplier = when (settings.textScaleLevel) {
                "SMALL" -> 0.90f
                "LARGE" -> 1.15f
                else -> 1.0f
            }

            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = baseDensity.fontScale * textScaleMultiplier
                )
            ) {
                DroidHubTheme(
                    themeMode = settings.themeMode,
                    dynamicColor = settings.dynamicColorEnabled,
                    accent = settings.accent
                ) {
                    DroidHubDashboardNavHost(
                        reduceAnimations = settings.reduceAnimations,
                        pendingRoute = pendingRoute,
                        onConsumePendingRoute = { pendingRouteFlow.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action == android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED ||
            action == android.nfc.NfcAdapter.ACTION_TAG_DISCOVERED ||
            action == android.nfc.NfcAdapter.ACTION_TECH_DISCOVERED
        ) {
            val tag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(android.nfc.NfcAdapter.EXTRA_TAG, android.nfc.Tag::class.java)
            } else {
                intent.getParcelableExtra(android.nfc.NfcAdapter.EXTRA_TAG)
            }
            val hexId = tag?.id?.joinToString("") { "%02X".format(it) }.orEmpty().ifBlank { "NFC_TAG" }
            com.example.feature.automation.AutomationTriggerBus.emit("NFC", hexId)
            pendingRouteFlow.value = "automation"
            return
        }
        if (action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
            if (sharedText.contains("http://") || sharedText.contains("https://")) {
                val extractedUrl = Regex("https?://\\S+").find(sharedText)?.value ?: sharedText
                com.example.feature.downloader.PendingDownloadUrlHolder.offer(extractedUrl)
                pendingRouteFlow.value = "downloader"
                return
            }
        }
        if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE) {
            val uris = mutableListOf<Uri>()
            if (action == Intent.ACTION_SEND) {
                val single = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (single != null) uris += single
            } else {
                val multi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (multi != null) uris += multi
            }
            if (uris.isNotEmpty()) {
                PendingQuickShareHolder.offer(uris)
                pendingRouteFlow.value = "transfer"
                return
            }
        }
        if (action == Intent.ACTION_VIEW && intent.data != null) {
            val uri = intent.data!!
            PendingQuickShareHolder.offer(listOf(uri))
            pendingRouteFlow.value = "transfer"
            return
        }
        intent.getStringExtra(EXTRA_START_ROUTE)?.takeIf { it.isNotBlank() }?.let {
            pendingRouteFlow.value = it
        }
    }

    companion object {
        const val EXTRA_START_ROUTE = "extra_start_route"
    }
}

@Composable
private fun DroidHubDashboardNavHost(
    reduceAnimations: Boolean,
    pendingRoute: String?,
    onConsumePendingRoute: () -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    var showUnreadCrashDialog by remember { mutableStateOf(GlobalCrashHandler.hasUnreadCrash(context)) }

    DisposableEffect(navController) {
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, destination, arguments ->
            val toolId = arguments?.getString("toolId")
            val route = destination.route.orEmpty()
            GlobalCrashHandler.recordCurrentScreen(if (!toolId.isNullOrBlank()) "tool/$toolId" else route)
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    if (showUnreadCrashDialog) {
        AlertDialog(
            onDismissRequest = {
                GlobalCrashHandler.markCrashRead(context)
                showUnreadCrashDialog = false
            },
            title = { Text("The app closed unexpectedly") },
            text = { Text("A crash report was saved automatically. You can view or copy it now.") },
            confirmButton = {
                Button(
                    onClick = {
                        GlobalCrashHandler.markCrashRead(context)
                        showUnreadCrashDialog = false
                        navController.navigate("last_crash_report") { launchSingleTop = true }
                    },
                    modifier = Modifier.testTag("crash_dialog_view_btn")
                ) { Text("View report") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        GlobalCrashHandler.readLastCrashReport(context)?.let {
                            GlobalCrashHandler.copyCrashReport(context, it)
                        }
                        GlobalCrashHandler.markCrashRead(context)
                        showUnreadCrashDialog = false
                    },
                    modifier = Modifier.testTag("crash_dialog_copy_btn")
                ) { Text("Copy report") }
            }
        )
    }

    LaunchedEffect(pendingRoute) {
        val target = pendingRoute?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        onConsumePendingRoute()
        if (target != "dashboard") {
            runCatching {
                navController.navigate(target) {
                    launchSingleTop = true
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = "dashboard",
        modifier = Modifier.fillMaxSize(),
        enterTransition = {
            if (reduceAnimations) EnterTransition.None
            else fadeIn(tween(180)) + slideIntoContainer(
                AnimatedContentTransitionScope.SlideDirection.Start,
                animationSpec = tween(200),
                initialOffset = { it / 8 }
            )
        },
        exitTransition = { if (reduceAnimations) ExitTransition.None else fadeOut(tween(140)) },
        popEnterTransition = { if (reduceAnimations) EnterTransition.None else fadeIn(tween(160)) },
        popExitTransition = {
            if (reduceAnimations) ExitTransition.None
            else fadeOut(tween(140)) + slideOutOfContainer(
                AnimatedContentTransitionScope.SlideDirection.End,
                animationSpec = tween(180),
                targetOffset = { it / 8 }
            )
        }
    ) {
        composable("dashboard") {
            val dashboardViewModel: DashboardViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                DashboardScreen(
                    viewModel = dashboardViewModel,
                    onOpenDeviceInfo = { navController.navigate("device_info") },
                    onOpenApps = { updateAllNow ->
                        navController.navigate(
                            if (updateAllNow) "apps?updateAll=true&focusUpdates=true"
                            else "apps?updateAll=false&focusUpdates=false"
                        )
                    },
                    onOpenTransfer = { navController.navigate("transfer_hub") },
                    onOpenClone = { navController.navigate("transfer?mode=clone") },
                    onOpenAutomation = { navController.navigate("automation") },
                    onOpenWidgets = { navController.navigate("widgets") },
                    onOpenSettings = { navController.navigate("settings") },
                    onOpenCategory = { cat -> navController.navigate("category/${cat.name}") },
                    onOpenTool = { entry -> navController.navigate(entry.route) },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable(
            route = "category/{categoryName}",
            arguments = listOf(navArgument("categoryName") { type = NavType.StringType })
        ) { backStackEntry ->
            val name = backStackEntry.arguments?.getString("categoryName").orEmpty()
            val category = runCatching { ToolCategory.valueOf(name) }.getOrDefault(ToolCategory.DEVICE)
            val dashboardViewModel: DashboardViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                CategoryToolsScreen(
                    category = category,
                    viewModel = dashboardViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenTool = { entry -> navController.navigate(entry.route) },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("device_info") {
            val homeViewModel: HomeViewModel = hiltViewModel()
            FeatureScreenScaffold(
                title = stringResource(R.string.title_home),
                onBack = { navController.popBackStack() }
            ) { mod ->
                HomeScreen(
                    viewModel = homeViewModel,
                    onOpenChargeGuard = { navController.navigate("tool/charge_guard") },
                    onOpenAccuracyCheck = { navController.navigate("device_accuracy_check") },
                    modifier = mod
                )
            }
        }

        composable("device_accuracy_check") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.diagnostics.DeviceAccuracyCheckScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable(
            route = "apps?updateAll={updateAll}&focusUpdates={focusUpdates}",
            arguments = listOf(
                navArgument("updateAll") { type = NavType.BoolType; defaultValue = false },
                navArgument("focusUpdates") { type = NavType.BoolType; defaultValue = false }
            )
        ) { backStackEntry ->
            val storeViewModel: StoreViewModel = hiltViewModel()
            val triggerUpdateAll = backStackEntry.arguments?.getBoolean("updateAll") ?: false
            val focusUpdates = backStackEntry.arguments?.getBoolean("focusUpdates") ?: false
            var menuExpanded by remember { mutableStateOf(false) }
            LaunchedEffect(triggerUpdateAll) {
                if (triggerUpdateAll) storeViewModel.updateAll()
            }
            FeatureScreenScaffold(
                title = stringResource(R.string.title_apps),
                onBack = { navController.popBackStack() },
                actions = {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("apps_top_menu_btn")
                        ) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Apps menu")
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Check for updates now") },
                                onClick = {
                                    menuExpanded = false
                                    storeViewModel.checkNow()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Update check log") },
                                onClick = {
                                    menuExpanded = false
                                    navController.navigate("apps/update_log") { launchSingleTop = true }
                                },
                                modifier = Modifier.testTag("apps_menu_update_log_item")
                            )
                        }
                    }
                }
            ) { mod ->
                StoreScreen(
                    viewModel = storeViewModel,
                    focusUpdates = focusUpdates,
                    modifier = mod
                )
            }
        }

        // Alias route for widgets tapping "apps"
        composable("apps") {
            val storeViewModel: StoreViewModel = hiltViewModel()
            var menuExpanded by remember { mutableStateOf(false) }
            FeatureScreenScaffold(
                title = stringResource(R.string.title_apps),
                onBack = { navController.popBackStack() },
                actions = {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("apps_top_menu_btn")
                        ) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Apps menu")
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Check for updates now") },
                                onClick = {
                                    menuExpanded = false
                                    storeViewModel.checkNow()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Update check log") },
                                onClick = {
                                    menuExpanded = false
                                    navController.navigate("apps/update_log") { launchSingleTop = true }
                                },
                                modifier = Modifier.testTag("apps_menu_update_log_item")
                            )
                        }
                    }
                }
            ) { mod ->
                StoreScreen(viewModel = storeViewModel, modifier = mod)
            }
        }

        composable("apps/update_log") {
            val storeViewModel: StoreViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                UpdateCheckLogScreen(
                    viewModel = storeViewModel,
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("transfer_hub") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.transfer.TransferHubScreen(
                    onBack = { navController.popBackStack() },
                    onOpenQuickShare = { navController.navigate("transfer?mode=share") },
                    onOpenPhoneClone = { navController.navigate("transfer?mode=clone") },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("transfer") {
            val transferViewModel: TransferViewModel = hiltViewModel()
            FeatureScreenScaffold(
                title = stringResource(R.string.title_transfer),
                onBack = { navController.popBackStack() }
            ) { mod ->
                TransferScreen(viewModel = transferViewModel, initialCloneMode = false, modifier = mod)
            }
        }

        composable("downloader") {
            FeatureScreenScaffold(
                title = "Video Downloader",
                onBack = { navController.popBackStack() }
            ) { mod ->
                com.example.feature.downloader.DownloaderScreen(
                    onSendToTransfer = { navController.navigate("transfer") },
                    onOpenDiagnostics = { navController.navigate("downloader_diagnostics") },
                    modifier = mod
                )
            }
        }

        composable("downloader_diagnostics") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.downloader.DownloaderDiagnosticsScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable(
            route = "transfer?mode={mode}",
            arguments = listOf(navArgument("mode") { type = NavType.StringType; defaultValue = "share" })
        ) { backStackEntry ->
            val transferViewModel: TransferViewModel = hiltViewModel()
            val isClone = backStackEntry.arguments?.getString("mode") == "clone"
            FeatureScreenScaffold(
                title = stringResource(R.string.title_transfer),
                onBack = { navController.popBackStack() }
            ) { mod ->
                TransferScreen(viewModel = transferViewModel, initialCloneMode = isClone, modifier = mod)
            }
        }

        composable("automation") {
            val automationViewModel: AutomationViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                AutomationScreen(
                    viewModel = automationViewModel,
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("widgets") {
            FeatureScreenScaffold(
                title = stringResource(R.string.title_widgets),
                onBack = { navController.popBackStack() }
            ) { mod ->
                WidgetPickerScreen(modifier = mod)
            }
        }

        composable("settings") {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenWidgetPicker = { navController.navigate("widgets") },
                    onOpenToolRoute = { route -> navController.navigate(route) },
                    onOpenLastCrashReport = { navController.navigate("last_crash_report") },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("last_crash_report") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LastCrashReportScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable(
            route = "tool/{toolId}",
            arguments = listOf(navArgument("toolId") { type = NavType.StringType })
        ) { backStackEntry ->
            val toolId = backStackEntry.arguments?.getString("toolId").orEmpty()
            ToolRouteHost(
                toolId = toolId,
                onBack = { navController.popBackStack() },
                onOpenToolRoute = { route ->
                    navController.navigate(route) {
                        launchSingleTop = true
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeatureScreenScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier) -> Unit
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("feature_top_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            content(Modifier.widthIn(max = 760.dp).fillMaxSize())
        }
    }
}
