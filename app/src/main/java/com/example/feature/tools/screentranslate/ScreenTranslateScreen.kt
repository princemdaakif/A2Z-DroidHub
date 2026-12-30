package com.example.feature.tools.screentranslate

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.droidHubTokens
import com.example.feature.tools.system.DroidHubAccessibilityService
import kotlinx.coroutines.launch

private val StBg: Color @Composable get() = droidHubTokens().background
private val StCard: Color @Composable get() = droidHubTokens().card
private val StCardElevated: Color @Composable get() = droidHubTokens().cardSub
private val StBorder: Color @Composable get() = droidHubTokens().divider
private val StEmerald: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF34D399) else Color(0xFF15803D)
private val StCyan: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
private val StIndigo: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF7C9BFF) else Color(0xFF2447D5)
private val StAmber: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
private val StRose: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFF87171) else Color(0xFFDC2626)
private val StTextPrimary: Color @Composable get() = droidHubTokens().textPrimary
private val StTextSecondary: Color @Composable get() = droidHubTokens().textSecondary
private val StTextMuted: Color @Composable get() = droidHubTokens().textMuted

private enum class PackFilterTab(val label: String) {
    ALL("All (70+)"),
    INDIAN("Indian"),
    DOWNLOADED("Downloaded"),
    OFFLINE_CAPABLE("Offline Packs")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenTranslateScreen(
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(Unit) {
        ScreenTranslateEngine.loadSettings(context)
        ScreenTranslateOcrManager.refreshInstalledTessPacks(context)
        launch { ScreenTranslateEngine.loadLensAiSettings(context) }
        ScreenTranslateEngine.refreshDownloadedModels()
        launch { ScreenTranslateOcrManager.preDownloadCoreTessPacks(context) }
    }

    val settings by ScreenTranslateEngine.settingsFlow.collectAsStateWithLifecycle()
    val lensAiSettings by ScreenTranslateEngine.lensAiSettingsFlow.collectAsStateWithLifecycle()
    val downloadedModels by ScreenTranslateEngine.downloadedModelsFlow.collectAsStateWithLifecycle()
    val downloadingModels by ScreenTranslateEngine.downloadingModelsFlow.collectAsStateWithLifecycle()
    val installedTessPacks by ScreenTranslateOcrManager.installedTessPacksFlow.collectAsStateWithLifecycle()
    val downloadingTessPacks by ScreenTranslateOcrManager.downloadingTessPacksFlow.collectAsStateWithLifecycle()
    val isOverlayShowing by ScreenTranslateOverlayController.isOverlayShowing.collectAsStateWithLifecycle()
    val isTranslating by ScreenTranslateOverlayController.isTranslating.collectAsStateWithLifecycle()
    val lastStatusBanner by ScreenTranslateOverlayController.lastStatusBanner.collectAsStateWithLifecycle()
    val serviceConnected by DroidHubAccessibilityService.isConnected.collectAsStateWithLifecycle()

    var a11yEnabledInSettings by remember {
        mutableStateOf(DroidHubAccessibilityService.isRunning(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                a11yEnabledInSettings = DroidHubAccessibilityService.isRunning(context)
                ScreenTranslateOcrManager.refreshInstalledTessPacks(context)
                scope.launch { ScreenTranslateEngine.refreshDownloadedModels() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isA11yReady = serviceConnected || a11yEnabledInSettings

    var feedbackBanner by rememberSaveable { mutableStateOf<String?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(PackFilterTab.ALL) }
    var showLanguagePickerForSource by rememberSaveable { mutableStateOf<Boolean?>(null) }

    val sourceLanguage = remember(settings.sourceLang) {
        ScreenTranslateEngine.languageByCode(settings.sourceLang)
    }
    val targetLanguage = remember(settings.targetLang) {
        ScreenTranslateEngine.languageByCode(settings.targetLang)
    }

    var debouncedQuery by remember { mutableStateOf("") }
    var showA11yGuide by remember { mutableStateOf(false) }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQuery = q
        }
    }

    val filteredLanguages = remember(debouncedQuery, selectedFilter, downloadedModels) {
        val q = debouncedQuery
        ScreenTranslateEngine.allLanguages.filter { lang ->
            val matchesFilter = when (selectedFilter) {
                PackFilterTab.ALL -> true
                PackFilterTab.INDIAN -> lang.regionGroup == "Indian" || lang.isPinnedFavorite
                PackFilterTab.DOWNLOADED -> downloadedModels.contains(lang.code)
                PackFilterTab.OFFLINE_CAPABLE -> lang.supportsOffline
            }
            val matchesQuery = q.isEmpty() ||
                lang.name.lowercase().contains(q) ||
                lang.nativeName.lowercase().contains(q) ||
                lang.code.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(StBg)
            .testTag("screen_translate_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // =====================================================================
        // 1. HERO OVERVIEW & LIVE STATUS BANNER
        // =====================================================================
        item(key = "hero_banner") {
            Surface(
                color = StCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, StBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(StEmerald.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Translate,
                                    contentDescription = "Live Screen Translate",
                                    tint = StEmerald,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Live Screen Translate",
                                    color = StTextPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Same-screen overlay from Quick Settings tile • Offline & Online",
                                    color = StTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Surface(
                            color = if (isA11yReady) StEmerald.copy(alpha = 0.15f) else StAmber.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isA11yReady) StEmerald.copy(alpha = 0.4f) else StAmber.copy(alpha = 0.4f)
                            )
                        ) {
                            Text(
                                text = if (isA11yReady) "Ready" else "Setup Needed",
                                color = if (isA11yReady) StEmerald else StAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Live status strip
                    Surface(
                        color = StCardElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isTranslating -> StCyan
                                                isOverlayShowing -> StEmerald
                                                isA11yReady -> StEmerald
                                                else -> StAmber
                                            }
                                        )
                                )
                                Text(
                                    text = feedbackBanner ?: lastStatusBanner,
                                    color = StTextPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (feedbackBanner != null) {
                                IconButton(
                                    onClick = { feedbackBanner = null },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss message",
                                        tint = StTextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Primary Action Row: Translate Screen Now + Clear Overlay
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                if (!isA11yReady) {
                                    val msg = "Enable A2Z DroidHub in Accessibility Settings first so it can read & overlay screen text."
                                    feedbackBanner = msg
                                    onNotify(msg)
                                    showA11yGuide = true
                                } else {
                                    val ok = ScreenTranslateOverlayController.triggerBasedOnDefaultMode(180L)
                                    if (ok) {
                                        feedbackBanner = if (settings.defaultTriggerMode == ScreenTranslateTriggerMode.SELECT_AREA) {
                                            "Area Selector opened — drag to select any region to translate"
                                        } else {
                                            "Translating current screen into ${targetLanguage.displayLabel}..."
                                        }
                                    } else {
                                        feedbackBanner = "Accessibility Service is still connecting — try again in a moment."
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StEmerald,
                                contentColor = if (droidHubTokens().isDark) Color(0xFF062117) else Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("translate_screen_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Translate Screen Now",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isA11yReady) "Translate Screen Now" else "Enable & Translate",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }

                        if (isOverlayShowing) {
                            OutlinedButton(
                                onClick = {
                                    ScreenTranslateOverlayController.dismissAllOverlays()
                                    feedbackBanner = "Cleared screen translation overlay"
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, StRose.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StRose),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("clear_translate_overlay_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = "Clear Overlay",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        // =====================================================================
        // 2. READINESS & QUICK SETTINGS NOTIFICATION TILE SETUP
        // =====================================================================
        item(key = "readiness_card") {
            Surface(
                color = StCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, StBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "SAME-SCREEN SETUP & QUICK TRIGGERS",
                        color = StTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    // Step 1: Accessibility Service
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isA11yReady) StEmerald.copy(alpha = 0.14f)
                                        else StAmber.copy(alpha = 0.14f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccessibilityNew,
                                    contentDescription = "Accessibility Service",
                                    tint = if (isA11yReady) StEmerald else StAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "1. Same-Screen Reader & Overlay",
                                        color = StTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Surface(
                                        color = if (isA11yReady) StEmerald.copy(alpha = 0.16f) else StAmber.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = if (isA11yReady) "Active" else "Required",
                                            color = if (isA11yReady) StEmerald else StAmber,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Reads visible screen text & draws translated labels in-place without switching apps",
                                    color = StTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { showA11yGuide = true },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isA11yReady) StBorder else StAmber.copy(alpha = 0.6f)
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("enable_a11y_translate_button")
                        ) {
                            Text(
                                text = if (isA11yReady) "Manage" else "Enable",
                                color = if (isA11yReady) StTextPrimary else StAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    HorizontalDivider(
                        color = StBorder,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )

                    // Step 2: Quick Settings Notification Tile (beside Wi-Fi & Mobile Data)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(StCyan.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddToHomeScreen,
                                    contentDescription = "Quick Settings Tile",
                                    tint = StCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "2. Quick Settings Notification Tile",
                                    color = StTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Pull down notification shade & tap 'Screen Translate' beside Wi-Fi/Data to translate any app in place",
                                    color = StTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                ScreenTranslateTileService.requestAddTileToQuickSettings(context) { msg ->
                                    feedbackBanner = msg
                                    onNotify(msg)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StCyan.copy(alpha = 0.18f),
                                contentColor = StCyan
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("add_qs_tile_translate_button")
                        ) {
                            Text(
                                text = "Add Tile",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    HorizontalDivider(
                        color = StBorder,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )

                    // Step 3: Optional Persistent Floating Translate Pill ("文A")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(StIndigo.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "文A",
                                    color = StIndigo,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp
                                )
                            }
                            Column {
                                Text(
                                    text = "3. Floating '文A' Translate Pill (Optional)",
                                    color = StTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Keep a tiny draggable button on screen edge for 1-tap re-translation as you scroll",
                                    color = StTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Switch(
                            checked = settings.floatingBubbleEnabled,
                            onCheckedChange = { enabled ->
                                ScreenTranslateEngine.updateSettings(context) {
                                    it.copy(floatingBubbleEnabled = enabled)
                                }
                                ScreenTranslateOverlayController.syncFloatingBubble()
                                feedbackBanner = if (enabled) {
                                    if (isA11yReady) "Floating '文A' translate pill enabled on screen edge"
                                    else "Floating pill saved — enable Accessibility Service above to display it"
                                } else {
                                    "Floating '文A' translate pill hidden"
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = StEmerald
                            ),
                            modifier = Modifier.testTag("floating_translate_bubble_switch")
                        )
                    }

                    HorizontalDivider(
                        color = StBorder,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )

                    // Step 4: Default Trigger Mode (Select Area vs Instant Full Screen)
                    Text(
                        text = "DEFAULT TRIGGER MODE (TILE & FLOATING BUTTON)",
                        color = StTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScreenTranslateTriggerMode.entries.forEach { triggerMode ->
                            val selected = settings.defaultTriggerMode == triggerMode
                            Surface(
                                color = if (selected) StCyan.copy(alpha = 0.13f) else StCardElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) StCyan.copy(alpha = 0.55f) else StBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        ScreenTranslateEngine.updateSettings(context) {
                                            it.copy(defaultTriggerMode = triggerMode)
                                        }
                                        feedbackBanner = "Default trigger mode set to ${triggerMode.title}"
                                    }
                                    .testTag("trigger_mode_${triggerMode.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = triggerMode.title,
                                            color = if (selected) StCyan else StTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = triggerMode.subtitle,
                                            color = StTextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    if (selected) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected trigger mode",
                                            tint = StCyan,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // =====================================================================
        // 2B. LENS AI VISION ENGINE (PRIVATE DATASTORE KEYS + TEST KEY)
        // =====================================================================
        item(key = "lens_ai_vision_card") {
            var geminiInput by remember(lensAiSettings.geminiApiKey) {
                mutableStateOf(lensAiSettings.geminiApiKey)
            }
            var ocrSpaceInput by remember(lensAiSettings.ocrSpaceApiKey) {
                mutableStateOf(lensAiSettings.ocrSpaceApiKey)
            }
            var showGeminiKey by rememberSaveable { mutableStateOf(false) }
            var showAdvancedOcrKey by rememberSaveable { mutableStateOf(false) }
            var isTestingKey by remember { mutableStateOf(false) }
            var keyStatusMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

            Surface(
                color = StCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    1.dp,
                    if (lensAiSettings.hasGeminiKey) StEmerald.copy(alpha = 0.45f) else StBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(StEmerald.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Lens AI Vision Engine",
                                    tint = StEmerald,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Lens AI Vision Engine",
                                    color = StTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Google Lens accuracy for Urdu Nastaliq, Arabic & posters",
                                    color = StTextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        Surface(
                            color = if (lensAiSettings.hasGeminiKey) StEmerald.copy(alpha = 0.16f) else StCardElevated,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (lensAiSettings.hasGeminiKey) StEmerald.copy(alpha = 0.45f) else StBorder
                            )
                        ) {
                            Text(
                                text = if (lensAiSettings.hasGeminiKey) "Lens AI Active" else "Online OCR Mode",
                                color = if (lensAiSettings.hasGeminiKey) StEmerald else StTextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Paste a free Gemini API key from Google AI Studio to unlock flower-ignoring Vision translation; keys stay encrypted locally on your device.",
                        color = StTextSecondary,
                        fontSize = 11.5.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = geminiInput,
                        onValueChange = {
                            geminiInput = it
                            keyStatusMessage = null
                        },
                        label = { Text("Free Gemini API Key (Optional)", fontSize = 12.sp) },
                        placeholder = { Text("AIza...", color = StTextMuted) },
                        singleLine = true,
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = "Gemini API Key",
                                tint = StEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                Icon(
                                    imageVector = if (showGeminiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showGeminiKey) "Hide key" else "Show key",
                                    tint = StTextSecondary
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = StEmerald,
                            unfocusedBorderColor = StBorder,
                            focusedTextColor = StTextPrimary,
                            unfocusedTextColor = StTextPrimary,
                            focusedLabelColor = StEmerald,
                            unfocusedLabelColor = StTextSecondary,
                            cursorColor = StEmerald
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lens_ai_gemini_key_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val saved = ScreenTranslateEngine.saveLensAiSettings(
                                        context = context,
                                        geminiApiKey = geminiInput,
                                        ocrSpaceApiKey = ocrSpaceInput
                                    )
                                    val msg = if (saved.hasGeminiKey) {
                                        "Lens AI key saved locally"
                                    } else {
                                        "Cleared Gemini key — using keyless Online OCR"
                                    }
                                    keyStatusMessage = true to msg
                                    feedbackBanner = msg
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StEmerald,
                                contentColor = if (droidHubTokens().isDark) Color(0xFF062117) else Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_lens_ai_key_button")
                        ) {
                            Text("Save Keys", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                if (!isTestingKey) {
                                    isTestingKey = true
                                    keyStatusMessage = null
                                    scope.launch {
                                        val res = ScreenTranslateEngine.testGeminiApiKey(geminiInput)
                                        isTestingKey = false
                                        keyStatusMessage = res.fold(
                                            onSuccess = { okMsg ->
                                                ScreenTranslateEngine.saveLensAiSettings(
                                                    context = context,
                                                    geminiApiKey = geminiInput,
                                                    ocrSpaceApiKey = ocrSpaceInput
                                                )
                                                true to okMsg
                                            },
                                            onFailure = { err ->
                                                false to (err.message ?: "Key check failed")
                                            }
                                        )
                                    }
                                }
                            },
                            enabled = !isTestingKey && geminiInput.trim().isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StCyan.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StCyan),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_lens_ai_key_button")
                        ) {
                            if (isTestingKey) {
                                CircularProgressIndicator(
                                    color = StCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Testing…", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Text("Test Key", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    keyStatusMessage?.let { (ok, statusMsg) ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = (if (ok) StEmerald else StRose).copy(alpha = 0.13f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, (if (ok) StEmerald else StRose).copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = statusMsg,
                                color = if (ok) StEmerald else StRose,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(
                        onClick = { showAdvancedOcrKey = !showAdvancedOcrKey },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("toggle_optional_ocr_space_key")
                    ) {
                        Text(
                            text = if (showAdvancedOcrKey) "Hide optional OCR.space key" else "Optional: Custom OCR.space Engine 3 API key",
                            color = StCyan,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (showAdvancedOcrKey) {
                        OutlinedTextField(
                            value = ocrSpaceInput,
                            onValueChange = { ocrSpaceInput = it },
                            label = { Text("OCR.space API Key (blank = default keyless)", fontSize = 12.sp) },
                            placeholder = { Text("Optional custom key", color = StTextMuted) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = StCyan,
                                unfocusedBorderColor = StBorder,
                                focusedTextColor = StTextPrimary,
                                unfocusedTextColor = StTextPrimary,
                                focusedLabelColor = StCyan,
                                unfocusedLabelColor = StTextSecondary,
                                cursorColor = StCyan
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ocr_space_custom_key_input")
                        )
                    }
                }
            }
        }

        // =====================================================================
        // 3. LANGUAGE & TRANSLATION MODE CONFIGURATION CARD
        // =====================================================================
        item(key = "language_and_mode_card") {
            Surface(
                color = StCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, StBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "SOURCE & TARGET LANGUAGE",
                        color = StTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    // Source -> Target Selector Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Source Language Pill
                        Surface(
                            color = StCardElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showLanguagePickerForSource = true }
                                .testTag("source_language_selector")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "FROM",
                                    color = StTextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = sourceLanguage.name,
                                    color = StTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (sourceLanguage.code == "auto") "ML Kit Language ID" else sourceLanguage.nativeName,
                                    color = StTextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        // Swap Icon Button
                        IconButton(
                            onClick = {
                                if (settings.sourceLang != "auto") {
                                    val oldSource = settings.sourceLang
                                    val oldTarget = settings.targetLang
                                    ScreenTranslateEngine.updateSettings(context) {
                                        it.copy(sourceLang = oldTarget, targetLang = oldSource)
                                    }
                                } else {
                                    feedbackBanner = "Source is set to Auto-Detect. Pick a specific source language to swap."
                                }
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(StCardElevated)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "Swap languages",
                                tint = StCyan
                            )
                        }

                        // Target Language Pill
                        Surface(
                            color = StEmerald.copy(alpha = 0.11f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showLanguagePickerForSource = false }
                                .testTag("target_language_selector")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "TRANSLATE TO",
                                    color = StEmerald,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = targetLanguage.name,
                                    color = StTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = targetLanguage.nativeName,
                                    color = StEmerald,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Pinned Quick Target Chips: Tamil, Hindi, Urdu, English + more
                    Text(
                        text = "Quick Target Languages:",
                        color = StTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    val quickCodes = remember {
                        listOf("ta", "hi", "ur", "en", "bn", "te", "mr", "ar", "es")
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        quickCodes.forEach { code ->
                            val lang = ScreenTranslateEngine.languageByCode(code)
                            val isSelected = settings.targetLang.equals(code, ignoreCase = true)
                            val isPackReady = downloadedModels.contains(code)
                            Surface(
                                color = if (isSelected) StEmerald.copy(alpha = 0.2f) else StCardElevated,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) StEmerald else StBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        ScreenTranslateEngine.updateSettings(context) {
                                            it.copy(targetLang = code)
                                        }
                                        feedbackBanner = "Target language set to ${lang.displayLabel}"
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = "${lang.name} (${lang.nativeName})",
                                        color = if (isSelected) StEmerald else StTextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    if (isPackReady) {
                                        Icon(
                                            imageVector = Icons.Rounded.OfflinePin,
                                            contentDescription = "Offline pack ready",
                                            tint = StEmerald,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = StBorder,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(vertical = 14.dp)
                    )

                    // Image / Photo OCR Script Selector (also quick-switchable on the floating pill)
                    Text(
                        text = "PHOTO & IMAGE OCR SCRIPT (FOR WHATSAPP / MEMES)",
                        color = StTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Pick the script inside photos, or leave on Auto (can also switch live on the floating pill)",
                        color = StTextSecondary,
                        fontSize = 11.5.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        OcrSourceScript.entries.forEach { script ->
                            val isSelected = settings.ocrSourceScript == script
                            val requiredReady = script.requiredTessCodes.isEmpty() ||
                                script.requiredTessCodes.any { it in installedTessPacks }
                            Surface(
                                color = if (isSelected) StIndigo.copy(alpha = 0.22f) else StCardElevated,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) StIndigo else StBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        ScreenTranslateEngine.updateSettings(context) {
                                            it.copy(ocrSourceScript = script)
                                        }
                                        if (!requiredReady && script.requiredTessCodes.isNotEmpty()) {
                                            scope.launch {
                                                feedbackBanner = "Downloading ${script.pillLabel} Image OCR pack..."
                                                val res = ScreenTranslateOcrManager.downloadTessPacksBatch(
                                                    context,
                                                    script.requiredTessCodes
                                                )
                                                feedbackBanner = if (res.isSuccess) {
                                                    "${script.pillLabel} Image OCR pack downloaded & active!"
                                                } else {
                                                    "Selected ${script.pillLabel} • Download its OCR pack below when online"
                                                }
                                            }
                                        } else {
                                            feedbackBanner = "Image OCR script set to ${script.displayTitle}"
                                        }
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = script.pillLabel,
                                        color = if (isSelected) StIndigo else StTextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    if (script.requiredTessCodes.isNotEmpty() && requiredReady) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "OCR pack installed",
                                            tint = StEmerald,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = StBorder,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(vertical = 14.dp)
                    )

                    // Translation Engine Mode Selector (Auto / Offline Only / Online)
                    Text(
                        text = "TRANSLATION ENGINE MODE",
                        color = StTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScreenTranslateMode.entries.forEach { mode ->
                            val selected = settings.mode == mode
                            Surface(
                                color = if (selected) StCyan.copy(alpha = 0.12f) else StCardElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) StCyan.copy(alpha = 0.55f) else StBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        ScreenTranslateEngine.updateSettings(context) {
                                            it.copy(mode = mode)
                                        }
                                        feedbackBanner = "Mode switched to ${mode.title}"
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = mode.title,
                                                color = if (selected) StCyan else StTextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Surface(
                                                color = if (selected) StCyan.copy(alpha = 0.2f) else StBorder,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = mode.shortBadge,
                                                    color = if (selected) StCyan else StTextSecondary,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = mode.subtitle,
                                            color = StTextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected mode",
                                            tint = StCyan,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // =====================================================================
        // 3B. IMAGE OCR PACKS (FOR PHOTOS, WHATSAPP, INSTAGRAM & MEMES)
        // =====================================================================
        item(key = "image_ocr_packs_card") {
            Surface(
                color = StCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, StBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Image OCR Packs (For Photos & Memes)",
                                color = StTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Fast on-device Tesseract LSTM models (~1.5 MB each) for reading Arabic, Urdu, Tamil & Indic text inside images",
                                color = StTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    val priorityBundleCodes = remember { listOf("urd", "ara", "tam") }
                    val allPriorityInstalled = priorityBundleCodes.all { it in installedTessPacks }
                    val anyPriorityDownloading = priorityBundleCodes.any { it in downloadingTessPacks }

                    if (!allPriorityInstalled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    feedbackBanner = "Downloading Urdu + Arabic + Tamil Image OCR packs..."
                                    val res = ScreenTranslateOcrManager.downloadTessPacksBatch(
                                        context,
                                        priorityBundleCodes
                                    )
                                    feedbackBanner = if (res.isSuccess) {
                                        "Urdu, Arabic & Tamil Image OCR packs installed and ready!"
                                    } else {
                                        "Could not download OCR bundle: check internet connection"
                                    }
                                }
                            },
                            enabled = !anyPriorityDownloading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StIndigo.copy(alpha = 0.22f),
                                contentColor = StIndigo
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("download_priority_ocr_bundle_btn")
                        ) {
                            if (anyPriorityDownloading) {
                                CircularProgressIndicator(
                                    color = StIndigo,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Downloading Urdu, Arabic & Tamil OCR...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = "Download Urdu, Arabic & Tamil OCR packs",
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "1-Tap Install: Urdu + Arabic + Tamil Photo OCR (~4.6 MB)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScreenTranslateOcrManager.supportedOcrPacks.forEach { pack ->
                            val isInstalled = pack.tessCode in installedTessPacks
                            val isPackDownloading = pack.tessCode in downloadingTessPacks
                            Surface(
                                color = StCardElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isInstalled) StEmerald.copy(alpha = 0.4f) else StBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = pack.name,
                                                color = StTextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "• ${pack.nativeName}",
                                                color = StEmerald,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Text(
                                            text = if (isInstalled) "Installed (${pack.approxSizeLabel}) • Ready for photo OCR"
                                            else "tessdata_fast (${pack.approxSizeLabel})",
                                            color = StTextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }

                                    when {
                                        isPackDownloading -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    color = StCyan,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Downloading…",
                                                    color = StCyan,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        isInstalled -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                MicroBadge(text = "OCR Ready ✓", color = StEmerald)
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            ScreenTranslateOcrManager.deleteTessPack(context, pack.tessCode)
                                                            feedbackBanner = "Removed ${pack.name}"
                                                        }
                                                    },
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Delete ${pack.name}",
                                                        tint = StTextSecondary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                        else -> {
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        feedbackBanner = "Downloading ${pack.name} (${pack.approxSizeLabel})..."
                                                        val res = ScreenTranslateOcrManager.downloadTessPack(
                                                            context,
                                                            pack.tessCode
                                                        )
                                                        feedbackBanner = if (res.isSuccess) {
                                                            "${pack.name} installed & ready for photo translation!"
                                                        } else {
                                                            "Failed to download ${pack.name}: check internet connection"
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, StCyan.copy(alpha = 0.5f)),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                                modifier = Modifier.testTag("download_ocr_pack_${pack.tessCode}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CloudDownload,
                                                    contentDescription = "Download ${pack.name}",
                                                    tint = StCyan,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Get OCR",
                                                    color = StCyan,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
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

        // =====================================================================
        // 4. OFFLINE LANGUAGE PACKS MANAGER HEADER & SEARCH
        // =====================================================================
        item(key = "offline_packs_header") {
            Surface(
                color = StCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, StBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Offline & Online Language Packs",
                                color = StTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${downloadedModels.size} offline pack(s) ready • Download ~30 MB models for 100% offline use",
                                color = StTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val models = ScreenTranslateEngine.refreshDownloadedModels()
                                    feedbackBanner = "Refreshed: ${models.size} offline language pack(s) installed"
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh language packs",
                                tint = StCyan
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Wi-Fi only pack download toggle
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = "Wi-Fi preference",
                                tint = StTextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Require Wi-Fi when downloading ~30 MB offline models",
                                color = StTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = settings.wifiOnlyPackDownload,
                            onCheckedChange = { wifiOnly ->
                                ScreenTranslateEngine.updateSettings(context) {
                                    it.copy(wifiOnlyPackDownload = wifiOnly)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = StCyan
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Search Bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = "Search Tamil, Hindi, Urdu, Arabic, Japanese...",
                                color = StTextMuted,
                                fontSize = 13.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search languages",
                                tint = StTextSecondary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = StTextSecondary
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = StCardElevated,
                            unfocusedContainerColor = StCardElevated,
                            focusedBorderColor = StCyan,
                            unfocusedBorderColor = StBorder,
                            focusedTextColor = StTextPrimary,
                            unfocusedTextColor = StTextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("language_pack_search_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Filter Tabs
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        PackFilterTab.entries.forEach { tab ->
                            val selected = selectedFilter == tab
                            Surface(
                                color = if (selected) StCyan.copy(alpha = 0.18f) else StCardElevated,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) StCyan else StBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { selectedFilter = tab }
                            ) {
                                Text(
                                    text = tab.label,
                                    color = if (selected) StCyan else StTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // =====================================================================
        // 5. LANGUAGE PACK LIST ROWS
        // =====================================================================
        items(
            items = filteredLanguages,
            key = { "lang_row_${it.code}" }
        ) { lang ->
            val isDownloaded = downloadedModels.contains(lang.code)
            val isDownloading = downloadingModels.contains(lang.code)
            val isCurrentTarget = settings.targetLang.equals(lang.code, ignoreCase = true)

            Surface(
                color = if (isCurrentTarget) StCardElevated else StCard,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (isCurrentTarget) StEmerald.copy(alpha = 0.55f) else StBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        ScreenTranslateEngine.updateSettings(context) {
                            it.copy(targetLang = lang.code)
                        }
                        feedbackBanner = "Target language set to ${lang.displayLabel}"
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = lang.name,
                                color = StTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "• ${lang.nativeName}",
                                color = StEmerald,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (lang.isPinnedFavorite) {
                                MicroBadge(text = "Pinned Favorite", color = StEmerald)
                            }
                            if (lang.regionGroup == "Indian") {
                                MicroBadge(text = "Indian", color = StCyan)
                            }
                            if (lang.supportsOffline) {
                                MicroBadge(
                                    text = if (isDownloaded) "Offline Ready ✓" else "Offline Pack (~30 MB)",
                                    color = if (isDownloaded) StEmerald else StIndigo
                                )
                            } else {
                                MicroBadge(text = "Online Instant", color = StCyan)
                            }
                            if (isCurrentTarget) {
                                MicroBadge(text = "Active Target", color = StEmerald)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    // Action control on the right: Download / Downloading / Downloaded + Delete / Online Ready
                    when {
                        !lang.supportsOffline -> {
                            Surface(
                                color = StCyan.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, StCyan.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudDone,
                                        contentDescription = "Online translation ready",
                                        tint = StCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Online",
                                        color = StCyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        isDownloading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = StCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Downloading...",
                                    color = StCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        isDownloaded -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    color = StEmerald.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, StEmerald.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DownloadDone,
                                            contentDescription = "Downloaded",
                                            tint = StEmerald,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Offline",
                                            color = StEmerald,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                if (!lang.code.equals("en", ignoreCase = true)) {
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                val res = ScreenTranslateEngine.deleteOfflinePack(lang.code)
                                                feedbackBanner = if (res.isSuccess) {
                                                    "Removed ${lang.name} offline pack"
                                                } else {
                                                    "Could not delete ${lang.name}: ${res.exceptionOrNull()?.message ?: "error"}"
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete ${lang.name} offline pack",
                                            tint = StTextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        feedbackBanner = "Downloading ${lang.displayLabel} offline pack (~30 MB)..."
                                        val res = ScreenTranslateEngine.downloadOfflinePack(
                                            langCode = lang.code,
                                            requireWifi = settings.wifiOnlyPackDownload,
                                            context = context
                                        )
                                        feedbackBanner = if (res.isSuccess) {
                                            "${lang.displayLabel} offline translation + OCR pack ready!"
                                        } else {
                                            "Download failed for ${lang.name}: check internet/Wi-Fi connection"
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, StCyan.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("download_pack_${lang.code}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = "Download ${lang.name} offline pack",
                                    tint = StCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Download",
                                    color = StCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    // Language Picker Dialog (for Source or Target selection)
    val pickerForSource = showLanguagePickerForSource
    if (pickerForSource != null) {
        LanguagePickerDialog(
            isSourcePicker = pickerForSource,
            currentCode = if (pickerForSource) settings.sourceLang else settings.targetLang,
            downloadedModels = downloadedModels,
            onSelect = { selectedCode ->
                ScreenTranslateEngine.updateSettings(context) { current ->
                    if (pickerForSource) {
                        current.copy(sourceLang = selectedCode)
                    } else {
                        current.copy(targetLang = selectedCode)
                    }
                }
                showLanguagePickerForSource = null
            },
            onDismiss = { showLanguagePickerForSource = null }
        )
    }

    if (showA11yGuide) {
        val spec = remember {
            com.example.core.permissions.ToolPermissionHelper.specFor(
                com.example.core.permissions.ToolPermissionKind.ACCESSIBILITY,
                "Live Screen Translate uses Android Accessibility only when you trigger a scan, to read visible text and draw translated labels in place."
            )
        }
        com.example.core.permissions.PermissionGuideSheet(
            spec = spec,
            onOpenSettings = {
                com.example.core.permissions.ToolPermissionHelper.openSettings(
                    context,
                    com.example.core.permissions.ToolPermissionKind.ACCESSIBILITY
                )
            },
            onOpenAppInfoForRestricted = if (!spec.restrictedSettingsTip.isNullOrBlank()) {
                {
                    com.example.core.permissions.ToolPermissionHelper.openSettings(
                        context,
                        com.example.core.permissions.ToolPermissionKind.APP_INFO
                    )
                }
            } else null,
            onDismiss = { showA11yGuide = false }
        )
    }
}

@Composable
private fun MicroBadge(
    text: String,
    color: Color
) {
    Surface(
        color = color.copy(alpha = 0.13f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun LanguagePickerDialog(
    isSourcePicker: Boolean,
    currentCode: String,
    downloadedModels: Set<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val allItems = remember(isSourcePicker) {
        val base = ScreenTranslateEngine.allLanguages
        if (isSourcePicker) {
            listOf(
                ScreenTranslateLanguage(
                    code = "auto",
                    name = "Auto-Detect Language",
                    nativeName = "ML Kit Language ID",
                    supportsOffline = true,
                    isPinnedFavorite = true
                )
            ) + base
        } else {
            base
        }
    }
    val filtered = remember(query, allItems) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) allItems
        else allItems.filter {
            it.name.lowercase().contains(q) ||
                it.nativeName.lowercase().contains(q) ||
                it.code.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StCard,
        titleContentColor = StTextPrimary,
        textContentColor = StTextSecondary,
        title = {
            Text(
                text = if (isSourcePicker) "Select Source Language" else "Select Target Language",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text("Search language...", color = StTextMuted, fontSize = 13.sp)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StCardElevated,
                        unfocusedContainerColor = StCardElevated,
                        focusedBorderColor = StCyan,
                        unfocusedBorderColor = StBorder,
                        focusedTextColor = StTextPrimary,
                        unfocusedTextColor = StTextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { "picker_${it.code}" }) { lang ->
                        val selected = lang.code.equals(currentCode, ignoreCase = true)
                        val offlineReady = downloadedModels.contains(lang.code)
                        Surface(
                            color = if (selected) StEmerald.copy(alpha = 0.16f) else StCardElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) StEmerald else StBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(lang.code) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = lang.displayLabel,
                                        color = if (selected) StEmerald else StTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        text = when {
                                            lang.code == "auto" -> "Detects screen language automatically"
                                            offlineReady -> "Offline pack installed ✓"
                                            lang.supportsOffline -> "Offline pack available (~30 MB) + Online ready"
                                            else -> "Online translation ready"
                                        },
                                        color = StTextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = StEmerald,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = StCyan)
            }
        }
    )
}
