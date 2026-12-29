package com.example.feature.audiotoolbox

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.example.audioadapter.api.AdapterRegistryDescriptor
import com.example.audioadapter.api.AncControlMode
import com.example.audioadapter.api.BrandFeatureCapability
import com.example.audioadapter.api.TouchControlSlot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AudioDeviceInfoScreen(
    deviceInfo: ConnectedAudioDeviceInfo,
    registeredAdapters: List<AdapterRegistryDescriptor> = emptyList(),
    onRefresh: () -> Unit,
    onOpenBrandApp: (BrandCompanionApp) -> Unit,
    onSetAncMode: (AncControlMode) -> Unit,
    onSelectNativeEqPreset: (String) -> Unit = {},
    onTriggerFindBuds: (Boolean, Boolean, Boolean) -> Unit,
    onUpdateTouchControl: (String, String) -> Unit,
    onExportBluetoothInfo: () -> Unit,
    onNavigate: (AudioToolboxDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onRefresh()
    }

    var showTouchDialog by remember { mutableStateOf(false) }
    var showFindBudsDialog by remember { mutableStateOf(false) }
    var showAdaptersList by remember { mutableStateOf(false) }

    val telemetry = deviceInfo.brandTelemetry
    val caps = telemetry?.supportedCapabilities ?: emptySet()
    val splitBatt = telemetry?.battery
    val hasSplitBattery = BrandFeatureCapability.LEFT_RIGHT_CASE_BATTERY in caps && splitBatt?.hasSplitValues == true
    val ancSupported = BrandFeatureCapability.ANC_TRANSPARENCY in caps && telemetry?.ancMode != AncControlMode.UNSUPPORTED
    val findSoundSupported = BrandFeatureCapability.FIND_MY_BUDS_SOUND in caps && telemetry?.findBudsSoundSupported == true
    val touchSupported = BrandFeatureCapability.TOUCH_CONTROLS in caps && !telemetry?.touchControls.isNullOrEmpty()
    val nativeEqSupported = BrandFeatureCapability.NATIVE_EQ in caps && telemetry?.eqSupport?.isSupported == true && !telemetry.eqSupport.presetNames.isNullOrEmpty()

    if (showFindBudsDialog) {
        AlertDialog(
            onDismissRequest = { showFindBudsDialog = false },
            title = { Text("Find my buds") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Send documented Find My Buds ring command to ${deviceInfo.deviceName} (remove earbuds from ears first).",
                        style = MaterialTheme.typography.bodySmall,
                        color = AudioToolboxColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = { onTriggerFindBuds(true, false, true) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Left") }
                        FilledTonalButton(
                            onClick = { onTriggerFindBuds(false, true, true) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Right") }
                    }
                    Button(
                        onClick = { onTriggerFindBuds(true, true, true) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Ring both") }
                    OutlinedButton(
                        onClick = { onTriggerFindBuds(true, true, false) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Stop ringing") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showFindBudsDialog = false
                    onNavigate(AudioToolboxDestination.FIND_DEVICE)
                }) { Text("BLE Signal Meter") }
            },
            dismissButton = {
                TextButton(onClick = { showFindBudsDialog = false }) { Text("Close") }
            }
        )
    }

    if (showTouchDialog) {
        AlertDialog(
            onDismissRequest = { showTouchDialog = false },
            title = { Text("Touch controls") },
            text = {
                if (touchSupported && telemetry != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Confirmed touch gestures on ${deviceInfo.deviceName}:",
                            style = MaterialTheme.typography.bodySmall,
                            color = AudioToolboxColors.TextSecondary
                        )
                        telemetry.touchControls.forEach { slot ->
                            AudioSurfaceCard {
                                Text(slot.gestureLabel, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Text("Current: ${slot.currentAction}", style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.Accent)
                                if (slot.isEditable && slot.availableActions.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        slot.availableActions.take(3).forEach { act ->
                                            OutlinedButton(
                                                onClick = { onUpdateTouchControl(slot.slotId, act) },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text(act, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (deviceInfo.matchedBrandApp != null) {
                                "Touch control remapping is not supported directly over standard Android Bluetooth. Open ${deviceInfo.matchedBrandApp.appName} to change tap gestures, or test hardware tap keys in Button Test."
                            } else {
                                "Not supported on this device. Your earbuds/speaker did not report a documented touch-control protocol."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                if (!touchSupported && deviceInfo.matchedBrandApp != null) {
                    TextButton(onClick = {
                        showTouchDialog = false
                        onOpenBrandApp(deviceInfo.matchedBrandApp)
                    }) {
                        Text("Open ${deviceInfo.matchedBrandApp.appName}")
                    }
                } else {
                    TextButton(onClick = {
                        showTouchDialog = false
                        onNavigate(AudioToolboxDestination.BUTTON_TEST)
                    }) {
                        Text("Open Button test")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showTouchDialog = false }) { Text("Close") }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_device_info_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Visual Earbuds Battery Card matching Images 1 & 2 (Left / Case / Right)
        item(key = "visual_battery_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = deviceInfo.deviceName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = AudioToolboxColors.TextPrimary
                        )
                        Text(
                            text = deviceInfo.connectionTypeLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = AudioToolboxColors.TextSecondary
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("my_earbuds_refresh_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = AudioToolboxColors.Accent)
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val activeGlyphColor = AudioToolboxColors.PrimaryButtonBg
                    val mutedGlyphColor = AudioToolboxColors.SliderTrack

                    // Left bud
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (splitBatt?.leftPercent != null) activeGlyphColor else mutedGlyphColor)
                        )
                        Text(
                            text = splitBatt?.leftPercent?.let { "$it%" } ?: "--",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                            color = AudioToolboxColors.TextPrimary
                        )
                        Text("Left", style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.TextSecondary)
                    }

                    // Charging Case
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier.width(62.dp).height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Transparent,
                            border = BorderStroke(
                                width = 4.dp,
                                color = if (splitBatt?.casePercent != null) activeGlyphColor else mutedGlyphColor
                            )
                        ) {}
                        Text(
                            text = splitBatt?.casePercent?.let { "$it%" } ?: "--",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                            color = AudioToolboxColors.TextPrimary
                        )
                        Text("Case", style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.TextSecondary)
                    }

                    // Right bud
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (splitBatt?.rightPercent != null) activeGlyphColor else mutedGlyphColor)
                        )
                        Text(
                            text = splitBatt?.rightPercent?.let { "$it%" } ?: "--",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                            color = AudioToolboxColors.TextPrimary
                        )
                        Text("Right", style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.TextSecondary)
                    }
                }

                // Honest combined/unsupported summary
                val honestBattNote = when {
                    !deviceInfo.hasBluetoothConnectPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                        "Allow Bluetooth permission to read battery"
                    hasSplitBattery ->
                        splitBatt?.sourceLabel ?: "Native Left / Right / Case battery"
                    deviceInfo.batteryIsReported && deviceInfo.batteryPercent != null ->
                        "Reported combined battery: ${deviceInfo.batteryPercent}% · L/R/Case split not supported on this device"
                    deviceInfo.isBluetoothConnected ->
                        "Not supported on this device"
                    else ->
                        "No Bluetooth audio device connected"
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AudioToolboxColors.CardSubtle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = honestBattNote,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (deviceInfo.batteryIsReported) AudioToolboxColors.Accent else AudioToolboxColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                if (!deviceInfo.hasBluetoothConnectPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { permLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AudioToolboxColors.PrimaryButtonBg,
                            contentColor = AudioToolboxColors.PrimaryButtonText
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Allow Bluetooth permission")
                    }
                }
            }
        }

        // 2. Noise control Card matching Images 1 & 2 (ANC | Off | Transparency + "Shown only if your model supports it")
        item(key = "noise_control_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Noise control",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    if (!ancSupported) {
                        AudioBadgePill(
                            text = if (deviceInfo.matchedBrandApp != null) "Brand app" else "Not supported",
                            color = AudioToolboxColors.TextSecondary
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = AudioToolboxColors.CardSubtle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            AncControlMode.ANC,
                            AncControlMode.OFF,
                            AncControlMode.TRANSPARENCY
                        ).forEach { mode ->
                            val selected = ancSupported && telemetry?.ancMode == mode
                            Surface(
                                shape = CircleShape,
                                color = if (selected) AudioToolboxColors.PrimaryButtonBg else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable(enabled = ancSupported) { onSetAncMode(mode) }
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = when {
                                        selected -> AudioToolboxColors.PrimaryButtonText
                                        ancSupported -> AudioToolboxColors.TextPrimary
                                        else -> AudioToolboxColors.TextSecondary.copy(alpha = 0.55f)
                                    },
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = if (ancSupported) {
                        "Shown only if your model supports it"
                    } else {
                        "Shown only if your model supports it · Not supported on this device"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
            }
        }

        // 3. Four Action List Rows matching Images 1 & 2
        item(key = "row_equalizer") {
            MyEarbudsMenuRow(
                title = "Equalizer",
                subtitle = "Presets and custom",
                iconText = "≈",
                onClick = { onNavigate(AudioToolboxDestination.EQUALIZER) }
            )
        }
        item(key = "row_find_buds") {
            MyEarbudsMenuRow(
                title = "Find my buds",
                subtitle = if (findSoundSupported) "Tap to ring Left / Right bud" else "Play a sound, if supported",
                icon = Icons.Rounded.Search,
                onClick = {
                    if (findSoundSupported) {
                        showFindBudsDialog = true
                    } else {
                        onNavigate(AudioToolboxDestination.FIND_DEVICE)
                    }
                }
            )
        }
        item(key = "row_touch_controls") {
            MyEarbudsMenuRow(
                title = "Touch controls",
                subtitle = if (touchSupported) "Confirmed controls ready" else "If your model allows",
                icon = Icons.Rounded.TouchApp,
                onClick = { showTouchDialog = true }
            )
        }
        item(key = "row_tests") {
            MyEarbudsMenuRow(
                title = "Tests",
                subtitle = "Sound, mic and delay",
                icon = Icons.Rounded.Check,
                onClick = { onNavigate(AudioToolboxDestination.SOUND_TEST) }
            )
        }

        // 4. Codec, Profiles & Brand Adapter Card
        item(key = "codec_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Codec, Specs & Brand App",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill(
                        text = if (deviceInfo.codec.isReported) deviceInfo.codec.codecName else "Unreported",
                        color = if (deviceInfo.codec.isReported) AudioToolboxColors.Good else AudioToolboxColors.TextSecondary
                    )
                }
                AudioKeyValueRow("Device type", deviceInfo.deviceKind.label)
                AudioKeyValueRow("Profiles", deviceInfo.profileSummary)
                AudioKeyValueRow("Codec", deviceInfo.codec.codecName)
                AudioKeyValueRow("Sample rate", deviceInfo.codec.sampleRateLabel)
                AudioKeyValueRow("Bit depth", deviceInfo.codec.bitDepthLabel)
                AudioKeyValueRow("Channel mode", deviceInfo.codec.channelModeLabel)
                AudioKeyValueRow("Output rates", deviceInfo.outputSampleRatesLabel)
                AudioKeyValueRow("Adapter", telemetry?.brandDisplayName ?: "Standard Generic")

                if (nativeEqSupported && telemetry != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Hardware EQ Presets (${telemetry.brandDisplayName})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        telemetry.eqSupport.presetNames.take(4).forEach { presetName ->
                            val selected = telemetry.eqSupport.activePresetName == presetName
                            OutlinedButton(
                                onClick = { onSelectNativeEqPreset(presetName) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = presetName,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                if (deviceInfo.matchedBrandApp != null) {
                    Button(
                        onClick = { onOpenBrandApp(deviceInfo.matchedBrandApp) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AudioToolboxColors.PrimaryButtonBg,
                            contentColor = AudioToolboxColors.PrimaryButtonText
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("my_earbuds_open_brand_app_btn")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open ${deviceInfo.matchedBrandApp.appName}")
                    }
                }

                FilledTonalButton(
                    onClick = onExportBluetoothInfo,
                    modifier = Modifier.fillMaxWidth().testTag("export_bt_info_btn")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Export Bluetooth info (addresses removed)")
                }

                Text(
                    text = "ENC (call noise reduction) can only be checked via Mic Test. No firmware updates are supported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
            }
        }

        if (registeredAdapters.isNotEmpty()) {
            item(key = "adapters_registry_card") {
                AudioSurfaceCard(onClick = { showAdaptersList = !showAdaptersList }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Brand Adapter Modules (${registeredAdapters.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = AudioToolboxColors.TextPrimary
                            )
                            Text(
                                text = if (showAdaptersList) "Tap to collapse" else "Sony, Nothing, Samsung, Apple, OnePlus, OPPO, realme & Standard",
                                style = MaterialTheme.typography.bodySmall,
                                color = AudioToolboxColors.TextSecondary
                            )
                        }
                        AudioBadgePill(if (showAdaptersList) "Hide" else "View")
                    }
                    if (showAdaptersList) {
                        registeredAdapters.forEach { reg ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AudioToolboxColors.CardSubtle,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "${reg.brandName} · ${reg.moduleName}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = AudioToolboxColors.TextPrimary
                                    )
                                    Text(
                                        text = reg.stageStatus,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AudioToolboxColors.Accent
                                    )
                                    Text(
                                        text = reg.documentedModels.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AudioToolboxColors.TextSecondary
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

@Composable
private fun MyEarbudsMenuRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconText: String? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AudioToolboxColors.Card,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AudioToolboxColors.IconBadgeBg),
                contentAlignment = Alignment.Center
            ) {
                if (iconText != null) {
                    Text(
                        text = iconText,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.Accent
                    )
                } else if (icon != null) {
                    Icon(icon, contentDescription = title, tint = AudioToolboxColors.Accent, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.5.sp),
                    color = AudioToolboxColors.TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = AudioToolboxColors.TextSecondary
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = AudioToolboxColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun AudioSoundAndSweepScreen(
    isPlaying: Boolean,
    activeLabel: String,
    toneVolume: Float,
    sweepFreqHz: Int,
    sweepProgress: Float,
    testResults: AudioTestSessionResults,
    onVolumeChange: (Float) -> Unit,
    onPlayLeft: () -> Unit,
    onPlayRight: () -> Unit,
    onPlayAlternating: () -> Unit,
    onPlayBoth: () -> Unit,
    onStartSweep: () -> Unit,
    onPlaySingleHz: (Int) -> Unit,
    onStopTone: () -> Unit,
    onMarkLeft: (AudioTestStatus) -> Unit,
    onMarkRight: (AudioTestStatus) -> Unit,
    onMarkSweep: (AudioTestStatus, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var manualHz by remember { mutableFloatStateOf(1000f) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_sound_test_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "low_vol_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Test tone volume",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill(
                        text = "${(toneVolume * 100).roundToInt()}%",
                        color = if (toneVolume > 0.6f) AudioToolboxColors.Warn else AudioToolboxColors.Good
                    )
                }
                Text(
                    text = "Tones start at low volume for ear safety. Raise slowly only if needed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
                Slider(
                    value = toneVolume,
                    onValueChange = onVolumeChange,
                    valueRange = 0.06f..0.85f,
                    colors = SliderDefaults.colors(
                        thumbColor = AudioToolboxColors.PrimaryButtonBg,
                        activeTrackColor = AudioToolboxColors.PrimaryButtonBg,
                        inactiveTrackColor = AudioToolboxColors.SliderTrack
                    )
                )
                if (isPlaying) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Playing: $activeLabel",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = AudioToolboxColors.Accent
                        )
                        OutlinedButton(onClick = onStopTone) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop")
                        }
                    }
                }
            }
        }

        item(key = "lr_channels") {
            AudioSurfaceCard {
                Text(
                    text = "Left / Right Channel Check",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = AudioToolboxColors.TextPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onPlayLeft,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AudioToolboxColors.PrimaryButtonBg,
                            contentColor = AudioToolboxColors.PrimaryButtonText
                        ),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("sound_left_btn")
                    ) {
                        Text("Play Left")
                    }
                    Button(
                        onClick = onPlayRight,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AudioToolboxColors.PrimaryButtonBg,
                            contentColor = AudioToolboxColors.PrimaryButtonText
                        ),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("sound_right_btn")
                    ) {
                        Text("Play Right")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onPlayAlternating,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("L -> R Sweep")
                    }
                    FilledTonalButton(
                        onClick = onPlayBoth,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Play Both")
                    }
                }

                Spacer(Modifier.height(4.dp))
                ChannelCheckResultRow(
                    label = "Left channel",
                    status = testResults.leftChannelStatus,
                    onMarkPass = { onMarkLeft(AudioTestStatus.PASS) },
                    onMarkIssue = { onMarkLeft(AudioTestStatus.ISSUE) }
                )
                ChannelCheckResultRow(
                    label = "Right channel",
                    status = testResults.rightChannelStatus,
                    onMarkPass = { onMarkRight(AudioTestStatus.PASS) },
                    onMarkIssue = { onMarkRight(AudioTestStatus.ISSUE) }
                )
            }
        }

        item(key = "freq_sweep") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Frequency Sweep (20 Hz – 18 kHz)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill("${sweepFreqHz} Hz")
                }
                Text(
                    text = "Listen smoothly from deep bass (20 Hz) to crisp treble (18 kHz) to spot driver rattle or dead frequency bands.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
                if (sweepProgress > 0f) {
                    LinearProgressIndicator(
                        progress = { sweepProgress },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                        color = AudioToolboxColors.PrimaryButtonBg,
                        trackColor = AudioToolboxColors.SliderTrack
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = if (isPlaying && activeLabel.contains("Sweep")) onStopTone else onStartSweep,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AudioToolboxColors.PrimaryButtonBg,
                            contentColor = AudioToolboxColors.PrimaryButtonText
                        ),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying && activeLabel.contains("Sweep")) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (isPlaying && activeLabel.contains("Sweep")) "Stop sweep" else "Run 20Hz–18kHz sweep")
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "Manual tone",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    Text(
                        text = "${manualHz.roundToInt()} Hz",
                        style = MaterialTheme.typography.labelMedium,
                        color = AudioToolboxColors.Accent
                    )
                }
                Slider(
                    value = manualHz,
                    onValueChange = { manualHz = it },
                    valueRange = 20f..18000f,
                    colors = SliderDefaults.colors(
                        thumbColor = AudioToolboxColors.PrimaryButtonBg,
                        activeTrackColor = AudioToolboxColors.PrimaryButtonBg,
                        inactiveTrackColor = AudioToolboxColors.SliderTrack
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onPlaySingleHz(manualHz.roundToInt()) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Play ${manualHz.roundToInt()} Hz")
                    }
                    OutlinedButton(
                        onClick = { onMarkSweep(AudioTestStatus.PASS, "Clean 20Hz–18kHz") },
                        modifier = Modifier.weight(0.8f)
                    ) {
                        Text("Clean")
                    }
                    OutlinedButton(
                        onClick = { onMarkSweep(AudioTestStatus.ISSUE, "Rattle/drop noticed") },
                        modifier = Modifier.weight(0.8f)
                    ) {
                        Text("Issue")
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelCheckResultRow(
    label: String,
    status: AudioTestStatus,
    onMarkPass: () -> Unit,
    onMarkIssue: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AudioToolboxColors.TextPrimary)
            Text(status.label, style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.TextSecondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onMarkPass, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Text("Pass")
            }
            OutlinedButton(onClick = onMarkIssue, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Text("Issue")
            }
        }
    }
}

@Composable
fun AudioMicTestScreen(
    isRecording: Boolean,
    micLevel: Float,
    recordDurationMs: Long,
    activeMicSourceLabel: String,
    isUsingBluetoothMic: Boolean,
    predictedMic: Pair<String, Boolean>,
    preferBluetoothMic: Boolean,
    playingRecordingId: String?,
    recordings: List<MicRecordingItem>,
    onTogglePreferBluetoothMic: (Boolean) -> Unit,
    onToggleRecord: () -> Unit,
    onPlayRecording: (MicRecordingItem) -> Unit,
    onDeleteRecording: (MicRecordingItem) -> Unit,
    onDeleteAllRecordings: () -> Unit,
    onMarkMicStatus: (AudioTestStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onToggleRecord()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_mic_test_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "mic_source_card") {
            val activeLabel = if (isRecording) activeMicSourceLabel else predictedMic.first
            val activeIsBt = if (isRecording) isUsingBluetoothMic else predictedMic.second

            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Active microphone",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill(
                        text = if (activeIsBt) "Bluetooth mic" else "Phone mic",
                        color = if (activeIsBt) AudioToolboxColors.Good else AudioToolboxColors.Accent
                    )
                }

                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AudioToolboxColors.Accent
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Use Bluetooth mic when available",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = AudioToolboxColors.TextPrimary
                        )
                        Text(
                            text = "Switches audio input to earbud Hands-Free / LE mic during test",
                            style = MaterialTheme.typography.bodySmall,
                            color = AudioToolboxColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = preferBluetoothMic,
                        onCheckedChange = onTogglePreferBluetoothMic,
                        enabled = !isRecording
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AudioToolboxColors.CardSubtle
                ) {
                    Text(
                        text = "ENC (Environmental Noise Cancellation) is handled inside earbud hardware and cannot be switched from this app. Record and listen back here to test mic clarity.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AudioToolboxColors.TextSecondary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        item(key = "mic_recorder_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isRecording) "Recording… ${(recordDurationMs / 1000L)}s / 15s" else "Record voice sample",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    if (isRecording) {
                        AudioBadgePill("LIVE", AudioToolboxColors.Danger)
                    }
                }

                LinearProgressIndicator(
                    progress = { if (isRecording) micLevel else 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape),
                    color = if (isRecording) AudioToolboxColors.Danger else AudioToolboxColors.PrimaryButtonBg,
                    trackColor = AudioToolboxColors.SliderTrack
                )

                Button(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted || isRecording) {
                            onToggleRecord()
                        } else {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) AudioToolboxColors.Danger else AudioToolboxColors.PrimaryButtonBg,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("mic_record_btn")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (isRecording) "Stop & save" else "Record mic sample")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onMarkMicStatus(AudioTestStatus.PASS) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Mark clear")
                    }
                    OutlinedButton(
                        onClick = { onMarkMicStatus(AudioTestStatus.ISSUE) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Mark issue")
                    }
                }
            }
        }

        item(key = "recordings_header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Saved phone recordings (${recordings.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = AudioToolboxColors.TextPrimary
                )
                if (recordings.isNotEmpty()) {
                    OutlinedButton(onClick = onDeleteAllRecordings) {
                        Text("Delete all")
                    }
                }
            }
        }

        if (recordings.isEmpty()) {
            item(key = "no_recordings") {
                AudioSurfaceCard {
                    Text(
                        text = "No saved recordings yet. Recordings stay locally on your phone and can be deleted anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AudioToolboxColors.TextSecondary
                    )
                }
            }
        } else {
            items(recordings, key = { it.id }) { item ->
                val isPlaying = playingRecordingId == item.id
                AudioSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AudioBadgePill(
                                    text = if (item.isBluetoothMic) "BT Mic" else "Phone Mic",
                                    color = if (item.isBluetoothMic) AudioToolboxColors.Good else AudioToolboxColors.Accent
                                )
                                Text(
                                    text = "${(item.durationMs / 1000f).let { String.format(Locale.US, "%.1fs", it) }}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AudioToolboxColors.TextSecondary
                                )
                            }
                            Text(
                                text = item.micSourceLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = AudioToolboxColors.TextPrimary
                            )
                            Text(
                                text = "${timeFmt.format(Date(item.createdAtMs))} · ${(item.sizeBytes / 1024).coerceAtLeast(1)} KB",
                                style = MaterialTheme.typography.bodySmall,
                                color = AudioToolboxColors.TextSecondary
                            )
                        }
                        Row {
                            IconButton(
                                onClick = { onPlayRecording(item) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Stop playback" else "Play recording",
                                    tint = AudioToolboxColors.Accent
                                )
                            }
                            IconButton(
                                onClick = { onDeleteRecording(item) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete recording",
                                    tint = AudioToolboxColors.Danger
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AudioDelayTestScreen(
    flashPulse: Boolean,
    beepTimestampNs: Long,
    hardwareLatencyMs: Int?,
    lastApproxDelayMs: Int?,
    onStartLoop: (Int) -> Unit,
    onStopLoop: () -> Unit,
    onSaveApproxDelay: (Int, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var running by remember { mutableStateOf(false) }
    var visualOffsetMs by remember { mutableIntStateOf(120) }
    var reactionSampleMs by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            onStopLoop()
        }
    }

    val pulseColor by animateColorAsState(
        targetValue = if (flashPulse) AudioToolboxColors.Good else AudioToolboxColors.CardSubtle,
        label = "delay_flash_pulse"
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_delay_test_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "delay_sync_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Approximate Audio Delay",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill("Approximate", AudioToolboxColors.Accent)
                }

                Text(
                    text = "Bluetooth audio cannot report exact wireless air latency over standard Android APIs. Use this visual-beep sync slider or beep tap check to estimate approximate lip-sync / gaming delay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(pulseColor),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (flashPulse) "FLASH!" else if (running) "Match flash with the beep" else "Ready to test sync",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (flashPulse) Color.White else AudioToolboxColors.TextPrimary
                        )
                        Text(
                            text = "Visual offset: ${visualOffsetMs} ms",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (flashPulse) Color.White else AudioToolboxColors.Accent
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Adjust flash offset to match sound", style = MaterialTheme.typography.labelLarge, color = AudioToolboxColors.TextPrimary)
                    Text("${visualOffsetMs} ms", style = MaterialTheme.typography.labelLarge, color = AudioToolboxColors.Accent)
                }
                Slider(
                    value = visualOffsetMs.toFloat(),
                    onValueChange = {
                        visualOffsetMs = it.roundToInt()
                        if (running) onStartLoop(visualOffsetMs)
                    },
                    valueRange = 0f..500f,
                    colors = SliderDefaults.colors(
                        thumbColor = AudioToolboxColors.PrimaryButtonBg,
                        activeTrackColor = AudioToolboxColors.PrimaryButtonBg,
                        inactiveTrackColor = AudioToolboxColors.SliderTrack
                    )
                )

                Button(
                    onClick = {
                        if (running) {
                            running = false
                            onStopLoop()
                        } else {
                            running = true
                            onStartLoop(visualOffsetMs)
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (running) AudioToolboxColors.Danger else AudioToolboxColors.PrimaryButtonBg,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text(if (running) "Stop sync test" else "Start beep & flash test")
                }

                if (running) {
                    OutlinedButton(
                        onClick = {
                            if (beepTimestampNs > 0L) {
                                val diffMs = ((System.nanoTime() - beepTimestampNs) / 1_000_000L).toInt()
                                if (diffMs in 10..1500) {
                                    reactionSampleMs = diffMs
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Tap the instant you hear the beep")
                    }
                }
            }
        }

        item(key = "delay_readout_card") {
            AudioSurfaceCard {
                Text(
                    text = "Delay Summary",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = AudioToolboxColors.TextPrimary
                )
                AudioKeyValueRow(
                    label = "Pipeline latency",
                    value = hardwareLatencyMs?.let { "~${it} ms (device reported)" } ?: "Not supported on this device"
                )
                AudioKeyValueRow(
                    label = "Slider sync offset",
                    value = "~${visualOffsetMs} ms"
                )
                AudioKeyValueRow(
                    label = "Tap reaction",
                    value = reactionSampleMs?.let { "~${it} ms (includes finger lag)" } ?: "Not tapped yet"
                )
                AudioKeyValueRow(
                    label = "Saved in report",
                    value = lastApproxDelayMs?.let { "~${it} ms" } ?: "Not saved yet"
                )

                FilledTonalButton(
                    onClick = {
                        onSaveApproxDelay(visualOffsetMs, "Visual sync match")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save ~${visualOffsetMs} ms to test report")
                }
            }
        }
    }
}

@Composable
fun AudioCleanSpeakerScreen(
    deviceInfo: ConnectedAudioDeviceInfo,
    isPlaying: Boolean,
    dustProgress: Float,
    toneVolume: Float,
    onVolumeChange: (Float) -> Unit,
    onStartDustTone: () -> Unit,
    onStopTone: () -> Unit,
    modifier: Modifier = Modifier
) {
    var acknowledgedNotWearingEarbuds by remember { mutableStateOf(false) }
    val needsSafetyAck = deviceInfo.isBluetoothConnected &&
        deviceInfo.deviceKind != AudioDeviceKind.BLUETOOTH_SPEAKER

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_clean_speaker_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "dust_safety_warning") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = AudioToolboxColors.Danger.copy(alpha = 0.14f)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AudioToolboxColors.Danger)
                        Text(
                            text = "DO NOT WEAR EARBUDS",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = AudioToolboxColors.Danger
                        )
                    }
                    Text(
                        text = "Remove earbuds from your ears before playing the dust & water eject tone. Place earbuds or speaker mesh facing down on a dry tissue.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AudioToolboxColors.TextPrimary
                    )
                    if (needsSafetyAck) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = acknowledgedNotWearingEarbuds,
                                onCheckedChange = { acknowledgedNotWearingEarbuds = it }
                            )
                            Text(
                                text = "I removed my earbuds from my ears",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = AudioToolboxColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        item(key = "dust_controls") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "165 Hz Pulsed Dust / Water Tone",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill("${(toneVolume * 100).roundToInt()}%")
                }

                Text(
                    text = "Starts at low volume. Vibrates speaker mesh gently in 8-second bursts to help loosen fine dust or droplets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )

                Slider(
                    value = toneVolume,
                    onValueChange = onVolumeChange,
                    valueRange = 0.08f..0.85f,
                    colors = SliderDefaults.colors(
                        thumbColor = AudioToolboxColors.PrimaryButtonBg,
                        activeTrackColor = AudioToolboxColors.PrimaryButtonBg,
                        inactiveTrackColor = AudioToolboxColors.SliderTrack
                    )
                )

                if (dustProgress > 0f) {
                    LinearProgressIndicator(
                        progress = { dustProgress },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                        color = AudioToolboxColors.PrimaryButtonBg,
                        trackColor = AudioToolboxColors.SliderTrack
                    )
                }

                val canStart = !needsSafetyAck || acknowledgedNotWearingEarbuds
                Button(
                    onClick = { if (isPlaying) onStopTone() else onStartDustTone() },
                    enabled = isPlaying || canStart,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isPlaying) AudioToolboxColors.Danger else AudioToolboxColors.PrimaryButtonBg,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("dust_tone_btn")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.Air,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (isPlaying) "Stop cleaning tone" else "Start dust cleaning tone (8s)")
                }
            }
        }
    }
}

@Composable
fun AudioMediaButtonTestScreen(
    events: List<MediaButtonEventLog>,
    status: AudioTestStatus,
    onMediaKeyEvent: (Int, Int) -> Unit,
    onMarkStatus: (AudioTestStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val timeFmt = remember { SimpleDateFormat("hh:mm:ss a", Locale.getDefault()) }

    DisposableEffect(context) {
        val session = runCatching {
            MediaSession(context, "DroidHubAudioButtonTest").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                        val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                        }
                        if (keyEvent != null) {
                            onMediaKeyEvent(keyEvent.keyCode, keyEvent.action)
                            return true
                        }
                        return super.onMediaButtonEvent(mediaButtonIntent)
                    }

                    override fun onPlay() {
                        onMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.ACTION_DOWN)
                    }

                    override fun onPause() {
                        onMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.ACTION_DOWN)
                    }

                    override fun onSkipToNext() {
                        onMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN)
                    }

                    override fun onSkipToPrevious() {
                        onMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.ACTION_DOWN)
                    }
                })
                setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(
                            PlaybackState.ACTION_PLAY or
                                PlaybackState.ACTION_PAUSE or
                                PlaybackState.ACTION_PLAY_PAUSE or
                                PlaybackState.ACTION_SKIP_TO_NEXT or
                                PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        )
                        .setState(PlaybackState.STATE_PAUSED, 0L, 1f, SystemClock.elapsedRealtime())
                        .build()
                )
                isActive = true
            }
        }.getOrNull()

        onDispose {
            runCatching {
                session?.isActive = false
                session?.release()
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { ev ->
                val nk = ev.nativeKeyEvent
                val code = nk.keyCode
                val isAudioKey = code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                    code == KeyEvent.KEYCODE_MEDIA_PLAY ||
                    code == KeyEvent.KEYCODE_MEDIA_PAUSE ||
                    code == KeyEvent.KEYCODE_MEDIA_NEXT ||
                    code == KeyEvent.KEYCODE_MEDIA_PREVIOUS ||
                    code == KeyEvent.KEYCODE_HEADSETHOOK ||
                    code == KeyEvent.KEYCODE_VOLUME_UP ||
                    code == KeyEvent.KEYCODE_VOLUME_DOWN
                if (isAudioKey && nk.action == KeyEvent.ACTION_DOWN) {
                    onMediaKeyEvent(code, nk.action)
                    true
                } else {
                    false
                }
            }
            .testTag("audio_button_test_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "button_test_hero") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = AudioToolboxColors.Accent)
                        Text(
                            text = "Tap earbud or neckband keys",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = AudioToolboxColors.TextPrimary
                        )
                    }
                    AudioBadgePill(
                        text = status.label,
                        color = if (status == AudioTestStatus.PASS) AudioToolboxColors.Good else AudioToolboxColors.Accent
                    )
                }
                Text(
                    text = "Press Play/Pause, Next, Previous, or Volume buttons on your earbuds/neckband while staying on this screen. Custom OEM single/long-press gestures are managed in the brand app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = { onMarkStatus(AudioTestStatus.PASS) }, modifier = Modifier.weight(1f)) {
                        Text("Buttons work")
                    }
                    OutlinedButton(onClick = { onMarkStatus(AudioTestStatus.ISSUE) }, modifier = Modifier.weight(1f)) {
                        Text("Not working")
                    }
                }
            }
        }

        if (events.isEmpty()) {
            item(key = "no_btn_events") {
                AudioSurfaceCard {
                    Text(
                        text = "Waiting for button press…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AudioToolboxColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    )
                }
            }
        } else {
            items(events, key = { it.id }) { ev ->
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
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AudioToolboxColors.Good, modifier = Modifier.size(18.dp))
                            Column {
                                Text(
                                    text = ev.keyLabel,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AudioToolboxColors.TextPrimary
                                )
                                Text(
                                    text = "${ev.actionLabel} · KeyCode ${ev.keyCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AudioToolboxColors.TextSecondary
                                )
                            }
                        }
                        Text(
                            text = timeFmt.format(Date(ev.timestampMs)),
                            style = MaterialTheme.typography.labelSmall,
                            color = AudioToolboxColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}
