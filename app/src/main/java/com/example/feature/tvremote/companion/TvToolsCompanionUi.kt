package com.example.feature.tvremote.companion

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.tvremote.TvPalette
import com.example.feature.tvremote.TvRemoteUiState
import com.example.ui.theme.PoppinsFontFamily

@Composable
fun TvToolsCompanionTab(
    state: TvRemoteUiState,
    onSelectSubTab: (TvToolsSubTab) -> Unit,
    onConnectAdb: () -> Unit,
    onOpenPairDialog: () -> Unit,
    onGoAddTv: () -> Unit,
    onRefreshPackages: () -> Unit,
    onPackageSearchChange: (String) -> Unit,
    onSelectPackageFilter: (TvPackageFilter) -> Unit,
    onCleanAllJunk: () -> Unit,
    onTogglePackageDisabled: (TvInstalledPackage) -> Unit,
    onForceStopPackage: (TvInstalledPackage) -> Unit,
    onUninstallPackage: (TvInstalledPackage) -> Unit,
    onPickApkUri: (android.net.Uri) -> Unit,
    onInstallLocalApk: (LocalApkChoice) -> Unit,
    onPickLocalMediaUri: (android.net.Uri) -> Unit,
    onCastUrlChange: (String) -> Unit,
    onCastUrlSubmit: () -> Unit,
    onStopCast: () -> Unit,
    onOpenScreenMirror: () -> Unit = {}
) {
    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickApkUri(uri)
    }

    val visualMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickLocalMediaUri(uri)
    }

    val fileMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickLocalMediaUri(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sub-Tab Selector: Clean TV | Sideload APK | Cast
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SubTabChip(
                label = "Clean Ads & Junk",
                icon = Icons.Rounded.CleaningServices,
                selected = state.activeToolsSubTab == TvToolsSubTab.CLEAN,
                testTag = "tv_subtab_clean",
                onClick = { onSelectSubTab(TvToolsSubTab.CLEAN) },
                modifier = Modifier.weight(1f)
            )
            SubTabChip(
                label = "Sideload",
                icon = Icons.Rounded.InstallMobile,
                selected = state.activeToolsSubTab == TvToolsSubTab.SIDELOAD,
                testTag = "tv_subtab_sideload",
                onClick = { onSelectSubTab(TvToolsSubTab.SIDELOAD) },
                modifier = Modifier.weight(1f)
            )
            SubTabChip(
                label = "Cast",
                icon = Icons.Rounded.Cast,
                selected = state.activeToolsSubTab == TvToolsSubTab.CAST,
                testTag = "tv_subtab_cast",
                onClick = { onSelectSubTab(TvToolsSubTab.CAST) },
                modifier = Modifier.weight(1f)
            )
        }

        // Wi-Fi ADB Connection Banner
        AdbCompanionConnectionBanner(
            state = state,
            onConnectAdb = onConnectAdb,
            onOpenPairDialog = onOpenPairDialog,
            onGoAddTv = onGoAddTv
        )

        when (state.activeToolsSubTab) {
            TvToolsSubTab.CLEAN -> CleanTvSection(
                state = state,
                onRefreshPackages = onRefreshPackages,
                onPackageSearchChange = onPackageSearchChange,
                onSelectPackageFilter = onSelectPackageFilter,
                onCleanAllJunk = onCleanAllJunk,
                onTogglePackageDisabled = onTogglePackageDisabled,
                onForceStopPackage = onForceStopPackage,
                onUninstallPackage = onUninstallPackage
            )

            TvToolsSubTab.SIDELOAD -> SideloadSection(
                state = state,
                onBrowseApk = {
                    apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                },
                onInstallLocalApk = onInstallLocalApk
            )

            TvToolsSubTab.CAST -> CastSection(
                state = state,
                onPickVisualMedia = {
                    visualMediaPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                onPickAudioOrVideoFile = {
                    fileMediaPicker.launch(arrayOf("video/*", "image/*", "audio/*"))
                },
                onCastUrlChange = onCastUrlChange,
                onCastUrlSubmit = onCastUrlSubmit,
                onStopCast = onStopCast,
                onOpenScreenMirror = onOpenScreenMirror
            )
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AdbCompanionConnectionBanner(
    state: TvRemoteUiState,
    onConnectAdb: () -> Unit,
    onOpenPairDialog: () -> Unit,
    onGoAddTv: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (state.isAdbConnected) TvPalette.Connected.copy(alpha = 0.12f) else TvPalette.Surface,
        border = BorderStroke(
            1.dp,
            if (state.isAdbConnected) TvPalette.Connected.copy(alpha = 0.45f) else TvPalette.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = if (state.isAdbConnected) TvPalette.Connected else TvPalette.ElectricBlue,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.isAdbConnected) {
                            "Wi-Fi TV Companion Ready"
                        } else if (state.adbConnecting) {
                            "Connecting to TV over Wi-Fi..."
                        } else {
                            "Connect Wi-Fi Debugging for TV Tools"
                        },
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (state.isAdbConnected) {
                            "${state.adbTargetLabel.ifBlank { state.activeProfile?.name ?: "TV" }} • Zero Bluetooth required"
                        } else if (state.adbAwaitingTvApproval) {
                            "Approve 'Always allow' popup on your TV screen, then tap Connect again."
                        } else {
                            "Works with Google TV, Android TV, Fire TV, Xiaomi & XGIMI on the same Wi-Fi."
                        },
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
            if (!state.isAdbConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.activeProfile != null && state.activeProfile.hostIp.isNotBlank()) {
                        Button(
                            onClick = onConnectAdb,
                            enabled = !state.adbConnecting,
                            colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("tv_tools_connect_adb")
                        ) {
                            if (state.adbConnecting) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Connect TV", fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = onGoAddTv,
                            colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("Add TV over Wi-Fi", fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenPairDialog,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.5f)),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("6-Digit Pair", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanTvSection(
    state: TvRemoteUiState,
    onRefreshPackages: () -> Unit,
    onPackageSearchChange: (String) -> Unit,
    onSelectPackageFilter: (TvPackageFilter) -> Unit,
    onCleanAllJunk: () -> Unit,
    onTogglePackageDisabled: (TvInstalledPackage) -> Unit,
    onForceStopPackage: (TvInstalledPackage) -> Unit,
    onUninstallPackage: (TvInstalledPackage) -> Unit
) {
    val activeJunkCount = state.tvPackages.count { it.isJunkOrAd && !it.isDisabled && it.isSafeToDisable }

    // One-tap Cleaner Header Card
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.tvPackages.isEmpty()) {
                            "TV Ad & Bloat Cleaner"
                        } else {
                            "$activeJunkCount Ad / Junk item${if (activeJunkCount == 1) "" else "s"} active"
                        },
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = if (state.tvPackages.isEmpty()) {
                            "Scan TV packages to safely disable ad rails, bloatware & telemetry."
                        } else {
                            "${state.tvPackages.size} total packages • Core TV launcher protected"
                        },
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp
                    )
                }
                IconButton(
                    onClick = onRefreshPackages,
                    enabled = state.isAdbConnected && !state.isLoadingTvPackages,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh TV packages", tint = TvPalette.ElectricBlue)
                }
            }

            if (state.isLoadingTvPackages) {
                LinearProgressIndicator(
                    color = TvPalette.ElectricBlue,
                    trackColor = TvPalette.SurfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = if (state.tvPackages.isEmpty()) onRefreshPackages else onCleanAllJunk,
                enabled = state.isAdbConnected && !state.isLoadingTvPackages && state.busyPackageName == null,
                colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("tv_clean_all_button")
            ) {
                Icon(Icons.Rounded.AutoDelete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        state.busyPackageName == "__BULK__" -> "Cleaning Ads & Junk..."
                        state.tvPackages.isEmpty() -> "Scan TV Apps & Bloat"
                        activeJunkCount > 0 -> "Clean $activeJunkCount Junk & Ad Apps"
                        else -> "All Known Ads & Junk Already Clean"
                    },
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }
    }

    if (state.tvPackages.isNotEmpty()) {
        OutlinedTextField(
            value = state.tvPackageSearch,
            onValueChange = onPackageSearchChange,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TvPalette.TextMuted) },
            placeholder = { Text("Search TV apps or package ID...", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 12.sp) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TvPalette.TextPrimary,
                unfocusedTextColor = TvPalette.TextPrimary,
                focusedBorderColor = TvPalette.ElectricBlue,
                unfocusedBorderColor = TvPalette.Border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tv_package_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TvPackageFilter.entries.forEach { filter ->
                val selected = state.tvPackageFilter == filter
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) TvPalette.RoyalBlue.copy(alpha = 0.3f) else TvPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, if (selected) TvPalette.ElectricBlue else TvPalette.Border),
                    modifier = Modifier
                        .height(48.dp)
                        .clickable { onSelectPackageFilter(filter) }
                ) {
                    Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = filter.label,
                            color = if (selected) TvPalette.ElectricBlue else TvPalette.TextSecondary,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        val query = state.tvPackageSearch.trim().lowercase()
        val filtered = state.tvPackages.filter { pkg ->
            val matchesFilter = when (state.tvPackageFilter) {
                TvPackageFilter.ADS_AND_JUNK -> pkg.isJunkOrAd
                TvPackageFilter.USER_APPS -> pkg.category == TvPackageCategory.USER_APP
                TvPackageFilter.DISABLED -> pkg.isDisabled
                TvPackageFilter.ALL -> true
            }
            val matchesQuery = query.isBlank() ||
                pkg.label.lowercase().contains(query) ||
                pkg.packageName.lowercase().contains(query)
            matchesFilter && matchesQuery
        }.take(60)

        if (filtered.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = TvPalette.Surface,
                border = BorderStroke(1.dp, TvPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No TV packages match this filter.",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            filtered.forEach { pkg ->
                TvPackageRowCard(
                    pkg = pkg,
                    busy = state.busyPackageName == pkg.packageName,
                    onToggleDisabled = { onTogglePackageDisabled(pkg) },
                    onForceStop = { onForceStopPackage(pkg) },
                    onUninstall = { onUninstallPackage(pkg) }
                )
            }
        }
    }
}

@Composable
private fun TvPackageRowCard(
    pkg: TvInstalledPackage,
    busy: Boolean,
    onToggleDisabled: () -> Unit,
    onForceStop: () -> Unit,
    onUninstall: () -> Unit
) {
    val badgeColor = when (pkg.category) {
        TvPackageCategory.ADS_RECOMMENDATIONS -> TvPalette.PowerRed
        TvPackageCategory.BLOATWARE -> TvPalette.Warning
        TvPackageCategory.TELEMETRY -> TvPalette.VioletSoft
        TvPackageCategory.USER_APP -> TvPalette.ElectricBlue
        TvPackageCategory.SYSTEM_APP -> TvPalette.TextMuted
        TvPackageCategory.PROTECTED -> TvPalette.Connected
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pkg.label,
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pkg.packageName,
                        color = TvPalette.TextMuted,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = if (pkg.isDisabled) "Disabled" else pkg.category.label,
                        color = if (pkg.isDisabled) TvPalette.Connected else badgeColor,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                text = pkg.reason,
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 11.sp,
                lineHeight = 14.sp
            )
            if (pkg.isSafeToDisable) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onToggleDisabled,
                        enabled = !busy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (pkg.isDisabled) TvPalette.Connected.copy(alpha = 0.5f) else TvPalette.Warning.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = if (pkg.isDisabled) "Enable" else "Disable",
                            color = if (pkg.isDisabled) TvPalette.Connected else TvPalette.Warning,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 12.sp
                        )
                    }
                    TextButton(
                        onClick = onForceStop,
                        enabled = !busy,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Force Stop", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = onUninstall,
                        enabled = !busy,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Uninstall ${pkg.label}",
                            tint = TvPalette.PowerRed
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = TvPalette.Connected, modifier = Modifier.size(14.dp))
                    Text("Protected to prevent boot issues", color = TvPalette.Connected, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun SideloadSection(
    state: TvRemoteUiState,
    onBrowseApk: () -> Unit,
    onInstallLocalApk: (LocalApkChoice) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Sideload APK to TV",
                color = TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = "Send any .apk file directly from your phone to your TV over Wi-Fi and install it.",
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 12.sp
            )
            Button(
                onClick = onBrowseApk,
                enabled = state.isAdbConnected && !state.isSideloading,
                colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("tv_sideload_pick_button")
            ) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.isSideloading) "Uploading & Installing..." else "Choose .APK File from Phone",
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (state.isSideloading || !state.sideloadStatus.isNullOrBlank()) {
                LinearProgressIndicator(
                    progress = { state.sideloadProgress.coerceIn(0f, 1f) },
                    color = TvPalette.Connected,
                    trackColor = TvPalette.SurfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                )
                state.sideloadStatus?.let { status ->
                    Text(status, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
            }
        }
    }

    if (state.localApkChoices.isNotEmpty()) {
        Text(
            text = "Downloaded APKs in A2Z DroidHub",
            color = TvPalette.TextPrimary,
            fontFamily = PoppinsFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
        state.localApkChoices.forEach { choice ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = TvPalette.Surface,
                border = BorderStroke(1.dp, TvPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.InstallMobile, contentDescription = null, tint = TvPalette.ElectricBlue)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(choice.fileName, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${(choice.sizeBytes / (1024 * 1024)).coerceAtLeast(1)} MB", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                    }
                    Button(
                        onClick = { onInstallLocalApk(choice) },
                        enabled = state.isAdbConnected && !state.isSideloading,
                        colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Install", fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CastSection(
    state: TvRemoteUiState,
    onPickVisualMedia: () -> Unit,
    onPickAudioOrVideoFile: () -> Unit,
    onCastUrlChange: (String) -> Unit,
    onCastUrlSubmit: () -> Unit,
    onStopCast: () -> Unit,
    onOpenScreenMirror: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, if (state.isScreenMirrorActive) TvPalette.Connected.copy(alpha = 0.55f) else TvPalette.ElectricBlue.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mobile Screen Mirroring",
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = if (state.isScreenMirrorActive) {
                            "Live on Wi-Fi: ${state.screenMirrorUrl ?: "Active"}"
                        } else {
                            "Mirror your phone screen straight to your TV over Wi-Fi."
                        },
                        color = if (state.isScreenMirrorActive) TvPalette.Connected else TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp
                    )
                }
                Button(
                    onClick = onOpenScreenMirror,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isScreenMirrorActive) TvPalette.Connected else TvPalette.RoyalBlue
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = if (state.isScreenMirrorActive) "Manage" else "Mirror",
                        color = Color.White,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Cast Phone Video, Photo or Audio",
                color = TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = "Streams straight from your phone over Wi-Fi (Android Photo Picker — zero broad storage permissions).",
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 11.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPickVisualMedia,
                    colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("tv_cast_media_button")
                ) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Photo / Video", fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onPickAudioOrVideoFile,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text("Browse File", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
            }

            if (state.isCastingActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(TvPalette.Connected.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Serving: ${state.castHostedLabel ?: "Media"}",
                        color = TvPalette.Connected,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onStopCast,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, TvPalette.PowerRed.copy(alpha = 0.5f)),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, tint = TvPalette.PowerRed, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop", color = TvPalette.PowerRed, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Link, contentDescription = null, tint = TvPalette.ElectricBlue, modifier = Modifier.size(18.dp))
                Text("Cast Stream / YouTube / Web URL", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            OutlinedTextField(
                value = state.castUrlInput,
                onValueChange = onCastUrlChange,
                placeholder = { Text("https://youtu.be/... or video stream URL", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 12.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TvPalette.TextPrimary,
                    unfocusedTextColor = TvPalette.TextPrimary,
                    focusedBorderColor = TvPalette.ElectricBlue,
                    unfocusedBorderColor = TvPalette.Border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_cast_url_input")
            )
            Button(
                onClick = onCastUrlSubmit,
                colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("tv_cast_url_submit")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Play on TV", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
            }
            state.castStatus?.let { st ->
                Text(st, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SubTabChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) TvPalette.RoyalBlue.copy(alpha = 0.28f) else TvPalette.Surface,
        border = BorderStroke(1.dp, if (selected) TvPalette.ElectricBlue else TvPalette.Border),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) TvPalette.ElectricBlue else TvPalette.TextSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = if (selected) TvPalette.ElectricBlue else TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
