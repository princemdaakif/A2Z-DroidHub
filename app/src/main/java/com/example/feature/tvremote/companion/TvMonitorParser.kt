package com.example.feature.tvremote.companion

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
data class CpuRawSample(
    val coreTotals: List<Pair<Long, Long>>, // index 0 = aggregate cpu, 1..n = cpu0..cpuN (idle, total)
    val userJiffies: Long = 0L,
    val sysJiffies: Long = 0L,
    val ioWaitJiffies: Long = 0L
)

@Immutable
data class TvCpuMetrics(
    val totalPercent: Int = 0,
    val appsPercent: Int = 0,
    val systemPercent: Int = 0,
    val ioWaitPercent: Int = 0,
    val perCorePercent: List<Int> = emptyList(),
    val coreCount: Int = 0,
    val freqMhz: Int = 0
)

@Immutable
data class TvMemoryMetrics(
    val totalKb: Long = 0L,
    val inUseKb: Long = 0L,
    val cachedKb: Long = 0L,
    val freeKb: Long = 0L,
    val swapTotalKb: Long = 0L,
    val swapUsedKb: Long = 0L
) {
    val usedPercent: Int
        get() = if (totalKb > 0L) ((inUseKb.toDouble() / totalKb.toDouble()) * 100.0).toInt().coerceIn(0, 100) else 0
}

@Immutable
data class NetRawSample(
    val rxBytes: Long,
    val txBytes: Long,
    val timestampMs: Long
)

@Immutable
data class TvNetworkMetrics(
    val rxKbps: Int = 0,
    val txKbps: Int = 0,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val wifiSsid: String = "",
    val activeInterface: String = "Wi-Fi"
)

@Immutable
data class TvStorageMetrics(
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val totalBytes: Long = 0L
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class TvRunningProcessStat(
    val name: String,
    val rssKb: Long,
    val cpuPercent: Float,
    val processCount: Int = 1
)

@Immutable
data class TvSystemSnapshot(
    val chipset: String = "",
    val manufacturer: String = "",
    val androidVersion: String = "",
    val securityPatch: String = "",
    val audioOutput: String = "TV speakers",
    val storage: TvStorageMetrics = TvStorageMetrics(),
    val cpu: TvCpuMetrics = TvCpuMetrics(),
    val memory: TvMemoryMetrics = TvMemoryMetrics(),
    val network: TvNetworkMetrics = TvNetworkMetrics(),
    val runningProcesses: List<TvRunningProcessStat> = emptyList(),
    val lastUpdatedMs: Long = 0L
)

@Immutable
data class TvFileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val permissions: String = "",
    val modifiedLabel: String = ""
)

@Immutable
data class TvTweaksState(
    val windowAnimationScale: Float = 1f,
    val transitionAnimationScale: Float = 1f,
    val animatorDurationScale: Float = 1f,
    val stayAwakeOnPlugged: Boolean = false,
    val screenOffTimeoutMs: Long = 1_200_000L,
    val privateDnsMode: String = "opportunistic",
    val isLoaded: Boolean = false
)

@Immutable
data class TvHistoryEvent(
    val timestampMs: Long,
    val tvName: String,
    val hostIp: String,
    val action: String,
    val detail: String
)

enum class TvMonitorSubTab(val label: String) {
    THIS_TV("This TV"),
    CPU("CPU"),
    MEMORY("Memory"),
    NETWORK("Network")
}

object TvMonitorParser {

    fun parseDfOutput(raw: String): TvStorageMetrics {
        // Expect `df -k /data` or `df -k /sdcard` lines like:
        // /dev/block/... 1572864 943718 524288 65% /data
        val lines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("Filesystem", ignoreCase = true) }
            .toList()
        for (line in lines.reversed()) {
            val cols = line.split(Regex("\\s+"))
            // Standard columns: FS 1K-blocks Used Available Use% Mounted-on
            if (cols.size >= 5) {
                val totalKb = cols[1].toLongOrNull() ?: continue
                val usedKb = cols[2].toLongOrNull() ?: continue
                val freeKb = cols[3].toLongOrNull() ?: (totalKb - usedKb).coerceAtLeast(0L)
                if (totalKb > 0L) {
                    return TvStorageMetrics(
                        usedBytes = usedKb * 1024L,
                        freeBytes = freeKb * 1024L,
                        totalBytes = totalKb * 1024L
                    )
                }
            }
        }
        return TvStorageMetrics()
    }

    fun parseProcStatCpu(prev: CpuRawSample?, raw: String, freqKhzRaw: String = ""): Pair<CpuRawSample?, TvCpuMetrics> {
        val corePairs = mutableListOf<Pair<Long, Long>>()
        var userJ = 0L
        var sysJ = 0L
        var ioJ = 0L

        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("cpu")) {
                val parts = trimmed.split(Regex("\\s+"))
                val label = parts.firstOrNull().orEmpty()
                if (label == "cpu" || label.removePrefix("cpu").all { it.isDigit() }) {
                    val nums = parts.drop(1).mapNotNull { it.toLongOrNull() }
                    if (nums.size >= 4) {
                        val user = nums[0]
                        val nice = nums[1]
                        val system = nums[2]
                        val idle = nums[3]
                        val iowait = nums.getOrElse(4) { 0L }
                        val irq = nums.getOrElse(5) { 0L }
                        val softirq = nums.getOrElse(6) { 0L }
                        val steal = nums.getOrElse(7) { 0L }
                        val idleAll = idle + iowait
                        val total = user + nice + system + idleAll + irq + softirq + steal
                        corePairs.add(idleAll to total)
                        if (label == "cpu") {
                            userJ = user + nice
                            sysJ = system + irq + softirq + steal
                            ioJ = iowait
                        }
                    }
                }
            }
        }

        if (corePairs.isEmpty()) return prev to TvCpuMetrics()
        val sample = CpuRawSample(corePairs, userJ, sysJ, ioJ)
        val freqMhz = ((freqKhzRaw.trim().toLongOrNull() ?: 0L) / 1000L).toInt().coerceAtLeast(0)

        if (prev == null || prev.coreTotals.isEmpty()) {
            return sample to TvCpuMetrics(
                totalPercent = 0,
                coreCount = (corePairs.size - 1).coerceAtLeast(1),
                perCorePercent = List((corePairs.size - 1).coerceAtLeast(0)) { 0 },
                freqMhz = freqMhz
            )
        }

        val totalDelta = (sample.coreTotals[0].second - prev.coreTotals[0].second).coerceAtLeast(1L)
        val idleDelta = (sample.coreTotals[0].first - prev.coreTotals[0].first).coerceIn(0L, totalDelta)
        val totalPct = (((totalDelta - idleDelta).toDouble() / totalDelta.toDouble()) * 100.0).toInt().coerceIn(0, 100)

        val userDelta = (sample.userJiffies - prev.userJiffies).coerceIn(0L, totalDelta)
        val sysDelta = (sample.sysJiffies - prev.sysJiffies).coerceIn(0L, totalDelta)
        val ioDelta = (sample.ioWaitJiffies - prev.ioWaitJiffies).coerceIn(0L, totalDelta)

        val perCore = (1 until corePairs.size).map { idx ->
            val cur = sample.coreTotals[idx]
            val old = prev.coreTotals.getOrNull(idx) ?: return@map 0
            val dt = (cur.second - old.second).coerceAtLeast(1L)
            val di = (cur.first - old.first).coerceIn(0L, dt)
            (((dt - di).toDouble() / dt.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        }

        val metrics = TvCpuMetrics(
            totalPercent = totalPct,
            appsPercent = ((userDelta.toDouble() / totalDelta.toDouble()) * 100.0).toInt().coerceIn(0, 100),
            systemPercent = ((sysDelta.toDouble() / totalDelta.toDouble()) * 100.0).toInt().coerceIn(0, 100),
            ioWaitPercent = ((ioDelta.toDouble() / totalDelta.toDouble()) * 100.0).toInt().coerceIn(0, 100),
            perCorePercent = perCore,
            coreCount = perCore.size.coerceAtLeast(1),
            freqMhz = freqMhz
        )
        return sample to metrics
    }

    fun parseMemInfo(raw: String): TvMemoryMetrics {
        val map = mutableMapOf<String, Long>()
        raw.lineSequence().forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim()
                val valueKb = line.substring(idx + 1).trim()
                    .split(Regex("\\s+"))
                    .firstOrNull()
                    ?.toLongOrNull()
                if (valueKb != null) map[key] = valueKb
            }
        }
        val total = map["MemTotal"] ?: 0L
        val free = map["MemFree"] ?: 0L
        val buffers = map["Buffers"] ?: 0L
        val cached = (map["Cached"] ?: 0L) + (map["SReclaimable"] ?: 0L) + buffers
        val available = map["MemAvailable"] ?: (free + cached)
        val inUse = (total - available).coerceAtLeast(0L)
        val swapTotal = map["SwapTotal"] ?: 0L
        val swapFree = map["SwapFree"] ?: 0L
        val swapUsed = (swapTotal - swapFree).coerceAtLeast(0L)
        return TvMemoryMetrics(
            totalKb = total,
            inUseKb = inUse,
            cachedKb = cached.coerceAtMost(total),
            freeKb = free.coerceAtMost(total),
            swapTotalKb = swapTotal,
            swapUsedKb = swapUsed
        )
    }

    fun parseNetDev(
        prev: NetRawSample?,
        raw: String,
        nowMs: Long = System.currentTimeMillis(),
        ssidHint: String = ""
    ): Pair<NetRawSample?, TvNetworkMetrics> {
        var totalRx = 0L
        var totalTx = 0L
        var ifaceName = "Wi-Fi"

        raw.lineSequence().forEach { line ->
            val colon = line.indexOf(':')
            if (colon <= 0) return@forEach
            val iface = line.substring(0, colon).trim()
            if (iface == "lo" || iface.startsWith("dummy") || iface.startsWith("sit")) return@forEach
            val vals = line.substring(colon + 1).trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
            if (vals.size >= 9) {
                val rx = vals[0]
                val tx = vals[8]
                totalRx += rx
                totalTx += tx
                if (iface.startsWith("wlan") || iface.startsWith("eth")) {
                    ifaceName = if (iface.startsWith("wlan")) "Wi-Fi" else "Ethernet"
                }
            }
        }

        val current = NetRawSample(totalRx, totalTx, nowMs)
        var rxKbps = 0
        var txKbps = 0
        if (prev != null && nowMs > prev.timestampMs) {
            val dtSec = (nowMs - prev.timestampMs).toDouble() / 1000.0
            if (dtSec > 0.1) {
                val dRx = (totalRx - prev.rxBytes).coerceAtLeast(0L)
                val dTx = (totalTx - prev.txBytes).coerceAtLeast(0L)
                rxKbps = ((dRx / 1024.0) / dtSec).toInt().coerceAtLeast(0)
                txKbps = ((dTx / 1024.0) / dtSec).toInt().coerceAtLeast(0)
            }
        }

        return current to TvNetworkMetrics(
            rxKbps = rxKbps,
            txKbps = txKbps,
            totalRxBytes = totalRx,
            totalTxBytes = totalTx,
            wifiSsid = ssidHint.trim(),
            activeInterface = ifaceName
        )
    }

    fun parseRunningProcesses(raw: String): List<TvRunningProcessStat> {
        // Expect `ps -A -o NAME,RSS,%CPU` or `ps -A -o ARGS,RSS` lines
        val grouped = linkedMapOf<String, TvRunningProcessStat>()
        raw.lineSequence().forEachIndexed { index, line ->
            val trimmed = line.trim()
            if (trimmed.isBlank()) return@forEachIndexed
            if (index == 0 && (trimmed.contains("RSS", true) || trimmed.contains("PID", true))) return@forEachIndexed
            val cols = trimmed.split(Regex("\\s+"))
            if (cols.size < 2) return@forEachIndexed
            val nameRaw = cols[0].substringAfterLast('/').takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val rssKb = cols[1].toLongOrNull() ?: 0L
            val cpuPct = cols.getOrNull(2)?.toFloatOrNull() ?: 0f
            val friendly = friendlyProcessTitle(nameRaw)
            val existing = grouped[friendly]
            if (existing == null) {
                grouped[friendly] = TvRunningProcessStat(
                    name = friendly,
                    rssKb = rssKb,
                    cpuPercent = cpuPct,
                    processCount = 1
                )
            } else {
                grouped[friendly] = existing.copy(
                    rssKb = existing.rssKb + rssKb,
                    cpuPercent = existing.cpuPercent + cpuPct,
                    processCount = existing.processCount + 1
                )
            }
        }
        return grouped.values
            .sortedByDescending { it.rssKb + (it.cpuPercent * 500f).toLong() }
            .take(18)
    }

    private fun friendlyProcessTitle(raw: String): String {
        val clean = raw.trim()
        return when {
            clean == "system_server" || clean.startsWith("android.") || clean == "zygote" -> "Android system"
            clean == "com.android.systemui" -> "System UI"
            clean.contains("projectivy", ignoreCase = true) -> "Projectivy Launcher"
            clean.contains("tvlauncher", ignoreCase = true) -> "TV Home Launcher"
            clean.contains("youtube.tv", ignoreCase = true) -> "YouTube"
            clean.contains("netflix", ignoreCase = true) -> "Netflix"
            clean.contains("primevideo", ignoreCase = true) || clean.contains("amazonvideo", ignoreCase = true) -> "Prime Video"
            clean.contains("vending", ignoreCase = true) -> "Google Play Store"
            clean.contains("gms", ignoreCase = true) -> "Google Play services"
            else -> TvDebloatCatalog.friendlyNameFromPackage(clean)
        }
    }

    fun parseLsLa(raw: String, currentDir: String): List<TvFileEntry> {
        val baseDir = normalizeTvDirectory(currentDir)
        val result = mutableListOf<TvFileEntry>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isBlank() || trimmed.startsWith("total ")) return@forEach
            // Format: drwxrwx--x 4 root sdcard_rw 4096 2025-01-10 12:30 Download
            // or: -rw-rw---- 1 root sdcard_rw 1452120 2025-01-10 12:30 app.apk
            val cols = trimmed.split(Regex("\\s+"))
            if (cols.size < 7) return@forEach
            val perms = cols[0]
            if (perms.isEmpty() || (perms[0] != 'd' && perms[0] != '-' && perms[0] != 'l')) return@forEach
            val isDir = perms[0] == 'd'
            val sizeIdx = cols.indexOfFirst { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
            val sizeBytes = if (sizeIdx > 1) cols[sizeIdx - 1].toLongOrNull() ?: 0L else (cols.getOrNull(4)?.toLongOrNull() ?: 0L)
            val dateLabel = if (sizeIdx >= 0 && sizeIdx + 1 < cols.size) "${cols[sizeIdx]} ${cols[sizeIdx + 1]}" else ""
            val nameStartIdx = if (sizeIdx >= 0 && sizeIdx + 2 < cols.size) sizeIdx + 2 else (cols.size - 1)
            val rawName = cols.subList(nameStartIdx, cols.size).joinToString(" ").substringBefore(" -> ").trim()
            if (rawName.isBlank() || rawName == "." || rawName == "..") return@forEach
            val fullPath = if (baseDir == "/") "/$rawName" else "$baseDir/$rawName"
            result.add(
                TvFileEntry(
                    name = rawName,
                    fullPath = fullPath,
                    isDirectory = isDir,
                    sizeBytes = sizeBytes,
                    permissions = perms,
                    modifiedLabel = dateLabel
                )
            )
        }
        return result.sortedWith(
            compareByDescending<TvFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() }
        )
    }

    fun normalizeTvDirectory(raw: String): String {
        val cleaned = raw.trim().replace('\\', '/')
        if (cleaned.isBlank() || cleaned == "/") return "/sdcard"
        val segments = cleaned.split('/').filter { it.isNotBlank() && it != "." }
        val stack = ArrayDeque<String>()
        for (seg in segments) {
            if (seg == "..") {
                if (stack.isNotEmpty()) stack.removeLast()
            } else {
                stack.addLast(seg)
            }
        }
        val joined = "/" + stack.joinToString("/")
        return if (joined == "/") "/sdcard" else joined
    }

    fun sanitizeShellArg(input: String): String =
        input.replace("'", "'\"'\"'")

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> "${safe / 1024L} KB"
            else -> "$safe B"
        }
    }

    fun formatKb(kb: Long): String = formatBytes(kb.coerceAtLeast(0L) * 1024L)
}
