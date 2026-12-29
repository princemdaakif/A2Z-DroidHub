package com.example.feature.vpn

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class VpnCatalogLoadResult(
    val servers: List<VpnServer>,
    val fetchedAtMs: Long,
    val fromCache: Boolean,
    val errorMessage: String? = null
)

@Singleton
class VpnServerRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val prefsStore: VpnPrefsStore
) {
    private val cacheFile: File
        get() = File(context.filesDir, CACHE_FILE_NAME)

    private val fastHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    suspend fun loadCachedCatalog(): VpnCatalogLoadResult = withContext(Dispatchers.IO) {
        val custom = prefsStore.getCustomServers()
        val cached = readDiskCache()
        val combined = mergeCustomAndDirectory(custom, cached?.first.orEmpty())
        VpnCatalogLoadResult(
            servers = combined,
            fetchedAtMs = cached?.second ?: 0L,
            fromCache = true
        )
    }

    suspend fun refreshFromNetwork(): VpnCatalogLoadResult = withContext(Dispatchers.IO) {
        val custom = prefsStore.getCustomServers()
        var lastError: Throwable? = null
        for (url in FEED_ENDPOINTS) {
            val attempt = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "A2Z-DroidHub-VPN/1.0")
                    .header("Accept", "text/plain,text/csv,*/*")
                    .build()
                fastHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }
            }
            val body = attempt.getOrNull()
            if (!body.isNullOrBlank()) {
                val parsed = parseVpnGateCsv(body)
                if (parsed.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    writeDiskCache(parsed, now)
                    return@withContext VpnCatalogLoadResult(
                        servers = mergeCustomAndDirectory(custom, parsed),
                        fetchedAtMs = now,
                        fromCache = false
                    )
                }
            } else {
                lastError = attempt.exceptionOrNull()
            }
        }

        val fallback = readDiskCache()
        VpnCatalogLoadResult(
            servers = mergeCustomAndDirectory(custom, fallback?.first.orEmpty()),
            fetchedAtMs = fallback?.second ?: 0L,
            fromCache = true,
            errorMessage = lastError?.localizedMessage ?: "Unable to reach VPN directory"
        )
    }

    /**
     * Probes top candidate servers per country using lightweight TCP socket connect
     * to identify real on-device latency & reachability quickly.
     */
    suspend fun probeLatencies(
        servers: List<VpnServer>,
        maxServersToProbe: Int = 36
    ): List<VpnServer> = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) return@withContext servers

        // Pick top candidates spread evenly across every country first
        val candidates = mutableListOf<VpnServer>()
        val byCountry = servers.groupBy { it.countryShort }
        var round = 0
        while (candidates.size < maxServersToProbe) {
            var addedAny = false
            for ((_, list) in byCountry) {
                val item = list.getOrNull(round) ?: continue
                candidates += item
                addedAny = true
                if (candidates.size >= maxServersToProbe) break
            }
            if (!addedAny) break
            round++
        }

        val semaphore = Semaphore(12)
        val measured = coroutineScope {
            candidates.map { server ->
                async {
                    semaphore.withPermit {
                        val ms = tcpConnectPingMs(server.ip, server.port, timeoutMs = 1100)
                        server.id to ms
                    }
                }
            }.awaitAll().toMap()
        }

        val updated = servers.map { s ->
            val ping = measured[s.id]
            when {
                ping == null -> s
                ping >= 0 -> s.copy(livePingMs = ping, isReachable = true)
                else -> s.copy(livePingMs = 9999, isReachable = false)
            }
        }
        updated.sortedWith(
            compareBy<VpnServer>(
                { it.isReachable == false },
                { it.effectivePingMs },
                { -it.speedBps },
                { -it.score }
            )
        )
    }

    suspend fun fetchPublicIpInfo(): Result<VpnPublicIpInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://ipwho.is/")
                .header("User-Agent", "A2Z-DroidHub-VPN/1.0")
                .build()
            val body = fastHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
            val json = JSONObject(body)
            val ip = json.optString("ip", "")
            if (ip.isBlank() || !json.optBoolean("success", true)) {
                error("Lookup unavailable")
            }
            val conn = json.optJSONObject("connection")
            VpnPublicIpInfo(
                ip = ip,
                country = json.optString("country", "Unknown"),
                countryCode = json.optString("country_code", "XX"),
                city = json.optString("city", ""),
                isp = conn?.optString("isp", "") ?: json.optString("isp", ""),
                checkedAtMs = System.currentTimeMillis()
            )
        }.recoverCatching {
            val req2 = Request.Builder()
                .url("https://api.ipify.org?format=json")
                .build()
            val body2 = fastHttpClient.newCall(req2).execute().use { it.body?.string().orEmpty() }
            val ip = JSONObject(body2).optString("ip", "")
            if (ip.isBlank()) error("Public IP check failed")
            VpnPublicIpInfo(
                ip = ip,
                country = "Public IP Verified",
                countryCode = "XX",
                city = "",
                isp = "",
                checkedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun groupByCountry(
        servers: List<VpnServer>,
        filterMode: VpnFilterMode,
        favoriteIds: Set<String>,
        searchQuery: String,
        regionFilter: VpnRegion
    ): List<VpnCountryGroup> {
        val q = searchQuery.trim().lowercase()
        val filtered = servers.filter { server ->
            val modeMatch = when (filterMode) {
                VpnFilterMode.ALL, VpnFilterMode.FASTEST, VpnFilterMode.TOP_SPEED -> true
                VpnFilterMode.FAVORITES -> server.id in favoriteIds
                VpnFilterMode.CUSTOM -> server.isCustom
            }
            val regionMatch = regionFilter == VpnRegion.ALL || server.region == regionFilter
            val queryMatch = q.isBlank() ||
                server.displayCountry.lowercase().contains(q) ||
                server.countryLong.lowercase().contains(q) ||
                server.countryShort.lowercase().contains(q) ||
                server.ip.contains(q) ||
                server.hostName.lowercase().contains(q) ||
                server.operator.lowercase().contains(q)
            modeMatch && regionMatch && queryMatch
        }

        val sortedServers = when (filterMode) {
            VpnFilterMode.TOP_SPEED -> filtered.sortedWith(
                compareBy<VpnServer>({ it.isReachable == false }, { -it.speedBps }, { it.effectivePingMs })
            )
            else -> filtered.sortedWith(
                compareBy<VpnServer>({ it.isReachable == false }, { it.effectivePingMs }, { -it.speedBps }, { -it.score })
            )
        }

        val groups = sortedServers
            .groupBy { it.countryShort.ifBlank { "XX" } to it.displayCountry }
            .map { (key, countryServers) ->
                val (code, name) = key
                VpnCountryGroup(
                    countryCode = code,
                    countryName = name,
                    flagEmoji = VpnCountryUtils.countryCodeToFlagEmoji(code),
                    region = VpnCountryUtils.regionForCountry(code),
                    servers = countryServers,
                    bestPingMs = countryServers.minOf { it.effectivePingMs },
                    bestSpeedBps = countryServers.maxOf { it.speedBps },
                    totalSessions = countryServers.sumOf { it.numVpnSessions }
                )
            }

        return when (filterMode) {
            VpnFilterMode.TOP_SPEED -> groups.sortedByDescending { it.bestSpeedBps }
            VpnFilterMode.FASTEST -> groups.sortedBy { it.bestPingMs }
            else -> groups.sortedWith(
                compareBy<VpnCountryGroup>({ it.bestPingMs >= 9999 }, { it.bestPingMs }, { -it.bestSpeedBps }, { it.countryName })
            )
        }
    }

    private fun mergeCustomAndDirectory(custom: List<VpnServer>, directory: List<VpnServer>): List<VpnServer> {
        if (custom.isEmpty()) return directory
        val seenIds = HashSet<String>(custom.size + directory.size)
        return buildList {
            custom.forEach { if (seenIds.add(it.id)) add(it) }
            directory.forEach { if (seenIds.add(it.id)) add(it) }
        }
    }

    private fun tcpConnectPingMs(ip: String, port: Int, timeoutMs: Int): Int {
        if (ip.isBlank() || port !in 1..65535) return -1
        return runCatching {
            val start = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        }.getOrDefault(-1)
    }

    private fun readDiskCache(): Pair<List<VpnServer>, Long>? {
        return runCatching {
            if (!cacheFile.exists()) return null
            val root = JSONObject(cacheFile.readText())
            val fetchedAt = root.optLong("fetchedAtMs", 0L)
            val arr = root.optJSONArray("servers") ?: return null
            val list = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    VpnPrefsStore.parseServerJson(arr.optJSONObject(i) ?: continue)?.let(::add)
                }
            }
            if (list.isEmpty()) null else list to fetchedAt
        }.getOrNull()
    }

    private fun writeDiskCache(servers: List<VpnServer>, fetchedAtMs: Long) {
        runCatching {
            val arr = JSONArray()
            servers.forEach { arr.put(VpnPrefsStore.serverToJson(it)) }
            val root = JSONObject().apply {
                put("fetchedAtMs", fetchedAtMs)
                put("servers", arr)
            }
            val tmp = File(cacheFile.parentFile, "$CACHE_FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(root.toString())
                tmp.delete()
            }
        }
    }

    companion object {
        private const val CACHE_FILE_NAME = "vpn_catalog_cache.json"
        private val FEED_ENDPOINTS = listOf(
            "https://www.vpngate.net/api/iphone/",
            "http://www.vpngate.net/api/iphone/"
        )

        /**
         * Pure parser for VPNGate `/api/iphone/` CSV format.
         * Columns:
         * 0:HostName, 1:IP, 2:Score, 3:Ping, 4:Speed, 5:CountryLong, 6:CountryShort,
         * 7:NumVpnSessions, 8:Uptime, 9:TotalUsers, 10:TotalTraffic,
         * 11:LogType, 12:Operator, 13:Message, 14:OpenVPN_ConfigData_Base64
         */
        fun parseVpnGateCsv(csvRaw: String): List<VpnServer> {
            val byIp = LinkedHashMap<String, VpnServer>()
            val lines = csvRaw.lineSequence()
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("*") || line.startsWith("#")) continue
                val cols = splitCsvLine(line)
                if (cols.size < 15) continue

                val hostName = cols[0].trim()
                val ip = cols[1].trim()
                val b64 = cols[14].trim()
                if (ip.isBlank() || b64.isBlank()) continue

                val decoded = VpnConfigSanitizer.decodeBase64Config(b64) ?: continue
                if (!decoded.contains("remote", ignoreCase = true)) continue
                val endpoint = VpnConfigSanitizer.extractEndpoint(decoded, fallbackIp = ip)

                val ping = cols[3].trim().toIntOrNull()?.takeIf { it > 0 } ?: 999
                val speed = cols[4].trim().toLongOrNull() ?: 0L
                val score = cols[2].trim().toLongOrNull() ?: 0L
                val countryLong = cols[5].trim().ifBlank { "Unknown" }
                val countryShort = cols[6].trim().uppercase().ifBlank { "XX" }
                val sessions = cols[7].trim().toIntOrNull() ?: 0
                val uptime = cols[8].trim().toLongOrNull() ?: 0L
                val users = cols[9].trim().toLongOrNull() ?: 0L
                val traffic = cols[10].trim().toLongOrNull() ?: 0L
                val logType = cols[11].trim()
                val operator = cols[12].trim()
                val message = cols[13].trim()

                val server = VpnServer(
                    id = "${ip}_${endpoint.port}_${endpoint.proto}",
                    hostName = hostName.ifBlank { ip },
                    ip = ip,
                    score = score,
                    reportedPingMs = ping,
                    speedBps = speed,
                    countryLong = countryLong,
                    countryShort = countryShort,
                    numVpnSessions = sessions,
                    uptimeMs = uptime,
                    totalUsers = users,
                    totalTrafficBytes = traffic,
                    logType = logType,
                    operator = operator,
                    message = message,
                    ovpnConfigBase64 = b64,
                    proto = endpoint.proto,
                    port = endpoint.port
                )

                val existing = byIp[ip]
                if (existing == null || server.score > existing.score) {
                    byIp[ip] = server
                }
            }

            return byIp.values.sortedWith(
                compareBy<VpnServer>({ it.effectivePingMs }, { -it.speedBps }, { -it.score })
            )
        }

        private fun splitCsvLine(line: String): List<String> {
            // Fast path when no quotes appear in CSV row
            if ('"' !in line) return line.split(',')
            val out = ArrayList<String>(15)
            val sb = StringBuilder()
            var inQuotes = false
            for (ch in line) {
                when {
                    ch == '"' -> inQuotes = !inQuotes
                    ch == ',' && !inQuotes -> {
                        out.add(sb.toString())
                        sb.setLength(0)
                    }
                    else -> sb.append(ch)
                }
            }
            out.add(sb.toString())
            return out
        }
    }
}
