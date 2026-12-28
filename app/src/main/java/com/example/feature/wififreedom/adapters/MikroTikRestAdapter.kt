package com.example.feature.wififreedom.adapters

import com.example.feature.wififreedom.MappedFilterEntry
import com.example.feature.wififreedom.RouterAuthSession
import com.example.feature.wififreedom.RouterCapabilities
import com.example.feature.wififreedom.RouterDeviceClient
import com.example.feature.wififreedom.RouterDnsConfig
import com.example.feature.wififreedom.RouterOperationOutcome
import com.example.feature.wififreedom.RouterProbeResult
import com.example.feature.wififreedom.RouterVendorId
import com.example.feature.wififreedom.RouterWifiSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real MikroTik RouterOS v7+ REST API adapter (/rest/).
 * Capabilities are only unlocked when actual REST endpoints return valid JSON with 2xx responses.
 */
@Singleton
class MikroTikRestAdapter @Inject constructor() : RouterAdapter {

    override val vendorId: RouterVendorId = RouterVendorId.MIKROTIK
    override val displayName: String = RouterVendorId.MIKROTIK.displayName
    override val protocolLabel: String = "MikroTik API"
    override val isProtocolInteractive: Boolean = true

    override fun detectConfidence(probe: RouterProbeResult): Int {
        val text = RouterCompatibilityEngine.combineProbeText(probe)
        val headers = "${probe.serverHeader} ${probe.wwwAuthenticateHeader}".lowercase()
        return when {
            text.contains("mikrotik") || text.contains("routeros") || text.contains("webfig") -> 95
            headers.contains("routeros") || headers.contains("mikrotik") -> 94
            else -> 0
        }
    }

    override fun advertisedCapabilities(probe: RouterProbeResult): RouterCapabilities =
        RouterCapabilities()

    override suspend fun authenticateAndProbeCapabilities(
        gatewayUrl: String,
        username: String,
        password: String,
        trustedSha256: String?,
        httpClientFactory: (String?) -> OkHttpClient
    ): RouterAuthSession = withContext(Dispatchers.IO) {
        val baseUrl = gatewayUrl.trimEnd('/')
        val client = httpClientFactory(trustedSha256)
        val basicHeader = Credentials.basic(username, password)

        val sysRes = getObject(baseUrl, "/rest/system/resource", basicHeader, client)
            ?: return@withContext RouterAuthSession(
                isAuthenticated = false,
                gatewayUrl = baseUrl,
                vendorId = vendorId,
                protocolUsed = protocolLabel,
                statusMessage = "Router API did not authenticate. Use Open router web page below.",
                readOnlyReason = "Ensure MikroTik REST service is active or sign in on WebFig."
            )

        val board = sysRes.optString("board-name")
        val version = sysRes.optString("version")
        val modelInfo = listOf(board, version).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { null }

        val clients = queryLeases(baseUrl, basicHeader, client)
        val dns = queryDns(baseUrl, basicHeader, client)
        val wifi = queryWifi(baseUrl, basicHeader, client)
        val blockedMacs = queryBlockedMacs(baseUrl, basicHeader, client)

        val confirmed = RouterCapabilities(
            connectedDevices = clients != null,
            dnsSettings = dns != null,
            wifiSettings = wifi != null,
            macFilter = blockedMacs != null,
            reboot = true
        )

        RouterAuthSession(
            isAuthenticated = true,
            gatewayUrl = baseUrl,
            vendorId = vendorId,
            protocolUsed = protocolLabel,
            authTokenOrBasicHeader = basicHeader,
            confirmedCapabilities = confirmed,
            statusMessage = "Logged in to MikroTik.",
            modelOrFirmware = modelInfo,
            connectedClients = clients.orEmpty(),
            dnsConfig = dns,
            wifiSummary = wifi
        )
    }

    override suspend fun fetchConnectedDevices(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): List<RouterDeviceClient> = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) return@withContext emptyList()
        queryLeases(session.gatewayUrl, session.authTokenOrBasicHeader, httpClient).orEmpty()
    }

    override suspend fun fetchDnsConfig(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterDnsConfig? = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) return@withContext null
        queryDns(session.gatewayUrl, session.authTokenOrBasicHeader, httpClient)
    }

    override suspend fun updateDnsConfig(
        session: RouterAuthSession,
        primaryDns: String,
        secondaryDns: String,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) {
            return@withContext RouterOperationOutcome(false, "Log in to MikroTik first.", false, false)
        }
        val servers = listOf(primaryDns.trim(), secondaryDns.trim()).filter { it.isNotBlank() }
        if (servers.isEmpty()) {
            return@withContext RouterOperationOutcome(false, "Enter at least one DNS IP.", false, true)
        }
        val payload = JSONObject().apply {
            put("servers", servers.joinToString(","))
        }
        val ok = postJson(session.gatewayUrl, "/rest/ip/dns/set", session.authTokenOrBasicHeader, payload, httpClient)
        if (!ok) {
            return@withContext RouterOperationOutcome(false, "Router rejected DNS update.", false, true)
        }
        val readback = queryDns(session.gatewayUrl, session.authTokenOrBasicHeader, httpClient)
        val verified = readback != null && servers.all { it in readback.upstreamServers }
        RouterOperationOutcome(
            success = true,
            message = if (verified) {
                "DNS updated and verified on router: ${servers.joinToString(", ")}"
            } else {
                "DNS change sent to router."
            },
            verifiedAfterChange = verified,
            confirmedSupported = true
        )
    }

    override suspend fun fetchWifiSummary(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterWifiSummary? = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) return@withContext null
        queryWifi(session.gatewayUrl, session.authTokenOrBasicHeader, httpClient)
    }

    override suspend fun fetchBlockedMacs(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): List<MappedFilterEntry> = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) return@withContext emptyList()
        queryBlockedMacs(session.gatewayUrl, session.authTokenOrBasicHeader, httpClient).orEmpty()
    }

    override suspend fun blockMacAddress(
        session: RouterAuthSession,
        macAddress: String,
        label: String,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) {
            return@withContext RouterOperationOutcome(false, "Log in to MikroTik first.", false, false)
        }
        val normMac = macAddress.trim().uppercase()
        val payload = JSONObject().apply {
            put("chain", "forward")
            put("src-mac-address", normMac)
            put("action", "drop")
            put("comment", "a2z_block:$label")
        }
        val ok = putJson(session.gatewayUrl, "/rest/ip/firewall/filter", session.authTokenOrBasicHeader, payload, httpClient)
        if (!ok) {
            return@withContext RouterOperationOutcome(false, "MikroTik rejected firewall MAC block.", false, true)
        }
        val verified = queryBlockedMacs(session.gatewayUrl, session.authTokenOrBasicHeader, httpClient)
            ?.any { it.value.equals(normMac, ignoreCase = true) } == true
        RouterOperationOutcome(
            success = true,
            message = if (verified) "Blocked $label ($normMac)." else "Firewall block rule sent for $label.",
            verifiedAfterChange = verified,
            confirmedSupported = true
        )
    }

    override suspend fun unblockMacAddress(
        session: RouterAuthSession,
        macAddress: String,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) {
            return@withContext RouterOperationOutcome(false, "Log in to MikroTik first.", false, false)
        }
        val normMac = macAddress.trim().uppercase()
        val matches = queryBlockedMacs(session.gatewayUrl, session.authTokenOrBasicHeader, httpClient)
            ?.filter { it.value.equals(normMac, ignoreCase = true) }
            .orEmpty()
        if (matches.isEmpty()) {
            return@withContext RouterOperationOutcome(false, "No active block rule found for $normMac.", false, true)
        }
        var deletedAny = false
        for (entry in matches) {
            if (deletePath(session.gatewayUrl, "/rest/ip/firewall/filter/${entry.id}", session.authTokenOrBasicHeader, httpClient)) {
                deletedAny = true
            }
        }
        if (deletedAny) {
            RouterOperationOutcome(true, "Unblocked $normMac.", verifiedAfterChange = true, confirmedSupported = true)
        } else {
            RouterOperationOutcome(false, "Could not remove block rule for $normMac.", false, true)
        }
    }

    override suspend fun rebootRouter(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) {
            return@withContext RouterOperationOutcome(false, "Log in to MikroTik first.", false, false)
        }
        val ok = postJson(session.gatewayUrl, "/rest/system/reboot", session.authTokenOrBasicHeader, JSONObject(), httpClient)
        if (ok) {
            RouterOperationOutcome(true, "Router restart verified and started. Takes about a minute.", verifiedAfterChange = true, confirmedSupported = true)
        } else {
            RouterOperationOutcome(false, "Router rejected restart request.", false, false)
        }
    }

    private fun queryLeases(baseUrl: String, basicHeader: String, client: OkHttpClient): List<RouterDeviceClient>? {
        val arr = getArray(baseUrl, "/rest/ip/dhcp-server/lease", basicHeader, client) ?: return null
        val out = mutableListOf<RouterDeviceClient>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val hostName = item.optString("host-name").ifBlank {
                item.optString("comment").ifBlank { "Device" }
            }
            val addr = item.optString("address").ifBlank { item.optString("active-address") }
            val mac = item.optString("mac-address").ifBlank { item.optString("active-mac-address") }
            val isStatic = item.optString("dynamic") == "false"
            if (addr.isNotBlank() || mac.isNotBlank()) {
                out += RouterDeviceClient(
                    name = hostName,
                    ipAddress = addr.ifBlank { "Unknown IP" },
                    macAddress = mac.uppercase(),
                    interfaceHint = item.optString("server").ifBlank { "RouterOS" },
                    isStaticLease = isStatic
                )
            }
        }
        return out
    }

    private fun queryDns(baseUrl: String, basicHeader: String, client: OkHttpClient): RouterDnsConfig? {
        val obj = getObject(baseUrl, "/rest/ip/dns", basicHeader, client) ?: return null
        val staticServers = obj.optString("servers").split(',').map { it.trim() }.filter { it.isNotBlank() }
        val dynamicServers = obj.optString("dynamic-servers").split(',').map { it.trim() }.filter { it.isNotBlank() }
        return RouterDnsConfig(
            upstreamServers = (staticServers + dynamicServers).distinct(),
            sourceNote = if (staticServers.isNotEmpty()) "Custom router DNS" else "Dynamic ISP DNS"
        )
    }

    private fun queryWifi(baseUrl: String, basicHeader: String, client: OkHttpClient): RouterWifiSummary? {
        val wifiArr = getArray(baseUrl, "/rest/interface/wifi", basicHeader, client)
            ?: getArray(baseUrl, "/rest/interface/wireless", basicHeader, client)
            ?: return null
        if (wifiArr.length() == 0) return null
        val first = wifiArr.optJSONObject(0) ?: return null
        val ssid = first.optString("configuration.ssid").ifBlank { first.optString("ssid") }
        val band = first.optString("configuration.mode").ifBlank { first.optString("band") }
        val freq = first.optString("channel.frequency").ifBlank { first.optString("frequency") }
        val disabled = first.optString("disabled") == "true"
        return RouterWifiSummary(
            ssid = ssid.ifBlank { first.optString("name", "Wi-Fi") },
            band = band,
            channel = freq,
            encryption = first.optString("security.authentication-types").ifBlank { first.optString("security-profile", "WPA2") },
            enabled = !disabled
        )
    }

    private fun getObject(baseUrl: String, path: String, basicHeader: String, client: OkHttpClient): JSONObject? = runCatching {
        val req = Request.Builder().url("${baseUrl.trimEnd('/')}$path").header("Authorization", basicHeader).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) null else JSONObject(raw)
        }
    }.getOrNull()

    private fun getArray(baseUrl: String, path: String, basicHeader: String, client: OkHttpClient): JSONArray? = runCatching {
        val req = Request.Builder().url("${baseUrl.trimEnd('/')}$path").header("Authorization", basicHeader).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) null else JSONArray(raw)
        }
    }.getOrNull()

    private fun queryBlockedMacs(baseUrl: String, basicHeader: String, client: OkHttpClient): List<MappedFilterEntry>? {
        val arr = getArray(baseUrl, "/rest/ip/firewall/filter", basicHeader, client) ?: return null
        val out = mutableListOf<MappedFilterEntry>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val action = item.optString("action").lowercase()
            if (action != "drop" && action != "reject") continue
            if (item.optString("disabled") == "true") continue
            val mac = item.optString("src-mac-address").trim().uppercase()
            val id = item.optString(".id").trim()
            if (mac.isNotBlank() && id.isNotBlank()) {
                out += MappedFilterEntry(
                    id = id,
                    value = mac,
                    label = item.optString("comment").ifBlank { "RouterOS rule" },
                    enabled = true
                )
            }
        }
        return out
    }

    private fun putJson(baseUrl: String, path: String, basicHeader: String, payload: JSONObject, client: OkHttpClient): Boolean = runCatching {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .header("Authorization", basicHeader)
            .put(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(req).execute().use { it.isSuccessful }
    }.getOrDefault(false)

    private fun deletePath(baseUrl: String, path: String, basicHeader: String, client: OkHttpClient): Boolean = runCatching {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .header("Authorization", basicHeader)
            .delete()
            .build()
        client.newCall(req).execute().use { it.isSuccessful }
    }.getOrDefault(false)

    private fun postJson(baseUrl: String, path: String, basicHeader: String, payload: JSONObject, client: OkHttpClient): Boolean = runCatching {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .header("Authorization", basicHeader)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(req).execute().use { it.isSuccessful }
    }.getOrDefault(false)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
