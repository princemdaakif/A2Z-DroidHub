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
import java.net.ConnectException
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
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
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

        val fetchedLists = coroutineScope {
            FEED_ENDPOINTS.map { url ->
                async {
                    runCatching {
                        val request = Request.Builder()
                            .url(url)
                            .header("User-Agent", "A2Z-DroidHub-VPN/1.0")
                            .header("Accept", "text/plain,text/csv,*/*")
                            .build()
                        fastHttpClient.newCall(request).execute().use { resp ->
                            if (!resp.isSuccessful) error("HTTP ${resp.code}")
                            val body = resp.body?.string().orEmpty()
                            if (body.isBlank()) emptyList() else parseVpnGateCsv(body)
                        }
                    }.onFailure { err ->
                        lastError = err
                    }.getOrDefault(emptyList())
                }
            }.awaitAll()
        }

        val merged = mergeFeedResults(fetchedLists)
        if (merged.isNotEmpty()) {
            val now = System.currentTimeMillis()
            writeDiskCache(merged, now)
            return@withContext VpnCatalogLoadResult(
                servers = mergeCustomAndDirectory(custom, merged),
                fetchedAtMs = now,
                fromCache = false
            )
        }

        val fallback = readDiskCache()
        VpnCatalogLoadResult(
            servers = mergeCustomAndDirectory(custom, fallback?.first.orEmpty()),
            fetchedAtMs = fallback?.second ?: 0L,
            fromCache = true,
            errorMessage = lastError?.localizedMessage ?: "Unable to reach VPN directory"
        )
    }

    private val failedRelayCooldownUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun markServerFailed(serverId: String, ttlMs: Long = DEFAULT_FAIL_COOLDOWN_MS) {
        if (serverId.isBlank()) return
        failedRelayCooldownUntil[serverId] = System.currentTimeMillis() + ttlMs
    }

    fun isServerCoolingDown(serverId: String): Boolean {
        val until = failedRelayCooldownUntil[serverId] ?: return false
        if (System.currentTimeMillis() >= until) {
            failedRelayCooldownUntil.remove(serverId)
            return false
        }
        return true
    }

    fun clearFailedCooldowns() {
        failedRelayCooldownUntil.clear()
    }

    /**
     * Probes top candidate servers per country using lightweight socket connect + RTT
     * to identify real on-device latency & reachability quickly.
     */
    suspend fun probeLatencies(
        servers: List<VpnServer>,
        maxServersToProbe: Int = 64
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

        val semaphore = Semaphore(16)
        val measured = coroutineScope {
            candidates.map { server ->
                async {
                    semaphore.withPermit {
                        val ms = probeServerPingMs(server, timeoutMs = 800)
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
                { isServerCoolingDown(it.id) },
                { it.isReachable == false },
                { it.effectivePingMs },
                { -it.speedBps },
                { -it.score }
            )
        )
    }

    /**
     * Pre-connect 750ms latency race across up to [maxCandidates] relays so dead or
     * auth-rejected nodes are bypassed immediately instead of stalling the OpenVPN handshake.
     */
    suspend fun selectFastestReachableOrder(
        primary: VpnServer,
        pool: List<VpnServer>,
        allowCrossCountry: Boolean,
        maxCandidates: Int = 12
    ): List<VpnServer> = withContext(Dispatchers.IO) {
        if (primary.isCustom) return@withContext listOf(primary)

        val healthyPool = pool.filterNot { isServerCoolingDown(it.id) }
        val effectivePool = healthyPool.ifEmpty { pool }

        val includePrimary = !isServerCoolingDown(primary.id) || healthyPool.isEmpty()

        val sameCountry = effectivePool.filter {
            it.id != primary.id && it.countryShort.equals(primary.countryShort, ignoreCase = true)
        }.sortedWith(
            compareBy<VpnServer>(
                { it.isReachable == false },
                { if (it.proto.equals("TCP", ignoreCase = true)) 0 else 1 },
                { it.effectivePingMs },
                { -it.speedBps }
            )
        )

        val crossCountry = if (allowCrossCountry) {
            effectivePool.filter {
                it.id != primary.id && !it.countryShort.equals(primary.countryShort, ignoreCase = true)
            }.sortedWith(
                compareBy<VpnServer>(
                    { it.isReachable == false },
                    { if (it.proto.equals("TCP", ignoreCase = true)) 0 else 1 },
                    { it.effectivePingMs },
                    { -it.speedBps }
                )
            )
        } else {
            emptyList()
        }

        val raceList = buildList {
            if (includePrimary) add(primary)
            addAll(sameCountry.take(maxCandidates))
            addAll(crossCountry)
        }.distinctBy { it.id }.take(maxCandidates)

        val measured = coroutineScope {
            raceList.map { srv ->
                async {
                    val ms = probeServerPingMs(srv, timeoutMs = 750)
                    srv to ms
                }
            }.awaitAll()
        }

        val reachable = measured
            .filter { it.second >= 0 }
            .sortedWith(
                compareBy<Pair<VpnServer, Int>>(
                    // Prefer user's chosen country first if allowCrossCountry is also enabled
                    { !it.first.countryShort.equals(primary.countryShort, ignoreCase = true) },
                    // Prefer TCP servers slightly if similar ping (faster immediate handshake)
                    { if (it.first.proto.equals("TCP", ignoreCase = true)) 0 else 1 },
                    { it.second }
                )
            )
            .map { (srv, ms) -> srv.copy(livePingMs = ms, isReachable = true) }

        if (reachable.isNotEmpty()) reachable else raceList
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

    private fun mergeFeedResults(lists: List<List<VpnServer>>): List<VpnServer> {
        val byEndpoint = LinkedHashMap<String, VpnServer>()
        for (list in lists) {
            for (srv in list) {
                val prev = byEndpoint[srv.id]
                if (prev == null || srv.score > prev.score) {
                    byEndpoint[srv.id] = srv
                }
            }
        }
        return byEndpoint.values.sortedWith(
            compareBy<VpnServer>({ it.effectivePingMs }, { -it.speedBps }, { -it.score })
        )
    }

    private fun mergeCustomAndDirectory(custom: List<VpnServer>, directory: List<VpnServer>): List<VpnServer> {
        if (custom.isEmpty()) return directory
        val seenIds = HashSet<String>(custom.size + directory.size)
        return buildList {
            custom.forEach { if (seenIds.add(it.id)) add(it) }
            directory.forEach { if (seenIds.add(it.id)) add(it) }
        }
    }

    private fun probeServerPingMs(server: VpnServer, timeoutMs: Int): Int {
        val ip = server.ip
        val port = server.port
        if (ip.isBlank() || port !in 1..65535) return -1
        val isUdp = server.proto.equals("UDP", ignoreCase = true)
        val start = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        } catch (_: ConnectException) {
            // For UDP OpenVPN ports, an immediate TCP RST confirms the host IP is reachable!
            if (isUdp) ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1) else -1
        } catch (_: Throwable) {
            -1
        }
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
        const val DEFAULT_FAIL_COOLDOWN_MS = 5 * 60_000L
        const val AUTH_FAIL_COOLDOWN_MS = 15 * 60_000L
        private val FEED_ENDPOINTS = listOf(
            "https://www.vpngate.net/api/iphone/",
            "http://www.vpngate.net/api/iphone/",
            "https://cdn.jsdelivr.net/gh/GeorgeXie2333/vpngate-list-mirror@latest/data/vpngate.csv",
            "https://raw.githubusercontent.com/GeorgeXie2333/vpngate-list-mirror/main/data/vpngate.csv"
        )

        /**
         * Pure parser for VPNGate `/api/iphone/` CSV format.
         * Deduplicates by endpoint (`ip_port_proto`) so multi-port/multi-proto relays stay available.
         */
        fun parseVpnGateCsv(csvRaw: String): List<VpnServer> {
            val byEndpoint = LinkedHashMap<String, VpnServer>()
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

                val serverId = "${ip}_${endpoint.port}_${endpoint.proto}"
                val server = VpnServer(
                    id = serverId,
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

                val existing = byEndpoint[serverId]
                if (existing == null || server.score > existing.score) {
                    byEndpoint[serverId] = server
                }
            }

            return byEndpoint.values.sortedWith(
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
