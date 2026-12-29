package com.example.feature.tvremote.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.Dialog
import com.example.feature.tvremote.TvAppShortcut
import com.example.feature.tvremote.TvPalette
import com.example.feature.tvremote.TvRemoteUiState
import com.example.ui.theme.PoppinsFontFamily

@Composable
fun TvScreenMirrorDialog(
    state: TvRemoteUiState,
    onProjectionConsentResult: (Int, Intent?) -> Unit,
    onPushMirrorToTv: () -> Unit,
    onStopMirror: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        onProjectionConsentResult(result.resultCode, result.data)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tv_screen_mirror_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenShare,
                            contentDescription = null,
                            tint = if (state.isScreenMirrorActive) TvPalette.Connected else TvPalette.ElectricBlue
                        )
                        Text(
                            text = "Mobile Screen Mirroring",
                            color = TvPalette.TextPrimary,
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close screen mirroring", tint = TvPalette.TextSecondary)
                    }
                }

                Text(
                    text = if (state.isScreenMirrorActive) {
                        "Your phone screen is streaming over Wi-Fi. It is sent automatically to your connected TV."
                    } else {
                        "Mirror your phone screen directly to your TV over Wi-Fi — no Bluetooth or cables required."
                    },
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                if (state.isScreenMirrorActive) {
                    state.screenMirrorUrl?.let { url ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = TvPalette.SurfaceElevated,
                            border = BorderStroke(1.dp, TvPalette.Connected.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Live Wi-Fi Mirror Stream", color = TvPalette.Connected, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                    Text(url, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Mirror URL", url))
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy mirror URL", tint = TvPalette.ElectricBlue)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPushMirrorToTv,
                            colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("tv_mirror_reopen_btn")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Show on TV", fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onStopMirror,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, TvPalette.PowerRed.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("tv_mirror_stop_btn")
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, tint = TvPalette.PowerRed, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stop", color = TvPalette.PowerRed, fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            runCatching {
                                val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                projectionLauncher.launch(mpm.createScreenCaptureIntent())
                            }
                        },
                        enabled = state.isWifiConnected,
                        colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("tv_mirror_start_btn")
                    ) {
                        Icon(Icons.Rounded.ScreenShare, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (state.isWifiConnected) "Start Screen Mirror to TV" else "Connect Wi-Fi First",
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val launched = runCatching {
                            context.startActivity(Intent(Settings.ACTION_CAST_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            true
                        }.getOrDefault(false)
                        if (!launched) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, TvPalette.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Cast, contentDescription = null, tint = TvPalette.ElectricBlue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Wireless Display / Miracast Settings", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = TvPalette.TextMuted, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
fun TvAppShortcutsDialog(
    state: TvRemoteUiState,
    onSearchChange: (String) -> Unit,
    onRefreshApps: () -> Unit,
    onConnectAdb: () -> Unit,
    onTogglePin: (TvAppShortcut) -> Unit,
    onLaunchApp: (TvAppShortcut) -> Unit,
    onDismiss: () -> Unit
) {
    val pinnedPackages = state.pinnedTvShortcuts.map { it.packageName }.toSet()
    val query = state.shortcutSearchQuery.trim().lowercase()
    val filteredApps = state.launchableTvApps.filter { app ->
        query.isBlank() ||
            app.label.lowercase().contains(query) ||
            app.packageName.lowercase().contains(query)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .testTag("tv_shortcuts_picker_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Apps Available on TV",
                            color = TvPalette.TextPrimary,
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Pin any installed TV app as a 1-tap shortcut on your remote.",
                            color = TvPalette.TextSecondary,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(
                        onClick = onRefreshApps,
                        enabled = state.isAdbConnected && !state.isLoadingTvPackages,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh TV apps", tint = TvPalette.ElectricBlue)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close shortcut picker", tint = TvPalette.TextSecondary)
                    }
                }

                if (!state.isAdbConnected) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = TvPalette.SurfaceElevated,
                        border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Connect Wi-Fi ADB to list apps already installed on your TV.",
                                color = TvPalette.TextSecondary,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 12.sp
                            )
                            Button(
                                onClick = onConnectAdb,
                                colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("Connect Wi-Fi ADB", fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = state.shortcutSearchQuery,
                        onValueChange = onSearchChange,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TvPalette.TextMuted) },
                        placeholder = { Text("Search installed TV apps...", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TvPalette.TextPrimary,
                            unfocusedTextColor = TvPalette.TextPrimary,
                            focusedBorderColor = TvPalette.ElectricBlue,
                            unfocusedBorderColor = TvPalette.Border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tv_shortcuts_search_input")
                    )

                    if (state.isLoadingTvPackages) {
                        LinearProgressIndicator(
                            color = TvPalette.ElectricBlue,
                            trackColor = TvPalette.SurfaceElevated,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (filteredApps.isEmpty() && !state.isLoadingTvPackages) {
                        Text(
                            text = if (state.launchableTvApps.isEmpty()) "Tap Refresh above to fetch installed apps from your TV." else "No matching TV apps found.",
                            color = TvPalette.TextSecondary,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                val isPinned = app.packageName in pinnedPackages
                                val accent = Color(app.accentHex)
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = TvPalette.SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isPinned) accent.copy(alpha = 0.65f) else TvPalette.Border
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(accent.copy(alpha = 0.2f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = app.label.take(1).uppercase(),
                                                color = accent,
                                                fontFamily = PoppinsFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = app.label,
                                                color = TvPalette.TextPrimary,
                                                fontFamily = PoppinsFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = app.packageName,
                                                color = TvPalette.TextMuted,
                                                fontFamily = PoppinsFontFamily,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { onLaunchApp(app) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Open ${app.label}", tint = TvPalette.ElectricBlue)
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isPinned) TvPalette.Connected.copy(alpha = 0.18f) else TvPalette.RoyalBlue.copy(alpha = 0.25f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isPinned) TvPalette.Connected else TvPalette.ElectricBlue.copy(alpha = 0.5f)
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clickable { onTogglePin(app) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isPinned) Icons.Rounded.Check else Icons.Rounded.Add,
                                                    contentDescription = null,
                                                    tint = if (isPinned) TvPalette.Connected else TvPalette.ElectricBlue,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = if (isPinned) "Pinned" else "Add",
                                                    color = if (isPinned) TvPalette.Connected else TvPalette.ElectricBlue,
                                                    fontFamily = PoppinsFontFamily,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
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
    }
}

@Composable
fun TvDeviceInfoDialog(
    state: TvRemoteUiState,
    onDismiss: () -> Unit
) {
    val profile = state.activeProfile
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvPalette.Surface,
        icon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = TvPalette.ElectricBlue) },
        title = {
            Text(
                text = profile?.name ?: "Connected TV",
                color = TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (state.tvDeviceSummary.isNotBlank()) {
                    Text("Device: ${state.tvDeviceSummary}", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 13.sp)
                }
                if (!profile?.hostIp.isNullOrBlank()) {
                    Text("Wi-Fi IP: ${profile?.hostIp}", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
                if (profile != null) {
                    Text("Protocol: ${profile.protocol.displayName}", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
                Text("Installed apps scanned: ${state.tvPackages.size}", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                Text("Pinned shortcuts: ${state.pinnedTvShortcuts.size}", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun TvRestartConfirmDialog(
    tvName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvPalette.Surface,
        icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = TvPalette.Warning) },
        title = {
            Text(
                text = "Restart $tvName?",
                color = TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "This reboots your TV immediately over Wi-Fi ADB. You can reconnect after it finishes booting (~30s).",
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 13.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Restart TV", color = TvPalette.Warning, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
            }
        }
    )
}
