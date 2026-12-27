package com.example.feature.transfer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubSetupBanner
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubTopBar
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.data.local.TransferHistoryEntity
import com.example.feature.home.formatBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Transfer & Phone Clone Hub using the unified A2Z DroidHub Light/Dark design system.
 */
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
    val t = droidHubTokens()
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
        containerColor = t.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            DroidHubTopBar(
                title = "Transfer and Share",
                subtitle = state.friendlyName + if (state.localWifiIp.isNotBlank()) " · ${state.localWifiIp}" else " · Tap to rename",
                onBack = onBack,
                backTestTag = "transfer_hub_back_btn",
                onSubtitleClick = {
                    renameInput = state.friendlyName
                    showRenameDialog = true
                },
                subtitleTestTag = "transfer_hub_device_pill",
                actions = {
                    IconButton(
                        onClick = { showHistoryDialog = true },
                        modifier = Modifier.size(48.dp).testTag("transfer_hub_history_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Transfer history",
                            tint = t.textPrimary
                        )
                    }
                    IconButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.size(48.dp).testTag("transfer_hub_diagnostics_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NetworkCheck,
                            contentDescription = "Transfer diagnostics",
                            tint = t.accent
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
                .testTag("transfer_hub_scroll"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Brief intro header + one clear main button
            item(key = "hub_intro") {
                Surface(
                    shape = DroidHubShapes.Hero,
                    color = t.heroCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Share files offline",
                            style = DroidHubType.cardTitle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                            color = t.heroText
                        )
                        Text(
                            text = "Send photos, apps, and folders over Wi-Fi with no mobile data or account.",
                            style = DroidHubType.caption,
                            color = t.heroText.copy(alpha = 0.85f)
                        )
                        Surface(
                            shape = CircleShape,
                            color = Color.White,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onOpenSend)
                                .testTag("transfer_hub_send_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    tint = t.heroCard,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Send files now",
                                    style = DroidHubType.button,
                                    color = t.heroCard
                                )
                            }
                        }
                    }
                }
            }

            if (!readiness.nearbyReady) {
                item(key = "permission_strip") {
                    DroidHubSetupBanner(
                        title = "Allow nearby scan",
                        description = "Needed so phones find each other automatically without a PIN.",
                        actionLabel = "Allow",
                        onAction = { permLauncher.launch(readiness.missingPermissions.toTypedArray()) },
                        icon = Icons.Rounded.Radar,
                        accent = t.accent,
                        actionTestTag = "transfer_hub_grant_perms_btn",
                        modifier = Modifier.testTag("transfer_hub_perm_strip")
                    )
                }
            }

            // Receive & Phone Clone cards
            item(key = "hero_receive_clone") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HubActionTile(
                        title = "Receive",
                        subtitle = "Wait for nearby files",
                        icon = Icons.Rounded.Radar,
                        tint = t.success,
                        onClick = onOpenReceive,
                        modifier = Modifier.weight(1f).testTag("transfer_hub_receive_btn")
                    )
                    HubActionTile(
                        title = "Phone Clone",
                        subtitle = "Move old phone data",
                        icon = Icons.Rounded.PhonelinkSetup,
                        tint = if (t.isDark) Color(0xFF9198FF) else Color(0xFF5B4BDB),
                        onClick = onOpenPhoneClone,
                        modifier = Modifier.weight(1f).testTag("transfer_hub_phone_clone_btn")
                    )
                }
            }

            state.resumableCheckpoint?.let { cp ->
                item(key = "resumable_clone") {
                    DroidHubCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DroidHubIconBox(
                                icon = Icons.Rounded.PhonelinkSetup,
                                tint = t.accent,
                                size = 42.dp,
                                iconSize = 20.dp
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Resume Phone Clone (${cp.completedFiles}/${cp.totalFiles})",
                                    style = DroidHubType.itemTitle,
                                    color = t.textPrimary
                                )
                                Text(
                                    text = "Continue with ${cp.peerName}",
                                    style = DroidHubType.caption,
                                    color = t.textSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        DroidHubPrimaryButton(
                            label = "Resume clone",
                            onClick = onOpenPhoneClone,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item(key = "quick_utilities_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "More transfer tools",
                        style = DroidHubType.sectionLabel,
                        color = t.textSecondary,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickUtilityTile(
                            title = "PC Link",
                            subtitle = "Browser & FTP",
                            icon = Icons.Rounded.Computer,
                            tint = if (t.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7),
                            onClick = onOpenPcLink,
                            modifier = Modifier.weight(1f).testTag("transfer_hub_pc_link_btn")
                        )
                        QuickUtilityTile(
                            title = "APK Share",
                            subtitle = "QR & Link",
                            icon = Icons.Rounded.QrCode2,
                            tint = if (t.isDark) Color(0xFF9198FF) else Color(0xFF5B4BDB),
                            onClick = onOpenApkShare,
                            modifier = Modifier.weight(1f).testTag("transfer_hub_apk_share_btn")
                        )
                        QuickUtilityTile(
                            title = "Received",
                            subtitle = "Saved files",
                            icon = Icons.Rounded.FolderOpen,
                            tint = t.success,
                            onClick = onOpenReceivedFiles,
                            modifier = Modifier.weight(1f).testTag("transfer_hub_received_btn")
                        )
                    }
                }
            }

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
        DroidHubDialog(
            title = "Device name",
            onDismissRequest = { showRenameDialog = false },
            confirmLabel = "Save",
            onConfirm = {
                viewModel.updateFriendlyName(renameInput)
                showRenameDialog = false
            },
            dismissLabel = "Cancel"
        ) {
            Text(
                text = "Other phones see this name while scanning nearby.",
                style = DroidHubType.caption,
                color = t.textSecondary
            )
            OutlinedTextField(
                value = renameInput,
                onValueChange = { renameInput = it },
                singleLine = true,
                label = { Text("Device name") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showHistoryDialog) {
        TransferHistoryDialog(
            recent = recent,
            onDismiss = { showHistoryDialog = false }
        )
    }
}

private data class HubPermissionStatus(
    val nearbyReady: Boolean,
    val missingPermissions: List<String>
)

private fun evaluateHubPermissions(context: Context): HubPermissionStatus {
    fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    val missing = mutableListOf<String>()

    val nearbyWifiOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        has(Manifest.permission.NEARBY_WIFI_DEVICES).also {
            if (!it) missing += Manifest.permission.NEARBY_WIFI_DEVICES
        }
    } else {
        has(Manifest.permission.ACCESS_FINE_LOCATION).also {
            if (!it) missing += Manifest.permission.ACCESS_FINE_LOCATION
        }
    }

    val bluetoothOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val scan = has(Manifest.permission.BLUETOOTH_SCAN).also { if (!it) missing += Manifest.permission.BLUETOOTH_SCAN }
        val adv = has(Manifest.permission.BLUETOOTH_ADVERTISE).also { if (!it) missing += Manifest.permission.BLUETOOTH_ADVERTISE }
        val conn = has(Manifest.permission.BLUETOOTH_CONNECT).also { if (!it) missing += Manifest.permission.BLUETOOTH_CONNECT }
        scan && adv && conn
    } else {
        true
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !has(Manifest.permission.POST_NOTIFICATIONS)) {
        missing += Manifest.permission.POST_NOTIFICATIONS
    }

    return HubPermissionStatus(
        nearbyReady = nearbyWifiOk && bluetoothOk,
        missingPermissions = missing.distinct()
    )
}

@Composable
private fun HubActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    DroidHubCard(
        modifier = modifier.heightIn(min = 128.dp),
        onClick = onClick,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            DroidHubIconBox(icon = icon, tint = tint, size = 46.dp, iconSize = 24.dp, contentDescription = title)
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = t.textMuted, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(text = title, style = DroidHubType.cardTitle, color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text = subtitle, style = DroidHubType.caption, color = t.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickUtilityTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    DroidHubCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DroidHubIconBox(icon = icon, tint = tint, size = 44.dp, iconSize = 22.dp, contentDescription = title)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    style = DroidHubType.itemTitle.copy(fontSize = 13.sp),
                    color = t.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = DroidHubType.caption.copy(fontSize = 11.sp),
                    color = t.textSecondary,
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
    val t = droidHubTokens()
    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    DroidHubCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Recent transfers",
                style = DroidHubType.sectionLabel,
                color = t.textSecondary
            )
            TextButton(
                onClick = onViewAll,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = "View all",
                    style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = t.accent
                )
            }
        }
        recent.forEachIndexed { idx, entry ->
            val isSend = entry.direction.contains("SEND", ignoreCase = true)
            val tint = if (isSend) t.accent else t.success
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DroidHubIconBox(
                    icon = if (isSend) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                    tint = tint,
                    size = 38.dp,
                    iconSize = 18.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val verb = if (isSend) "Sent" else "Received"
                    val kind = if (entry.mode == "PHONE_CLONE") "phone clone" else "file(s)"
                    Text(
                        text = "$verb ${entry.fileCount} $kind",
                        style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp),
                        color = t.textPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "${entry.peerName} · ${formatBytes(entry.totalBytes)} · ${fmt.format(Date(entry.timestampMs))}",
                        style = DroidHubType.caption,
                        color = t.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (idx < recent.lastIndex) {
                HorizontalDivider(color = t.divider)
            }
        }
    }
}

@Composable
private fun TransferHistoryDialog(
    recent: List<TransferHistoryEntity>,
    onDismiss: () -> Unit
) {
    val t = droidHubTokens()
    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    DroidHubDialog(
        title = "Transfer history",
        icon = Icons.Rounded.History,
        iconTint = t.accent,
        onDismissRequest = onDismiss,
        confirmLabel = "Close"
    ) {
        if (recent.isEmpty()) {
            Text(
                text = "No transfers yet. Send or receive files over Wi-Fi to see your history here.",
                style = DroidHubType.body,
                color = t.textSecondary
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(recent, key = { it.id }) { entry ->
                    val isSend = entry.direction.contains("SEND", ignoreCase = true)
                    val tint = if (isSend) t.accent else t.success
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DroidHubIconBox(
                            icon = if (isSend) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                            tint = tint,
                            size = 36.dp,
                            iconSize = 18.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${if (isSend) "Sent" else "Received"} ${entry.fileCount} item(s) · ${formatBytes(entry.totalBytes)}",
                                style = DroidHubType.itemTitle.copy(fontSize = 13.sp),
                                color = t.textPrimary
                            )
                            Text(
                                text = "${entry.peerName} · ${fmt.format(Date(entry.timestampMs))}",
                                style = DroidHubType.caption,
                                color = t.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
