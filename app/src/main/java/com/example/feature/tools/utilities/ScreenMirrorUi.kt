package com.example.feature.tools.utilities

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.PermissionRationaleDialog
import com.example.core.ui.SubtleStatusChip
import com.example.feature.tools.network.buildQrBitmap
import com.example.feature.tools.network.resolveLocalIpv4

@Composable
fun ScreenMirrorSection(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isMirroring by ScreenMirrorService.isMirroring.collectAsStateWithLifecycle()
    var showProjectionRationale by remember { mutableStateOf(false) }

    val localIp = remember(isMirroring) { resolveLocalIpv4() }
    val streamUrl = if (localIp.contains('.')) "http://$localIp:${ScreenMirrorService.PORT}" else "Connect to Wi-Fi first"
    val qrBitmap = remember(streamUrl, isMirroring) {
        if (isMirroring && streamUrl.startsWith("http")) buildQrBitmap(streamUrl) else null
    }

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
                        onClick = { showProjectionRationale = true },
                        enabled = localIp.contains('.'),
                        modifier = Modifier.fillMaxWidth().testTag("screen_mirror_start_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Start screen mirror")
                    }
                }
            }
        }

        if (isMirroring) {
            item(key = "mirror_url") {
                CleanCard {
                    Text("Open this URL in a browser on the same Wi-Fi", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(streamUrl, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Mirror URL", streamUrl))
                            onNotify("Copied mirror URL")
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy URL")
                        }
                    }
                    if (qrBitmap != null) {
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Mirror URL QR",
                                modifier = Modifier
                                    .size(190.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .padding(8.dp)
                            )
                        }
                    }
                }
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
            message = "Android will ask for permission to capture your screen. Video frames stay strictly on your local Wi-Fi network on port ${ScreenMirrorService.PORT} and stop immediately when you tap Stop.",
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
}
