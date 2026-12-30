package com.example.feature.tools

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.example.data.remote.IpWhoIsDto
import com.example.data.remote.NetworkInfoApiService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledAppRecord(
    val name: String,
    val packageName: String,
    val versionName: String,
    val isSystemApp: Boolean,
    val apkSizeBytes: Long,
    val firstInstallTimeMs: Long,
    val targetSdk: Int,
    val sourceApkPath: String,
    val dangerousPermissions: List<String>
)

data class AppUsageRecord(
    val appName: String,
    val packageName: String,
    val totalForegroundMs: Long
)

data class PingResult(
    val host: String,
    val samplesMs: List<Long>,
    val avgMs: Long?,
    val packetLossPct: Int
)

data class SpeedTestResult(
    val downloadMbps: Double,
    val bytesTransferred: Long,
    val elapsedMs: Long
)

data class ScannedFileItem(
    val file: File,
    val sizeBytes: Long,
    val sha256: String? = null
)

data class StorageScanSummary(
    val appCacheBytes: Long = 0L,
    val largeFiles: List<ScannedFileItem> = emptyList(),
    val duplicateGroups: List<List<ScannedFileItem>> = emptyList()
)

@Singleton
class ToolsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val networkInfoApiService: NetworkInfoApiService
) {
    private val dangerousPermissionNames = setOf(
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.READ_CALL_LOG",
        "android.permission.CALL_PHONE",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.BODY_SENSORS",
        "android.permission.ACTIVITY_RECOGNITION",
        "android.permission.POST_NOTIFICATIONS"
    ) + com.example.core.flavor.PlatformBridge.extraDangerousPermissions

    suspend fun loadInstalledApps(): List<InstalledAppRecord> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val packages = runCatching {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }.getOrDefault(emptyList())

        packages.mapNotNull { pkg ->
            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(pkg.packageName)
            val apkPath = appInfo.sourceDir.orEmpty()
            val apkSize = runCatching { File(apkPath).length() }.getOrDefault(0L)
            val dangerous = extractGrantedDangerousPermissions(pkg)

            InstalledAppRecord(
                name = label,
                packageName = pkg.packageName,
                versionName = pkg.versionName ?: "1.0",
                isSystemApp = isSystem,
                apkSizeBytes = apkSize,
                firstInstallTimeMs = pkg.firstInstallTime,
                targetSdk = appInfo.targetSdkVersion,
                sourceApkPath = apkPath,
                dangerousPermissions = dangerous
            )
        }.sortedBy { it.name.lowercase() }
    }

    private fun extractGrantedDangerousPermissions(pkg: PackageInfo): List<String> {
        val req = pkg.requestedPermissions ?: return emptyList()
        val flags = pkg.requestedPermissionsFlags
        val list = mutableListOf<String>()
        req.forEachIndexed { idx, perm ->
            if (perm in dangerousPermissionNames) {
                val granted = flags != null && idx < flags.size &&
                    (flags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                if (granted) {
                    list += perm.substringAfterLast('.')
                }
            }
        }
        return list.distinct().sorted()
    }

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    suspend fun loadTopBatteryUsageApps(): List<AppUsageRecord> = withContext(Dispatchers.IO) {
        if (!hasUsageStatsPermission()) return@withContext emptyList()
        runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return@withContext emptyList()
            val end = System.currentTimeMillis()
            val start = end - 24L * 3600_000L
            val pm = context.packageManager
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
            stats.filter { it.totalTimeInForeground > 0L }
                .groupBy { it.packageName }
                .map { (pkg, entries) ->
                    val totalMs = entries.sumOf { it.totalTimeInForeground }
                    val label = runCatching {
                        val info = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(info).toString()
                    }.getOrDefault(pkg)
                    AppUsageRecord(label, pkg, totalMs)
                }
                .sortedByDescending { it.totalForegroundMs }
                .take(12)
        }.getOrDefault(emptyList())
    }

    suspend fun fetchPublicIpInfo(): Result<IpWhoIsDto> = withContext(Dispatchers.IO) {
        runCatching { networkInfoApiService.getPublicIpInfo() }
    }

    suspend fun runPing(host: String, count: Int = 4): PingResult = withContext(Dispatchers.IO) {
        val cleanHost = host.trim().ifBlank { "1.1.1.1" }
        val samples = mutableListOf<Long>()
        var failures = 0
        repeat(count) {
            val rtt = runCatching {
                val t0 = System.nanoTime()
                Socket().use { s ->
                    s.connect(InetSocketAddress(cleanHost, 443), 2500)
                }
                ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
            }.getOrNull()
            if (rtt != null) samples += rtt else failures++
        }
        val avg = if (samples.isNotEmpty()) samples.average().toLong() else null
        val loss = (failures * 100) / count
        PingResult(cleanHost, samples, avg, loss)
    }

    suspend fun runDownloadSpeedTest(onProgress: (Float) -> Unit): Result<SpeedTestResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetBytes = 5_000_000L
                val req = Request.Builder()
                    .url("https://speed.cloudflare.com/__down?bytes=$targetBytes")
                    .header("Cache-Control", "no-cache")
                    .build()
                val startNs = System.nanoTime()
                var totalRead = 0L
                okHttpClient.newCall(req).execute().use { resp ->
                    require(resp.isSuccessful) { "Speed test endpoint HTTP ${resp.code}" }
                    val stream = resp.body?.byteStream() ?: throw IllegalStateException("Empty stream")
                    val buf = ByteArray(16 * 1024)
                    var read: Int
                    while (stream.read(buf).also { read = it } != -1) {
                        totalRead += read
                        onProgress((totalRead.toFloat() / targetBytes).coerceIn(0f, 1f))
                    }
                }
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val mbps = (totalRead * 8.0) / (elapsedMs / 1000.0) / 1_000_000.0
                SpeedTestResult(mbps, totalRead, elapsedMs)
            }
        }

    suspend fun scanStorage(): StorageScanSummary = withContext(Dispatchers.IO) {
        val cacheBytes = dirSize(context.cacheDir) + dirSize(context.externalCacheDir)
        val roots = listOfNotNull(
            context.getExternalFilesDir(null),
            context.cacheDir,
            context.externalCacheDir
        ).distinct()

        val allFiles = mutableListOf<File>()
        roots.forEach { root ->
            root.walkTopDown().maxDepth(5).forEach { f ->
                if (f.isFile && f.length() > 0L) allFiles += f
            }
        }

        // Large files (> 1 MB inside accessible workspace/downloads/apks)
        val large = allFiles.filter { it.length() >= 1_000_000L }
            .sortedByDescending { it.length() }
            .take(25)
            .map { ScannedFileItem(it, it.length()) }

        // Duplicate detection: first group by exact file size, then SHA-256 hash
        val dupGroups = allFiles.groupBy { it.length() }
            .filter { (size, group) -> size > 1024L && group.size > 1 }
            .values
            .flatMap { sameSizeFiles ->
                sameSizeFiles.mapNotNull { file ->
                    runCatching { ScannedFileItem(file, file.length(), sha256Of(file)) }.getOrNull()
                }.groupBy { it.sha256 }.values.filter { it.size > 1 }
            }

        StorageScanSummary(
            appCacheBytes = cacheBytes,
            largeFiles = large,
            duplicateGroups = dupGroups
        )
    }

    suspend fun clearAppCache(): Long = withContext(Dispatchers.IO) {
        val before = dirSize(context.cacheDir) + dirSize(context.externalCacheDir)
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        context.externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() }
        before
    }

    fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
        return total
    }

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(8192)
            var n: Int
            while (fis.read(buf).also { n = it } > 0) md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
