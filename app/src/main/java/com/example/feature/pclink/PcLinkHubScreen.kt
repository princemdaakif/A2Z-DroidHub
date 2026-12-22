package com.example.feature.pclink

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.network.ConnectionDoctorReport
import com.example.core.network.LanServerRegistry
import com.example.core.ui.DsSpace
import com.example.core.ui.DsType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal object PcLinkColors {
    val Bg = Color(0xFF0B0C10)
    val Card = Color(0xFF14161D)
    val Raised = Color(0xFF1C1F29)
    val Border = Color(0xFF252A3A)
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
    val Blue = Color(0xFF60A5FA)
    val Emerald = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Rose = Color(0xFFFB7185)
}

private enum class WirelessHubTab(val label: String, val icon: ImageVector, val tag: String) {
    PC_LINK("PC Link", Icons.Rounded.Computer, "hub_tab_pclink"),
    FTP("FTP", Icons.Rounded.FolderShared, "hub_tab_ftp"),
    CLIPBOARD("Clipboard", Icons.Rounded.ContentPaste, "hub_tab_clipboard"),
    DOCTOR("Doctor", Icons.Rounded.HealthAndSafety, "hub_tab_doctor")
}

@Composable
fun PcLinkScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        PcLinkController.ensureLoaded(context)
    }

    val state by PcLinkController.state.collectAsStateWithLifecycle()
    val lanStatuses by LanServerRegistry.toolStatuses.collectAsStateWithLifecycle()
    val networkSnapshot by LanServerRegistry.networkSnapshot.collectAsStateWithLifecycle()
    val requestLogs by LanServerRegistry.requestLogs.collectAsStateWithLifecycle()
    val lanStatus = lanStatuses[LanServerRegistry.SERVICE_PC_LINK]

    var activeTab by remember { mutableStateOf(WirelessHubTab.PC_LINK) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var storagePermRevision by remember { mutableIntStateOf(0) }
    var doctorReport by remember { mutableStateOf<ConnectionDoctorReport?>(null) }
    var doctorRunning by remember { mutableStateOf(false) }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(3200L)
            statusBanner = null
        }
    }

    // Keep idle countdown crisp on screen while running
    LaunchedEffect(state.isRunning, state.idleTimeoutMinutes) {
        while (state.isRunning && state.idleTimeoutMinutes > 0) {
            PcLinkController.tickIdleTimerAndCheckExpired()
            delay(1000L)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                storagePermRevision++
                PcLinkController.refreshInterfaces(context)
                PcLinkController.refreshPhoneClipboard(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { storagePermRevision++ }

    val lanPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        storagePermRevision++
        LanServerRegistry.refreshNetworkSnapshot(context)
    }

    val hasStorageAccess = remember(storagePermRevision) {
        PcLinkController.hasStorageAccess(context)
    }
    val missingLanPerms = remember(storagePermRevision) {
        LanServerRegistry.missingLanPermissions(context)
    }
    val batteryExempt = remember(storagePermRevision) {
        LanServerRegistry.isBatteryOptimizationExempt(context)
    }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        statusBanner = "$label copied"
    }

    fun requestStoragePerm() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val specific = PcLinkController.buildManageAllFilesIntent(context)
            val ok = runCatching { context.startActivity(specific); true }.getOrDefault(false)
            if (!ok) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        } else {
            legacyStorageLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    fun runDoctor() {
        if (doctorRunning) return
        doctorRunning = true
        scope.launch {
            doctorReport = runCatching {
                LanServerRegistry.runConnectionDoctor(
                    context = context,
                    serviceId = LanServerRegistry.SERVICE_PC_LINK,
                    serviceLabel = "PC Link",
                    activePort = state.httpPort.takeIf { it > 0 },
                    selectedHostIp = lanStatus?.selectedIp?.ifBlank { state.hostIp }
                )
            }.getOrNull()
            doctorRunning = false
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == WirelessHubTab.DOCTOR && doctorReport == null) {
            runDoctor()
        }
    }

    val activeIp = lanStatus?.selectedIp?.ifBlank { state.hostIp } ?: state.hostIp
    val effectiveFtpUrl = if (state.ftpEnabled && activeIp.isNotBlank()) {
        "ftp://$activeIp:${state.ftpPort}"
    } else state.ftpUrl

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(PcLinkColors.Bg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hub_hero") {
            WirelessHubHeroCard(
                state = state,
                onStart = {
                    if (missingLanPerms.isNotEmpty()) {
                        lanPermLauncher.launch(missingLanPerms.toTypedArray())
                    }
                    if (!hasStorageAccess && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                        requestStoragePerm()
                    }
                    PcLinkController.start(
                        context = context,
                        enableFtp = state.ftpEnabled,
                        enablePin = state.pinLockEnabled,
                        readOnly = state.readOnlyEnabled
                    )
                },
                onStop = { PcLinkController.stop(context) },
                onAddQuickTile = {
                    PcLinkQuickTileService.requestAddTileToQuickSettings(context) { msg ->
                        statusBanner = msg
                    }
                }
            )
        }

        item(key = "hub_banner") {
            AnimatedVisibility(visible = !statusBanner.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PcLinkColors.Emerald.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, PcLinkColors.Emerald.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusBanner.orEmpty(),
                        style = DsType.bodySmall,
                        color = PcLinkColors.Emerald,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }

        item(key = "hub_tabs") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = PcLinkColors.Card,
                border = BorderStroke(1.dp, PcLinkColors.Border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WirelessHubTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { activeTab = tab }
                                .testTag(tab.tag),
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) PcLinkColors.Blue.copy(alpha = 0.18f) else Color.Transparent,
                            border = if (selected) BorderStroke(1.dp, PcLinkColors.Blue.copy(alpha = 0.45f)) else null
                        ) {
                            Column(
                                modifier = Modifier
                                    .height(52.dp)
                                    .padding(horizontal = 4.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (selected) PcLinkColors.Blue else PcLinkColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = tab.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) PcLinkColors.Blue else PcLinkColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        when (activeTab) {
            WirelessHubTab.PC_LINK -> pcLinkOverviewItems(
                context = context,
                state = state,
                activeIp = activeIp,
                wifiSsid = networkSnapshot.wifiSsid,
                hasStorageAccess = hasStorageAccess,
                missingLanPerms = missingLanPerms,
                onRequestLanPerms = { lanPermLauncher.launch(missingLanPerms.toTypedArray()) },
                onRequestStoragePerm = { requestStoragePerm() },
                onCopy = { label, value -> copyText(label, value) },
                onNotify = { statusBanner = it }
            )
            WirelessHubTab.FTP -> ftpHubItems(
                context = context,
                state = state,
                activeIp = activeIp,
                effectiveFtpUrl = effectiveFtpUrl,
                onCopy = { label, value -> copyText(label, value) }
            )
            WirelessHubTab.CLIPBOARD -> clipboardHubItems(
                context = context,
                state = state,
                onCopy = { label, value -> copyText(label, value) },
                onNotify = { statusBanner = it }
            )
            WirelessHubTab.DOCTOR -> doctorHubItems(
                context = context,
                report = doctorReport,
                isRunning = doctorRunning,
                batteryExempt = batteryExempt,
                logs = requestLogs.filter { it.serviceId == LanServerRegistry.SERVICE_PC_LINK },
                onRunDoctor = { runDoctor() },
                onCopyLogs = {
                    val formatted = LanServerRegistry.formatLogsForClipboard(
                        requestLogs.filter { it.serviceId == LanServerRegistry.SERVICE_PC_LINK }
                    )
                    copyText("PC Link logs", formatted)
                },
                onClearLogs = {
                    LanServerRegistry.clearLogsForService(LanServerRegistry.SERVICE_PC_LINK)
                    statusBanner = "Request logs cleared"
                }
            )
        }

        item(key = "hub_bottom_spacer") {
            Spacer(Modifier.height(DsSpace.xl))
        }
    }
}

@Composable
private fun WirelessHubHeroCard(
    state: PcLinkState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onAddQuickTile: () -> Unit
) {
    val accent = if (state.isRunning) PcLinkColors.Emerald else PcLinkColors.Blue
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = PcLinkColors.Card,
        border = BorderStroke(1.dp, if (state.isRunning) accent.copy(alpha = 0.4f) else PcLinkColors.Border)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Computer,
                            contentDescription = "Wireless Utility Hub",
                            tint = accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Wireless Utility Hub",
                        style = DsType.titleLarge,
                        color = PcLinkColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (state.isRunning) PcLinkColors.Emerald else PcLinkColors.TextSecondary.copy(alpha = 0.5f))
                        )
                        Text(
                            text = when {
                                state.isRunning -> "Live · ${state.rootLabel}"
                                state.isStarting -> "Starting server…"
                                else -> "Ready · ${state.rootLabel}"
                            },
                            style = DsType.bodySmall,
                            color = if (state.isRunning) PcLinkColors.Emerald else PcLinkColors.TextSecondary
                        )
                    }
                }
                if (state.isRunning && state.idleTimeoutMinutes > 0 && state.idleRemainingSeconds > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = PcLinkColors.Raised,
                        border = BorderStroke(1.dp, PcLinkColors.Border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = PcLinkColors.Amber, modifier = Modifier.size(13.dp))
                            Text(
                                PcLinkLogic.formatDurationShort(state.idleRemainingSeconds),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PcLinkColors.Amber
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!state.isRunning) {
                    Button(
                        enabled = !state.isStarting,
                        onClick = onStart,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PcLinkColors.Blue,
                            contentColor = PcLinkColors.Bg
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pclink_start_button")
                    ) {
                        if (state.isStarting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PcLinkColors.Bg)
                            Spacer(Modifier.width(8.dp))
                            Text("Starting…", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Start PC Link", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PcLinkColors.Rose,
                            contentColor = PcLinkColors.Bg
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pclink_stop_button")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop Server", fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedButton(
                    onClick = onAddQuickTile,
                    border = BorderStroke(1.dp, PcLinkColors.Border),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("pclink_add_tile_button")
                ) {
                    Icon(
                        Icons.Rounded.AddToHomeScreen,
                        contentDescription = "Add Quick Settings Tile",
                        tint = PcLinkColors.Blue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Tile", color = PcLinkColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }

            state.errorMessage?.let { msg ->
                Text(
                    text = msg,
                    style = DsType.bodySmall,
                    color = PcLinkColors.Rose
                )
            }
        }
    }
}
