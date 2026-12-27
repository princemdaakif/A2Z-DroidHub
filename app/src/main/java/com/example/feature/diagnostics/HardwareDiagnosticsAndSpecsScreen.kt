package com.example.feature.diagnostics

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.BatteryManager
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.data.local.ChargerBenchmarkDao
import com.example.data.local.ChargerBenchmarkEntity
import com.example.ui.theme.SyncModalSystemBars
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.Locale
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

data class LiveChargerReading(
    val watts: Float = 0f,
    val currentMa: Int = 0,
    val voltageMv: Int = 0,
    val chargeSource: String = "Unplugged",
    val isCharging: Boolean = false
)

@HiltViewModel
class HardwareDiagnosticsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chargerBenchmarkDao: ChargerBenchmarkDao
) : ViewModel() {

    val rankedBenchmarks: StateFlow<List<ChargerBenchmarkEntity>> = chargerBenchmarkDao
        .observeRanked()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun readChargerMetrics(): LiveChargerReading {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1

        val rawMicroAmps = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val currentMa = if (abs(rawMicroAmps) > 10_000) abs(rawMicroAmps) / 1000 else abs(rawMicroAmps)
        val watts = (voltageMv / 1000f) * (currentMa / 1000f)
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Wall"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB Port"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Unplugged"
        }
        val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
        return LiveChargerReading(
            watts = watts,
            currentMa = currentMa,
            voltageMv = voltageMv,
            chargeSource = source,
            isCharging = charging
        )
    }

    fun saveBenchmark(
        name: String,
        peakWatts: Float,
        avgWatts: Float,
        peakCurrentMa: Int,
        voltageMv: Int,
        chargeSource: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            chargerBenchmarkDao.insert(
                ChargerBenchmarkEntity(
                    testName = name.trim().ifBlank { "Charger Test" },
                    peakWatts = peakWatts,
                    avgWatts = avgWatts,
                    peakCurrentMa = peakCurrentMa,
                    voltageMv = voltageMv,
                    chargeSource = chargeSource
                )
            )
        }
    }

    fun deleteBenchmark(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            chargerBenchmarkDao.deleteById(id)
        }
    }
}

@Composable
fun HardwareDiagnosticsSuiteScreen(
    viewModel: HardwareDiagnosticsViewModel = hiltViewModel()
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Charger & Cable", "Touch Heatmap", "Buttons", "Port & Audio", "Burn-in Colors")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("hardware_diagnostics_suite_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { index, title ->
                FilterChip(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    label = { Text(title) },
                    modifier = Modifier.testTag("hw_diag_tab_$index")
                )
            }
        }

        when (selectedTab) {
            0 -> ChargerComparisonTab(viewModel)
            1 -> TouchHeatmapTab()
            2 -> ButtonTestTab()
            3 -> PortAndHeadphoneTab()
            else -> BurnInColorUniformityTab()
        }
    }
}

@Composable
private fun ChargerComparisonTab(viewModel: HardwareDiagnosticsViewModel) {
    val benchmarks by viewModel.rankedBenchmarks.collectAsStateWithLifecycle()
    var reading by remember { mutableStateOf(viewModel.readChargerMetrics()) }
    var testName by remember { mutableStateOf("") }
    var peakWatts by remember { mutableFloatStateOf(0f) }
    var peakMa by remember { mutableIntStateOf(0) }
    var sumWatts by remember { mutableFloatStateOf(0f) }
    var sampleCount by remember { mutableIntStateOf(0) }
    var isSampling by remember { mutableStateOf(false) }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(isSampling, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                val next = viewModel.readChargerMetrics()
                reading = next
                if (isSampling) {
                    if (next.watts > peakWatts) peakWatts = next.watts
                    if (next.currentMa > peakMa) peakMa = next.currentMa
                    sumWatts += next.watts
                    sampleCount++
                }
                delay(1000L)
            }
        }
    }

    val avgWatts = if (sampleCount > 0) sumWatts / sampleCount else reading.watts

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Live Charger & Cable Meter", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetricMini("Power", String.format(Locale.US, "%.2f W", reading.watts))
                        MetricMini("Current", "${reading.currentMa} mA")
                        MetricMini("Voltage", "${reading.voltageMv} mV")
                        MetricMini("Source", reading.chargeSource)
                    }
                    if (isSampling) {
                        Text(
                            String.format(
                                Locale.US,
                                "Sampling (%ds) • Peak: %.2f W • Avg: %.2f W • Peak Current: %d mA",
                                sampleCount, peakWatts, avgWatts, peakMa
                            ),
                            style = DsType.bodySmall,
                            color = DsColors.Success
                        )
                    }
                    OutlinedTextField(
                        value = testName,
                        onValueChange = { testName = it },
                        label = { Text("Charger / Cable Label (e.g., 65W GaN + Braided C)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("charger_test_name_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (!isSampling) {
                                    peakWatts = reading.watts
                                    peakMa = reading.currentMa
                                    sumWatts = reading.watts
                                    sampleCount = 1
                                    isSampling = true
                                } else {
                                    isSampling = false
                                }
                            },
                            modifier = Modifier.testTag("charger_sample_toggle")
                        ) {
                            Icon(
                                if (isSampling) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(4.dp))
                            Text(if (isSampling) "Stop Sample" else "Start Sample")
                        }
                        Button(
                            onClick = {
                                val pW = if (peakWatts > 0f) peakWatts else reading.watts
                                val aW = if (sampleCount > 0) avgWatts else reading.watts
                                val pMa = if (peakMa > 0) peakMa else reading.currentMa
                                viewModel.saveBenchmark(
                                    name = testName,
                                    peakWatts = pW,
                                    avgWatts = aW,
                                    peakCurrentMa = pMa,
                                    voltageMv = reading.voltageMv,
                                    chargeSource = reading.chargeSource
                                )
                                isSampling = false
                                testName = ""
                            },
                            modifier = Modifier.testTag("charger_save_button")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Save Result")
                        }
                    }
                }
            }
        }

        item { DsSectionHeader("Ranked Charger & Cable Comparison") }

        if (benchmarks.isEmpty()) {
            item {
                DsCard {
                    Text(
                        "No charger tests saved yet. Plug in a charger & cable, optionally sample for 10 seconds, and tap Save Result.",
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            itemsIndexed(benchmarks, key = { _, item -> item.id }) { idx, item ->
                DsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "#${idx + 1}  ${item.testName}",
                                style = DsType.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                String.format(
                                    Locale.US,
                                    "Peak %.2f W • Avg %.2f W • %d mA • %d mV • %s",
                                    item.peakWatts, item.avgWatts, item.peakCurrentMa, item.voltageMv, item.chargeSource
                                ),
                                style = DsType.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.deleteBenchmark(item.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete benchmark")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricMini(label: String, value: String) {
    Column {
        Text(label, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = DsType.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TouchHeatmapTab() {
    val points = remember { mutableStateListOf<Offset>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Touch Screen Heatmap", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${points.size} touch samples recorded", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedButton(
                onClick = { points.clear() },
                modifier = Modifier.testTag("touch_heatmap_clear")
            ) {
                Text("Clear")
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(com.example.core.ui.droidHubTokens().cardSub)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (points.size > 2000) points.removeAt(0)
                        points.add(offset)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        if (points.size > 2000) points.removeAt(0)
                        points.add(change.position)
                    }
                }
                .testTag("touch_heatmap_canvas")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cols = 6
                val rows = 10
                val stepX = size.width / cols
                val stepY = size.height / rows
                for (c in 1 until cols) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.08f),
                        start = Offset(c * stepX, 0f),
                        end = Offset(c * stepX, size.height),
                        strokeWidth = 1f
                    )
                }
                for (r in 1 until rows) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.08f),
                        start = Offset(0f, r * stepY),
                        end = Offset(size.width, r * stepY),
                        strokeWidth = 1f
                    )
                }

                // Draw radial heat spots
                for (pt in points) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xCCFF3D00),
                                Color(0x88FFAB00),
                                Color(0x4400E5FF),
                                Color.Transparent
                            ),
                            center = pt,
                            radius = 56f
                        ),
                        radius = 56f,
                        center = pt
                    )
                }
            }
            if (points.isEmpty()) {
                Text(
                    "Swipe across all edges and corners to test touch digitizer coverage",
                    style = DsType.bodySmall,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
            }
        }
    }
}

@Composable
private fun ButtonTestTab() {
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    var volUpTested by remember { mutableStateOf(false) }
    var volDownTested by remember { mutableStateOf(false) }
    var powerTested by remember { mutableStateOf(false) }
    var lastKeyLabel by remember { mutableStateOf("Press physical Volume Up, Volume Down, or Power buttons") }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF || intent?.action == Intent.ACTION_SCREEN_ON) {
                    powerTested = true
                    lastKeyLabel = "Power button detected (${intent.action?.substringAfterLast('.')})"
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_VOLUME_UP -> {
                        volUpTested = true
                        lastKeyLabel = "Volume Up key intercepted"
                        true
                    }
                    KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        volDownTested = true
                        lastKeyLabel = "Volume Down key intercepted"
                        true
                    }
                    KeyEvent.KEYCODE_POWER -> {
                        powerTested = true
                        lastKeyLabel = "Power key intercepted"
                        true
                    }
                    else -> false
                }
            }
            .testTag("hardware_button_test_container"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DsCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hardware Button Test", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(lastKeyLabel, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        ButtonCheckRow("Volume Up", volUpTested)
        ButtonCheckRow("Volume Down", volDownTested)
        ButtonCheckRow("Power Button (lock/unlock screen once to verify)", powerTested)

        OutlinedButton(
            onClick = {
                volUpTested = false
                volDownTested = false
                powerTested = false
                lastKeyLabel = "Reset — press buttons to test again"
                runCatching { focusRequester.requestFocus() }
            },
            modifier = Modifier.testTag("button_test_reset")
        ) {
            Text("Reset Checks")
        }
    }
}

@Composable
private fun ButtonCheckRow(label: String, checked: Boolean) {
    DsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = DsType.bodyMedium, fontWeight = FontWeight.Medium)
            Icon(
                if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (checked) "Passed" else "Waiting",
                tint = if (checked) DsColors.Success else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PortAndHeadphoneTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isPlayingTone by remember { mutableStateOf(false) }
    var audioTrackRef by remember { mutableStateOf<AudioTrack?>(null) }
    var activeOutputs by remember { mutableStateOf(listOf<String>()) }
    var usbSummary by remember { mutableStateOf("Checking USB state...") }

    fun refreshPortStatus() {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val outputs = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map { dev ->
            val kind = when (dev.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired 3.5mm Headphones"
                AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB-C Audio"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Audio"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in Speaker"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
                else -> "Audio Output (${dev.type})"
            }
            "$kind (${dev.productName})"
        }.orEmpty().distinct()
        activeOutputs = outputs

        val bat = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val usbMgr = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        val otgCount = usbMgr?.deviceList?.size ?: 0
        val chargeStr = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "USB-C / AC Charger Connected"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB Data / PC Port Connected"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless Pad Connected"
            else -> "No Power Cable Connected"
        }
        usbSummary = "$chargeStr • OTG USB Devices: $otgCount"
    }

    LaunchedEffect(Unit) { refreshPortStatus() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                audioTrackRef?.stop()
                audioTrackRef?.release()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Speaker & Headphone Test Tone", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "Plays a clean 440 Hz stereo sine wave through the currently routed headphones or speaker.",
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            if (isPlayingTone) {
                                runCatching {
                                    audioTrackRef?.stop()
                                    audioTrackRef?.release()
                                }
                                audioTrackRef = null
                                isPlayingTone = false
                            } else {
                                isPlayingTone = true
                                scope.launch(Dispatchers.IO) {
                                    val sampleRate = 44100
                                    val durationSec = 3
                                    val numSamples = sampleRate * durationSec
                                    val pcm = ShortArray(numSamples)
                                    for (i in 0 until numSamples) {
                                        val angle = 2.0 * PI * 440.0 * i / sampleRate
                                        pcm[i] = (sin(angle) * Short.MAX_VALUE * 0.45).toInt().toShort()
                                    }
                                    val track = AudioTrack.Builder()
                                        .setAudioAttributes(
                                            AudioAttributes.Builder()
                                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                                .build()
                                        )
                                        .setAudioFormat(
                                            AudioFormat.Builder()
                                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                                .setSampleRate(sampleRate)
                                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                                .build()
                                        )
                                        .setBufferSizeInBytes(pcm.size * 2)
                                        .setTransferMode(AudioTrack.MODE_STATIC)
                                        .build()
                                    audioTrackRef = track
                                    track.write(pcm, 0, pcm.size)
                                    track.play()
                                    delay(durationSec * 1000L)
                                    runCatching {
                                        track.stop()
                                        track.release()
                                    }
                                    audioTrackRef = null
                                    isPlayingTone = false
                                }
                            }
                        },
                        modifier = Modifier.testTag("port_audio_tone_button")
                    ) {
                        Icon(if (isPlayingTone) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(if (isPlayingTone) "Stop Tone" else "Play 440 Hz Tone (3s)")
                    }
                }
            }
        }

        item {
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Usb, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("USB & Audio Port State", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(usbSummary, style = DsType.bodyMedium)
                    Text("Detected Audio Outputs:", style = DsType.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    activeOutputs.forEach { out ->
                        Text("• $out", style = DsType.bodySmall)
                    }
                    OutlinedButton(
                        onClick = { refreshPortStatus() },
                        modifier = Modifier.testTag("port_refresh_button")
                    ) {
                        Text("Re-check Ports")
                    }
                }
            }
        }
    }
}

@Composable
private fun BurnInColorUniformityTab() {
    val swatches = remember {
        listOf(
            "Pure Red" to Color(0xFFFF0000),
            "Pure Green" to Color(0xFF00FF00),
            "Pure Blue" to Color(0xFF0000FF),
            "Pure White" to Color(0xFFFFFFFF),
            "Pure Black (OLED)" to Color(0xFF000000),
            "50% Gray (Uniformity)" to Color(0xFF808080)
        )
    }
    var fullscreenIndex by remember { mutableIntStateOf(-1) }

    if (fullscreenIndex in swatches.indices) {
        val (name, color) = swatches[fullscreenIndex]
        Dialog(
            onDismissRequest = { fullscreenIndex = -1 },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            SyncModalSystemBars(isDark = !(color == Color.White || color == Color.Green))
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color)
                    .clickable {
                        fullscreenIndex = if (fullscreenIndex + 1 < swatches.size) fullscreenIndex + 1 else -1
                    }
                    .testTag("burnin_fullscreen_surface")
            ) {
                val textColor = if (color == Color.White || color == Color.Green) Color.Black else Color.White
                Text(
                    "$name • Tap for next (${fullscreenIndex + 1}/${swatches.size})",
                    color = textColor.copy(alpha = 0.65f),
                    style = DsType.labelMedium,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(24.dp)
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Burn-in & Dead Pixel Check", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "Tap Start Full-Screen Cycle or select any solid color below to inspect OLED burn-in, tinting, or stuck sub-pixels.",
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { fullscreenIndex = 0 },
                        modifier = Modifier.testTag("burnin_start_cycle_button")
                    ) {
                        Text("Start Full-Screen Color Cycle")
                    }
                }
            }
        }
        itemsIndexed(
            items = swatches,
            key = { idx, (name, _) -> "swatch_${idx}_$name" }
        ) { index, (name, color) ->
            DsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { fullscreenIndex = index },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(color)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        )
                        Text(name, style = DsType.titleSmall, fontWeight = FontWeight.Medium)
                    }
                    Text("Inspect", style = DsType.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

data class OfflinePhoneSpec(
    val brand: String,
    val model: String,
    val ram: String,
    val battery: String,
    val screen: String,
    val processor: String,
    val storage: String,
    val camera: String
)

@Composable
fun OfflinePhoneSpecsScreen() {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedBrand by remember { mutableStateOf("All") }

    val allSpecs = remember {
        runCatching {
            val json = context.assets.open("phone_specs.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                OfflinePhoneSpec(
                    brand = obj.optString("brand"),
                    model = obj.optString("model"),
                    ram = obj.optString("ram"),
                    battery = obj.optString("battery"),
                    screen = obj.optString("screen"),
                    processor = obj.optString("processor"),
                    storage = obj.optString("storage"),
                    camera = obj.optString("camera")
                )
            }
        }.getOrDefault(emptyList())
    }

    val brands = remember(allSpecs) {
        listOf("All") + allSpecs.map { it.brand }.distinct().sorted()
    }

    val filtered = remember(allSpecs, query, selectedBrand) {
        val q = query.trim().lowercase()
        allSpecs.filter { spec ->
            val brandOk = selectedBrand == "All" || spec.brand.equals(selectedBrand, ignoreCase = true)
            val textOk = q.isEmpty() ||
                spec.model.lowercase().contains(q) ||
                spec.brand.lowercase().contains(q) ||
                spec.processor.lowercase().contains(q)
            brandOk && textOk
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("offline_phone_specs_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                label = { Text("Search phone model or chip (offline)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("offline_specs_search_input")
            )
        }
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                brands.forEach { brand ->
                    FilterChip(
                        selected = selectedBrand == brand,
                        onClick = { selectedBrand = brand },
                        label = { Text(brand) }
                    )
                }
            }
        }
        items(filtered, key = { "${it.brand}_${it.model}" }) { spec ->
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(spec.model, style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(spec.brand, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SpecLine("Processor", spec.processor)
                    SpecLine("RAM / Storage", "${spec.ram} • ${spec.storage}")
                    SpecLine("Display", spec.screen)
                    SpecLine("Battery", spec.battery)
                    SpecLine("Camera", spec.camera)
                }
            }
        }
    }
}

@Composable
private fun SpecLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = DsType.bodySmall, fontWeight = FontWeight.Medium)
    }
}
