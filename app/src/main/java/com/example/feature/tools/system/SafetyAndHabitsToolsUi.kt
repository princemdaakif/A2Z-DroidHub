package com.example.feature.tools.system

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.DsHeroCard
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/**
 * 23) Emergency SOS UI.
 */
@Composable
fun EmergencySosToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    var countdown by remember { mutableIntStateOf(0) }
    var lastResult by remember { mutableStateOf<String?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ -> }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1_000L)
            if (countdown == 1) {
                countdown = 0
                lastResult = com.example.core.flavor.PlatformBridge.triggerEmergencySos(context, cfg.sosContactsCsv, cfg.sosCallNumber, testOnly = false)
            } else {
                countdown -= 1
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!com.example.core.flavor.FlavorFeatures.isFullVersion) {
            com.example.core.flavor.FullVersionNoticeCard(
                reason = "Automatic emergency SMS alerts require SMS permissions included only in the Full version."
            )
        }
        DsHeroCard {
            Text("Emergency SOS", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                if (com.example.core.flavor.FlavorFeatures.isFullVersion) {
                    "Sends your GPS location link by SMS to trusted contacts and dials your emergency number after a cancellable countdown."
                } else {
                    "Dials your emergency number after a cancellable countdown (automatic SMS alerts available in the Full version)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            if (countdown > 0) {
                Button(
                    onClick = { countdown = 0 },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().testTag("sos_cancel_btn")
                ) { Text("Sending SOS in ${countdown}s — Tap to CANCEL") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { countdown = cfg.sosCountdownSec.coerceIn(3, 10) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f).testTag("sos_trigger_btn")
                    ) { Text("Trigger SOS (${cfg.sosCountdownSec}s)") }
                    FilledTonalButton(
                        onClick = {
                            lastResult = com.example.core.flavor.PlatformBridge.triggerEmergencySos(context, cfg.sosContactsCsv, cfg.sosCallNumber, testOnly = true)
                        }
                    ) { Text("Test preview") }
                }
            }
            if (lastResult != null) {
                Spacer(Modifier.height(6.dp))
                Text(lastResult!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        CleanCard {
            if (com.example.core.flavor.FlavorFeatures.isFullVersion) {
                OutlinedTextField(
                    value = cfg.sosContactsCsv,
                    onValueChange = { v -> viewModel.updateConfig { it.copy(sosContactsCsv = v) } },
                    label = { Text("Trusted SMS numbers (comma-separated)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            }
            OutlinedTextField(
                value = cfg.sosCallNumber,
                onValueChange = { v -> viewModel.updateConfig { it.copy(sosCallNumber = v) } },
                label = { Text("Emergency call number (optional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = {
                    permLauncher.launch(com.example.core.flavor.PlatformBridge.sosPermissions)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (com.example.core.flavor.FlavorFeatures.isFullVersion) "Grant SMS, Location & Call permissions"
                    else "Grant Location & Call permissions"
                )
            }
        }
    }
}

/**
 * 24) Find My Phone by Ring UI.
 */
@Composable
fun FindByRingToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ -> }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!com.example.core.flavor.FlavorFeatures.isFullVersion) {
            com.example.core.flavor.FullVersionNoticeCard(
                reason = "Remote SMS ring trigger requires SMS permissions included only in the Full version."
            )
        }
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Find My Phone by Ring", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("Trusted SMS containing your secret word rings at full alarm volume", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = cfg.findByRingEnabled && com.example.core.flavor.FlavorFeatures.isFullVersion,
                    enabled = com.example.core.flavor.FlavorFeatures.isFullVersion,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(findByRingEnabled = v) } },
                    modifier = Modifier.testTag("find_by_ring_switch")
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { com.example.core.flavor.PlatformBridge.startFindPhoneRing(context) }, modifier = Modifier.weight(1f)) {
                    Text("Test Ring")
                }
                OutlinedButton(onClick = { com.example.core.flavor.PlatformBridge.stopFindPhoneRing(context) }, modifier = Modifier.weight(1f)) {
                    Text("Stop Ring")
                }
            }
        }

        if (com.example.core.flavor.FlavorFeatures.isFullVersion) {
            CleanCard {
                OutlinedTextField(
                    value = cfg.findByRingTriggerWord,
                    onValueChange = { v -> viewModel.updateConfig { it.copy(findByRingTriggerWord = v) } },
                    label = { Text("Secret SMS trigger word") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = cfg.findByRingTrustedNumbersCsv,
                    onValueChange = { v -> viewModel.updateConfig { it.copy(findByRingTrustedNumbersCsv = v) } },
                    label = { Text("Trusted sender phone numbers (comma-separated)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = {
                        permLauncher.launch(com.example.core.flavor.PlatformBridge.findByRingPermissions)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Grant SMS & Location permissions") }
            }
        }
    }
}

/**
 * 26) Lost-Phone Info Lock-Screen Card UI.
 */
@Composable
fun LostPhoneCardToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val cfg by viewModel.config.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Lost-Phone Info Card", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                if (cfg.lostPhoneOwnerName.isNotBlank() || cfg.lostPhoneBackupNumber.isNotBlank()) {
                    "Preview: Owner: ${cfg.lostPhoneOwnerName.ifBlank { "—" }} · If found call: ${cfg.lostPhoneBackupNumber.ifBlank { "—" }}"
                } else {
                    "Add your owner name and backup number to display on the Always-On Clock and Screen Filter."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        CleanCard {
            OutlinedTextField(
                value = cfg.lostPhoneOwnerName,
                onValueChange = { v -> viewModel.updateConfig { it.copy(lostPhoneOwnerName = v) } },
                label = { Text("Owner name or return note") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = cfg.lostPhoneBackupNumber,
                onValueChange = { v -> viewModel.updateConfig { it.copy(lostPhoneBackupNumber = v) } },
                label = { Text("Backup contact phone number") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Show subtle return strip on Eye Comfort overlay", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cfg.lostPhoneShowOnFilter,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(lostPhoneShowOnFilter = v) } }
                )
            }
        }
    }
}

/**
 * 27) Haptics Lab UI (test & save custom vibration patterns to Room for Automations).
 */
@Composable
fun HapticsLabToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val patterns by viewModel.hapticPatterns.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("Double Tap") }
    var timings by remember { mutableStateOf("0,60,90,60") }
    var amplitudes by remember { mutableStateOf("0,180,0,255") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Haptics Lab", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text("Test vibration motor feel and save custom patterns for Automations.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { viewModel.playHapticPattern("0,40", "0,220") }) { Text("Crisp tick") }
                FilledTonalButton(onClick = { viewModel.playHapticPattern("0,80,70,120", "0,200,0,255") }) { Text("Heartbeat") }
                FilledTonalButton(onClick = { viewModel.playHapticPattern("0,120,80,120,80,250", "0,255,0,255,0,255") }) { Text("Alert") }
            }
        }

        CleanCard {
            Text("Create custom pattern", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Pattern name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = timings, onValueChange = { timings = it }, label = { Text("Timings ms (delay,vibe,delay,vibe)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = amplitudes, onValueChange = { amplitudes = it }, label = { Text("Amplitudes 0-255") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.playHapticPattern(timings, amplitudes) }, modifier = Modifier.weight(1f)) { Text("Test") }
                Button(onClick = { viewModel.saveHapticPattern(name, timings, amplitudes) }, modifier = Modifier.weight(1f)) { Text("Save") }
            }
        }

        CleanCard {
            Text("Saved patterns (${patterns.size})", style = MaterialTheme.typography.titleMedium)
            patterns.forEach { p ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(p.timingsCsv, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = { viewModel.playHapticPattern(p.timingsCsv, p.amplitudesCsv) }) { Text("Play") }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(onClick = { viewModel.deleteHapticPattern(p.id) }) { Text("Delete") }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/**
 * 28) Sound Tools UI (Room volume profiles + DroidHub-only LoudnessEnhancer speaker check).
 */
@Composable
fun SoundToolsScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val profiles by viewModel.soundProfiles.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    var boostDb by remember { mutableIntStateOf(6) }
    var testingTone by remember { mutableStateOf(false) }

    LaunchedEffect(testingTone) {
        if (testingTone) {
            withContext(Dispatchers.Default) {
                playBoostedTestTone(boostDb * 100)
            }
            testingTone = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Sound Profiles & Speaker Check", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Switch Home, Work, or Night volume levels in one tap. Audio booster uses Android LoudnessEnhancer strictly for DroidHub's own playback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (banner != null) {
                Spacer(Modifier.height(6.dp))
                SubtleStatusChip(banner!!)
            }
        }

        CleanCard {
            Text("Volume Profiles", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            profiles.forEach { p ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            "${p.ringerMode} · Media ${p.mediaPct}% · Alarm ${p.alarmPct}% · Ring ${p.ringPct}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = { viewModel.applySoundProfile(p) }) { Text("Apply") }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        CleanCard {
            Text("DroidHub Speaker Test + LoudnessEnhancer (+$boostDb dB)", style = MaterialTheme.typography.titleMedium)
            Slider(value = boostDb.toFloat(), onValueChange = { boostDb = it.toInt() }, valueRange = 0f..15f)
            Button(
                onClick = { testingTone = true },
                enabled = !testingTone,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (testingTone) "Playing 440 Hz tone…" else "Play Speaker Test Tone") }
        }
    }
}

private fun playBoostedTestTone(gainMillibels: Int) {
    runCatching {
        val sampleRate = 44100
        val numSamples = sampleRate / 2
        val pcm = ShortArray(numSamples) { i ->
            (sin(2.0 * PI * 440.0 * i / sampleRate) * 18000.0).toInt().toShort()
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
        val enhancer = runCatching {
            LoudnessEnhancer(track.audioSessionId).apply {
                setTargetGain(gainMillibels.coerceIn(0, 1500))
                enabled = gainMillibels > 0
            }
        }.getOrNull()
        track.write(pcm, 0, pcm.size)
        track.play()
        Thread.sleep(550L)
        runCatching { enhancer?.release() }
        runCatching { track.stop(); track.release() }
    }
}

/**
 * 29) App Library View (auto-grouped Social/Games/Tools/Media/Finance/Work/Other).
 */
@Composable
fun AppLibraryToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val apps by viewModel.installedApps.collectAsStateWithLifecycle()
    var selectedGroup by remember { mutableStateOf("All") }
    var search by remember { mutableStateOf("") }
    val groups = listOf("All", "Social", "Games", "Tools", "Media", "Finance", "Work", "Other")

    val filtered = remember(apps, selectedGroup, search) {
        apps.filter {
            (selectedGroup == "All" || it.categoryName == selectedGroup) &&
                (search.isBlank() || it.label.contains(search, true) || it.packageName.contains(search, true))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CleanCard {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search ${apps.size} installed apps...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            groups.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { g ->
                        FilterChip(
                            selected = selectedGroup == g,
                            onClick = { selectedGroup = g },
                            label = { Text(g) }
                        )
                    }
                }
            }
        }

        filtered.take(40).forEach { app ->
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text("${app.categoryName} · ${app.packageName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = {
                        context.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(it) }
                        }
                    }) { Text("Open") }
                    Spacer(Modifier.width(4.dp))
                    OutlinedButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }) { Text("Remove") }
                }
            }
        }
    }
}

/**
 * 31) Dark Mode & Display Shortcuts + Screen Timeout Manager (WRITE_SETTINGS).
 */
@Composable
fun DisplayShortcutsToolScreen() {
    val context = LocalContext.current
    val canWrite = Settings.System.canWrite(context)
    var currentTimeoutMs by remember {
        mutableIntStateOf(
            runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000) }
                .getOrDefault(60_000)
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Display & Timeout Manager", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Current screen timeout: ${currentTimeoutMs / 1000} seconds.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { openSystemSettings(context, Settings.ACTION_DISPLAY_SETTINGS) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open System Display & Dark Mode Settings") }
        }

        if (!canWrite) {
            PermissionInlineCard(
                reason = "Modify system settings lets DroidHub update your screen sleep timeout in one tap.",
                actionLabel = "Allow Write Settings",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )
        }

        CleanCard {
            Text("Set screen sleep timeout", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            val presets = listOf(15_000 to "15s", 30_000 to "30s", 60_000 to "1m", 120_000 to "2m", 300_000 to "5m", 600_000 to "10m")
            presets.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (ms, label) ->
                        FilterChip(
                            selected = currentTimeoutMs == ms,
                            onClick = {
                                if (Settings.System.canWrite(context)) {
                                    runCatching {
                                        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
                                        currentTimeoutMs = ms
                                        Toast.makeText(context, "Screen timeout set to $label", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, "Allow Write Settings first", Toast.LENGTH_SHORT).show()
                                }
                            },
                            label = { Text(label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 32) Battery Care Assistant (daily checklist + weekly Room report).
 */
@Composable
fun BatteryCareAssistantToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val sessions by viewModel.chargeSessions.collectAsStateWithLifecycle()
    val guardEvents by viewModel.chargeGuardEvents.collectAsStateWithLifecycle()
    val cg by viewModel.chargeGuardConfig.collectAsStateWithLifecycle()

    val weekAgo = System.currentTimeMillis() - 7L * 86400_000L
    val weekSessions = sessions.filter { it.startTimeMs >= weekAgo }
    val hotSessions = weekSessions.count { it.maxTempC >= 40f }
    val belowTargetCount = guardEvents.count { it.timestampMs >= weekAgo && it.endedAtOrBelowTarget }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Battery Care Assistant", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Weekly summary (last 7 days): ${weekSessions.size} charge sessions · $hotSessions warm sessions (≥40°C) · $belowTargetCount sessions ended at/below target.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        CleanCard {
            Text("Daily Battery Care Checklist", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            CareCheckItem("Charge Guard active (target ${cg.targetPct}%)", cg.enabled)
            CareCheckItem("Keep charging temperature below 40°C", hotSessions == 0)
            CareCheckItem("Avoid overnight 100% trickle charging", belowTargetCount > 0 || cg.enabled)
            CareCheckItem("Use adaptive brightness / Eye Comfort at night", true)
        }
    }
}

@Composable
private fun CareCheckItem(label: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = ok, onCheckedChange = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * 33) Smart Charging Reminder UI.
 */
@Composable
fun SmartChargingReminderToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val cfg by viewModel.config.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Smart Charging Reminder", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Gentle reminders to unplug before bedtime or when your phone stays at 100% for over an hour.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        CleanCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Overnight plug-in reminder", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cfg.smartOvernightReminderEnabled,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(smartOvernightReminderEnabled = v) } }
                )
            }
            Text("Reminder hour: ${cfg.smartOvernightHour}:00", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = cfg.smartOvernightHour.toFloat(),
                onValueChange = { v -> viewModel.updateConfig { it.copy(smartOvernightHour = v.toInt()) } },
                valueRange = 20f..23f,
                steps = 2
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Gentle alert if at 100% for > 1 hour", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cfg.smartFullOverOneHourAlert,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(smartFullOverOneHourAlert = v) } }
                )
            }
        }
    }
}
