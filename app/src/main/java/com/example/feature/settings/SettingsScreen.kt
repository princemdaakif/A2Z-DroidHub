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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsIcon
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.data.local.UserSettings
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.dashboard.ProCategoryIconBadge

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
            "Look and display" to listOf(
                SettingsCategory.APPEARANCE,
                SettingsCategory.DISPLAY_PERFORMANCE,
                SettingsCategory.LANGUAGE
            ),
            "Updates, apps and power" to listOf(
                SettingsCategory.UPDATES_NOTIFICATIONS,
                SettingsCategory.APPS_DOWNLOADS,
                SettingsCategory.BATTERY_DEVICE
            ),
            "Privacy, storage and help" to listOf(
                SettingsCategory.NETWORK_PRIVACY,
                SettingsCategory.STORAGE_DATA,
                SettingsCategory.ABOUT_COMMUNITY
            )
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianPalette.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = activeCategory?.title ?: "Settings",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = if (activeCategory == null) 26.sp else 20.sp,
                            letterSpacing = (-0.4).sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (activeCategory != null) activeCategoryName = null else onBack()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = ObsidianPalette.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianPalette.Background,
                    scrolledContainerColor = ObsidianPalette.Background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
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
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("settings_category_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(key = "settings_search_bar") {
                        SettingsPillSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            modifier = Modifier.testTag("settings_search_input")
                        )
                    }

                    if (searchQuery.isNotBlank()) {
                        if (matchedEntries.isEmpty()) {
                            item(key = "settings_search_empty") {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = ObsidianPalette.Surface,
                                    border = null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No settings found for \"${searchQuery.trim()}\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ObsidianPalette.TextSecondary,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        } else {
                            item(key = "settings_search_results") {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = ObsidianPalette.Surface,
                                    border = null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        matchedEntries.forEachIndexed { idx, entry ->
                                            val accent = settingsCategoryAccent(entry.category)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(role = Role.Button) {
                                                        searchQuery = ""
                                                        activeCategoryName = entry.category.name
                                                    }
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                ProCategoryIconBadge(
                                                    icon = settingsCategoryDisplayIcon(entry.category),
                                                    accent = accent,
                                                    containerSize = 44.dp,
                                                    iconSize = 21.dp,
                                                    cornerRadius = 14.dp
                                                )
                                                Spacer(Modifier.width(14.dp))
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = entry.title,
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 14.5.sp
                                                        ),
                                                        color = ObsidianPalette.TextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = entry.category.title,
                                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                                        color = ObsidianPalette.TextSecondary
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                    tint = ObsidianPalette.TextMuted
                                                )
                                            }
                                            if (idx < matchedEntries.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                                                    thickness = 0.6.dp,
                                                    color = ObsidianPalette.InsetDivider
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "settings_check_app_updates") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = ObsidianPalette.Surface,
                                border = null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    val candidate = selfUpdateState.candidate
                                    val checkingSelf = selfUpdateState.stage == com.example.feature.selfupdate.SelfUpdateStage.CHECKING
                                    val subtitle = when {
                                        checkingSelf -> "Checking GitHub releases…"
                                        candidate != null -> "Update v${candidate.versionName} available"
                                        else -> "v${com.example.BuildConfig.VERSION_NAME}"
                                    }
                                    SettingsActionRow(
                                        title = "Check for updates",
                                        subtitle = subtitle,
                                        subtitleColor = if (candidate != null) ObsidianPalette.NavSelected else ObsidianPalette.TextSecondary,
                                        icon = Icons.Rounded.Download,
                                        accent = ObsidianPalette.NavSelected,
                                        onClick = { viewModel.checkSelfUpdateNow() },
                                        modifier = Modifier.testTag("settings_check_app_updates_row")
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                                        thickness = 0.6.dp,
                                        color = ObsidianPalette.InsetDivider
                                    )
                                    var hasSavedCrash by remember { mutableStateOf(false) }
                                    LaunchedEffect(Unit) {
                                        hasSavedCrash = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            com.example.core.crash.GlobalCrashHandler.hasCrashReport(context)
                                        }
                                    }
                                    SettingsActionRow(
                                        title = "Crash log",
                                        subtitle = if (hasSavedCrash) "Crash trace saved · Tap to view" else "No crashes",
                                        subtitleColor = if (hasSavedCrash) ObsidianPalette.CatRoot else ObsidianPalette.TextSecondary,
                                        icon = Icons.Rounded.Build,
                                        accent = if (hasSavedCrash) ObsidianPalette.CatRoot else ObsidianPalette.CatUtilities,
                                        onClick = { onOpenLastCrashReport() },
                                        modifier = Modifier.testTag("settings_previous_crash_log_row")
                                    )
                                }
                            }
                        }

                        itemsIndexed(categoryGroups, key = { _, g -> g.first }) { _, (groupTitle, cats) ->
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = groupTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp
                                    ),
                                    color = ObsidianPalette.TextPrimary,
                                    modifier = Modifier.padding(start = 2.dp)
                                )
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = ObsidianPalette.Surface,
                                    border = null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        cats.forEachIndexed { idx, cat ->
                                            SettingsActionRow(
                                                title = cat.title,
                                                subtitle = categorySummary(cat, settings, cacheSize, refreshInfo.currentHz),
                                                subtitleColor = ObsidianPalette.TextSecondary,
                                                icon = settingsCategoryDisplayIcon(cat),
                                                accent = settingsCategoryAccent(cat),
                                                onClick = { activeCategoryName = cat.name },
                                                modifier = Modifier.testTag("settings_cat_${cat.name.lowercase()}")
                                            )
                                            if (idx < cats.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                                                    thickness = 0.6.dp,
                                                    color = ObsidianPalette.InsetDivider
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "settings_bottom_spacer") {
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPillSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = CircleShape,
        color = ObsidianPalette.Surface,
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search settings",
                tint = if (query.isNotBlank()) ObsidianPalette.NavSelected else ObsidianPalette.TextSecondary,
                modifier = Modifier.size(19.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search settings",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        color = ObsidianPalette.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(ObsidianPalette.NavSelected),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = ObsidianPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    subtitleColor: Color,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProCategoryIconBadge(
            icon = icon,
            accent = accent,
            containerSize = 44.dp,
            iconSize = 21.dp,
            cornerRadius = 14.dp
        )
        Spacer(Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                ),
                color = ObsidianPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = ObsidianPalette.TextMuted
        )
    }
}

@Composable
private fun settingsCategoryAccent(cat: SettingsCategory): Color = when (cat) {
    SettingsCategory.APPEARANCE -> ObsidianPalette.NavSelected
    SettingsCategory.DISPLAY_PERFORMANCE -> ObsidianPalette.CatUtilities
    SettingsCategory.LANGUAGE -> ObsidianPalette.CatCustomize
    SettingsCategory.UPDATES_NOTIFICATIONS -> ObsidianPalette.CatPro
    SettingsCategory.APPS_DOWNLOADS -> ObsidianPalette.CatMedia
    SettingsCategory.BATTERY_DEVICE -> ObsidianPalette.CatNetwork
    SettingsCategory.NETWORK_PRIVACY -> ObsidianPalette.CatMedia
    SettingsCategory.STORAGE_DATA -> ObsidianPalette.CatApps
    SettingsCategory.ABOUT_COMMUNITY -> ObsidianPalette.CatUtilities
}

private fun settingsCategoryDisplayIcon(cat: SettingsCategory): ImageVector = when (cat) {
    SettingsCategory.APPEARANCE -> Icons.Rounded.Edit
    SettingsCategory.DISPLAY_PERFORMANCE -> Icons.Rounded.Smartphone
    SettingsCategory.LANGUAGE -> Icons.Rounded.Language
    SettingsCategory.UPDATES_NOTIFICATIONS -> Icons.Rounded.AutoAwesome
    SettingsCategory.APPS_DOWNLOADS -> Icons.Rounded.Download
    SettingsCategory.BATTERY_DEVICE -> Icons.Rounded.BatteryChargingFull
    SettingsCategory.NETWORK_PRIVACY -> Icons.Rounded.Security
    SettingsCategory.STORAGE_DATA -> Icons.Rounded.GridView
    SettingsCategory.ABOUT_COMMUNITY -> Icons.Rounded.FavoriteBorder
}

private fun categorySummary(cat: SettingsCategory, s: UserSettings, cacheSize: String, currentHz: Int): String = when (cat) {
    SettingsCategory.APPEARANCE -> buildString {
        append(s.themeMode.label)
        append(if (s.dynamicColorEnabled) ", Material You" else ", ${s.accent.label}")
    }
    SettingsCategory.DISPLAY_PERFORMANCE -> buildString {
        append(if (s.preferredRefreshRateHz <= 0) "Auto ($currentHz Hz)" else "${s.preferredRefreshRateHz} Hz ($currentHz Hz live)")
        if (s.simpleModeEnabled) append(", Simple mode")
        if (s.reduceAnimations) append(", Reduced motion")
        if (s.dataSaverLists) append(", Data saver")
    }
    SettingsCategory.UPDATES_NOTIFICATIONS -> buildString {
        if (!s.updateNotificationsEnabled) {
            append("Alerts off")
        } else {
            append(if (s.updateIntervalHours > 0) "Every ${s.updateIntervalHours}h" else "Manual")
            if (s.updateWifiOnly) append(", Wi-Fi only")
        }
    }
    SettingsCategory.APPS_DOWNLOADS -> buildString {
        append(if (s.askBeforeInstall) "Ask before install" else "Instant install")
        if (s.hasGitHubToken) append(", Token set")
    }
    SettingsCategory.BATTERY_DEVICE -> buildString {
        append("Widgets every ${s.widgetRefreshMinutes}m")
        if (s.batteryAlertLevelEnabled) append(", Charge ${s.batteryAlertLevelPct}%")
    }
    SettingsCategory.NETWORK_PRIVACY -> buildString {
        append(if (s.adBlockVpnEnabled) "Ad blocker on" else "Ad blocker off")
        if (!s.saveRecentHistory) append(", No history")
    }
    SettingsCategory.STORAGE_DATA -> "Cache $cacheSize"
    SettingsCategory.LANGUAGE -> when (s.languageCode) {
        "hi" -> "हिन्दी (Hindi)"
        "es" -> "Español"
        "de" -> "Deutsch"
        else -> "English"
    }
    SettingsCategory.ABOUT_COMMUNITY -> "Version, WhatsApp, developer"
}
