package com.example.feature.transfer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.TransferHistoryEntity
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.home.formatBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Flagship SHAREit-style Transfer & Phone Clone Hub in A2Z DroidHub's dark Obsidian theme.
 * Lands directly when opening "Transfer" (Favorites) or "Transfer and Share" (Home/Tools).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferHubScreen(
    viewModel: TransferViewModel,
    onBack: () -> Unit,
    onOpenSend: () -> Unit,
    onOpenReceive: () -> Unit,
    onOpenPhoneClone: () -> Unit,
    onOpenPcLink: () -> Unit,
    onOpenApkShare: () -> Unit,
    onOpenReceivedFiles: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recent by viewModel.recentTransfers.collectAsStateWithLifecycle()

    var permCheckTick by remember { mutableIntStateOf(0) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember(state.friendlyName) { mutableStateOf(state.friendlyName) }
    var showHistoryDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permCheckTick++
                viewModel.refreshLocalNetworkStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permCheckTick++
    }

    val readiness = remember(permCheckTick) { evaluateHubPermissions(context) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianPalette.Background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Transfer & Share",
                            color = ObsidianPalette.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    renameInput = state.friendlyName
                                    showRenameDialog = true
                                }
                                .testTag("transfer_hub_device_pill")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (state.localWifiIp.isNotBlank()) ObsidianPalette.CatBattery
                                        else ObsidianPalette.CatStorage
                                    )
                            )
                            Text(
                                text = state.friendlyName +
                                    if (state.localWifiIp.isNotBlank()) " · ${state.localWifiIp}" else " · Offline Ready",
                                color = ObsidianPalette.TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Rename device",
                                tint = ObsidianPalette.CatTransfer,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("transfer_hub_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = ObsidianPalette.TextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showHistoryDialog = true },
                        modifier = Modifier.testTag("transfer_hub_history_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Transfer History",
                            tint = ObsidianPalette.TextPrimary
                        )
                    }
                    IconButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.testTag("transfer_hub_diagnostics_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NetworkCheck,
                            contentDescription = "Transfer Diagnostics",
                            tint = ObsidianPalette.CatTransfer
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianPalette.Background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("transfer_hub_scroll"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Upfront Permission Readiness Strip
            item(key = "permission_strip") {
                PermissionReadinessCard(
                    readiness = readiness,
                    onGrantAll = { permLauncher.launch(readiness.missingPermissions.toTypedArray()) }
                )
            }

            // 2. SHAREit-Style Hero Action Deck: Send & Receive side-by-side
            item(key = "hero_send_receive") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HeroActionCard(
                        title = "Send",
                        subtitle = "Photos, videos, apps & files",
                        icon = Icons.AutoMirrored.Rounded.Send,
                        accent = ObsidianPalette.CatTransfer,
                        gradientTop = Color(0xFF0E3249),
                        gradientBottom = Color(0xFF101824),
                        onClick = onOpenSend,
                        modifier = Modifier
                            .weight(1f)
                            .height(176.dp)
                            .testTag("transfer_hub_send_btn")
                    )
                    HeroActionCard(
                        title = "Receive",
                        subtitle = "Ready to receive over Wi-Fi",
                        icon = Icons.Rounded.Radar,
                        accent = ObsidianPalette.CatBattery,
                        gradientTop = Color(0xFF0D362D),
                        gradientBottom = Color(0xFF0F1B1C),
                        onClick = onOpenReceive,
                        modifier = Modifier
                            .weight(1f)
                            .height(176.dp)
                            .testTag("transfer_hub_receive_btn")
                    )
                }
            }

            // 3. Full-width sleek Phone Clone Card
            item(key = "hero_phone_clone") {
                PhoneCloneBannerCard(
                    onStartClone = onOpenPhoneClone,
                    modifier = Modifier.testTag("transfer_hub_phone_clone_btn")
                )
            }

            // 4. Resumable Clone Checkpoint (only if interrupted clone exists)
            state.resumableCheckpoint?.let { cp ->
                item(key = "resumable_clone") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.CatApps.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Resume Phone Clone (${cp.completedFiles}/${cp.totalFiles})",
                                    color = ObsidianPalette.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "Continue transfer with ${cp.peerName}",
                                    color = ObsidianPalette.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Button(
                                onClick = onOpenPhoneClone,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ObsidianPalette.CatApps,
                                    contentColor = ObsidianPalette.Background
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text("Resume", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // 5. Compact 3-Column Quick Transfer Utilities Strip
            item(key = "quick_utilities_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "QUICK UTILITIES",
                        color = ObsidianPalette.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickUtilityTile(
                            title = "PC Link",
                            subtitle = "Browser & FTP",
                            icon = Icons.Rounded.Computer,
                            accent = ObsidianPalette.CatTransfer,
                            onClick = onOpenPcLink,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("transfer_hub_pc_link_btn")
                        )
                        QuickUtilityTile(
                            title = "APK Share",
                            subtitle = "QR & Link",
                            icon = Icons.Rounded.QrCode2,
                            accent = ObsidianPalette.CatApps,
                            onClick = onOpenApkShare,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("transfer_hub_apk_share_btn")
                        )
                        QuickUtilityTile(
                            title = "Received",
                            subtitle = "Saved Files",
                            icon = Icons.Rounded.FolderOpen,
                            accent = ObsidianPalette.CatBattery,
                            onClick = onOpenReceivedFiles,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("transfer_hub_received_btn")
                        )
                    }
                }
            }

            // 6. Compact Recent Transfers Preview Card (if any exist)
            if (recent.isNotEmpty()) {
                item(key = "recent_preview") {
                    RecentTransfersCompactCard(
                        recent = recent.take(3),
                        onViewAll = { showHistoryDialog = true }
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = ObsidianPalette.Surface,
            title = { Text("Device Name", color = ObsidianPalette.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("Shown to nearby devices") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateFriendlyName(renameInput)
                        showRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatTransfer,
                        contentColor = ObsidianPalette.Background
                    )
                ) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showHistoryDialog) {
        TransferHistoryDialog(
            recent = recent,
            onDismiss = { showHistoryDialog = false }
        )
    }
}

private data class HubPermissionStatus(
    val nearbyWifiGranted: Boolean,
    val storageMediaGranted: Boolean,
    val cameraGranted: Boolean,
    val missingPermissions: List<String>
) {
    val allGranted: Boolean get() = nearbyWifiGranted && storageMediaGranted && cameraGranted
}

private fun evaluateHubPermissions(context: Context): HubPermissionStatus {
    fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    val missing = mutableListOf<String>()

    val nearbyOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        has(Manifest.permission.NEARBY_WIFI_DEVICES).also {
            if (!it) missing += Manifest.permission.NEARBY_WIFI_DEVICES
        }
    } else {
        has(Manifest.permission.ACCESS_FINE_LOCATION).also {
            if (!it) missing += Manifest.permission.ACCESS_FINE_LOCATION
        }
    }

    val storageOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val imgs = has(Manifest.permission.READ_MEDIA_IMAGES)
        val vids = has(Manifest.permission.READ_MEDIA_VIDEO)
        val aud = has(Manifest.permission.READ_MEDIA_AUDIO)
        if (!imgs) missing += Manifest.permission.READ_MEDIA_IMAGES
        if (!vids) missing += Manifest.permission.READ_MEDIA_VIDEO
        if (!aud) missing += Manifest.permission.READ_MEDIA_AUDIO
        imgs && vids && aud
    } else {
        has(Manifest.permission.READ_EXTERNAL_STORAGE).also {
            if (!it) missing += Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    val cameraOk = has(Manifest.permission.CAMERA).also {
        if (!it) missing += Manifest.permission.CAMERA
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !has(Manifest.permission.POST_NOTIFICATIONS)) {
        missing += Manifest.permission.POST_NOTIFICATIONS
    }

    return HubPermissionStatus(
        nearbyWifiGranted = nearbyOk,
        storageMediaGranted = storageOk,
        cameraGranted = cameraOk,
        missingPermissions = missing.distinct()
    )
}

@Composable
private fun PermissionReadinessCard(
    readiness: HubPermissionStatus,
    onGrantAll: () -> Unit
) {
    val borderColor = if (readiness.allGranted) {
        ObsidianPalette.CatBattery.copy(alpha = 0.35f)
    } else {
        ObsidianPalette.Border
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_hub_perm_strip")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PermissionChipPill(
                    icon = Icons.Rounded.Wifi,
                    label = "Nearby Wi-Fi",
                    granted = readiness.nearbyWifiGranted,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                PermissionChipPill(
                    icon = Icons.Rounded.SdStorage,
                    label = "Storage",
                    granted = readiness.storageMediaGranted,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                PermissionChipPill(
                    icon = Icons.Rounded.CameraAlt,
                    label = "Camera QR",
                    granted = readiness.cameraGranted,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!readiness.allGranted) {
                Button(
                    onClick = onGrantAll,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatTransfer,
                        contentColor = ObsidianPalette.Background
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .testTag("transfer_hub_grant_perms_btn"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Grant Ready Permissions",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionChipPill(
    icon: ImageVector,
    label: String,
    granted: Boolean,
    modifier: Modifier = Modifier
) {
    val tint = if (granted) ObsidianPalette.CatBattery else ObsidianPalette.TextSecondary
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (granted) ObsidianPalette.CatBattery.copy(alpha = 0.10f)
                else ObsidianPalette.SubCard
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = if (granted) "$label ready" else "$label needed",
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = if (granted) ObsidianPalette.TextPrimary else ObsidianPalette.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HeroActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    gradientTop: Color,
    gradientBottom: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(gradientTop, gradientBottom)))
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accent,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneCloneBannerCard(
    onStartClone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = ObsidianPalette.CatApps
    val violet = ObsidianPalette.CatPro
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onStartClone),
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF1A1B3A), Color(0xFF14161D))
                    )
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhonelinkSetup,
                    contentDescription = "Phone Clone",
                    tint = violet,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Phone Clone",
                    color = ObsidianPalette.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Move apps, photos, videos, contacts & docs to a new phone",
                    color = ObsidianPalette.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2
                )
            }
            Surface(
                shape = CircleShape,
                color = accent,
                modifier = Modifier.height(34.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Text(
                        text = "Start Clone",
                        color = ObsidianPalette.Background,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickUtilityTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    color = ObsidianPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    color = ObsidianPalette.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun RecentTransfersCompactCard(
    recent: List<TransferHistoryEntity>,
    onViewAll: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RECENT TRANSFERS",
                    color = ObsidianPalette.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = "View All",
                    color = ObsidianPalette.CatTransfer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onViewAll)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            recent.forEachIndexed { idx, entry ->
                val isSend = entry.direction.contains("SEND", ignoreCase = true)
                val accent = if (isSend) ObsidianPalette.CatTransfer else ObsidianPalette.CatBattery
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSend) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        val verb = if (isSend) "Sent" else "Received"
                        val kind = if (entry.mode == "PHONE_CLONE") "phone clone" else "file(s)"
                        Text(
                            text = "$verb ${entry.fileCount} $kind",
                            color = ObsidianPalette.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                        Text(
                            text = "${entry.peerName} · ${formatBytes(entry.totalBytes)} · ${fmt.format(Date(entry.timestampMs))}",
                            color = ObsidianPalette.TextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (idx < recent.lastIndex) {
                    HorizontalDivider(color = ObsidianPalette.Border)
                }
            }
        }
    }
}

@Composable
private fun TransferHistoryDialog(
    recent: List<TransferHistoryEntity>,
    onDismiss: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianPalette.Surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.History, contentDescription = null, tint = ObsidianPalette.CatTransfer)
                Text("Transfer History", color = ObsidianPalette.TextPrimary)
            }
        },
        text = {
            if (recent.isEmpty()) {
                Text(
                    text = "No transfers completed yet. Send or receive files over Wi-Fi to see your history here.",
                    color = ObsidianPalette.TextSecondary,
                    fontSize = 13.sp
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recent.forEach { entry ->
                        val isSend = entry.direction.contains("SEND", ignoreCase = true)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isSend) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                contentDescription = null,
                                tint = if (isSend) ObsidianPalette.CatTransfer else ObsidianPalette.CatBattery,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "${if (isSend) "Sent" else "Received"} ${entry.fileCount} item(s) · ${formatBytes(entry.totalBytes)}",
                                    color = ObsidianPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${entry.peerName} · ${fmt.format(Date(entry.timestampMs))}",
                                    color = ObsidianPalette.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ObsidianPalette.CatTransfer,
                    contentColor = ObsidianPalette.Background
                )
            ) { Text("Close", fontWeight = FontWeight.Bold) }
        }
    )
}
