package com.example.feature.audiotoolbox

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun AudioToolboxHomeScreen(
    deviceInfo: ConnectedAudioDeviceInfo,
    sleepRemainingMs: Long,
    onRefresh: () -> Unit,
    onNavigate: (AudioToolboxDestination) -> Unit,
    onOpenBrandApp: (BrandCompanionApp) -> Unit,
    onExportBluetoothInfo: () -> Unit,
    onPinWidget: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val btConnectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onRefresh()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_toolbox_home_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hero Card matching the indigo-violet gradient card in the mockups
        item(key = "hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(AudioToolboxColors.HeroGradient)
                    .clickable { onNavigate(AudioToolboxDestination.DEVICE_INFO) }
                    .padding(horizontal = 20.dp, vertical = 20.dp)
                    .testTag("audio_hero_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = deviceInfo.deviceName,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = deviceInfo.connectionTypeLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                                color = Color.White.copy(alpha = 0.86f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("audio_refresh_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh device info",
                                tint = Color.White
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    val primaryStat = when {
                        deviceInfo.batteryIsReported && deviceInfo.batteryPercent != null ->
                            "${deviceInfo.batteryPercent}%"
                        !deviceInfo.hasBluetoothConnectPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                            "Permission needed"
                        deviceInfo.isBluetoothConnected ->
                            "Battery: Not supported"
                        else ->
                            "Not connected"
                    }

                    Text(
                        text = primaryStat,
                        style = if (deviceInfo.batteryIsReported) {
                            MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 36.sp
                            )
                        } else {
                            MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            )
                        },
                        color = Color.White
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val codecText = when {
                            deviceInfo.codec.isReported -> "Codec: ${deviceInfo.codec.summaryLabel}"
                            deviceInfo.isBluetoothConnected -> "Codec: Not supported on this device"
                            else -> "Tap to inspect device & codecs"
                        }
                        Text(
                            text = codecText,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open device details",
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (!deviceInfo.hasBluetoothConnectPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.20f),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    btConnectLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                }
                                .testTag("audio_allow_bt_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Allow Bluetooth info",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    } else if (!deviceInfo.isBluetoothConnected) {
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    runCatching {
                                        val intent = if (!deviceInfo.isBluetoothEnabled) {
                                            Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                                        } else {
                                            Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                        }
                                        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (deviceInfo.isBluetoothEnabled) "Open Bluetooth settings" else "Turn on Bluetooth",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Live sleep timer chip if active
        if (sleepRemainingMs > 0L) {
            item(key = "sleep_banner") {
                AudioSurfaceCard(onClick = { onNavigate(AudioToolboxDestination.AUTO_ACTIONS) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = AudioToolboxColors.Accent)
                            Column {
                                Text(
                                    "Sleep timer active",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AudioToolboxColors.TextPrimary
                                )
                                val mins = sleepRemainingMs / 60_000L
                                val secs = (sleepRemainingMs % 60_000L) / 1000L
                                Text(
                                    "Pauses playback in ${mins}m ${secs}s",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AudioToolboxColors.TextSecondary
                                )
                            }
                        }
                        AudioBadgePill("Manage")
                    }
                }
            }
        }

        // 2. Signature 2x4 Grid Matching the Mockups
        item(key = "grid_row_1") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AudioGridFeatureCard(
                    title = "Equalizer",
                    subtitle = "Tune the sound",
                    icon = Icons.Rounded.GraphicEq,
                    onClick = { onNavigate(AudioToolboxDestination.EQUALIZER) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_equalizer")
                )
                AudioGridFeatureCard(
                    title = "Sound test",
                    subtitle = "Left and right",
                    iconTextBadge = "L R",
                    onClick = { onNavigate(AudioToolboxDestination.SOUND_TEST) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_sound_test")
                )
            }
        }

        item(key = "grid_row_2") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AudioGridFeatureCard(
                    title = "Mic test",
                    subtitle = "Record and play",
                    icon = Icons.Rounded.FiberManualRecord,
                    onClick = { onNavigate(AudioToolboxDestination.MIC_TEST) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_mic_test")
                )
                AudioGridFeatureCard(
                    title = "Delay test",
                    subtitle = "For video, games",
                    icon = Icons.Rounded.Timer,
                    onClick = { onNavigate(AudioToolboxDestination.DELAY_TEST) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_delay_test")
                )
            }
        }

        item(key = "grid_row_3") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AudioGridFeatureCard(
                    title = "Find device",
                    subtitle = "Signal meter",
                    icon = Icons.Rounded.Search,
                    onClick = { onNavigate(AudioToolboxDestination.FIND_DEVICE) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_find_device")
                )
                AudioGridFeatureCard(
                    title = "Clean speaker",
                    subtitle = "Tone for dust",
                    icon = Icons.Rounded.Air,
                    onClick = { onNavigate(AudioToolboxDestination.CLEAN_SPEAKER) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_clean_speaker")
                )
            }
        }

        item(key = "grid_row_4") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AudioGridFeatureCard(
                    title = "Auto actions",
                    subtitle = "On connect",
                    icon = Icons.Rounded.Settings,
                    onClick = { onNavigate(AudioToolboxDestination.AUTO_ACTIONS) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_auto_actions")
                )
                AudioGridFeatureCard(
                    title = "Test report",
                    subtitle = "For customers",
                    icon = Icons.Rounded.Description,
                    onClick = { onNavigate(AudioToolboxDestination.TEST_REPORT) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_test_report")
                )
            }
        }

        // 3. Secondary Hardware Tools: Button test, Home Widget & Brand Companion Controls
        item(key = "secondary_tools") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AudioGridFeatureCard(
                    title = "Button test",
                    subtitle = "Media & tap keys",
                    icon = Icons.Rounded.TouchApp,
                    onClick = { onNavigate(AudioToolboxDestination.BUTTON_TEST) },
                    modifier = Modifier.weight(1f).testTag("audio_tile_button_test")
                )
                AudioGridFeatureCard(
                    title = "Home widget",
                    subtitle = "Pin live card",
                    icon = Icons.Rounded.Widgets,
                    onClick = onPinWidget,
                    modifier = Modifier.weight(1f).testTag("audio_tile_home_widget")
                )
            }
        }

        // 4. Honest ANC / Touch / Firmware / Brand App & Unknown Brand Export Card
        item(key = "brand_app_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ANC, Touch & Brand Info",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill(
                        text = deviceInfo.brandTelemetry?.brandDisplayName
                            ?: if (deviceInfo.matchedBrandApp != null) "Brand app ready" else "Standard adapter",
                        color = if (deviceInfo.matchedBrandApp != null) AudioToolboxColors.Good else AudioToolboxColors.Accent
                    )
                }
                Text(
                    text = if (deviceInfo.matchedBrandApp != null) {
                        "ANC, transparency, touch remapping and firmware updates must be changed in ${deviceInfo.matchedBrandApp.appName}."
                    } else {
                        "Using standard Bluetooth adapter. Unknown brands (including ERD) support standard info, EQ, tests, BLE meter, companion app check, and sanitized Bluetooth export. Firmware updates are not supported."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
                if (deviceInfo.matchedBrandApp != null) {
                    FilledTonalButton(
                        onClick = { onOpenBrandApp(deviceInfo.matchedBrandApp) },
                        modifier = Modifier.fillMaxWidth().testTag("audio_open_brand_app_btn")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open ${deviceInfo.matchedBrandApp.appName}")
                    }
                }
                OutlinedButton(
                    onClick = onExportBluetoothInfo,
                    modifier = Modifier.fillMaxWidth().testTag("audio_home_export_bt_btn")
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export Bluetooth info (addresses removed)")
                }
            }
        }
    }
}

@Composable
fun AudioToolboxEqualizerScreen(
    eqState: EqualizerUiState,
    isPreviewPlaying: Boolean,
    onEnsureGlobal: () -> Unit,
    onTogglePreviewAudio: () -> Unit,
    onSelectPreset: (EqualizerPreset) -> Unit,
    onBandChange: (Int, Int) -> Unit,
    onBassChange: (Int) -> Unit,
    onSurroundChange: (Int) -> Unit,
    onVolumeBoostChange: (Float) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSavePreset: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        if (!isPreviewPlaying) onEnsureGlobal()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_equalizer_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Preset Chips matching the exact Normal / Bass / Voice / Movie row in the mockups
        item(key = "eq_presets") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val basePresets = buildList {
                    add(EqualizerPreset.NORMAL)
                    add(EqualizerPreset.BASS)
                    add(EqualizerPreset.VOICE)
                    add(EqualizerPreset.MOVIE)
                    if (eqState.hasSavedCustomPreset || eqState.activePreset == EqualizerPreset.CUSTOM) {
                        add(EqualizerPreset.CUSTOM)
                    }
                }
                basePresets.forEach { preset ->
                    val selected = eqState.activePreset == preset
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) AudioToolboxColors.PrimaryButtonBg else AudioToolboxColors.Card,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectPreset(preset) }
                            .testTag("eq_preset_${preset.name.lowercase()}")
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            ),
                            color = if (selected) AudioToolboxColors.PrimaryButtonText else AudioToolboxColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        if (!eqState.isEqualizerSupported) {
            item(key = "eq_unsupported") {
                AudioSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Not supported on this device",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = AudioToolboxColors.Warn
                        )
                        AudioBadgePill("External EQ blocked", AudioToolboxColors.Warn)
                    }
                    Text(
                        text = "Android did not allow system-wide audio effects (session 0) on this phone. You can test the equalizer with a built-in preview sound instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AudioToolboxColors.TextSecondary
                    )
                    FilledTonalButton(
                        onClick = onTogglePreviewAudio,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isPreviewPlaying) "Stop preview audio" else "Test with preview audio")
                    }
                }
            }
        }

        // 5-Band Vertical Equalizer Card matching mockup panel 2
        item(key = "eq_sliders_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (eqState.isEqualizerSupported) {
                                if (eqState.usingPreviewSession) "Preview Equalizer" else "Equalizer active"
                            } else "5-Band Equalizer",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = AudioToolboxColors.TextSecondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onReset, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset Equalizer", tint = AudioToolboxColors.TextSecondary)
                        }
                        Switch(
                            checked = eqState.isEnabled,
                            onCheckedChange = onToggleEnabled,
                            enabled = eqState.isEqualizerSupported
                        )
                    }
                }

                val bands = eqState.bandCenterFreqHz
                val levels = eqState.bandLevelsMb
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(228.dp)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    bands.forEachIndexed { idx, freqHz ->
                        val levelMb = levels.getOrElse(idx) { 0 }
                        VerticalEqBandSlider(
                            freqLabel = formatBandFreqLabel(freqHz),
                            levelMb = levelMb,
                            minMb = eqState.minLevelMb,
                            maxMb = eqState.maxLevelMb,
                            enabled = eqState.isEqualizerSupported && eqState.isEnabled,
                            onLevelChange = { onBandChange(idx, it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (eqState.isEqualizerSupported) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isPreviewPlaying) "Preview tone playing" else "Optional preview tone",
                            style = MaterialTheme.typography.bodySmall,
                            color = AudioToolboxColors.TextSecondary
                        )
                        OutlinedButton(onClick = onTogglePreviewAudio) {
                            Text(if (isPreviewPlaying) "Stop preview" else "Play preview")
                        }
                    }
                }
            }
        }

        // Bass Boost, Surround & Safe-Limit Volume Booster Card matching mockup
        item(key = "eq_effects_card") {
            AudioSurfaceCard {
                // Bass boost
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "Bass boost",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    Text(
                        text = if (eqState.isBassSupported) "${(eqState.bassStrength / 10)}%" else "Not supported on this device",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (eqState.isBassSupported) AudioToolboxColors.Accent else AudioToolboxColors.TextSecondary
                    )
                }
                Slider(
                    value = eqState.bassStrength.toFloat(),
                    onValueChange = { onBassChange(it.roundToInt()) },
                    valueRange = 0f..1000f,
                    enabled = eqState.isBassSupported && eqState.isEnabled,
                    colors = SliderDefaults.colors(
                        thumbColor = AudioToolboxColors.PrimaryButtonBg,
                        activeTrackColor = AudioToolboxColors.PrimaryButtonBg,
                        inactiveTrackColor = AudioToolboxColors.SliderTrack
                    ),
                    modifier = Modifier.testTag("eq_bass_slider")
                )

                Spacer(Modifier.height(4.dp))

                // Surround
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "Surround",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    Text(
                        text = if (eqState.isSurroundSupported) "${(eqState.surroundStrength / 10)}%" else "Not supported on this device",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (eqState.isSurroundSupported) AudioToolboxColors.Accent else AudioToolboxColors.TextSecondary
                    )
                }
                Slider(
                    value = eqState.surroundStrength.toFloat(),
                    onValueChange = { onSurroundChange(it.roundToInt()) },
                    valueRange = 0f..1000f,
                    enabled = eqState.isSurroundSupported && eqState.isEnabled,
                    colors = SliderDefaults.colors(
                        thumbColor = AudioToolboxColors.PrimaryButtonBg,
                        activeTrackColor = AudioToolboxColors.PrimaryButtonBg,
                        inactiveTrackColor = AudioToolboxColors.SliderTrack
                    ),
                    modifier = Modifier.testTag("eq_surround_slider")
                )

                Spacer(Modifier.height(4.dp))

                // Volume boost with Safe Limit & Warning
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "Volume boost (Safe limit)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    Text(
                        text = if (eqState.isVolumeBoostSupported) "+${String.format("%.1f", eqState.volumeBoostDb)} dB" else "Not supported on this device",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (eqState.volumeBoostDb > 4f) AudioToolboxColors.Warn else AudioToolboxColors.Accent
                    )
                }
                Slider(
                    value = eqState.volumeBoostDb,
                    onValueChange = onVolumeBoostChange,
                    valueRange = 0f..EqualizerUiState.MAX_SAFE_BOOST_DB,
                    enabled = eqState.isVolumeBoostSupported && eqState.isEnabled,
                    colors = SliderDefaults.colors(
                        thumbColor = if (eqState.volumeBoostDb > 4f) AudioToolboxColors.Warn else AudioToolboxColors.PrimaryButtonBg,
                        activeTrackColor = if (eqState.volumeBoostDb > 4f) AudioToolboxColors.Warn else AudioToolboxColors.PrimaryButtonBg,
                        inactiveTrackColor = AudioToolboxColors.SliderTrack
                    ),
                    modifier = Modifier.testTag("eq_volume_boost_slider")
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AudioToolboxColors.Warn.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AudioToolboxColors.Warn, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Safe cap +8.0 dB active. High boost can distort small earbud drivers or harm hearing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AudioToolboxColors.TextPrimary
                        )
                    }
                }
            }
        }

        // Primary Save CTA + Honest footnote matching mockup
        item(key = "eq_save_cta") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSavePreset,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AudioToolboxColors.PrimaryButtonBg,
                        contentColor = AudioToolboxColors.PrimaryButtonText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("eq_save_preset_btn")
                ) {
                    Text(
                        text = "Save my preset",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp
                        )
                    )
                }

                if (!eqState.lastSavedMessage.isNullOrBlank()) {
                    Text(
                        text = eqState.lastSavedMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = AudioToolboxColors.Good
                    )
                }

                Text(
                    text = "May not apply to every music app or phone",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun VerticalEqBandSlider(
    freqLabel: String,
    levelMb: Int,
    minMb: Int,
    maxMb: Int,
    enabled: Boolean,
    onLevelChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = if (enabled) AudioToolboxColors.PrimaryButtonBg else AudioToolboxColors.TextSecondary.copy(alpha = 0.45f)
    val trackColor = AudioToolboxColors.SliderTrack
    val range = (maxMb - minMb).coerceAtLeast(1).toFloat()
    val fraction = ((levelMb - minMb).toFloat() / range).coerceIn(0f, 1f)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Canvas(
            modifier = Modifier
                .width(48.dp)
                .weight(1f)
                .pointerInput(minMb, maxMb, enabled) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            val usableH = (size.height - 32f).coerceAtLeast(1f)
                            val y = (offset.y - 16f).coerceIn(0f, usableH)
                            val newFrac = 1f - (y / usableH)
                            onLevelChange((minMb + newFrac * range).roundToInt())
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val usableH = (size.height - 32f).coerceAtLeast(1f)
                            val y = (change.position.y - 16f).coerceIn(0f, usableH)
                            val newFrac = 1f - (y / usableH)
                            onLevelChange((minMb + newFrac * range).roundToInt())
                        }
                    )
                }
        ) {
            val padY = 16.dp.toPx()
            val trackW = 6.dp.toPx()
            val cx = size.width / 2f
            val topY = padY
            val bottomY = (size.height - padY).coerceAtLeast(topY + 10f)
            val trackH = bottomY - topY

            // Background track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(cx - trackW / 2f, topY),
                size = Size(trackW, trackH),
                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
            )

            val thumbY = bottomY - fraction * trackH
            // Fill from center (0 dB) or bottom to thumb matching clean EQ look
            val zeroFrac = ((0 - minMb).toFloat() / range).coerceIn(0f, 1f)
            val zeroY = bottomY - zeroFrac * trackH
            val fillTop = minOf(thumbY, zeroY)
            val fillBottom = maxOf(thumbY, zeroY)
            if (fillBottom - fillTop > 1f) {
                drawRoundRect(
                    color = activeColor.copy(alpha = 0.72f),
                    topLeft = Offset(cx - trackW / 2f, fillTop),
                    size = Size(trackW, fillBottom - fillTop),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )
            }

            // Thumb circle
            drawCircle(
                color = activeColor,
                radius = 10.dp.toPx(),
                center = Offset(cx, thumbY)
            )
        }

        Text(
            text = freqLabel,
            style = MaterialTheme.typography.labelMedium,
            color = AudioToolboxColors.TextSecondary,
            maxLines = 1
        )
    }
}

private fun formatBandFreqLabel(hz: Int): String {
    return if (hz >= 1000) {
        val k = hz / 1000f
        if (k % 1f < 0.05f) "${k.toInt()}k" else String.format("%.1fk", k)
    } else {
        "$hz"
    }
}
