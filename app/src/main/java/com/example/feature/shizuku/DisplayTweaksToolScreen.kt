package com.example.feature.shizuku

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.display.DisplayRefreshInfo
import com.example.core.display.RefreshRateManager
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.dashboard.ProCategoryIconBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Pure shell-command helpers for Shizuku-backed Display Tweaks (unit-testable on JVM).
 */
object DisplayTweaksCommands {
    const val MIN_SAFE_DPI = 220
    const val MAX_SAFE_DPI = 680

    fun clampDpi(dpi: Int): Int = dpi.coerceIn(MIN_SAFE_DPI, MAX_SAFE_DPI)

    fun buildDensityCommand(dpi: Int): String = "wm density ${clampDpi(dpi)}"

    fun buildResetDensityCommand(): String = "wm density reset"

    fun buildResetSizeCommand(): String = "wm size reset"

    fun buildRefreshRateCommand(targetHz: Int): String {
        return if (targetHz <= 0) {
            "settings delete system min_refresh_rate; settings delete system peak_refresh_rate"
        } else {
            val hz = targetHz.coerceIn(48, 240)
            "settings put system min_refresh_rate $hz.0 && settings put system peak_refresh_rate $hz.0"
        }
    }

    fun parseWmDensityOutput(output: String): Pair<Int?, Int?> {
        var physical: Int? = null
        var overrideVal: Int? = null
        output.lineSequence().forEach { line ->
            val trimmed = line.trim()
            val num = trimmed.substringAfter(":", "").trim().toIntOrNull()
            when {
                trimmed.startsWith("Physical density", ignoreCase = true) -> physical = num
                trimmed.startsWith("Override density", ignoreCase = true) -> overrideVal = num
            }
        }
        return physical to overrideVal
    }

    fun parseWmSizeOutput(output: String): Pair<String?, String?> {
        var physical: String? = null
        var overrideVal: String? = null
        output.lineSequence().forEach { line ->
            val trimmed = line.trim()
            val value = trimmed.substringAfter(":", "").trim().ifBlank { null }
            when {
                trimmed.startsWith("Physical size", ignoreCase = true) -> physical = value
                trimmed.startsWith("Override size", ignoreCase = true) -> overrideVal = value
            }
        }
        return physical to overrideVal
    }
}

@Composable
fun DisplayTweaksToolScreen(
    onOpenShizukuSetup: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()
    val refreshInfo by RefreshRateManager
        .observeRefreshInfo(context)
        .collectAsStateWithLifecycle(initialValue = DisplayRefreshInfo())

    val displayMetrics = remember { context.resources.displayMetrics }
    val defaultDpi = remember(displayMetrics) { displayMetrics.densityDpi.coerceIn(DisplayTweaksCommands.MIN_SAFE_DPI, DisplayTweaksCommands.MAX_SAFE_DPI) }

    var physicalSize by remember { mutableStateOf("${displayMetrics.widthPixels}x${displayMetrics.heightPixels}") }
    var overrideSize by remember { mutableStateOf<String?>(null) }
    var physicalDpi by remember { mutableStateOf<Int?>(displayMetrics.densityDpi) }
    var overrideDpi by remember { mutableStateOf<Int?>(null) }
    var sliderDpi by remember { mutableFloatStateOf(defaultDpi.toFloat()) }
    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var revertCountdownSec by remember { mutableIntStateOf(0) }

    suspend fun refreshDisplayStateFromShizuku() {
        if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) return
        val sizeRes = withContext(Dispatchers.IO) { ShizukuManager.runShellCommand("wm size") }
        val dpiRes = withContext(Dispatchers.IO) { ShizukuManager.runShellCommand("wm density") }
        val (pSize, oSize) = DisplayTweaksCommands.parseWmSizeOutput(sizeRes.stdout)
        val (pDpi, oDpi) = DisplayTweaksCommands.parseWmDensityOutput(dpiRes.stdout)
        if (pSize != null) physicalSize = pSize
        overrideSize = oSize
        if (pDpi != null) physicalDpi = pDpi
        overrideDpi = oDpi
        val active = oDpi ?: pDpi
        if (active != null) {
            sliderDpi = DisplayTweaksCommands.clampDpi(active).toFloat()
        }
    }

    LaunchedEffect(shizukuStatus) {
        if (shizukuStatus == ShizukuStatus.READY) {
            refreshDisplayStateFromShizuku()
        }
    }

    // 12-second safety revert countdown when DPI is changed so screen can never be left unreadable
    LaunchedEffect(revertCountdownSec) {
        if (revertCountdownSec > 0) {
            delay(1000L)
            if (revertCountdownSec == 1) {
                revertCountdownSec = 0
                withContext(Dispatchers.IO) {
                    ShizukuManager.runLoggedShellCommand(
                        context = context,
                        toolName = "Display tweaks",
                        command = DisplayTweaksCommands.buildResetDensityCommand(),
                        note = "Auto-reverted display density after safety timeout"
                    )
                }
                refreshDisplayStateFromShizuku()
                statusMessage = "Safety timer expired — restored default display size."
            } else {
                revertCountdownSec -= 1
            }
        }
    }

    val supportedRates = remember(refreshInfo.supportedRatesHz) {
        val standard = listOf(60, 90, 120, 144)
        val deviceRates = refreshInfo.supportedRatesHz.filter { it >= 48 }
        val merged = (deviceRates + standard.filter { it <= (refreshInfo.maxHz.takeIf { m -> m > 0 } ?: 144) }).distinct().sorted()
        merged.ifEmpty { listOf(60, 90, 120) }
    }

    fun applyDensity(targetDpi: Int) {
        if (isBusy) return
        if (shizukuStatus != ShizukuStatus.READY) {
            statusMessage = "Start Shizuku first to apply display changes."
            return
        }
        scope.launch {
            isBusy = true
            try {
                val cmd = DisplayTweaksCommands.buildDensityCommand(targetDpi)
                val res = withContext(Dispatchers.IO) {
                    ShizukuManager.runLoggedShellCommand(
                        context = context,
                        toolName = "Display tweaks",
                        command = cmd,
                        note = "Set display density to ${DisplayTweaksCommands.clampDpi(targetDpi)} DPI"
                    )
                }
                if (res.isSuccess) {
                    refreshDisplayStateFromShizuku()
                    revertCountdownSec = 12
                    statusMessage = "Applied ${DisplayTweaksCommands.clampDpi(targetDpi)} DPI. Tap Keep within 12s to confirm."
                } else {
                    statusMessage = res.stderr.ifBlank { "Command failed (exit ${res.exitCode})." }
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun applyRefreshRate(hz: Int) {
        if (isBusy) return
        if (shizukuStatus != ShizukuStatus.READY) {
            statusMessage = "Start Shizuku first to change system refresh rate."
            return
        }
        scope.launch {
            isBusy = true
            try {
                val cmd = DisplayTweaksCommands.buildRefreshRateCommand(hz)
                val label = if (hz <= 0) "Auto refresh rate" else "$hz Hz refresh rate"
                val res = withContext(Dispatchers.IO) {
                    ShizukuManager.runLoggedShellCommand(
                        context = context,
                        toolName = "Display tweaks",
                        command = cmd,
                        note = "Set $label"
                    )
                }
                if (res.isSuccess) {
                    statusMessage = "Updated system preference to $label."
                } else {
                    statusMessage = res.stderr.ifBlank { "Device rejected refresh rate setting (exit ${res.exitCode})." }
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun resetAllDefaults() {
        if (isBusy) return
        if (shizukuStatus != ShizukuStatus.READY) {
            statusMessage = "Start Shizuku first to reset display settings."
            return
        }
        scope.launch {
            isBusy = true
            revertCountdownSec = 0
            try {
                val cmd = "${DisplayTweaksCommands.buildResetDensityCommand()}; ${DisplayTweaksCommands.buildResetSizeCommand()}; ${DisplayTweaksCommands.buildRefreshRateCommand(0)}"
                val res = withContext(Dispatchers.IO) {
                    ShizukuManager.runLoggedShellCommand(
                        context = context,
                        toolName = "Display tweaks",
                        command = cmd,
                        note = "Reset display size, density and refresh rate to defaults"
                    )
                }
                if (res.isSuccess) {
                    refreshDisplayStateFromShizuku()
                    statusMessage = "Restored stock display size and refresh rate."
                } else {
                    statusMessage = res.stderr.ifBlank { "Reset failed (exit ${res.exitCode})." }
                }
            } finally {
                isBusy = false
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .testTag("display_tweaks_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "shizuku_status_card") {
            DisplayTweaksShizukuBanner(
                status = shizukuStatus,
                onSetupClick = {
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
                    if (shizukuStatus == ShizukuStatus.NOT_RUNNING && launchIntent != null) {
                        runCatching {
                            context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { onOpenShizukuSetup() }
                    } else {
                        onOpenShizukuSetup()
                    }
                },
                onGrantClick = { ShizukuManager.requestPermission() },
                onRecheckClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { ShizukuManager.refreshStatus(context) }
                        refreshDisplayStateFromShizuku()
                    }
                }
            )
        }

        if (revertCountdownSec > 0) {
            item(key = "safety_revert_card") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianPalette.Surface,
                    border = BorderStroke(1.5.dp, ObsidianPalette.StarGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Keep this display size?",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = ObsidianPalette.TextPrimary
                        )
                        Text(
                            text = "Auto-reverting in ${revertCountdownSec}s if everything looks too small or cut off.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianPalette.TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    revertCountdownSec = 0
                                    statusMessage = "Saved display density."
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = ObsidianPalette.HeroCard),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Keep (${revertCountdownSec}s)", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = { resetAllDefaults() },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Revert now")
                            }
                        }
                    }
                }
            }
        }

        statusMessage?.let { msg ->
            item(key = "status_msg") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianPalette.Surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ObsidianPalette.TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }

        item(key = "current_display_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianPalette.Surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ProCategoryIconBadge(
                        icon = Icons.Rounded.DisplaySettings,
                        accent = ObsidianPalette.CatPro,
                        containerSize = 46.dp,
                        iconSize = 22.dp,
                        cornerRadius = 14.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Current display",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = ObsidianPalette.TextPrimary
                        )
                        val activeDpi = overrideDpi ?: physicalDpi ?: displayMetrics.densityDpi
                        val activeSize = overrideSize ?: physicalSize
                        val liveHzText = if (refreshInfo.currentHz > 0) "${refreshInfo.currentHz} Hz" else "Auto"
                        Text(
                            text = "$activeSize • $activeDpi DPI • $liveHzText",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianPalette.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item(key = "refresh_rate_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianPalette.Surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ProCategoryIconBadge(
                            icon = Icons.Rounded.Speed,
                            accent = ObsidianPalette.CatNetwork,
                            containerSize = 38.dp,
                            iconSize = 20.dp,
                            cornerRadius = 12.dp
                        )
                        Column {
                            Text(
                                text = "Refresh rate",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianPalette.TextPrimary
                            )
                            Text(
                                text = "Sets system min/peak Hz via Shizuku (depends on panel support)",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianPalette.TextSecondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val options = listOf(0) + supportedRates.take(4)
                        options.forEach { hz ->
                            val label = if (hz == 0) "Auto" else "${hz}Hz"
                            Surface(
                                shape = CircleShape,
                                color = ObsidianPalette.CatPro.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable(enabled = !isBusy) { applyRefreshRate(hz) }
                                    .testTag("display_tweaks_hz_$hz")
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianPalette.CatPro,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "density_scale_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianPalette.Surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Display size (DPI)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianPalette.TextPrimary
                    )
                    Text(
                        text = "Lower DPI fits more content on screen. Higher DPI makes text and buttons larger.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianPalette.TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Target density",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObsidianPalette.TextSecondary
                        )
                        Text(
                            text = "${sliderDpi.roundToInt()} DPI",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = ObsidianPalette.CatPro
                        )
                    }

                    Slider(
                        value = sliderDpi,
                        onValueChange = { sliderDpi = it },
                        valueRange = DisplayTweaksCommands.MIN_SAFE_DPI.toFloat()..DisplayTweaksCommands.MAX_SAFE_DPI.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = ObsidianPalette.HeroCard,
                            activeTrackColor = ObsidianPalette.HeroCard
                        ),
                        modifier = Modifier.testTag("display_tweaks_dpi_slider")
                    )

                    val base = physicalDpi ?: displayMetrics.densityDpi
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val presets = listOf(
                            "Small" to DisplayTweaksCommands.clampDpi((base * 0.85f).roundToInt()),
                            "Default" to DisplayTweaksCommands.clampDpi(base),
                            "Large" to DisplayTweaksCommands.clampDpi((base * 1.15f).roundToInt())
                        )
                        presets.forEach { (label, dpiVal) ->
                            Surface(
                                shape = CircleShape,
                                color = ObsidianPalette.SubCard,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable(enabled = !isBusy) {
                                        sliderDpi = dpiVal.toFloat()
                                        applyDensity(dpiVal)
                                    }
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$label ($dpiVal)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianPalette.TextPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { applyDensity(sliderDpi.roundToInt()) },
                            enabled = !isBusy && shizukuStatus == ShizukuStatus.READY,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ObsidianPalette.HeroCard,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("display_tweaks_apply_dpi_btn")
                        ) {
                            Text("Apply ${sliderDpi.roundToInt()} DPI", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { resetAllDefaults() },
                            enabled = !isBusy && shizukuStatus == ShizukuStatus.READY,
                            shape = CircleShape,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("display_tweaks_reset_btn")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = "Reset display defaults", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reset")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DisplayTweaksShizukuBanner(
    status: ShizukuStatus,
    onSetupClick: () -> Unit,
    onGrantClick: () -> Unit,
    onRecheckClick: () -> Unit
) {
    val isReady = status == ShizukuStatus.READY
    val borderColor = if (isReady) ObsidianPalette.CatBattery else ObsidianPalette.StarGold

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.5.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = borderColor,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (status) {
                            ShizukuStatus.READY -> "Shizuku ready"
                            ShizukuStatus.PERMISSION_REQUIRED -> "Permission needed"
                            ShizukuStatus.NOT_INSTALLED, ShizukuStatus.NOT_RUNNING -> "Setup needed"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianPalette.TextPrimary
                    )
                    Text(
                        text = when (status) {
                            ShizukuStatus.READY -> "Display size and refresh rate commands are active."
                            ShizukuStatus.PERMISSION_REQUIRED -> "Allow Shizuku access for A2Z DroidHub to apply changes."
                            ShizukuStatus.NOT_INSTALLED, ShizukuStatus.NOT_RUNNING -> "Start Shizuku once to use these tools."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianPalette.TextSecondary
                    )
                }
            }

            if (!isReady) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = if (status == ShizukuStatus.PERMISSION_REQUIRED) onGrantClick else onSetupClick,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianPalette.HeroCard,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(
                            text = if (status == ShizukuStatus.PERMISSION_REQUIRED) "Allow Shizuku" else "Set up Shizuku",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp
                        )
                    }
                    OutlinedButton(
                        onClick = onRecheckClick,
                        shape = CircleShape,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Recheck Shizuku", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
