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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Icon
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
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    val t = droidHubTokens()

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
    var doctorError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(3200L)
            statusBanner = null
        }
    }

    // Idle countdown stops automatically when leaving screen or server stops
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

    val hasStorageAccess = remember(storagePermRevision) { PcLinkController.hasStorageAccess(context) }
    val missingLanPerms = remember(storagePermRevision) { LanServerRegistry.missingLanPermissions(context) }
    val batteryExempt = remember(storagePermRevision) { LanServerRegistry.isBatteryOptimizationExempt(context) }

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
        doctorError = null
        scope.launch {
            runCatching {
                LanServerRegistry.runConnectionDoctor(
                    context = context,
                    serviceId = LanServerRegistry.SERVICE_PC_LINK,
                    serviceLabel = "PC Link",
                    activePort = state.httpPort.takeIf { it > 0 },
                    selectedHostIp = lanStatus?.selectedIp?.ifBlank { state.hostIp }
                )
            }.onSuccess {
                doctorReport = it
            }.onFailure { err ->
                doctorError = err.localizedMessage ?: "Could not finish connection checks."
            }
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
            .background(t.background),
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
                DroidHubCard(
                    color = t.success.copy(alpha = t.iconBoxAlpha),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = statusBanner.orEmpty(),
                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = t.success
                    )
                }
            }
        }

        item(key = "hub_tabs") {
            DroidHubCard(contentPadding = PaddingValues(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WirelessHubTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { activeTab = tab }
                                .testTag(tab.tag),
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) t.heroCard else Color.Transparent
                        ) {
                            Column(
                                modifier = Modifier
                                    .heightIn(min = 52.dp)
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (selected) Color.White else t.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = tab.label,
                                    style = DroidHubType.caption.copy(
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) Color.White else t.textSecondary,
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
                colors = t,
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
                colors = t,
                state = state,
                activeIp = activeIp,
                effectiveFtpUrl = effectiveFtpUrl,
                onCopy = { label, value -> copyText(label, value) }
            )
            WirelessHubTab.CLIPBOARD -> clipboardHubItems(
                context = context,
                colors = t,
                state = state,
                onCopy = { label, value -> copyText(label, value) },
                onNotify = { statusBanner = it }
            )
            WirelessHubTab.DOCTOR -> doctorHubItems(
                context = context,
                colors = t,
                report = doctorReport,
                isRunning = doctorRunning,
                errorMsg = doctorError,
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
            Spacer(Modifier.height(20.dp))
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
    val t = droidHubTokens()
    val statusColor = if (state.isRunning) t.success else t.accent
    DroidHubCard(shape = DroidHubShapes.Hero) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DroidHubIconBox(
                icon = Icons.Rounded.Computer,
                tint = statusColor,
                size = 48.dp,
                iconSize = 24.dp,
                contentDescription = "PC Link"
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "PC Link & FTP Server",
                    style = DroidHubType.cardTitle.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    color = t.textPrimary
                )
                Text(
                    text = when {
                        state.isRunning -> "Running · Sharing ${state.rootLabel}"
                        state.isStarting -> "Starting server…"
                        else -> "Browse phone files from any PC over Wi-Fi."
                    },
                    style = DroidHubType.caption,
                    color = if (state.isRunning) t.success else t.textSecondary
                )
            }
            if (state.isRunning && state.idleTimeoutMinutes > 0 && state.idleRemainingSeconds > 0) {
                Surface(shape = CircleShape, color = t.cardSub) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, tint = t.warning, modifier = Modifier.size(13.dp))
                        Text(
                            PcLinkLogic.formatDurationShort(state.idleRemainingSeconds),
                            style = DroidHubType.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = t.warning
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!state.isRunning) {
                DroidHubPrimaryButton(
                    label = if (state.isStarting) "Starting…" else "Start PC Link",
                    icon = Icons.Rounded.PlayArrow,
                    loading = state.isStarting,
                    onClick = onStart,
                    modifier = Modifier.weight(1f).testTag("pclink_start_button")
                )
            } else {
                DroidHubPrimaryButton(
                    label = "Stop server",
                    icon = Icons.Rounded.Stop,
                    containerColor = t.error,
                    onClick = onStop,
                    modifier = Modifier.weight(1f).testTag("pclink_stop_button")
                )
            }

            DroidHubSecondaryButton(
                label = "Tile",
                icon = Icons.Rounded.AddToHomeScreen,
                onClick = onAddQuickTile,
                modifier = Modifier.testTag("pclink_add_tile_button")
            )
        }

        state.errorMessage?.let { msg ->
            Spacer(Modifier.height(8.dp))
            Text(text = msg, style = DroidHubType.caption, color = t.error)
        }
    }
}
