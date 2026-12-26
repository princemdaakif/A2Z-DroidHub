package com.example.feature.transfer

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.network.LanPermissionBanner
import com.example.core.network.LanServerControlCard
import com.example.core.network.LanServerRegistry
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubErrorState
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubProgressCard
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubToolHeaderCard
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.data.local.TransferLogDao
import com.example.data.local.TransferLogEntity
import com.example.feature.home.formatBytes
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SystemShareLaunchers {
    fun shareFilesViaSystemSheet(context: Context, files: List<File>, title: String = "Send via any app"): Boolean {
        if (files.isEmpty()) return false
        return runCatching {
            val uris = ArrayList<Uri>(files.size)
            for (f in files) {
                if (f.exists()) {
                    uris.add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
                }
            }
            if (uris.isEmpty()) return false
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = guessMime(files.first())
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun openQuickShareReceive(context: Context): String {
        val candidates = listOf(
            Intent().setComponent(ComponentName("com.google.android.gms", "com.google.android.gms.nearby.sharing.ReceiveSurfaceActivity")),
            Intent("com.google.android.gms.NEARBY_SHARING_SETTINGS"),
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        )
        for (intent in candidates) {
            val ok = runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return "Opened Quick Share / Nearby receive settings."
        }
        return "Could not launch Quick Share settings."
    }

    fun openEasyShareReceive(context: Context): String {
        val pkgs = listOf("com.vivo.easyshare", "com.coloros.oshare", "com.miui.mishare.connectivity")
        for (pkg in pkgs) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                val ok = runCatching {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                    true
                }.getOrDefault(false)
                if (ok) return "Opened Easy Share ($pkg)."
            }
        }
        runCatching {
            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        return "Easy Share app not installed — opened Wi-Fi settings instead."
    }

    fun openFileWithSystem(context: Context, file: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, guessMime(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    suspend fun installApkFileSession(context: Context, file: File): Result<String> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) {
            return@withContext Result.failure(IllegalArgumentException("APK file not found: ${file.name}"))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            withContext(Dispatchers.Main) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            return@withContext Result.failure(SecurityException("Allow 'Install unknown apps' for A2Z DroidHub first."))
        }
        com.example.feature.tools.apps.installApkOrBundleFile(context, file)
    }

    fun installApkFile(context: Context, file: File): Boolean {
        return com.example.feature.tools.apps.installApkFileBlockingSession(context, file).isSuccess
    }

    fun guessMime(file: File): String {
        val ext = file.extension.lowercase(Locale.US)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }
}

data class DiagnosticTickItem(
    val title: String,
    val passed: Boolean,
    val detail: String
)

data class LoopbackSpeedResult(
    val bytesTransferred: Long,
    val durationMs: Long,
    val mbPerSec: Double,
    val verifiedOk: Boolean
)

object TransferDiagnosticsEngine {
    fun runEightPointCheck(context: Context): List<DiagnosticTickItem> {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiOn = wm?.isWifiEnabled == true
        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btOn = runCatching { btMgr?.adapter?.isEnabled == true }.getOrDefault(false)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val locOn = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm?.isLocationEnabled == true else true
        }.getOrDefault(false)
        val nearbyPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
        val playOk = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)
        val hotspotCapable = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)
        val p2pCapable = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
        val has5Ghz = runCatching { wm?.is5GHzBandSupported == true }.getOrDefault(false)

        return listOf(
            DiagnosticTickItem("Wi-Fi radio", wifiOn, if (wifiOn) "Enabled" else "Turn on Wi-Fi for fast transfers"),
            DiagnosticTickItem("Bluetooth radio", btOn, if (btOn) "Enabled" else "Turn on Bluetooth for nearby discovery"),
            DiagnosticTickItem("Location services", locOn, if (locOn) "Enabled" else "Needed on Android 12 and older"),
            DiagnosticTickItem("Nearby permission", nearbyPerm, if (nearbyPerm) "Granted" else "Grant Nearby Wi-Fi or Location"),
            DiagnosticTickItem("Google Play services", playOk, if (playOk) "Available" else "Not found — Wi-Fi & browser modes still work"),
            DiagnosticTickItem("Local hotspot support", hotspotCapable, if (hotspotCapable) "Supported" else "Not reported"),
            DiagnosticTickItem("Wi-Fi Direct", p2pCapable, if (p2pCapable) "Supported" else "Not supported"),
            DiagnosticTickItem("5 GHz Wi-Fi band", has5Ghz, if (has5Ghz) "Supported (faster speeds)" else "2.4 GHz only")
        )
    }

    suspend fun runFiveMbEncryptedLoopbackTest(): LoopbackSpeedResult = withContext(Dispatchers.IO) {
        val totalBytes = 5L * 1024L * 1024L
        val chunkSize = 256 * 1024
        val key = TransferCrypto.generateAes256Key()
        val sampleChunk = ByteArray(chunkSize) { idx -> (idx * 31).toByte() }
        val server = ServerSocket(0)
        try {
            val port = server.localPort
            val startNs = System.nanoTime()

            val receiverJob = async {
                server.soTimeout = 10_000
                server.accept().use { sock ->
                    val dis = DataInputStream(sock.getInputStream())
                    var got = 0L
                    while (got < totalBytes) {
                        val plain = TransferCrypto.readEncryptedFrame(dis, key)
                        got += plain.size
                    }
                    got == totalBytes
                }
            }

            val senderJob = async {
                Socket("127.0.0.1", port).use { sock ->
                    val dos = DataOutputStream(sock.getOutputStream())
                    var sent = 0L
                    while (sent < totalBytes) {
                        val toSend = minOf(chunkSize.toLong(), totalBytes - sent).toInt()
                        TransferCrypto.writeEncryptedFrame(dos, sampleChunk, toSend, key)
                        sent += toSend
                    }
                    dos.flush()
                }
            }

            senderJob.await()
            val ok = receiverJob.await()
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val mbPerSec = (totalBytes / (1024.0 * 1024.0)) / (elapsedMs / 1000.0)
            LoopbackSpeedResult(totalBytes, elapsedMs, mbPerSec, ok)
        } finally {
            runCatching { server.close() }
        }
    }
}

@Composable
fun WebReceiveSubScreen(
    localWifiIp: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val lifecycleOwner = LocalLifecycleOwner.current
    val serverState by WebReceiveServerController.state.collectAsStateWithLifecycle()
    val netSnap by LanServerRegistry.networkSnapshot.collectAsStateWithLifecycle()
    var maxMb by remember { mutableIntStateOf(1024) }
    var statusError by remember { mutableStateOf<String?>(null) }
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

    val effectiveIp = netSnap.preferred?.ipAddress ?: localWifiIp

    LazyColumn(
        modifier = modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (missingPerms.isNotEmpty()) {
            item(key = "web_perms") {
                LanPermissionBanner(
                    missingPermissions = missingPerms,
                    onRequestPermissions = { permLauncher.launch(missingPerms.toTypedArray()) }
                )
            }
        }

        item(key = "web_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.Language,
                title = "Receive from browser",
                description = "Let any iPhone, PC, or Mac send files to this phone over Wi-Fi.",
                accent = t.accent,
                primaryButtonLabel = if (serverState.isRunning) "Stop server" else "Start browser receive",
                primaryButtonIcon = if (serverState.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                primaryButtonColor = if (serverState.isRunning) t.error else t.heroCard,
                primaryButtonTestTag = if (serverState.isRunning) "web_receive_stop_btn" else "web_receive_start_btn",
                onPrimaryClick = {
                    if (serverState.isRunning) {
                        WebReceiveServerController.stop(context)
                    } else {
                        if (missingPerms.isNotEmpty()) {
                            permLauncher.launch(missingPerms.toTypedArray())
                        }
                        if (effectiveIp.isBlank()) {
                            statusError = "Connect to Wi-Fi or turn on Hotspot first."
                        } else {
                            statusError = null
                            val saveDir = File(
                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                "DroidHub_Received"
                            )
                            WebReceiveServerController.start(context, effectiveIp, saveDir, maxMb)
                                .onFailure { statusError = it.message ?: "Could not start server." }
                        }
                    }
                }
            ) {
                Text("Max upload size", style = DroidHubType.sectionLabel, color = t.textSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(256, 1024, 4096).forEach { mb ->
                        DroidHubChip(
                            label = if (mb >= 1024) "${mb / 1024} GB" else "$mb MB",
                            selected = maxMb == mb,
                            enabled = !serverState.isRunning,
                            onClick = { maxMb = mb }
                        )
                    }
                }
            }
        }

        statusError?.let { err ->
            item(key = "web_error") {
                DroidHubErrorState(
                    title = "Cannot start browser receive",
                    message = err,
                    onRetry = {
                        LanServerRegistry.refreshNetworkSnapshot(context)
                        statusError = null
                    }
                )
            }
        }

        if (serverState.isRunning) {
            item(key = "web_control_card") {
                LanServerControlCard(
                    serviceId = LanServerRegistry.SERVICE_WEB_RECEIVE,
                    serviceLabel = "Receive from any device",
                    activePort = serverState.port,
                    qrGenerator = { url -> TransferCrypto.generateQrBitmap(url, 480) },
                    onNotify = { statusError = it }
                )
            }

            item(key = "web_pin_card") {
                DroidHubCard {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("4-digit PIN", style = DroidHubType.caption, color = t.textSecondary)
                        Text(
                            text = serverState.pin4,
                            style = DroidHubType.pageTitle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                            color = t.accent
                        )
                        if (serverState.receivedCount > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Received ${serverState.receivedCount} file(s) · Latest: ${serverState.lastReceivedFileName}",
                                style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium),
                                color = t.success
                            )
                        }
                    }
                }
            }
        }
    }

    serverState.pendingApproval?.let { req ->
        DroidHubDialog(
            title = "Approve upload?",
            onDismissRequest = { WebReceiveServerController.respondToApproval(false) },
            confirmLabel = "Allow",
            onConfirm = { WebReceiveServerController.respondToApproval(true) },
            dismissLabel = "Decline",
            onDismissButton = { WebReceiveServerController.respondToApproval(false) }
        ) {
            Text(
                text = "Device ${req.remoteIp} wants to send \"${req.fileName}\" (${formatBytes(req.sizeBytes)}).",
                style = DroidHubType.body,
                color = t.textSecondary
            )
        }
    }
}

@Composable
fun ReceivedFromOtherAppsSubScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var busyPath by remember { mutableStateOf<String?>(null) }

    fun reload() {
        isLoading = true
        errorMsg = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    val dirs = listOf(
                        File(downloads, "DroidHub_Received"),
                        File(downloads, "Quick Share"),
                        downloads
                    )
                    dirs.flatMap { d ->
                        d.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }.orEmpty()
                    }
                        .distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
                        .sortedByDescending { it.lastModified() }
                        .take(50)
                }
            }.onSuccess {
                files = it
            }.onFailure {
                errorMsg = it.localizedMessage ?: "Could not read your Downloads folder."
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "received_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.FolderOpen,
                title = "Received files (${files.size})",
                description = "Files saved from Quick Share, browser uploads, and nearby transfers.",
                accent = t.success,
                primaryButtonLabel = "Refresh list",
                primaryButtonIcon = Icons.Rounded.Refresh,
                primaryButtonLoading = isLoading,
                onPrimaryClick = { reload() }
            )
        }

        feedback?.let { msg ->
            item(key = "received_feedback") {
                DroidHubCard(contentPadding = PaddingValues(12.dp)) {
                    Text(msg, style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium), color = t.accent)
                }
            }
        }

        when {
            isLoading && files.isEmpty() -> item(key = "received_loading") {
                DroidHubProgressCard(
                    title = "Loading saved files…",
                    subtitle = "Scanning Downloads and Quick Share folders off the main thread."
                )
            }
            errorMsg != null -> item(key = "received_error") {
                DroidHubErrorState(
                    message = errorMsg.orEmpty(),
                    onRetry = { reload() }
                )
            }
            files.isEmpty() -> item(key = "received_empty") {
                DroidHubEmptyState(
                    icon = Icons.Rounded.FolderOpen,
                    title = "No received files yet",
                    description = "Files received via Quick Share, Browser mode, or another app appear here.",
                    actionLabel = "Refresh",
                    onAction = { reload() }
                )
            }
            else -> items(files, key = { it.absolutePath }) { file ->
                val isBusy = busyPath == file.absolutePath
                DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = file.name,
                        style = DroidHubType.itemTitle,
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatBytes(file.length())} · ${file.parentFile?.name.orEmpty()}",
                        style = DroidHubType.caption,
                        color = t.textSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DroidHubSecondaryButton(
                            label = "Open",
                            icon = Icons.Rounded.OpenInNew,
                            onClick = {
                                if (!SystemShareLaunchers.openFileWithSystem(context, file)) {
                                    feedback = "No app found to open ${file.name}"
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DroidHubSecondaryButton(
                            label = if (isBusy) "Moving…" else "Move",
                            icon = Icons.Rounded.DriveFileMove,
                            enabled = !isBusy,
                            onClick = {
                                busyPath = file.absolutePath
                                scope.launch {
                                    val movedOk = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val destDir = File(
                                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                                                "DroidHub_Organized"
                                            ).apply { mkdirs() }
                                            val dest = TransferNetworkUtils.makeUniqueFile(destDir, file.name)
                                            file.copyTo(dest, overwrite = true)
                                            file.delete()
                                            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null, null)
                                            true
                                        }.getOrDefault(false)
                                    }
                                    busyPath = null
                                    feedback = if (movedOk) {
                                        "Moved ${file.name} to Documents/DroidHub_Organized"
                                    } else {
                                        "Could not move ${file.name}. Android may restrict access to this folder."
                                    }
                                    reload()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (file.extension.equals("apk", ignoreCase = true)) {
                        Spacer(Modifier.height(8.dp))
                        DroidHubPrimaryButton(
                            label = "Install APK",
                            icon = Icons.Rounded.InstallMobile,
                            onClick = {
                                scope.launch {
                                    val res = SystemShareLaunchers.installApkFileSession(context, file)
                                    feedback = res.getOrElse { "Install failed: ${it.message ?: it.javaClass.simpleName}" }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TransferDiagnosticsSubScreen(
    transferLogDao: TransferLogDao,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    val logs by transferLogDao.observeRecent(150).collectAsStateWithLifecycle(initialValue = emptyList())

    var ticks by remember { mutableStateOf<List<DiagnosticTickItem>>(emptyList()) }
    var loadingChecks by remember { mutableStateOf(true) }
    var checkError by remember { mutableStateOf<String?>(null) }

    var speedResult by remember { mutableStateOf<LoopbackSpeedResult?>(null) }
    var runningSpeed by remember { mutableStateOf(false) }
    var speedError by remember { mutableStateOf<String?>(null) }
    var copiedNotice by remember { mutableStateOf(false) }

    fun runChecks() {
        loadingChecks = true
        checkError = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { TransferDiagnosticsEngine.runEightPointCheck(context) }
            }.onSuccess {
                ticks = it
            }.onFailure {
                checkError = it.localizedMessage ?: "Could not check device readiness."
            }
            loadingChecks = false
        }
    }

    fun runSpeedTest() {
        if (runningSpeed) return
        runningSpeed = true
        speedError = null
        scope.launch {
            runCatching {
                TransferDiagnosticsEngine.runFiveMbEncryptedLoopbackTest()
            }.onSuccess { res ->
                speedResult = res
                runCatching {
                    transferLogDao.insert(
                        TransferLogEntity(
                            state = if (res.verifiedOk) "Done" else "Failed",
                            transport = "DIAGNOSTIC",
                            message = String.format(
                                Locale.US,
                                "5 MB AES-256 test: %.1f MB/s (%d ms)",
                                res.mbPerSec,
                                res.durationMs
                            )
                        )
                    )
                }
            }.onFailure { err ->
                speedError = err.localizedMessage ?: "Loopback speed test failed."
            }
            runningSpeed = false
        }
    }

    LaunchedEffect(Unit) { runChecks() }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "diag_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.NetworkCheck,
                title = "Transfer diagnostics",
                description = "Check Wi-Fi, Bluetooth, permissions, and encrypted transfer speed.",
                accent = t.accent,
                primaryButtonLabel = if (runningSpeed) "Testing speed…" else "Run 5 MB speed test",
                primaryButtonIcon = Icons.Rounded.Speed,
                primaryButtonLoading = runningSpeed,
                primaryButtonTestTag = "run_5mb_speed_test_btn",
                onPrimaryClick = { runSpeedTest() }
            )
        }

        if (speedError != null) {
            item(key = "diag_speed_err") {
                DroidHubErrorState(
                    title = "Speed test failed",
                    message = speedError.orEmpty(),
                    onRetry = { runSpeedTest() }
                )
            }
        } else {
            speedResult?.let { r ->
                item(key = "diag_speed_result") {
                    DroidHubCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DroidHubIconBox(
                                icon = if (r.verifiedOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                tint = if (r.verifiedOk) t.success else t.error
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = String.format(Locale.US, "%.1f MB/s · %d ms", r.mbPerSec, r.durationMs),
                                    style = DroidHubType.cardTitle,
                                    color = t.textPrimary
                                )
                                Text(
                                    text = if (r.verifiedOk) "Encrypted 5 MB loopback verified OK" else "Verification mismatch",
                                    style = DroidHubType.caption,
                                    color = if (r.verifiedOk) t.success else t.error
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "diag_checks") {
            when {
                loadingChecks && ticks.isEmpty() -> DroidHubProgressCard(
                    title = "Checking device readiness…",
                    subtitle = "Inspecting Wi-Fi, Bluetooth, location, and Play services."
                )
                checkError != null -> DroidHubErrorState(
                    message = checkError.orEmpty(),
                    onRetry = { runChecks() }
                )
                else -> DroidHubCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Readiness checks (${ticks.count { it.passed }}/${ticks.size})",
                            style = DroidHubType.cardTitle,
                            color = t.textPrimary
                        )
                        IconButton(onClick = { runChecks() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Re-check", tint = t.accent)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    ticks.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (item.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (item.passed) t.success else t.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp), color = t.textPrimary)
                                Text(item.detail, style = DroidHubType.caption, color = t.textSecondary)
                            }
                        }
                        if (idx < ticks.lastIndex) HorizontalDivider(color = t.divider)
                    }
                }
            }
        }

        item(key = "diag_log_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Transfer log (${logs.size})",
                    style = DroidHubType.sectionLabel,
                    color = t.textSecondary,
                    modifier = Modifier.padding(start = 4.dp)
                )
                Row {
                    IconButton(
                        onClick = {
                            val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                            val text = logs.joinToString("\n") { l ->
                                "[${fmt.format(Date(l.timestampMs))}] ${l.state}/${l.transport} ${l.errorCode}: ${l.message}"
                            }
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Transfer Log", text))
                            copiedNotice = true
                        },
                        modifier = Modifier.size(48.dp).testTag("copy_transfer_log_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy transfer log", tint = t.accent)
                    }
                    IconButton(
                        onClick = { scope.launch { transferLogDao.clearAll() } },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear transfer log", tint = t.textSecondary)
                    }
                }
            }
            if (copiedNotice) {
                Text(
                    text = "Transfer log copied to clipboard.",
                    style = DroidHubType.caption,
                    color = t.success,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }

        if (logs.isEmpty()) {
            item(key = "diag_log_empty") {
                DroidHubEmptyState(
                    icon = Icons.Rounded.NetworkCheck,
                    title = "No logs yet",
                    description = "Run a speed test or send files to record transfer diagnostics here."
                )
            }
        } else {
            items(logs, key = { it.id }) { log ->
                DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = "${log.state} · ${log.transport}" + if (log.errorCode.isNotBlank()) " (${log.errorCode})" else "",
                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = if (log.state == "Failed") t.error else t.accent
                    )
                    Text(log.message, style = DroidHubType.caption, color = t.textPrimary)
                }
            }
        }
    }
}

@Composable
fun SaveIncomingSharedScreen(
    stagedFiles: List<TransferItemDescriptor>,
    onSaveToDownloads: () -> Unit,
    onSendToNearby: () -> Unit,
    onShareViaOtherApp: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    var installStatuses by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "incoming_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.FolderOpen,
                title = "Save received file${if (stagedFiles.size == 1) "" else "s"}",
                description = "${stagedFiles.size} item(s) shared into DroidHub. Save to Downloads or forward.",
                accent = t.accent,
                primaryButtonLabel = "Save to Downloads",
                primaryButtonIcon = Icons.Rounded.Save,
                primaryButtonTestTag = "save_shared_to_downloads_btn",
                onPrimaryClick = onSaveToDownloads
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DroidHubSecondaryButton(
                        label = "DroidHub Send",
                        icon = Icons.Rounded.Send,
                        onClick = onSendToNearby,
                        modifier = Modifier.weight(1f).testTag("forward_shared_nearby_btn")
                    )
                    DroidHubSecondaryButton(
                        label = "Any app",
                        onClick = onShareViaOtherApp,
                        modifier = Modifier.weight(1f).testTag("forward_shared_system_btn")
                    )
                }
            }
        }

        items(stagedFiles, key = { it.file.absolutePath }) { item ->
            DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.file.name,
                            style = DroidHubType.itemTitle,
                            color = t.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatBytes(item.sizeBytes),
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                        installStatuses[item.file.absolutePath]?.let { msg ->
                            Text(msg, style = DroidHubType.caption, color = t.error)
                        }
                    }
                    if (item.file.extension.equals("apk", ignoreCase = true)) {
                        DroidHubSecondaryButton(
                            label = "Install",
                            onClick = {
                                scope.launch {
                                    val res = SystemShareLaunchers.installApkFileSession(context, item.file)
                                    installStatuses = installStatuses + (
                                        item.file.absolutePath to res.getOrElse { "Install failed: ${it.message ?: it.javaClass.simpleName}" }
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }

        item(key = "incoming_done") {
            DroidHubSecondaryButton(
                label = "Back to Transfer Home",
                onClick = onDone,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
