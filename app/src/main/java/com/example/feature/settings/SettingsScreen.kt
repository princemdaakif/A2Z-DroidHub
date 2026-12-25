package com.example.feature.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.data.local.UserSettings

/**
 * Exact 9 Settings categories in order.
 */
enum class SettingsCategory(
    val title: String,
    val icon: ImageVector
) {
    APPEARANCE("Appearance", Icons.Rounded.Palette),
    DISPLAY_PERFORMANCE("Display and performance", Icons.Rounded.Speed),
    UPDATES_NOTIFICATIONS("Updates and notifications", Icons.Rounded.Notifications),
    APPS_DOWNLOADS("Apps and downloads", Icons.Rounded.Download),
    BATTERY_DEVICE("Battery and device", Icons.Rounded.BatteryChargingFull),
    NETWORK_PRIVACY("Network and privacy", Icons.Rounded.Security),
    STORAGE_DATA("Storage and data", Icons.Rounded.Storage),
    LANGUAGE("Language", Icons.Rounded.Language),
    ABOUT_COMMUNITY("About and community", Icons.Rounded.Info)
}

private data class SettingIndexEntry(
    val title: String,
    val keywords: String,
    val category: SettingsCategory
)

private val SETTINGS_SEARCH_INDEX = listOf(
    SettingIndexEntry("Theme (System, Light, Dark, AMOLED)", "dark light amoled black theme", SettingsCategory.APPEARANCE),
    SettingIndexEntry("Dynamic color (Material You)", "wallpaper color palette", SettingsCategory.APPEARANCE),
    SettingIndexEntry("Theme gallery (Ocean, Sunset, Violet, Rose, Mint, Gold, Graphite, Forest)", "ocean sunset violet rose mint gold graphite forest theme accent", SettingsCategory.APPEARANCE),
    SettingIndexEntry("Pro Tools (Shizuku)", "shizuku pro tools battery saver freeze charge limit component blocker installer doze wakeup job", SettingsCategory.BATTERY_DEVICE),
    SettingIndexEntry("Permission Center", "permissions shizuku overlay install play protect registry", SettingsCategory.BATTERY_DEVICE),
    SettingIndexEntry("Pro & Install Tutorials", "tutorials guide play protect component blocker doze wakeup jobs", SettingsCategory.BATTERY_DEVICE),
    SettingIndexEntry("Text size", "font scale small normal large", SettingsCategory.APPEARANCE),
    SettingIndexEntry("Icon style", "rounded outlined material symbols", SettingsCategory.APPEARANCE),
    SettingIndexEntry("Display refresh rate", "auto 60 90 120 144 hz fps", SettingsCategory.DISPLAY_PERFORMANCE),
    SettingIndexEntry("Simple mode", "minimal home hero favorites basic easy", SettingsCategory.DISPLAY_PERFORMANCE),
    SettingIndexEntry("Reduce animations", "motion transitions fast", SettingsCategory.DISPLAY_PERFORMANCE),
    SettingIndexEntry("Data saver for lists", "bandwidth compact icons", SettingsCategory.DISPLAY_PERFORMANCE),
    SettingIndexEntry("Performance monitor", "cold start jank slow frames latency p95", SettingsCategory.DISPLAY_PERFORMANCE),
    SettingIndexEntry("Notify about app updates", "background notification badge", SettingsCategory.UPDATES_NOTIFICATIONS),
    SettingIndexEntry("Wi-Fi only & Only while charging", "constraints network battery", SettingsCategory.UPDATES_NOTIFICATIONS),
    SettingIndexEntry("Update check interval", "3h 6h 12h 24h schedule", SettingsCategory.UPDATES_NOTIFICATIONS),
    SettingIndexEntry("Quiet hours", "silent night schedule do not disturb", SettingsCategory.UPDATES_NOTIFICATIONS),
    SettingIndexEntry("Check for updates now", "manual sync last checked", SettingsCategory.UPDATES_NOTIFICATIONS),
    SettingIndexEntry("Download location", "folder external downloads apk", SettingsCategory.APPS_DOWNLOADS),
    SettingIndexEntry("Ask before install", "confirmation prompt installer", SettingsCategory.APPS_DOWNLOADS),
    SettingIndexEntry("Delete APK after install", "cleanup storage apk", SettingsCategory.APPS_DOWNLOADS),
    SettingIndexEntry("Personal GitHub token", "rate limit encrypted pat", SettingsCategory.APPS_DOWNLOADS),
    SettingIndexEntry("Battery alert levels", "charge reminder 80 full 100", SettingsCategory.BATTERY_DEVICE),
    SettingIndexEntry("Temperature alert threshold", "heat overheating celsius", SettingsCategory.BATTERY_DEVICE),
    SettingIndexEntry("Live floating overlay", "fps cpu ram floating window", SettingsCategory.BATTERY_DEVICE),
    SettingIndexEntry("Foreground status notification", "ongoing monitor service", SettingsCategory.BATTERY_DEVICE),
    SettingIndexEntry("Widgets refresh & picker", "home screen glance interval", SettingsCategory.BATTERY_DEVICE),
    SettingIndexEntry("Local ad & tracker blocker", "vpn dns filter privacy", SettingsCategory.NETWORK_PRIVACY),
    SettingIndexEntry("DNS provider favorites", "adguard cloudflare quad9 mullvad", SettingsCategory.NETWORK_PRIVACY),
    SettingIndexEntry("App lock settings", "biometric fingerprint pin", SettingsCategory.NETWORK_PRIVACY),
    SettingIndexEntry("Edge Panel & Self-Updater privacy", "privacy edge panel offline github release sha256", SettingsCategory.NETWORK_PRIVACY),
    SettingIndexEntry("Save recent history", "privacy recent tools searches frequent history off", SettingsCategory.NETWORK_PRIVACY),
    SettingIndexEntry("Clear history", "clipboard qr scans search", SettingsCategory.NETWORK_PRIVACY),
    SettingIndexEntry("Backup and restore settings (JSON)", "export import config", SettingsCategory.STORAGE_DATA),
    SettingIndexEntry("Clear cache", "free space temporary files", SettingsCategory.STORAGE_DATA),
    SettingIndexEntry("Reset app", "factory defaults wipe settings", SettingsCategory.STORAGE_DATA),
    SettingIndexEntry("App language", "english hindi spanish german", SettingsCategory.LANGUAGE),
    SettingIndexEntry("App updates (automatic mode, Wi-Fi, charging, beta)", "self update github release beta apk check now automatic silent wifi charging", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("Update test (signing cert, installer source, silent update)", "update test diagnostics signature sha256 installer source log", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("Migration backup & restore (Signing key)", "export import json key migration restore backup", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("App version, installer source & open-source licenses", "build info credits installer last updated", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("Verify this app", "verify apk sha256 signing certificate github release checksums", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("Security warning help", "virustotal false positive play protect report apk sha256", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("What's new in 2.1", "changelog features release notes v2", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("Last crash report", "crash error stack trace log copy", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("Local logs", "structured diagnostics http trace log copy", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("WhatsApp Community", "group support feedback", SettingsCategory.ABOUT_COMMUNITY),
    SettingIndexEntry("Developed by Mohammed Aakif", "developer instagram @princemdaakif", SettingsCategory.ABOUT_COMMUNITY)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenWidgetPicker: () -> Unit,
    onOpenToolRoute: (String) -> Unit,
    onOpenLastCrashReport: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    initialCategory: String? = null,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val refreshInfo by viewModel.refreshInfo.collectAsStateWithLifecycle()
    val cacheSize by viewModel.cacheSizeFormatted.collectAsStateWithLifecycle()
    val isCheckingUpdates by viewModel.isCheckingUpdates.collectAsStateWithLifecycle()
    val selfUpdateState by viewModel.selfUpdateState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var activeCategoryName by rememberSaveable(initialCategory) {
        mutableStateOf(initialCategory?.takeIf { it.isNotBlank() })
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var debouncedSearchQuery by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedSearchQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedSearchQuery = searchQuery
        }
    }

    val activeCategory = remember(activeCategoryName) {
        activeCategoryName?.let { runCatching { SettingsCategory.valueOf(it) }.getOrNull() }
    }

    BackHandler(enabled = activeCategory != null) {
        activeCategoryName = null
    }

    LaunchedEffect(Unit) {
        viewModel.refreshDisplayModes(context)
        viewModel.refreshCacheSize()
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissMessage()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportBackupToUri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importBackupFromUri) }

    val matchedEntries = remember(debouncedSearchQuery) {
        val q = debouncedSearchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else SETTINGS_SEARCH_INDEX.filter {
            it.title.lowercase().contains(q) ||
                it.keywords.lowercase().contains(q) ||
                it.category.title.lowercase().contains(q)
        }
    }

    val categoryGroups = remember {
        listOf(
            "Personalization & Display" to listOf(
                SettingsCategory.APPEARANCE,
                SettingsCategory.DISPLAY_PERFORMANCE,
                SettingsCategory.LANGUAGE
            ),
            "Updates, Apps & Power" to listOf(
                SettingsCategory.UPDATES_NOTIFICATIONS,
                SettingsCategory.APPS_DOWNLOADS,
                SettingsCategory.BATTERY_DEVICE
            ),
            "Privacy, Storage & Support" to listOf(
                SettingsCategory.NETWORK_PRIVACY,
                SettingsCategory.STORAGE_DATA,
                SettingsCategory.ABOUT_COMMUNITY
            )
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = activeCategory?.title ?: "Settings",
                        style = DsType.screenTitle
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (activeCategory != null) activeCategoryName = null else onBack()
                        },
                        modifier = Modifier.testTag("settings_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(DsIcon.size)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            if (activeCategory != null) {
                SettingsCategorySubScreen(
                    category = activeCategory,
                    settings = settings,
                    refreshInfo = refreshInfo,
                    cacheSize = cacheSize,
                    isCheckingUpdates = isCheckingUpdates,
                    viewModel = viewModel,
                    onOpenWidgetPicker = onOpenWidgetPicker,
                    onOpenToolRoute = onOpenToolRoute,
                    onOpenLastCrashReport = onOpenLastCrashReport,
                    onOpenWhatsNew = onOpenWhatsNew,
                    onExportJson = { exportLauncher.launch("a2z_droidhub_settings.json") },
                    onImportJson = { importLauncher.launch(arrayOf("application/json", "text/plain")) }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("settings_category_list"),
                    contentPadding = PaddingValues(horizontal = DsSpace.lg, vertical = DsSpace.sm),
                    verticalArrangement = Arrangement.spacedBy(DsSpace.md)
                ) {
                    item(key = "settings_search_bar") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_search_input"),
                            placeholder = { Text("Search themes, updates, DNS, backup…", style = DsType.bodySecondary) },
                            singleLine = true,
                            shape = DsRadius.shapeLg,
                            leadingIcon = {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(DsIcon.size))
                                    }
                                }
                            }
                        )
                    }

                    if (searchQuery.isNotBlank()) {
                        if (matchedEntries.isEmpty()) {
                            item(key = "settings_search_empty") {
                                DsSurfaceCard {
                                    Text(
                                        text = "No settings found for \"${searchQuery.trim()}\".",
                                        style = DsType.bodySecondary,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            item(key = "settings_search_results") {
                                DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                                    matchedEntries.forEachIndexed { idx, entry ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(role = Role.Button) {
                                                    searchQuery = ""
                                                    activeCategoryName = entry.category.name
                                                }
                                                .padding(horizontal = DsSpace.lg, vertical = DsSpace.md),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(DsIcon.boxSize)
                                                    .clip(DsRadius.shapeSm)
                                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = entry.category.icon,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(DsIcon.size),
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                                )
                                            }
                                            Spacer(Modifier.width(DsSpace.md))
                                            Column(Modifier.weight(1f)) {
                                                Text(entry.title, style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(entry.category.title, style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                modifier = Modifier.size(DsIcon.size),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (idx < matchedEntries.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = DsSpace.lg + DsIcon.boxSize + DsSpace.md, end = DsSpace.lg),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "settings_check_app_updates") {
                            DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                                val candidate = selfUpdateState.candidate
                                val checkingSelf = selfUpdateState.stage == com.example.feature.selfupdate.SelfUpdateStage.CHECKING
                                val subtitle = when {
                                    checkingSelf -> "Checking GitHub releases…"
                                    candidate != null -> "Update v${candidate.versionName} available · Tap to install"
                                    else -> "Current v${com.example.BuildConfig.VERSION_NAME} · Tap to check GitHub Releases"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button) {
                                            if (candidate != null) {
                                                viewModel.checkSelfUpdateNow()
                                            } else {
                                                viewModel.checkSelfUpdateNow()
                                            }
                                        }
                                        .padding(horizontal = DsSpace.lg, vertical = DsSpace.md)
                                        .testTag("settings_check_app_updates_row"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(DsIcon.boxSize)
                                            .clip(DsRadius.shapeSm)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SystemUpdateAlt,
                                            contentDescription = "Check for App Updates",
                                            modifier = Modifier.size(DsIcon.size),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Spacer(Modifier.width(DsSpace.md))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
                                    ) {
                                        Text(
                                            text = "Check for App Updates",
                                            style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = subtitle,
                                            style = DsType.bodySecondary,
                                            color = if (candidate != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(DsIcon.size),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = DsSpace.lg + DsIcon.boxSize + DsSpace.md, end = DsSpace.lg),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                )
                                var hasSavedCrash by remember { mutableStateOf(false) }
                                LaunchedEffect(Unit) {
                                    hasSavedCrash = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        com.example.core.crash.GlobalCrashHandler.hasCrashReport(context)
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button) { onOpenLastCrashReport() }
                                        .padding(horizontal = DsSpace.lg, vertical = DsSpace.md)
                                        .testTag("settings_previous_crash_log_row"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(DsIcon.boxSize)
                                            .clip(DsRadius.shapeSm)
                                            .background(
                                                if (hasSavedCrash) MaterialTheme.colorScheme.errorContainer
                                                else MaterialTheme.colorScheme.surfaceContainerHighest
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.BugReport,
                                            contentDescription = "Previous Crash Log",
                                            modifier = Modifier.size(DsIcon.size),
                                            tint = if (hasSavedCrash) MaterialTheme.colorScheme.onErrorContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(DsSpace.md))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
                                    ) {
                                        Text(
                                            text = "Previous Crash Log",
                                            style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (hasSavedCrash) "Crash trace saved · Tap to view or copy"
                                            else "No crashes recorded · Crash guard active",
                                            style = DsType.bodySecondary,
                                            color = if (hasSavedCrash) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(DsIcon.size),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        itemsIndexed(categoryGroups, key = { _, g -> g.first }) { groupIdx, (groupTitle, cats) ->
                            Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                                DsSectionHeader(groupTitle)
                                DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                                    cats.forEachIndexed { idx, cat ->
                                        val (iconBg, iconTint) = when ((groupIdx + idx) % 3) {
                                            0 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                                            1 -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                                            else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                        }
                                        SettingsCategoryRow(
                                            category = cat,
                                            summary = categorySummary(cat, settings, cacheSize),
                                            iconBg = iconBg,
                                            iconTint = iconTint,
                                            onClick = { activeCategoryName = cat.name },
                                            modifier = Modifier.testTag("settings_cat_${cat.name.lowercase()}")
                                        )
                                        if (idx < cats.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = DsSpace.lg + DsIcon.boxSize + DsSpace.md, end = DsSpace.lg),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "settings_bottom_spacer") {
                            Spacer(Modifier.height(DsSpace.lg))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryRow(
    category: SettingsCategory,
    summary: String,
    iconBg: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = DsSpace.lg, vertical = DsSpace.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(DsIcon.boxSize)
                .clip(DsRadius.shapeSm)
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                modifier = Modifier.size(DsIcon.size),
                tint = iconTint
            )
        }
        Spacer(Modifier.width(DsSpace.md))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
        ) {
            Text(
                text = category.title,
                style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = summary,
                style = DsType.bodySecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(DsIcon.size),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun categorySummary(cat: SettingsCategory, s: UserSettings, cacheSize: String): String = when (cat) {
    SettingsCategory.APPEARANCE -> buildString {
        append(s.themeMode.label)
        append(if (s.dynamicColorEnabled) " · Material You" else " · ${s.accent.label}")
    }
    SettingsCategory.DISPLAY_PERFORMANCE -> buildString {
        append(if (s.preferredRefreshRateHz <= 0) "Auto Hz" else "${s.preferredRefreshRateHz} Hz")
        if (s.simpleModeEnabled) append(" · Simple mode")
        if (s.reduceAnimations) append(" · Reduced motion")
        if (s.dataSaverLists) append(" · Data saver")
    }
    SettingsCategory.UPDATES_NOTIFICATIONS -> buildString {
        append(if (s.updateNotificationsEnabled) "Alerts on" else "Alerts off")
        append(if (s.updateIntervalHours > 0) " · Every ${s.updateIntervalHours}h" else " · Manual")
        if (s.updateWifiOnly) append(" · Wi-Fi only")
    }
    SettingsCategory.APPS_DOWNLOADS -> buildString {
        append(if (s.askBeforeInstall) "Ask before install" else "Instant install")
        if (s.hasGitHubToken) append(" · GitHub token set")
    }
    SettingsCategory.BATTERY_DEVICE -> buildString {
        append("Widgets every ${s.widgetRefreshMinutes}m")
        if (s.batteryAlertLevelEnabled) append(" · Charge ${s.batteryAlertLevelPct}%")
    }
    SettingsCategory.NETWORK_PRIVACY -> buildString {
        append(if (s.saveRecentHistory) "History on" else "No recent history")
        append(if (s.adBlockVpnEnabled) " · Ad blocker on" else " · Ad blocker off")
    }
    SettingsCategory.STORAGE_DATA -> "Backup JSON · Cache $cacheSize"
    SettingsCategory.LANGUAGE -> when (s.languageCode) {
        "hi" -> "हिन्दी (Hindi)"
        "es" -> "Español"
        "de" -> "Deutsch"
        else -> "English"
    }
    SettingsCategory.ABOUT_COMMUNITY -> "Version, crash log, WhatsApp & developer"
}
