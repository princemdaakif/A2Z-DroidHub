package com.example.feature.tools.utilities

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.network.BatterySleepGuideDialog
import com.example.core.network.ConnectionDoctorDialog
import com.example.core.network.LanPermissionBanner
import com.example.core.network.LanServerControlCard
import com.example.core.network.LanServerRegistry
import com.example.core.ui.CleanCard
import com.example.core.ui.PermissionRationaleDialog
import com.example.core.ui.SubtleStatusChip
import com.example.feature.tools.network.buildQrBitmap

@Composable
fun ScreenMirrorSection(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isMirroring by ScreenMirrorService.isMirroring.collectAsStateWithLifecycle()
    val activePort by ScreenMirrorService.activePort.collectAsStateWithLifecycle()
    val netSnap by LanServerRegistry.networkSnapshot.collectAsStateWithLifecycle()

    var showProjectionRationale by remember { mutableStateOf(false) }
    var showPreStartDoctor by remember { mutableStateOf(false) }
    var showSleepGuide by remember { mutableStateOf(false) }
    var permRev by remember { mutableIntStateOf(0) }

    val missingPerms = remember(permRev) { LanServerRegistry.missingLanPermissions(context) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permRev++
        LanServerRegistry.refreshNetworkSnapshot(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permRev++
                LanServerRegistry.refreshNetworkSnapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasLocalIp = netSnap.preferred != null

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ScreenMirrorService.start(context, result.resultCode, result.data!!)
            onNotify("Wi-Fi Screen Mirror started")
        } else {
            onNotify("Screen capture cancelled")
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_screen_mirror"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (missingPerms.isNotEmpty()) {
            item(key = "mirror_perms") {
                LanPermissionBanner(
                    missingPermissions = missingPerms,
                    onRequestPermissions = { permLauncher.launch(missingPerms.toTypedArray()) }
                )
            }
        }

        item(key = "mirror_hero") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Cast, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text("Local Wi-Fi screen mirror", style = MaterialTheme.typography.titleMedium)
                    }
                    SubtleStatusChip(if (isMirroring) "Live" else "Ready")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Mirror your screen to any laptop, TV, or tablet browser on the same Wi-Fi network without installing extra software.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                if (isMirroring) {
                    FilledTonalButton(
                        onClick = { ScreenMirrorService.stop(context) },
                        modifier = Modifier.fillMaxWidth().testTag("screen_mirror_stop_btn")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop mirroring")
                    }
                } else {
                    Button(
                        onClick = {
                            if (missingPerms.isNotEmpty()) {
                                permLauncher.launch(missingPerms.toTypedArray())
                            }
                            showProjectionRationale = true
                        },
                        enabled = hasLocalIp,
                        modifier = Modifier.fillMaxWidth().testTag("screen_mirror_start_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasLocalIp) "Start screen mirror" else "Connect to Wi-Fi or Hotspot first")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showPreStartDoctor = true },
                        modifier = Modifier.fillMaxWidth().testTag("screen_mirror_doctor_btn")
                    ) {
                        Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Connection Doctor")
                    }
                }
            }
        }

        if (isMirroring && activePort > 0) {
            item(key = "mirror_lan_card") {
                LanServerControlCard(
                    serviceId = LanServerRegistry.SERVICE_SCREEN_MIRROR,
                    serviceLabel = "Screen Mirror",
                    activePort = activePort,
                    qrGenerator = { url -> buildQrBitmap(url) },
                    onNotify = onNotify
                )
            }
        }

        item(key = "mirror_cast") {
            CleanCard {
                Text("System wireless cast / Smart View", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Jump straight to Android's native Cast / Miracast settings for smart TVs.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        val ok = runCatching {
                            context.startActivity(Intent(Settings.ACTION_CAST_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                            true
                        }.getOrDefault(false)
                        if (!ok) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Cast / Smart View settings")
                }
            }
        }
    }

    if (showProjectionRationale) {
        PermissionRationaleDialog(
            title = "Start local screen mirroring?",
            message = "Android will ask for permission to capture your screen. Video frames stay strictly on your local Wi-Fi network (ports 8080–8099) and stop immediately when you tap Stop.",
            confirmLabel = "Continue",
            onConfirm = {
                showProjectionRationale = false
                runCatching {
                    val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    projectionLauncher.launch(mpm.createScreenCaptureIntent())
                }
            },
            onDismiss = { showProjectionRationale = false }
        )
    }

    if (showPreStartDoctor) {
        ConnectionDoctorDialog(
            serviceId = LanServerRegistry.SERVICE_SCREEN_MIRROR,
            serviceLabel = "Screen Mirror",
            activePort = activePort,
            selectedIp = netSnap.preferred?.ipAddress,
            onDismiss = { showPreStartDoctor = false },
            onOpenSleepGuide = {
                showPreStartDoctor = false
                showSleepGuide = true
            }
        )
    }

    if (showSleepGuide) {
        BatterySleepGuideDialog(
            batteryExempt = LanServerRegistry.isBatteryOptimizationExempt(context),
            onRequestIgnoreBatteryOpt = {
                runCatching { context.startActivity(LanServerRegistry.buildBatteryOptimizationIntent(context)) }
            },
            onOpenAppInfo = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            },
            onDismiss = { showSleepGuide = false }
        )
    }
}
