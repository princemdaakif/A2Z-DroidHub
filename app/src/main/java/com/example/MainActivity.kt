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
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.crash.GlobalCrashHandler
import com.example.core.crash.SafeModeActivity
import com.example.core.display.RefreshRateManager
import com.example.core.perf.JankStatsMonitor
import com.example.core.perf.PerformanceMonitor
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettings
import com.example.feature.automation.AutomationScreen
import com.example.feature.automation.AutomationViewModel
import com.example.feature.dashboard.CategoryToolsScreen
import com.example.feature.dashboard.DashboardViewModel
import com.example.feature.dashboard.MainShellScreen
import com.example.feature.dashboard.ToolRouteHost
import com.example.feature.home.HomeScreen
import com.example.feature.home.HomeViewModel
import com.example.feature.home.widget.WidgetPickerScreen
import com.example.feature.settings.FirstRunPermissionScreen
import com.example.feature.settings.LastCrashReportScreen
import com.example.feature.settings.SettingsScreen
import com.example.feature.settings.SettingsViewModel
import com.example.feature.store.AppDetailScreen
import com.example.feature.store.StoreScreen
import com.example.feature.store.StoreViewModel
import com.example.feature.store.UpdateCheckLogScreen
import com.example.feature.tools.ToolCategory
import com.example.feature.dashboard.WhatsNewV2Screen
import com.example.feature.transfer.PendingQuickShareHolder
import com.example.feature.transfer.TransferScreen
import com.example.feature.transfer.TransferViewModel
import com.example.ui.theme.DroidHubTheme
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Single-activity Dashboard-Only host for A2Z DroidHub.
 * Every screen's ViewModel and heavy singleton (SelfUpdateManager, Room Backup, OkHttp)
 * is lazy-loaded off the first frame so the Dashboard renders immediately with zero splash freeze.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var selfUpdateManagerLazy: Lazy<com.example.feature.selfupdate.SelfUpdateManager>
    @Inject lateinit var selfUpdatePreferencesLazy: Lazy<com.example.feature.selfupdate.SelfUpdatePreferences>
    @Inject lateinit var migrationBackupManagerLazy: Lazy<com.example.feature.selfupdate.MigrationBackupManager>

    private val pendingRouteFlow = MutableStateFlow<String?>(null)
    private val jankStatsMonitor = JankStatsMonitor()
    private var unregisterDisplayListener: (() -> Unit)? = null
    private var powerSaveReceiver: android.content.BroadcastReceiver? = null
    @Volatile
    private var lastPreferredRefreshHz: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = runCatching { installSplashScreen() }.getOrNull()
        runCatching { splashScreen?.setKeepOnScreenCondition { false } }

        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }

        // Defer 120Hz display mode, DisplayListener, and JankStats past window creation so startup never blocks or crashes
        runCatching {
            window?.decorView?.post {
                runCatching {
                    if (isFinishing || isDestroyed) return@runCatching
                    RefreshRateManager.applyToActivity(this@MainActivity, lastPreferredRefreshHz)
                    jankStatsMonitor.attach(this@MainActivity)
                    PerformanceMonitor.markFirstFrameRendered()
                    unregisterDisplayListener?.invoke()
                    unregisterDisplayListener = RefreshRateManager.registerSafeDisplayListener(this@MainActivity) { info ->
                        if (RefreshRateManager.isBatterySaverEnabled(this@MainActivity)) {
                            if (info.currentHz > 62) {
                                RefreshRateManager.applyToActivity(this@MainActivity, lastPreferredRefreshHz)
                            }
                            return@registerSafeDisplayListener
                        }
                        val hz = lastPreferredRefreshHz
                        val needsUpdate = if (hz <= 0) {
                            info.currentHz < info.maxHz - 2
                        } else {
                            kotlin.math.abs(info.currentHz - hz) > 3
                        }
                        if (needsUpdate) {
                            RefreshRateManager.applyToActivity(this@MainActivity, hz)
                        }
                    }
                    if (powerSaveReceiver == null) {
                        val receiver = object : android.content.BroadcastReceiver() {
                            override fun onReceive(context: android.content.Context?, intent: Intent?) {
                                RefreshRateManager.applyToActivity(this@MainActivity, lastPreferredRefreshHz)
                            }
                        }
                        androidx.core.content.ContextCompat.registerReceiver(
                            this@MainActivity,
                            receiver,
                            android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
                        )
                        powerSaveReceiver = receiver
                    }
                }
            }
        }

        if (savedInstanceState == null) {
            runCatching { handleIncomingIntent(intent) }
        }

        try {
            setContent {
                val settings by preferencesRepository.settingsFlow
                    .collectAsStateWithLifecycle(initialValue = UserSettings())
                val pendingRoute by pendingRouteFlow.collectAsStateWithLifecycle()

                LaunchedEffect(settings.preferredRefreshRateHz) {
                    lastPreferredRefreshHz = settings.preferredRefreshRateHz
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
                            onConsumePendingRoute = { pendingRouteFlow.value = null },
                            onRouteChanged = { route -> jankStatsMonitor.setRoute(route) },
                            preferencesRepository = preferencesRepository,
                            selfUpdateManagerLazy = selfUpdateManagerLazy,
                            selfUpdatePreferencesLazy = selfUpdatePreferencesLazy,
                            migrationBackupManagerLazy = migrationBackupManagerLazy
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            val report = GlobalCrashHandler.recordHandledCrash(this, t)
            setContent {
                DroidHubTheme {
                    StartupCrashRecoveryScreen(
                        report = report,
                        onCopy = { GlobalCrashHandler.copyCrashReport(this@MainActivity, report) },
                        onRetry = { runCatching { recreate() } }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        runCatching { RefreshRateManager.applyToActivity(this, lastPreferredRefreshHz) }
        runCatching { jankStatsMonitor.setTrackingEnabled(true) }
    }

    override fun onPause() {
        runCatching { jankStatsMonitor.setTrackingEnabled(false) }
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { unregisterDisplayListener?.invoke() }
        unregisterDisplayListener = null
        powerSaveReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        powerSaveReceiver = null
        runCatching { jankStatsMonitor.detach() }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runCatching { handleIncomingIntent(intent) }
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
        val isPdfToolkitAlias = intent.component?.className?.endsWith("PdfToolkitShareAlias") == true
        val isPriceTrackerAlias = intent.component?.className?.endsWith("PriceTrackerShareAlias") == true
        if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE) {
            val extraText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
            val extraSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().trim()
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

            val classified = com.example.core.share.ShareContentRouter.classifyUris(
                mimeType = intent.type,
                extraText = extraText,
                extraSubject = extraSubject,
                dataUri = intent.data,
                streamUris = uris,
                explicitPdfAlias = isPdfToolkitAlias,
                explicitPriceAlias = isPriceTrackerAlias,
                strictVideoOnly = false
            )

            when (classified.target) {
                com.example.core.share.ShareRouteTarget.PRICE_TRACKER -> {
                    val url = classified.extractedUrl
                    if (!url.isNullOrBlank()) {
                        // Never let a stale SharedLinkBus event bounce Price Tracker back to Downloader
                        com.example.feature.downloader.SharedLinkBus.consumeLatest()
                        val rawCombined = listOf(extraSubject, extraText)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .ifBlank { url }
                        com.example.feature.tools.pricetracker.SharedPriceLinkBus.emit(url, rawText = rawCombined)
                        pendingRouteFlow.value = "tool/price_tracker?url=${Uri.encode(url)}"
                    } else {
                        pendingRouteFlow.value = "tool/price_tracker"
                    }
                    return
                }
                com.example.core.share.ShareRouteTarget.PDF_TOOLKIT -> {
                    com.example.feature.downloader.SharedLinkBus.consumeLatest()
                    val suggested = classified.suggestedPdfToolId
                        ?: com.example.feature.tools.scanner.PendingPdfToolkitHolder.suggestToolIdFor(uris, intent.type)
                    com.example.feature.tools.scanner.PendingPdfToolkitHolder.offer(
                        uris = uris,
                        mimeType = intent.type,
                        suggestedToolId = suggested,
                        rawText = classified.rawText?.takeIf { uris.isEmpty() }
                    )
                    pendingRouteFlow.value = if (suggested != null) {
                        "tool/document_scanner?pdfTool=$suggested"
                    } else {
                        "tool/document_scanner"
                    }
                    return
                }
                com.example.core.share.ShareRouteTarget.VIDEO_DOWNLOADER -> {
                    val url = classified.extractedUrl
                    if (!url.isNullOrBlank()) {
                        com.example.feature.downloader.SharedLinkBus.emit(url)
                        pendingRouteFlow.value = "downloader"
                    }
                    return
                }
                com.example.core.share.ShareRouteTarget.TRANSFER -> {
                    if (uris.isNotEmpty()) {
                        PendingQuickShareHolder.offer(uris)
                        pendingRouteFlow.value = "transfer"
                    }
                    return
                }
                com.example.core.share.ShareRouteTarget.IGNORE_NON_MEDIA -> {
                    if (isPriceTrackerAlias) {
                        android.widget.Toast.makeText(
                            this,
                            "No product link found to track",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        pendingRouteFlow.value = "tool/price_tracker"
                    } else if (uris.isNotEmpty()) {
                        PendingQuickShareHolder.offer(uris)
                        pendingRouteFlow.value = "transfer"
                    } else {
                        android.widget.Toast.makeText(
                            this,
                            "No downloadable video or shopping link found",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                    return
                }
            }
        }
        val incomingUri = intent.data
        if (action == Intent.ACTION_VIEW && incomingUri != null) {
            val uris = listOf(incomingUri)
            if (isPdfToolkitAlias || com.example.feature.tools.scanner.PendingPdfToolkitHolder.isDocumentIntent(uris, intent.type)) {
                val suggested = com.example.feature.tools.scanner.PendingPdfToolkitHolder.suggestToolIdFor(uris, intent.type)
                com.example.feature.tools.scanner.PendingPdfToolkitHolder.offer(uris, intent.type, suggested)
                pendingRouteFlow.value = if (suggested != null) {
                    "tool/document_scanner?pdfTool=$suggested"
                } else {
                    "tool/document_scanner"
                }
            } else {
                PendingQuickShareHolder.offer(uris)
                pendingRouteFlow.value = "transfer"
            }
            return
        }
        runCatching { intent.getStringExtra(EXTRA_START_ROUTE) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { route ->
                pendingRouteFlow.value = route
            }
    }

    companion object {
        const val EXTRA_START_ROUTE = "extra_start_route"
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DroidHubDashboardNavHost(
    reduceAnimations: Boolean,
    pendingRoute: String?,
    onConsumePendingRoute: () -> Unit,
    onRouteChanged: (String) -> Unit,
    preferencesRepository: PreferencesRepository,
    selfUpdateManagerLazy: Lazy<com.example.feature.selfupdate.SelfUpdateManager>,
    selfUpdatePreferencesLazy: Lazy<com.example.feature.selfupdate.SelfUpdatePreferences>,
    migrationBackupManagerLazy: Lazy<com.example.feature.selfupdate.MigrationBackupManager>
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showUnreadCrashDialog by remember { mutableStateOf(false) }

    // Resolve heavy singletons asynchronously after frame 1 so Dashboard opens instantaneously
    var selfUpdateManager by remember { mutableStateOf<com.example.feature.selfupdate.SelfUpdateManager?>(null) }
    var selfUpdatePreferences by remember { mutableStateOf<com.example.feature.selfupdate.SelfUpdatePreferences?>(null) }
    var migrationBackupManager by remember { mutableStateOf<com.example.feature.selfupdate.MigrationBackupManager?>(null) }

    val selfUpdateUiState = if (selfUpdateManager != null) {
        selfUpdateManager!!.uiState.collectAsStateWithLifecycle().value
    } else {
        com.example.feature.selfupdate.SelfUpdateUiState()
    }
    val selfUpdatePrefs = if (selfUpdatePreferences != null) {
        selfUpdatePreferences!!.snapshotFlow.collectAsStateWithLifecycle(
            initialValue = com.example.feature.selfupdate.SelfUpdatePrefsSnapshot(firstRunRestoreDismissed = true)
        ).value
    } else {
        com.example.feature.selfupdate.SelfUpdatePrefsSnapshot(firstRunRestoreDismissed = true)
    }

    val restoreLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    val mgr = migrationBackupManager ?: migrationBackupManagerLazy.get()
                    mgr.importFromUri(uri)
                }
                val msg = res.fold(
                    onSuccess = { it.formatMessage() },
                    onFailure = { it.message ?: "Restore failed" }
                )
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    val activeUpdateManager = selfUpdateManager
    val activeBackupManager = migrationBackupManager
    if (activeUpdateManager != null && activeBackupManager != null) {
        com.example.feature.selfupdate.SelfUpdateDialogHost(
            selfUpdateManager = activeUpdateManager,
            migrationBackupManager = activeBackupManager,
            reduceAnimations = reduceAnimations,
            onFeedbackMessage = { msg ->
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        )
    }

    DisposableEffect(navController) {
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, destination, arguments ->
            val toolId = arguments?.getString("toolId")
            val route = destination.route.orEmpty()
            val activeRoute = if (!toolId.isNullOrBlank()) "tool/$toolId" else route
            GlobalCrashHandler.recordCurrentScreen(activeRoute)
            onRouteChanged(activeRoute)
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
                        scope.launch {
                            val report = withContext(Dispatchers.IO) {
                                GlobalCrashHandler.readLastCrashReport(context)
                            }
                            if (!report.isNullOrBlank()) {
                                GlobalCrashHandler.copyCrashReport(context, report)
                            }
                            GlobalCrashHandler.markCrashRead(context)
                            showUnreadCrashDialog = false
                        }
                    },
                    modifier = Modifier.testTag("crash_dialog_copy_btn")
                ) { Text("Copy report") }
            }
        )
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(260L)
        val hasCrash = withContext(Dispatchers.IO) {
            runCatching { GlobalCrashHandler.hasUnreadCrash(context) }.getOrDefault(false)
        }
        if (hasCrash) {
            showUnreadCrashDialog = true
        }
        val snap = withContext(Dispatchers.IO) {
            runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        }
        val hasSharedLink = com.example.feature.downloader.SharedLinkBus.events.value != null
        if (snap != null && !hasSharedLink) {
            if (!snap.firstRunPermissionsCompleted && pendingRoute.isNullOrBlank()) {
                runCatching {
                    navController.navigate("first_run_permissions") {
                        launchSingleTop = true
                    }
                }
            } else if (snap.lastSeenWhatsNewVersionCode < BuildConfig.VERSION_CODE) {
                // One-time post-update "What's new in <version>" sheet is presented by SelfUpdateDialogHost.
                withContext(Dispatchers.IO) {
                    runCatching { preferencesRepository.markWhatsNewSeen(BuildConfig.VERSION_CODE) }
                }
            }
        }
        // Resolve SelfUpdate + Backup managers on IO after first frame & navigation settle
        val resolved = withContext(Dispatchers.IO) {
            runCatching {
                Triple(
                    selfUpdateManagerLazy.get(),
                    selfUpdatePreferencesLazy.get(),
                    migrationBackupManagerLazy.get()
                )
            }.getOrNull()
        }
        if (resolved != null) {
            selfUpdateManager = resolved.first
            selfUpdatePreferences = resolved.second
            migrationBackupManager = resolved.third
            val stagedRestoreSummary = withContext(Dispatchers.IO) {
                val stagedFile = java.io.File(context.filesDir, SafeModeActivity.PENDING_RESTORE_REL_PATH)
                if (stagedFile.exists() && stagedFile.length() > 0L) {
                    runCatching {
                        val raw = stagedFile.readText(Charsets.UTF_8)
                        val summary = resolved.third.importFromJsonString(raw)
                        stagedFile.delete()
                        summary
                    }.getOrNull()
                } else null
            }
            if (stagedRestoreSummary != null) {
                android.widget.Toast.makeText(
                    context,
                    stagedRestoreSummary.formatMessage(),
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { resolved.first.checkOnAppOpen() }
            }
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, selfUpdateManager) {
        val mgr = selfUpdateManager
        val observer = LifecycleEventObserver { _, event ->
            if (mgr == null) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_START -> {
                    scope.launch(Dispatchers.IO) {
                        runCatching { mgr.checkOnAppOpen() }
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    mgr.setForegroundActivityResumed(true)
                    val hostActivity = context.findActivity()
                    if (hostActivity != null) {
                        mgr.consumePendingConfirmForResumedActivity(hostActivity)
                    }
                    scope.launch(Dispatchers.IO) {
                        runCatching { mgr.reconcileStateOnResume() }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    mgr.setForegroundActivityResumed(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lifecycleOwner, selfUpdateManager) {
        val mgr = selfUpdateManager ?: return@LaunchedEffect
        val hostActivity = context.findActivity() ?: return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            mgr.setForegroundActivityResumed(true)
            mgr.consumePendingConfirmForResumedActivity(hostActivity)
            mgr.pendingConfirmEvents.collect { confirmIntent ->
                mgr.launchPendingConfirmIntentFromActivity(hostActivity, confirmIntent)
            }
        }
    }

    val sharedLinkEvent by com.example.feature.downloader.SharedLinkBus.events.collectAsStateWithLifecycle()
    LaunchedEffect(sharedLinkEvent?.id) {
        if (sharedLinkEvent != null) {
            runCatching {
                navController.navigate("downloader") {
                    launchSingleTop = true
                }
            }
        }
    }

    LaunchedEffect(pendingRoute) {
        val target = pendingRoute?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        onConsumePendingRoute()
        if (target == "self_update_prompt") {
            val mgr = selfUpdateManager ?: withContext(Dispatchers.IO) {
                runCatching { selfUpdateManagerLazy.get() }.getOrNull()
            }
            if (mgr != null) {
                selfUpdateManager = mgr
                mgr.openPromptFromNotification()
            }
        } else if (target != "dashboard") {
            runCatching {
                navController.navigate(target) {
                    launchSingleTop = true
                }
            }
        }
    }

    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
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
                MainShellScreen(
                    dashboardViewModel = dashboardViewModel,
                    onOpenDeviceInfo = { navController.navigate("device_info") },
                    onOpenApps = { updateAllNow ->
                        navController.navigate(
                            if (updateAllNow) "apps?updateAll=true&focusUpdates=true"
                            else "apps?updateAll=false&focusUpdates=false"
                        )
                    },
                    onOpenAppDetail = { appId ->
                        navController.navigate("apps/detail/${Uri.encode(appId)}") { launchSingleTop = true }
                    },
                    onOpenUpdateLog = {
                        navController.navigate("apps/update_log") { launchSingleTop = true }
                    },
                    onOpenChargeGuard = { navController.navigate("tool/charge_guard") },
                    onOpenAccuracyCheck = { navController.navigate("device_accuracy_check") },
                    onOpenTransfer = { navController.navigate("transfer_hub") },
                    onOpenClone = { navController.navigate("transfer?mode=clone") },
                    onOpenAutomation = { navController.navigate("automation") },
                    onOpenWidgets = { navController.navigate("widgets") },
                    onOpenSettings = { navController.navigate("settings") },
                    onOpenCategory = { cat ->
                        if (cat == ToolCategory.TRANSFER_SHARE) {
                            navController.navigate("transfer_hub")
                        } else {
                            navController.navigate("category/${cat.name}")
                        }
                    },
                    onOpenTool = { entry -> runCatching { navController.navigate(entry.route) } },
                    onOpenRoute = { route -> runCatching { navController.navigate(route) { launchSingleTop = true } } },
                    showFirstRunRestore = !selfUpdatePrefs.firstRunRestoreDismissed,
                    onRestoreBackupClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
                    onDismissRestorePrompt = {
                        scope.launch {
                            val prefs = selfUpdatePreferences ?: withContext(Dispatchers.IO) {
                                selfUpdatePreferencesLazy.get()
                            }
                            prefs.setFirstRunRestoreDismissed(true)
                        }
                    },
                    selfUpdateCandidate = if (selfUpdateUiState.hasAvailableUpdate) selfUpdateUiState.candidate else null,
                    selfUpdateStage = selfUpdateUiState.stage,
                    selfUpdateSnoozed = selfUpdateUiState.isSnoozed,
                    onOpenSelfUpdate = {
                        scope.launch {
                            val mgr = selfUpdateManager ?: withContext(Dispatchers.IO) {
                                selfUpdateManagerLazy.get()
                            }
                            selfUpdateManager = mgr
                            mgr.openDialog()
                        }
                    },
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable,
                    modifier = Modifier.fillMaxSize()
                )
            }

            composable("first_run_permissions") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    FirstRunPermissionScreen(
                        onFinish = {
                            scope.launch {
                                preferencesRepository.setFirstRunPermissionsCompleted(true)
                            }
                            navController.navigate("dashboard") {
                                popUpTo("first_run_permissions") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                    )
                }
            }

            composable("whats_new_v2") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    WhatsNewV2Screen(
                        onContinue = {
                            scope.launch {
                                preferencesRepository.markWhatsNewSeen(BuildConfig.VERSION_CODE)
                            }
                            navController.popBackStack()
                        },
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                    )
                }
            }

            composable(
                route = "category/{categoryName}",
                arguments = listOf(navArgument("categoryName") { type = NavType.StringType })
            ) { backStackEntry ->
                val name = backStackEntry.arguments?.getString("categoryName").orEmpty()
                val category = ToolCategory.fromRouteOrName(name)
                val dashboardViewModel: DashboardViewModel = hiltViewModel()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    CategoryToolsScreen(
                        category = category,
                        viewModel = dashboardViewModel,
                        onBack = { navController.popBackStack() },
                        onOpenTool = { entry -> navController.navigate(entry.route) },
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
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
            route = "apps?updateAll={updateAll}&focusUpdates={focusUpdates}&confirmAppId={confirmAppId}",
            arguments = listOf(
                navArgument("updateAll") { type = NavType.BoolType; defaultValue = false },
                navArgument("focusUpdates") { type = NavType.BoolType; defaultValue = false },
                navArgument("confirmAppId") { type = NavType.StringType; defaultValue = "" }
            )
        ) { backStackEntry ->
            val storeViewModel: StoreViewModel = hiltViewModel()
            val triggerUpdateAll = backStackEntry.arguments?.getBoolean("updateAll") ?: false
            val focusUpdates = backStackEntry.arguments?.getBoolean("focusUpdates") ?: false
            val rawConfirmAppId = backStackEntry.arguments?.getString("confirmAppId").orEmpty()
            val decodedConfirmAppId = remember(rawConfirmAppId) {
                runCatching { Uri.decode(rawConfirmAppId) }.getOrDefault(rawConfirmAppId)
            }
            LaunchedEffect(triggerUpdateAll) {
                if (triggerUpdateAll) storeViewModel.requestUpdateAllWhenReady()
            }
            var confirmHandled by remember(decodedConfirmAppId) { mutableStateOf(false) }
            LaunchedEffect(decodedConfirmAppId, lifecycleOwner) {
                if (decodedConfirmAppId.isNotBlank() && !confirmHandled) {
                    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        if (!confirmHandled) {
                            confirmHandled = true
                            storeViewModel.relaunchConfirmationPrompt(decodedConfirmAppId, context)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                StoreScreen(
                    viewModel = storeViewModel,
                    focusUpdates = focusUpdates,
                    onBack = { navController.popBackStack() },
                    onOpenAppDetail = { appId ->
                        navController.navigate("apps/detail/${Uri.encode(appId)}") { launchSingleTop = true }
                    },
                    onOpenUpdateLog = {
                        navController.navigate("apps/update_log") { launchSingleTop = true }
                    },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        // Alias route for widgets tapping "apps"
        composable("apps") {
            val storeViewModel: StoreViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                StoreScreen(
                    viewModel = storeViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenAppDetail = { appId ->
                        navController.navigate("apps/detail/${Uri.encode(appId)}") { launchSingleTop = true }
                    },
                    onOpenUpdateLog = {
                        navController.navigate("apps/update_log") { launchSingleTop = true }
                    },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable(
            route = "apps/detail/{appId}",
            arguments = listOf(navArgument("appId") { type = NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val rawAppId = backStackEntry.arguments?.getString("appId").orEmpty()
            val appId = remember(rawAppId) { runCatching { Uri.decode(rawAppId) }.getOrDefault(rawAppId) }
            val storeViewModel: StoreViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (appId.isBlank()) {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                } else {
                    AppDetailScreen(
                        appId = appId,
                        viewModel = storeViewModel,
                        onBack = { navController.popBackStack() },
                        onOpenUpdateLog = { navController.navigate("apps/update_log") { launchSingleTop = true } },
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                    )
                }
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
            val transferViewModel: TransferViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.transfer.TransferHubScreen(
                    viewModel = transferViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenSend = { navController.navigate("transfer?mode=send") },
                    onOpenReceive = { navController.navigate("transfer?mode=receive") },
                    onOpenPhoneClone = { navController.navigate("transfer?mode=clone") },
                    onOpenPcLink = { navController.navigate("tool/pc_link") },
                    onOpenApkShare = { navController.navigate("tool/apk_lan_share") },
                    onOpenReceivedFiles = { navController.navigate("transfer?mode=received") },
                    onOpenDiagnostics = { navController.navigate("tool/transfer_diagnostics") },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("transfer") {
            val transferViewModel: TransferViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                TransferScreen(
                    viewModel = transferViewModel,
                    initialCloneMode = false,
                    initialMode = "share",
                    onExitFlow = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("downloader") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.downloader.DownloaderScreen(
                    onBack = { navController.popBackStack() },
                    onSendToTransfer = { navController.navigate("transfer?mode=send") },
                    onOpenDiagnostics = { navController.navigate("downloader_diagnostics") },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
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
            val mode = backStackEntry.arguments?.getString("mode").orEmpty().ifBlank { "share" }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                TransferScreen(
                    viewModel = transferViewModel,
                    initialCloneMode = mode == "clone",
                    initialMode = mode,
                    onExitFlow = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("automation") {
            val automationViewModel: AutomationViewModel = hiltViewModel()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                AutomationScreen(
                    viewModel = automationViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenToolRoute = { route -> navController.navigate(route) { launchSingleTop = true } },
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
                    onOpenWhatsNew = { navController.navigate("whats_new_v2") },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable(
            route = "settings?category={category}",
            arguments = listOf(navArgument("category") { type = NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val initCat = backStackEntry.arguments?.getString("category").orEmpty()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenWidgetPicker = { navController.navigate("widgets") },
                    onOpenToolRoute = { route -> navController.navigate(route) },
                    onOpenLastCrashReport = { navController.navigate("last_crash_report") },
                    onOpenWhatsNew = { navController.navigate("whats_new_v2") },
                    initialCategory = initCat.ifBlank { null },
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

        composable("app_logs") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.settings.AppLogsScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("performance_monitor") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.settings.PerformanceMonitorScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("self_update_test") {
            val resolvedMgr = selfUpdateManager ?: remember { selfUpdateManagerLazy.get() }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.selfupdate.UpdateSelfTestScreen(
                    selfUpdateManager = resolvedMgr,
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("verify_app") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.settings.VerifyAppScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSecurityHelp = {
                        navController.navigate("security_help") { launchSingleTop = true }
                    },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable("security_help") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                com.example.feature.settings.SecurityHelpScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()
                )
            }
        }

        composable(
            route = "tool/{toolId}?tab={tab}&url={url}&productId={productId}&refresh={refresh}&wallpaperId={wallpaperId}&pdfTool={pdfTool}",
            arguments = listOf(
                navArgument("toolId") { type = NavType.StringType; defaultValue = "" },
                navArgument("tab") { type = NavType.IntType; defaultValue = -1 },
                navArgument("url") { type = NavType.StringType; defaultValue = "" },
                navArgument("productId") { type = NavType.StringType; defaultValue = "" },
                navArgument("refresh") { type = NavType.IntType; defaultValue = 0 },
                navArgument("wallpaperId") { type = NavType.StringType; defaultValue = "" },
                navArgument("pdfTool") { type = NavType.StringType; defaultValue = "" }
            )
        ) { backStackEntry ->
            val toolId = backStackEntry.arguments?.getString("toolId").orEmpty()
            val tabArg = backStackEntry.arguments?.getInt("tab") ?: -1
            val urlArg = backStackEntry.arguments?.getString("url")?.takeIf { it.isNotBlank() }
            val productIdArg = backStackEntry.arguments?.getString("productId")?.takeIf { it.isNotBlank() }
            val refreshArg = (backStackEntry.arguments?.getInt("refresh") ?: 0) != 0
            val wallpaperIdArg = backStackEntry.arguments?.getString("wallpaperId")?.takeIf { it.isNotBlank() }
            val pdfToolArg = backStackEntry.arguments?.getString("pdfTool")?.takeIf { it.isNotBlank() }
            if (toolId.isBlank()) {
                LaunchedEffect(Unit) { navController.popBackStack() }
            } else {
                ToolRouteHost(
                    toolId = toolId,
                    initialTab = tabArg,
                    initialUrl = urlArg,
                    initialProductId = productIdArg,
                    initialRefresh = refreshArg,
                    initialWallpaperId = wallpaperIdArg,
                    initialPdfToolId = pdfToolArg,
                    onBack = { navController.popBackStack() },
                    onOpenToolRoute = { route ->
                        runCatching {
                            navController.navigate(route) {
                                launchSingleTop = true
                            }
                        }
                    }
                )
            }
        }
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
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            content(Modifier.widthIn(max = 760.dp).fillMaxSize())
        }
    }
}

@Composable
private fun StartupCrashRecoveryScreen(
    report: String,
    onCopy: () -> Unit,
    onRetry: () -> Unit
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Startup Recovery",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.error
            )
            Text(
                text = "A2Z DroidHub caught a startup error and saved the log to cache so it doesn't crash silently.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onCopy,
                modifier = Modifier.fillMaxWidth().testTag("startup_recovery_copy_btn")
            ) {
                Text("Copy Crash Log")
            }
            TextButton(
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth().testTag("startup_recovery_retry_btn")
            ) {
                Text("Retry Launch")
            }
            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.medium
            ) {
                Text(
                    text = report,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 17.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
