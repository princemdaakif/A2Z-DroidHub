package com.example.feature.tvremote.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ConnectedTv
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.tvremote.TvPalette
import com.example.feature.tvremote.TvRemoteUiState
import com.example.ui.theme.PoppinsFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvWelcomeOnboardingScreen(
    onContinue: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Spacer(Modifier.height(6.dp))

            // Glowing A2Z TV Hub Crest Badge
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .shadow(18.dp, RoundedCornerShape(22.dp), ambientColor = TvPalette.ElectricBlue.copy(alpha = 0.55f))
                    .clip(RoundedCornerShape(22.dp))
                    .background(TvPalette.AccentGradient),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ConnectedTv,
                    contentDescription = "A2Z TV Hub",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Welcome to A2Z TV Hub",
                    color = TvPalette.TextPrimary,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    lineHeight = 32.sp
                )
                Text(
                    text = "Control your TV with zero Bluetooth, clean unwanted ad bloat, monitor live CPU & RAM, mirror your screen, and sideload APKs — all over Wi-Fi.",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }

            // Highlight Chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Wi-Fi Pro Remote", "Ad & Bloat Cleaner", "Live Telemetry & Shell", "Mirror & Sideload").forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = TvPalette.SurfaceElevated,
                        border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = tag,
                            color = TvPalette.ElectricBlue,
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 3-Step Quick Setup Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = TvPalette.SurfaceElevated,
                border = BorderStroke(1.dp, TvPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    OnboardingStepItem(
                        number = 1,
                        text = "Turn on Wi-Fi or Wireless debugging on your TV. The next screen guides you step-by-step for Google TV, Android TV, Fire TV, Xiaomi, or XGIMI."
                    )
                    OnboardingStepItem(
                        number = 2,
                        text = "A2Z TV Hub automatically finds your TV on the same Wi-Fi network without requiring Bluetooth pairing."
                    )
                    OnboardingStepItem(
                        number = 3,
                        text = "Type the 6-digit pairing code shown on your TV, or select \"Always allow\" when your TV asks."
                    )
                }
            }
        }

        // Bottom Skip + Continue Action Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("tv_onboarding_skip")
            ) {
                Text(
                    text = "Skip",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp
                )
            }
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(containerColor = TvPalette.ElectricBlue),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("tv_onboarding_continue")
            ) {
                Text(
                    text = "Continue",
                    color = Color(0xFF061124),
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepItem(
    number: Int,
    text: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(TvPalette.ElectricBlue.copy(alpha = 0.18f))
                .border(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number.toString(),
                color = TvPalette.ElectricBlue,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
        Text(
            text = text,
            color = TvPalette.TextPrimary,
            fontFamily = PoppinsFontFamily,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun TvOverviewHubTab(
    state: TvRemoteUiState,
    onOpenRemote: () -> Unit,
    onOpenMonitor: () -> Unit,
    onOpenDebloat: () -> Unit,
    onOpenSideload: () -> Unit,
    onOpenCast: () -> Unit,
    onOpenMirror: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTweaks: () -> Unit,
    onOpenShell: () -> Unit,
    onRefreshSnapshot: () -> Unit
) {
    val profile = state.activeProfile
    val snap = state.systemSnapshot
    val storage = snap.storage
    val disabledCount = state.tvPackages.count { it.isDisabled }
    val activeJunkCount = state.tvPackages.count { it.isJunkOrAd && !it.isDisabled && it.isSafeToDisable }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Scalloped / Rounded Crest Header Card
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = TvPalette.ElectricBlue.copy(alpha = 0.4f))
                    .clip(RoundedCornerShape(24.dp))
                    .background(TvPalette.AccentGradient),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ConnectedTv,
                    contentDescription = "Connected TV",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
            Text(
                text = profile?.name ?: "Smart TV",
                color = TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (snap.chipset.isNotBlank() || snap.manufacturer.isNotBlank()) {
                Text(
                    text = listOf(snap.manufacturer, snap.chipset).filter { it.isNotBlank() }.joinToString(" • "),
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp
                )
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (state.isAdbConnected) TvPalette.Connected.copy(alpha = 0.16f) else TvPalette.SurfaceElevated,
                border = BorderStroke(1.dp, if (state.isAdbConnected) TvPalette.Connected.copy(alpha = 0.5f) else TvPalette.Border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (state.isAdbConnected) TvPalette.Connected else TvPalette.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (state.isAdbConnected) "Running fine • Wi-Fi Connected" else state.connectionState.label,
                        color = if (state.isAdbConnected) TvPalette.Connected else TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Storage & Live CPU/Memory/Network Telemetry Card (tap to open Advanced Monitor)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tv_hub_telemetry_card")
                .clickable(onClick = onOpenMonitor)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Internal storage",
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp
                    )
                    Text(
                        text = if (storage.totalBytes > 0L) {
                            "${TvMonitorParser.formatBytes(storage.usedBytes)} of ${TvMonitorParser.formatBytes(storage.totalBytes)} used"
                        } else {
                            "Tap to inspect TV telemetry"
                        },
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp
                    )
                }
                Text(
                    text = if (storage.totalBytes > 0L) {
                        "${TvMonitorParser.formatBytes(storage.freeBytes)} free"
                    } else {
                        "Live TV Monitor"
                    },
                    color = TvPalette.TextPrimary,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
                LinearProgressIndicator(
                    progress = { storage.usedFraction },
                    color = TvPalette.ElectricBlue,
                    trackColor = TvPalette.SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HubMetricCol("CPU", "${snap.cpu.totalPercent}%")
                    HubMetricCol("Memory", "${snap.memory.usedPercent}%")
                    HubMetricCol("Network", "${snap.network.rxKbps + snap.network.txKbps} KB/s")
                }
            }
        }

        // Primary 3 Action Tiles Row: Install app | Debloat | Cast
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HubSquareActionTile(
                icon = Icons.Rounded.Add,
                label = "Install app",
                highlighted = false,
                testTag = "tv_hub_install_tile",
                onClick = onOpenSideload,
                modifier = Modifier.weight(1f)
            )
            HubSquareActionTile(
                icon = Icons.Rounded.CleaningServices,
                label = "Debloat",
                highlighted = true,
                testTag = "tv_hub_debloat_tile",
                onClick = onOpenDebloat,
                modifier = Modifier.weight(1f)
            )
            HubSquareActionTile(
                icon = Icons.Rounded.Cast,
                label = "Cast",
                highlighted = false,
                testTag = "tv_hub_cast_tile",
                onClick = onOpenCast,
                modifier = Modifier.weight(1f)
            )
        }

        // Secondary Pro Tiles Row: Remote | Monitor | Files | Tweaks
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HubMiniPill(icon = Icons.Rounded.SettingsRemote, label = "Remote", onClick = onOpenRemote, modifier = Modifier.weight(1f))
            HubMiniPill(icon = Icons.Rounded.QueryStats, label = "Monitor", onClick = onOpenMonitor, modifier = Modifier.weight(1f))
            HubMiniPill(icon = Icons.Rounded.Folder, label = "Files", onClick = onOpenFiles, modifier = Modifier.weight(1f))
            HubMiniPill(icon = Icons.Rounded.Tune, label = "Tweaks", onClick = onOpenTweaks, modifier = Modifier.weight(1f))
        }

        // Debloat Summary Banner Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDebloat)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (disabledCount > 0) {
                            "$disabledCount TV app${if (disabledCount == 1) "" else "s"} disabled"
                        } else if (activeJunkCount > 0) {
                            "$activeJunkCount ad / junk app${if (activeJunkCount == 1) "" else "s"} detected"
                        } else {
                            "TV App & Ad Cleaner"
                        },
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Tap Debloat to clean ads or manage installed packages.",
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp
                    )
                }
                Text(
                    text = "See apps",
                    color = TvPalette.ElectricBlue,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }

        // Connected Devices / Sound Output + Screen Mirror Quick Link
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Connected devices & display",
                    color = TvPalette.TextPrimary,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Speaker, contentDescription = null, tint = TvPalette.TextSecondary, modifier = Modifier.size(18.dp))
                        Text("Sound output", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 13.sp)
                    }
                    Text(snap.audioOutput.ifBlank { "TV speakers" }, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
                HorizontalDivider(color = TvPalette.Border)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenMirror),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.ScreenShare, contentDescription = null, tint = TvPalette.ElectricBlue, modifier = Modifier.size(18.dp))
                        Text("Mobile screen mirroring", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 13.sp)
                    }
                    Text(
                        text = if (state.isScreenMirrorActive) "Live" else "Open →",
                        color = if (state.isScreenMirrorActive) TvPalette.Connected else TvPalette.ElectricBlue,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Android OS & Interactive Shell Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = TvPalette.TextSecondary, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (snap.androidVersion.isNotBlank()) "Android ${snap.androidVersion}" else "Android TV OS",
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = if (snap.securityPatch.isNotBlank()) "Patch ${snap.securityPatch}" else "Wi-Fi ADB Telemetry",
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp
                    )
                }
                OutlinedButton(
                    onClick = onOpenShell,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, TvPalette.Border),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, tint = TvPalette.TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Shell", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
            }
        }

        TextButton(
            onClick = onRefreshSnapshot,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .height(48.dp)
        ) {
            Text("Refresh TV stats", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
        }
    }
}

@Composable
private fun HubMetricCol(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
        Text(value, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun HubSquareActionTile(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (highlighted) TvPalette.ElectricBlue else TvPalette.SurfaceElevated,
        border = if (highlighted) null else BorderStroke(1.dp, TvPalette.Border),
        modifier = modifier
            .height(90.dp)
            .testTag(testTag)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) Color(0xFF061124) else TvPalette.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                color = if (highlighted) Color(0xFF061124) else TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HubMiniPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = TvPalette.SurfaceElevated,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = TvPalette.ElectricBlue, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

// =========================================================================
// Device Management Dialogs (Rename, History, Access, Reset, Forget)
// =========================================================================

@Composable
fun RenameTvDialog(
    currentInput: String,
    onInputChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvPalette.SurfaceElevated,
        title = { Text("Rename this TV", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = currentInput,
                onValueChange = onInputChange,
                singleLine = true,
                label = { Text("TV display name", fontFamily = PoppinsFontFamily, fontSize = 12.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TvPalette.TextPrimary,
                    unfocusedTextColor = TvPalette.TextPrimary,
                    focusedBorderColor = TvPalette.ElectricBlue,
                    unfocusedBorderColor = TvPalette.Border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_rename_input")
            )
        },
        confirmButton = {
            Button(onClick = onConfirm, colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue)) {
                Text("Save", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
            }
        }
    )
}

@Composable
fun TvHistoryDialog(
    events: List<TvHistoryEvent>,
    onDismiss: () -> Unit
) {
    val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvPalette.SurfaceElevated,
        icon = { Icon(Icons.Rounded.History, contentDescription = null, tint = TvPalette.ElectricBlue) },
        title = { Text("TV Connection History", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            if (events.isEmpty()) {
                Text("No TV activity recorded yet.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 13.sp)
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(events) { ev ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = TvPalette.Surface,
                            border = BorderStroke(1.dp, TvPalette.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(ev.action, color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Text(fmt.format(Date(ev.timestampMs)), color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                                }
                                Text("${ev.tvName} (${ev.hostIp})", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                                if (ev.detail.isNotBlank()) {
                                    Text(ev.detail, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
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
fun WhoHasAccessDialog(
    tvName: String,
    localRsaFingerprint: String,
    tlsCertFingerprint: String?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvPalette.SurfaceElevated,
        icon = { Icon(Icons.Rounded.Shield, contentDescription = null, tint = TvPalette.Connected) },
        title = { Text("Who has access", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Only devices carrying this RSA key can control $tvName via Wi-Fi ADB:",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = TvPalette.Surface,
                    border = BorderStroke(1.dp, TvPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = TvPalette.Connected, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("This phone (A2Z-DroidHub@android)", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(localRsaFingerprint.ifBlank { "RSA-2048 Keystore key" }, color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
                        }
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("ADB Fingerprint", localRsaFingerprint))
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy fingerprint", tint = TvPalette.ElectricBlue)
                        }
                    }
                }
                if (!tlsCertFingerprint.isNullOrBlank()) {
                    Text(
                        text = "Pinned TV TLS cert: $tlsCertFingerprint",
                        color = TvPalette.Connected,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp
                    )
                }
                Text(
                    text = "To revoke access on your TV anytime: TV Settings → Developer options → Revoke USB/Wireless debugging authorizations.",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 11.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun ResetTvConfirmDialog(
    tvName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvPalette.SurfaceElevated,
        icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = TvPalette.Warning) },
        title = { Text("Reset TV to shipped apps?", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = "Re-enables all system & manufacturer apps on $tvName that were disabled via Debloat. Keeps all your installed apps' data and sign-ins intact.",
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 13.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Re-enable All", color = TvPalette.Warning, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
            }
        }
    )
}

@Composable
fun ForgetTvConfirmDialog(
    tvName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvPalette.SurfaceElevated,
        icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = TvPalette.PowerRed) },
        title = { Text("Forget $tvName?", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = "Removes this TV and its saved pairing tokens from A2Z DroidHub on your phone.",
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 13.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Forget TV", color = TvPalette.PowerRed, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
            }
        }
    )
}
