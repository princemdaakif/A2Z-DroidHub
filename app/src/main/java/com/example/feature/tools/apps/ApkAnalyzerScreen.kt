package com.example.feature.tools.apps

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsColors
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.feature.home.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

@Immutable
data class ApkCertInfo(
    val subject: String,
    val issuer: String,
    val serialHex: String,
    val validFrom: String,
    val validUntil: String,
    val isExpired: Boolean,
    val isSelfSigned: Boolean,
    val signatureAlg: String,
    val sha256: String,
    val sha1: String,
    val md5: String
)

@Immutable
data class ApkSecurityFlags(
    val debuggable: Boolean,
    val allowBackup: Boolean,
    val testOnly: Boolean,
    val usesCleartextTraffic: Boolean,
    val isSystemApp: Boolean
)

@Immutable
data class ApkAnalysisResult(
    val sourceLabel: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int,
    val fileSizeBytes: Long,
    val fileSha256: String,
    val nativeAbis: List<String>,
    val hasV1JarSignature: Boolean,
    val hasApkSigBlockV2Plus: Boolean,
    val certificates: List<ApkCertInfo>,
    val securityFlags: ApkSecurityFlags,
    val dangerousPermissions: List<String>,
    val otherPermissions: List<String>,
    val activityCount: Int,
    val serviceCount: Int,
    val receiverCount: Int,
    val providerCount: Int,
    val installerPackage: String?
)

@Immutable
data class InstalledApkListItem(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val isSystem: Boolean
)

object ApkAnalyzerEngine {

    private val DANGEROUS_PERMISSIONS = setOf(
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.READ_CALL_LOG",
        "android.permission.WRITE_CALL_LOG",
        "android.permission.READ_SMS",
        "android.permission.SEND_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.READ_PHONE_STATE",
        "android.permission.CALL_PHONE",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.MANAGE_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.BODY_SENSORS",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.QUERY_ALL_PACKAGES"
    )

    fun isDangerousPermission(permission: String): Boolean {
        val clean = permission.trim()
        return clean in DANGEROUS_PERMISSIONS ||
            clean.endsWith(".ACCESS_FINE_LOCATION") ||
            clean.endsWith(".READ_CONTACTS") ||
            clean.endsWith(".CAMERA") ||
            clean.endsWith(".RECORD_AUDIO") ||
            clean.endsWith(".REQUEST_INSTALL_PACKAGES")
    }

    fun formatFingerprintHex(bytes: ByteArray): String =
        bytes.joinToString(":") { b -> "%02X".format(b.toInt() and 0xFF) }

    fun decodeSecurityFlags(appInfoFlags: Int): ApkSecurityFlags {
        val debuggable = (appInfoFlags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val allowBackup = (appInfoFlags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        val testOnly = (appInfoFlags and ApplicationInfo.FLAG_TEST_ONLY) != 0
        val isSystem = (appInfoFlags and ApplicationInfo.FLAG_SYSTEM) != 0
        val cleartext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            (appInfoFlags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0
        } else false
        return ApkSecurityFlags(
            debuggable = debuggable,
            allowBackup = allowBackup,
            testOnly = testOnly,
            usesCleartextTraffic = cleartext,
            isSystemApp = isSystem
        )
    }

    fun loadInstalledApps(context: Context): List<InstalledApkListItem> {
        val pm = context.packageManager
        val pkgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
        return pkgs.mapNotNull { pi ->
            val ai = pi.applicationInfo ?: return@mapNotNull null
            val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName)
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            InstalledApkListItem(
                appName = label.ifBlank { pi.packageName },
                packageName = pi.packageName,
                versionName = pi.versionName ?: "—",
                isSystem = isSys
            )
        }.sortedWith(compareBy<InstalledApkListItem> { it.isSystem }.thenBy { it.appName.lowercase() })
    }

    suspend fun analyzeUri(context: Context, uri: Uri): Result<ApkAnalysisResult> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(context, uri) ?: "picked.apk"
            val tempFile = File.createTempFile("droidhub_apk_", ".apk", context.cacheDir)
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Cannot read selected APK stream")

                val pm = context.packageManager
                val flags = signingAndComponentFlags()
                val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(tempFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(tempFile.absolutePath, flags)
                } ?: error("Selected file is not a valid APK package")

                archiveInfo.applicationInfo?.apply {
                    sourceDir = tempFile.absolutePath
                    publicSourceDir = tempFile.absolutePath
                }

                buildResultFromPackageInfo(
                    pm = pm,
                    pi = archiveInfo,
                    apkFile = tempFile,
                    sourceLabel = "APK File · $displayName",
                    installerPackage = null
                )
            } finally {
                tempFile.delete()
            }
        }
    }

    suspend fun analyzeInstalledPackage(context: Context, packageName: String): Result<ApkAnalysisResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val flags = signingAndComponentFlags()
                val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName, flags)
                }
                val apkFile = pi.applicationInfo?.publicSourceDir?.let { File(it) }?.takeIf { it.exists() }
                val installer = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        pm.getInstallSourceInfo(packageName).installingPackageName
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getInstallerPackageName(packageName)
                    }
                }.getOrNull()

                buildResultFromPackageInfo(
                    pm = pm,
                    pi = pi,
                    apkFile = apkFile,
                    sourceLabel = "Installed App · $packageName",
                    installerPackage = installer
                )
            }
        }

    @Suppress("DEPRECATION")
    private fun signingAndComponentFlags(): Int {
        var f = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_META_DATA
        f = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            f or PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            f or PackageManager.GET_SIGNATURES
        }
        return f
    }

    private fun buildResultFromPackageInfo(
        pm: PackageManager,
        pi: PackageInfo,
        apkFile: File?,
        sourceLabel: String,
        installerPackage: String?
    ): ApkAnalysisResult {
        val ai = pi.applicationInfo
        val appName = ai?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() } ?: pi.packageName
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pi.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pi.versionCode.toLong()
        }
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ai?.minSdkVersion else null
        val targetSdk = ai?.targetSdkVersion ?: 0
        val fileSize = apkFile?.length() ?: 0L
        val fileSha256 = apkFile?.let { computeFileSha256(it) } ?: "Not Supported"

        val abis = mutableSetOf<String>()
        var hasV1 = false
        var hasV2Plus = false
        if (apkFile != null && apkFile.exists()) {
            runCatching {
                ZipFile(apkFile).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val name = entries.nextElement().name
                        if (name.startsWith("lib/") && name.count { it == '/' } >= 2) {
                            val abi = name.removePrefix("lib/").substringBefore('/')
                            if (abi.isNotBlank()) abis += abi
                        }
                        if (name.startsWith("META-INF/") && (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC"))) {
                            hasV1 = true
                        }
                    }
                }
            }
            hasV2Plus = detectApkSigningBlock(apkFile)
        }

        val certs = extractCertificates(pi)
        val perms = pi.requestedPermissions?.toList().orEmpty().distinct().sorted()
        val dangerous = perms.filter { isDangerousPermission(it) }
        val other = perms.filterNot { isDangerousPermission(it) }

        return ApkAnalysisResult(
            sourceLabel = sourceLabel,
            appName = appName,
            packageName = pi.packageName,
            versionName = pi.versionName ?: "—",
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            fileSizeBytes = fileSize,
            fileSha256 = fileSha256,
            nativeAbis = abis.sorted(),
            hasV1JarSignature = hasV1,
            hasApkSigBlockV2Plus = hasV2Plus,
            certificates = certs,
            securityFlags = decodeSecurityFlags(ai?.flags ?: 0),
            dangerousPermissions = dangerous,
            otherPermissions = other,
            activityCount = pi.activities?.size ?: 0,
            serviceCount = pi.services?.size ?: 0,
            receiverCount = pi.receivers?.size ?: 0,
            providerCount = pi.providers?.size ?: 0,
            installerPackage = installerPackage
        )
    }

    private fun extractCertificates(pi: PackageInfo): List<ApkCertInfo> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pi.signingInfo?.apkContentsSigners ?: pi.signingInfo?.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            pi.signatures
        } ?: return emptyList()

        val cf = CertificateFactory.getInstance("X.509")
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val now = System.currentTimeMillis()
        return signatures.mapNotNull { sig ->
            runCatching {
                val raw = sig.toByteArray()
                val cert = cf.generateCertificate(ByteArrayInputStream(raw)) as X509Certificate
                val der = cert.encoded
                ApkCertInfo(
                    subject = cert.subjectX500Principal?.name ?: "Unknown",
                    issuer = cert.issuerX500Principal?.name ?: "Unknown",
                    serialHex = cert.serialNumber?.toString(16)?.uppercase(Locale.US) ?: "—",
                    validFrom = dateFmt.format(cert.notBefore),
                    validUntil = dateFmt.format(cert.notAfter),
                    isExpired = cert.notAfter.time < now,
                    isSelfSigned = cert.subjectX500Principal == cert.issuerX500Principal,
                    signatureAlg = cert.sigAlgName ?: "Unknown",
                    sha256 = formatFingerprintHex(MessageDigest.getInstance("SHA-256").digest(der)),
                    sha1 = formatFingerprintHex(MessageDigest.getInstance("SHA-1").digest(der)),
                    md5 = formatFingerprintHex(MessageDigest.getInstance("MD5").digest(der))
                )
            }.getOrNull()
        }
    }

    private fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        file.inputStream().use { ins ->
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Detects Android APK Signing Block magic string ("APK Sig Block 42") used by v2/v3/v3.1. */
    private fun detectApkSigningBlock(apkFile: File): Boolean {
        return runCatching {
            val len = apkFile.length()
            if (len < 64) return false
            val magic = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)
            apkFile.inputStream().use { ins ->
                // Check central directory offset via EOCD or scan tail/middle cheaply if compact;
                // Using RandomAccessFile to locate EOCD (last 64KB max) and check CD offset - 16.
                java.io.RandomAccessFile(apkFile, "r").use { raf ->
                    val searchStart = (len - 65560L).coerceAtLeast(0L)
                    raf.seek(searchStart)
                    val tail = ByteArray((len - searchStart).toInt())
                    raf.readFully(tail)
                    var eocdPos = -1
                    for (i in tail.size - 22 downTo 0) {
                        if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() &&
                            tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
                        ) {
                            eocdPos = i
                            break
                        }
                    }
                    if (eocdPos < 0 || eocdPos + 20 > tail.size) return false
                    val cdOffset = ((tail[eocdPos + 16].toLong() and 0xFF)) or
                        ((tail[eocdPos + 17].toLong() and 0xFF) shl 8) or
                        ((tail[eocdPos + 18].toLong() and 0xFF) shl 16) or
                        ((tail[eocdPos + 19].toLong() and 0xFF) shl 24)
                    if (cdOffset < 24L || cdOffset > len) return false
                    raf.seek(cdOffset - 16L)
                    val probe = ByteArray(16)
                    raf.readFully(probe)
                    probe.contentEquals(magic)
                }
            }
        }.getOrDefault(false)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ApkAnalyzerScreen(
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isBusy by remember { mutableStateOf(false) }
    var analysis by remember { mutableStateOf<ApkAnalysisResult?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }
    var installedList by remember { mutableStateOf<List<InstalledApkListItem>>(emptyList()) }
    var appFilterQuery by remember { mutableStateOf("") }
    var showOtherPermissions by remember { mutableStateOf(false) }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isBusy = true
                errorMsg = null
                ApkAnalyzerEngine.analyzeUri(context, uri)
                    .onSuccess { analysis = it }
                    .onFailure { errorMsg = it.message ?: "Failed to parse APK" }
                isBusy = false
            }
        }
    }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        onNotify("$label copied")
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_apk_analyzer"),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item(key = "apk_analyzer_header") {
            DsSurfaceCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("APK Analyzer & Signature Verifier", style = DsType.sectionTitle)
                        Text(
                            "Inspect APK manifests, v1/v2+ signing schemes, X.509 certificates, hashes & risk flags.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            apkPicker.launch(
                                arrayOf(
                                    "application/vnd.android.package-archive",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("apk_pick_file_btn")
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick APK")
                    }
                    FilledTonalButton(
                        onClick = {
                            showAppPicker = true
                            if (installedList.isEmpty()) {
                                scope.launch(Dispatchers.IO) {
                                    val apps = ApkAnalyzerEngine.loadInstalledApps(context)
                                    withContext(Dispatchers.Main) { installedList = apps }
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("apk_pick_installed_btn")
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Installed App")
                    }
                }
            }
        }

        if (isBusy) {
            item(key = "apk_loading") {
                DsSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Text("Inspecting package, certificates & SHA-256…", style = DsType.body)
                    }
                }
            }
        }

        errorMsg?.let { err ->
            item(key = "apk_err") {
                DsSurfaceCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Text(err, style = DsType.body, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }

        val current = analysis
        if (current == null && !isBusy) {
            item(key = "apk_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.Android,
                    title = "No APK or app inspected yet",
                    subtitle = "Choose an .apk file from storage or pick an installed app to verify its signing certificate and permissions."
                )
            }
        } else if (current != null) {
            // Package Summary
            item(key = "apk_pkg_summary") {
                DsSurfaceCard {
                    Text(current.sourceLabel, style = DsType.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Text(current.appName, style = DsType.titleLarge)
                    Text(
                        current.packageName,
                        style = DsType.monoLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetaPill("v${current.versionName} (${current.versionCode})")
                        MetaPill("Target SDK ${current.targetSdk}")
                        current.minSdk?.let { MetaPill("Min SDK $it") }
                        if (current.fileSizeBytes > 0) MetaPill(formatBytes(current.fileSizeBytes))
                        current.installerPackage?.let { MetaPill("Installer: $it") }
                    }
                    if (current.nativeAbis.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Native ABIs: ${current.nativeAbis.joinToString(", ")}",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { copyText("APK SHA-256", current.fileSha256) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("APK SHA-256", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                current.fileSha256,
                                style = DsType.monoLabel,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy SHA-256", modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Signing Verification & X.509 Certificates
            item(key = "apk_signature_section") {
                DsSurfaceCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val validSig = current.certificates.isNotEmpty() && current.certificates.none { it.isExpired }
                        Icon(
                            imageVector = if (validSig) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (validSig) DsColors.Success else DsColors.Warning
                        )
                        Text(
                            text = if (current.certificates.isNotEmpty()) {
                                "Signature Verified (${current.certificates.size} cert${if (current.certificates.size > 1) "s" else ""})"
                            } else {
                                "No Signing Certificate Found"
                            },
                            style = DsType.sectionTitle
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SchemeBadge("APK Sig v2/v3+ Block", current.hasApkSigBlockV2Plus)
                        SchemeBadge("JAR v1 (META-INF)", current.hasV1JarSignature)
                    }

                    current.certificates.forEachIndexed { idx, cert ->
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Spacer(Modifier.height(10.dp))
                        Text("Signer #${idx + 1} · ${cert.signatureAlg}", style = DsType.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        CertMetaLine("Subject", cert.subject)
                        CertMetaLine("Issuer", cert.issuer)
                        CertMetaLine("Validity", "${cert.validFrom} to ${cert.validUntil}" + if (cert.isExpired) " (EXPIRED)" else "")
                        CertMetaLine("Serial", cert.serialHex)
                        Spacer(Modifier.height(6.dp))
                        FingerprintRow("SHA-256", cert.sha256) { copyText("Cert SHA-256", cert.sha256) }
                        Spacer(Modifier.height(4.dp))
                        FingerprintRow("SHA-1", cert.sha1) { copyText("Cert SHA-1", cert.sha1) }
                        Spacer(Modifier.height(4.dp))
                        FingerprintRow("MD5", cert.md5) { copyText("Cert MD5", cert.md5) }
                    }
                }
            }

            // Security Flags & Components
            item(key = "apk_security_flags") {
                DsSurfaceCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Manifest Flags & Components", style = DsType.sectionTitle)
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FlagChip("Debuggable", current.securityFlags.debuggable, warnWhenTrue = true)
                        FlagChip("Allow Backup", current.securityFlags.allowBackup, warnWhenTrue = false)
                        FlagChip("Test Only", current.securityFlags.testOnly, warnWhenTrue = true)
                        FlagChip("Cleartext HTTP", current.securityFlags.usesCleartextTraffic, warnWhenTrue = true)
                        FlagChip("System App", current.securityFlags.isSystemApp, warnWhenTrue = false)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ComponentCount("Activities", current.activityCount)
                        ComponentCount("Services", current.serviceCount)
                        ComponentCount("Receivers", current.receiverCount)
                        ComponentCount("Providers", current.providerCount)
                    }
                }
            }

            // Permissions
            item(key = "apk_permissions") {
                DsSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Permissions (${current.dangerousPermissions.size + current.otherPermissions.size})", style = DsType.sectionTitle)
                        }
                        if (current.otherPermissions.isNotEmpty()) {
                            TextButton(onClick = { showOtherPermissions = !showOtherPermissions }) {
                                Text(if (showOtherPermissions) "Hide standard" else "Show all")
                            }
                        }
                    }
                    if (current.dangerousPermissions.isEmpty()) {
                        Text(
                            "No sensitive/dangerous runtime permissions declared.",
                            style = DsType.bodySecondary,
                            color = DsColors.Success
                        )
                    } else {
                        Text(
                            "Sensitive / Runtime (${current.dangerousPermissions.size})",
                            style = DsType.label,
                            color = DsColors.Warning
                        )
                        Spacer(Modifier.height(6.dp))
                        current.dangerousPermissions.forEach { perm ->
                            Text("• ${perm.removePrefix("android.permission.")}", style = DsType.monoLabel)
                        }
                    }
                    if (showOtherPermissions && current.otherPermissions.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Other (${current.otherPermissions.size})",
                            style = DsType.label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        current.otherPermissions.forEach { perm ->
                            Text("• ${perm.removePrefix("android.permission.")}", style = DsType.labelSmall)
                        }
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        val filtered = remember(installedList, appFilterQuery) {
            val q = appFilterQuery.trim().lowercase()
            if (q.isBlank()) installedList
            else installedList.filter {
                it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text("Select Installed App", style = DsType.sectionTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = appFilterQuery,
                        onValueChange = { appFilterQuery = it },
                        placeholder = { Text("Filter by name or package") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                        items(filtered.take(120), key = { it.packageName }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        showAppPicker = false
                                        scope.launch {
                                            isBusy = true
                                            errorMsg = null
                                            ApkAnalyzerEngine.analyzeInstalledPackage(context, item.packageName)
                                                .onSuccess { analysis = it }
                                                .onFailure { errorMsg = it.message ?: "Failed to analyze package" }
                                            isBusy = false
                                        }
                                    }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.appName, style = DsType.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${item.packageName} · v${item.versionName}",
                                        style = DsType.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.isSystem) {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                        Text("SYS", style = DsType.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPicker = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun MetaPill(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
    ) {
        Text(
            text = text,
            style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun SchemeBadge(label: String, present: Boolean) {
    val bg = if (present) DsColors.Success.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (present) DsColors.Success else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = CircleShape, color = bg) {
        Text(
            text = if (present) "$label: Present" else "$label: No",
            style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CertMetaLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text("$label: ", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = DsType.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FingerprintRow(label: String, hex: String, onCopy: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onCopy)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = DsType.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(hex, style = DsType.monoLabel, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun FlagChip(label: String, enabled: Boolean, warnWhenTrue: Boolean) {
    val bg = when {
        enabled && warnWhenTrue -> DsColors.Warning.copy(alpha = 0.18f)
        enabled -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        enabled && warnWhenTrue -> DsColors.Warning
        enabled -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = CircleShape, color = bg) {
        Text(
            text = "$label: ${if (enabled) "Yes" else "No"}",
            style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ComponentCount(label: String, count: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(count.toString(), style = DsType.mono)
        Text(label, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
