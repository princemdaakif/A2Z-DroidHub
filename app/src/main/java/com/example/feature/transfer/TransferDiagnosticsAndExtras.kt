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
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm?.isLocationEnabled == true
            else true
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
            DiagnosticTickItem("Wi-Fi Radio", wifiOn, if (wifiOn) "Enabled" else "Turn Wi-Fi on for fast transfers"),
            DiagnosticTickItem("Bluetooth Radio", btOn, if (btOn) "Enabled" else "Enable for Nearby discovery"),
            DiagnosticTickItem("Location Services", locOn, if (locOn) "Enabled" else "Required on Android 12 and below"),
            DiagnosticTickItem("Nearby Permission", nearbyPerm, if (nearbyPerm) "Granted" else "Grant Nearby Wi-Fi / Location"),
            DiagnosticTickItem("Google Play Services", playOk, if (playOk) "Available" else "Unavailable — Web/Wi-Fi Direct mode ready"),
            DiagnosticTickItem("Local Hotspot Support", hotspotCapable, if (hotspotCapable) "Supported" else "Not reported"),
            DiagnosticTickItem("Wi-Fi Direct (P2P)", p2pCapable, if (p2pCapable) "Supported" else "Not supported"),
            DiagnosticTickItem("5 GHz Wi-Fi Band", has5Ghz, if (has5Ghz) "Supported (High Speed)" else "2.4 GHz only")
        )
    }

    suspend fun runFiveMbEncryptedLoopbackTest(): LoopbackSpeedResult = withContext(Dispatchers.IO) {
        val totalBytes = 5L * 1024L * 1024L
        val chunkSize = 256 * 1024
        val key = TransferCrypto.generateAes256Key()
        val sampleChunk = ByteArray(chunkSize) { idx -> (idx * 31).toByte() }
        val server = ServerSocket(0)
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
        runCatching { server.close() }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val mbPerSec = (totalBytes / (1024.0 * 1024.0)) / (elapsedMs / 1000.0)
        LoopbackSpeedResult(totalBytes, elapsedMs, mbPerSec, ok)
    }
}

@Composable
fun WebReceiveSubScreen(
    localWifiIp: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val serverState by WebReceiveServerController.state.collectAsStateWithLifecycle()
    val netSnap by com.example.core.network.LanServerRegistry.networkSnapshot.collectAsStateWithLifecycle()
    var maxMb by remember { mutableIntStateOf(1024) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var permRev by remember { mutableIntStateOf(0) }

    val missingPerms = remember(permRev) {
        com.example.core.network.LanServerRegistry.missingLanPermissions(context)
    }
    val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permRev++
        com.example.core.network.LanServerRegistry.refreshNetworkSnapshot(context)
    }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                permRev++
                com.example.core.network.LanServerRegistry.refreshNetworkSnapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val effectiveIp = netSnap.preferred?.ipAddress ?: localWifiIp

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        if (missingPerms.isNotEmpty()) {
            item {
                com.example.core.network.LanPermissionBanner(
                    missingPermissions = missingPerms,
                    onRequestPermissions = { permLauncher.launch(missingPerms.toTypedArray()) }
                )
            }
        }

        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Receive from any device (Browser Mode)", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Send files from any iPhone, PC, Mac, or Android browser over local Wi-Fi — no app needed on the sender.",
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(DsSpace.sm))
                Text("Max upload size limit:", style = DsType.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(256, 1024, 4096).forEach { mb ->
                        FilterChip(
                            selected = maxMb == mb,
                            onClick = { maxMb = mb },
                            label = { Text(if (mb >= 1024) "${mb / 1024} GB" else "$mb MB") }
                        )
                    }
                }
                Spacer(Modifier.height(DsSpace.sm))
                if (!serverState.isRunning) {
                    Button(
                        onClick = {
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
                                    .onFailure { statusError = it.message }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("web_receive_start_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Start Web Receive Server")
                    }
                } else {
                    Button(
                        onClick = { WebReceiveServerController.stop(context) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().testTag("web_receive_stop_btn")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Stop Server")
                    }
                }
                statusError?.let {
                    Spacer(Modifier.height(DsSpace.xs))
                    Text(it, style = DsType.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        if (serverState.isRunning) {
            item {
                com.example.core.network.LanServerControlCard(
                    serviceId = com.example.core.network.LanServerRegistry.SERVICE_WEB_RECEIVE,
                    serviceLabel = "Receive from any device",
                    activePort = serverState.port,
                    qrGenerator = { url -> TransferCrypto.generateQrBitmap(url, 480) },
                    onNotify = { statusError = it }
                )
            }

            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "4-Digit PIN: ${serverState.pin4}",
                            style = DsType.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (serverState.receivedCount > 0) {
                            Spacer(Modifier.height(DsSpace.xs))
                            Text(
                                "Received ${serverState.receivedCount} file(s) · Latest: ${serverState.lastReceivedFileName}",
                                style = DsType.bodySmall,
                                color = Color(0xFF1E8E3E)
                            )
                        }
                    }
                }
            }
        }
    }

    serverState.pendingApproval?.let { req ->
        AlertDialog(
            onDismissRequest = { WebReceiveServerController.respondToApproval(false) },
            title = { Text("Approve incoming browser upload?") },
            text = {
                Text(
                    "Device ${req.remoteIp} wants to send \"${req.fileName}\" (${formatBytes(req.sizeBytes)})."
                )
            },
            confirmButton = {
                Button(onClick = { WebReceiveServerController.respondToApproval(true) }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { WebReceiveServerController.respondToApproval(false) }) { Text("Decline") }
            }
        )
    }
}

@Composable
fun ReceivedFromOtherAppsSubScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var feedback by remember { mutableStateOf("") }

    fun reload() {
        val dirs = listOf(
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "DroidHub_Received"),
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Quick Share"),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        )
        files = dirs.flatMap { d -> d.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }.orEmpty() }
            .distinctBy { it.canonicalPath }
            .sortedByDescending { it.lastModified() }
            .take(50)
    }

    LaunchedEffect(Unit) { reload() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Received from other apps (${files.size})", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { reload() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh received files")
                }
            }
            if (feedback.isNotBlank()) {
                Text(feedback, style = DsType.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (files.isEmpty()) {
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No files found in Downloads yet. Files received via Quick Share, Easy Share, Browser Mode, or System Share appear here.",
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(files, key = { it.absolutePath }) { file ->
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text(file.name, style = DsType.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${formatBytes(file.length())} · ${file.parentFile?.name.orEmpty()}",
                        style = DsType.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(DsSpace.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = {
                                if (!SystemShareLaunchers.openFileWithSystem(context, file)) {
                                    feedback = "No app found to open ${file.name}"
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open")
                        }
                        OutlinedButton(
                            onClick = {
                                val destDir = File(
                                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                                    "DroidHub_Organized"
                                ).apply { mkdirs() }
                                val dest = TransferNetworkUtils.makeUniqueFile(destDir, file.name)
                                val ok = runCatching {
                                    file.copyTo(dest, overwrite = true)
                                    file.delete()
                                    MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null, null)
                                    true
                                }.getOrDefault(false)
                                feedback = if (ok) "Moved ${file.name} to Documents/DroidHub_Organized" else "Could not move file"
                                reload()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Move")
                        }
                        if (file.extension.equals("apk", ignoreCase = true)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val res = SystemShareLaunchers.installApkFileSession(context, file)
                                        feedback = res.getOrElse { "Install failed: ${it.message ?: it.javaClass.simpleName}" }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Install")
                            }
                        }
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
    val scope = rememberCoroutineScope()
    val logs by transferLogDao.observeRecent(150).collectAsStateWithLifecycle(initialValue = emptyList())
    var ticks by remember { mutableStateOf(TransferDiagnosticsEngine.runEightPointCheck(context)) }
    var speedResult by remember { mutableStateOf<LoopbackSpeedResult?>(null) }
    var runningSpeed by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Connection Readiness Test (8 checks)", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { ticks = TransferDiagnosticsEngine.runEightPointCheck(context) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-check")
                    }
                }
                Spacer(Modifier.height(DsSpace.xs))
                ticks.forEachIndexed { idx, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (item.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (item.passed) Color(0xFF1E8E3E) else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = DsType.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(item.detail, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (idx < ticks.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }

        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("5 MB Encrypted Transfer Speed Test", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(DsSpace.sm))
                if (runningSpeed) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp))
                        Text("Streaming 5 MB AES-256-GCM loopback...", style = DsType.bodySmall)
                    }
                } else {
                    Button(
                        onClick = {
                            runningSpeed = true
                            scope.launch {
                                val res = TransferDiagnosticsEngine.runFiveMbEncryptedLoopbackTest()
                                speedResult = res
                                runningSpeed = false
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
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("run_5mb_speed_test_btn")
                    ) { Text("Run 5 MB Speed Test") }
                }
                speedResult?.let { r ->
                    Spacer(Modifier.height(DsSpace.xs))
                    Text(
                        String.format(
                            Locale.US,
                            "Speed: %.1f MB/s · %d ms · %s",
                            r.mbPerSec,
                            r.durationMs,
                            if (r.verifiedOk) "Verified OK" else "Verification mismatch"
                        ),
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DsSectionHeader("Transfer Log (${logs.size})")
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
                        modifier = Modifier.testTag("copy_transfer_log_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Transfer Log")
                    }
                    IconButton(onClick = { scope.launch { transferLogDao.clearAll() } }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear Transfer Log")
                    }
                }
            }
            if (copiedNotice) {
                Text("Transfer log copied to clipboard.", style = DsType.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (logs.isEmpty()) {
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text("No transfer diagnostics logged yet.", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            items(logs, key = { it.id }) { log ->
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "${log.state} · ${log.transport}" + if (log.errorCode.isNotBlank()) " (${log.errorCode})" else "",
                        style = DsType.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (log.state == "Failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    Text(log.message, style = DsType.bodySmall)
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
    val scope = rememberCoroutineScope()
    var installStatuses by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Save Received File${if (stagedFiles.size == 1) "" else "s"}", style = DsType.titleLarge)
                        Text(
                            "${stagedFiles.size} item(s) shared into DroidHub. Save to Downloads, install APKs, or forward to another device.",
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(DsSpace.md))
                Button(
                    onClick = onSaveToDownloads,
                    modifier = Modifier.fillMaxWidth().testTag("save_shared_to_downloads_btn")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save to Downloads/DroidHub_Received")
                }
                Spacer(Modifier.height(DsSpace.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = onSendToNearby,
                        modifier = Modifier.weight(1f).testTag("forward_shared_nearby_btn")
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("DroidHub Send")
                    }
                    OutlinedButton(
                        onClick = onShareViaOtherApp,
                        modifier = Modifier.weight(1f).testTag("forward_shared_system_btn")
                    ) {
                        Text("Any App")
                    }
                }
            }
        }

        items(stagedFiles, key = { it.file.absolutePath }) { item ->
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.file.name, style = DsType.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatBytes(item.sizeBytes), style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        installStatuses[item.file.absolutePath]?.let { msg ->
                            Text(msg, style = DsType.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (item.file.extension.equals("apk", ignoreCase = true)) {
                        FilledTonalButton(onClick = {
                            scope.launch {
                                val res = SystemShareLaunchers.installApkFileSession(context, item.file)
                                installStatuses = installStatuses + (
                                    item.file.absolutePath to res.getOrElse { "Install failed: ${it.message ?: it.javaClass.simpleName}" }
                                )
                            }
                        }) {
                            Text("Install")
                        }
                    }
                }
            }
        }

        item {
            TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text("Back to Transfer Home")
            }
        }
    }
}
