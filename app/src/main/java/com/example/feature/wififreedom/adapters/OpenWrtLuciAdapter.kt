package com.example.feature.wififreedom.adapters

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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real OpenWrt LuCI / uBUS JSON-RPC 2.0 adapter.
 * Zero fake capabilities: each feature is probed directly via /ubus after login.
 */
@Singleton
class OpenWrtLuciAdapter @Inject constructor() : RouterAdapter {

    override val vendorId: RouterVendorId = RouterVendorId.OPENWRT
    override val displayName: String = RouterVendorId.OPENWRT.displayName
    override val protocolLabel: String = "OpenWrt uBUS JSON-RPC"
    override val isProtocolInteractive: Boolean = true

    override fun detectConfidence(probe: RouterProbeResult): Int {
        val text = RouterCompatibilityEngine.combineProbeText(probe)
        val headers = "${probe.serverHeader} ${probe.wwwAuthenticateHeader}".lowercase()
        return when {
            text.contains("openwrt") || text.contains("/cgi-bin/luci") || text.contains("luci - ") -> 96
            text.contains("luci") && (headers.contains("uhttpd") || text.contains("lede")) -> 94
            headers.contains("uhttpd") -> 84
            else -> 0
        }
    }

    override fun advertisedCapabilities(probe: RouterProbeResult): RouterCapabilities =
        RouterCapabilities()

    suspend fun isUbusResponsive(gatewayUrl: String, httpClient: OkHttpClient): Boolean =
        withContext(Dispatchers.IO) {
            val baseUrl = gatewayUrl.trimEnd('/')
            val payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", "call")
                put("params", JSONArray().apply {
                    put("00000000000000000000000000000000")
                    put("session")
                    put("list")
                    put(JSONObject())
                })
            }
            val resp = executeUbus(baseUrl, payload, httpClient)
            resp != null && (resp.has("result") || resp.has("error"))
        }

    override suspend fun authenticateAndProbeCapabilities(
        gatewayUrl: String,
        username: String,
        password: String,
        trustedSha256: String?,
        httpClientFactory: (String?) -> OkHttpClient
    ): RouterAuthSession = withContext(Dispatchers.IO) {
        val baseUrl = gatewayUrl.trimEnd('/')
        val client = httpClientFactory(trustedSha256)

        val loginParams = JSONArray().apply {
            put("00000000000000000000000000000000")
            put("session")
            put("login")
            put(JSONObject().apply {
                put("username", username)
                put("password", password)
            })
        }
        val loginJson = executeUbus(
            baseUrl = baseUrl,
            body = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", "call")
                put("params", loginParams)
            },
            client = client
        ) ?: return@withContext RouterAuthSession(
            isAuthenticated = false,
            gatewayUrl = baseUrl,
            vendorId = vendorId,
            protocolUsed = protocolLabel,
            statusMessage = "OpenWrt /ubus endpoint did not respond. Verify OpenWrt uhttpd-mod-ubus is enabled or use Open Router Admin Page.",
            readOnlyReason = "No JSON-RPC response from $baseUrl/ubus."
        )

        val resultArray = loginJson.optJSONArray("result")
        val statusCode = resultArray?.optInt(0, -1) ?: -1
        val sessionObj = resultArray?.optJSONObject(1)
        val rpcSessionId = sessionObj?.optString("ubus_rpc_session").orEmpty()

        if (statusCode != 0 || rpcSessionId.isBlank()) {
            return@withContext RouterAuthSession(
                isAuthenticated = false,
                gatewayUrl = baseUrl,
                vendorId = vendorId,
                protocolUsed = protocolLabel,
                statusMessage = "OpenWrt authentication rejected (uBUS status $statusCode). Check username/password.",
                readOnlyReason = "Authentication failed."
            )
        }

        val boardObj = callUbusObject(baseUrl, rpcSessionId, "system", "board", JSONObject(), client)
        val model = boardObj?.optString("model").orEmpty()
        val releaseDesc = boardObj?.optJSONObject("release")?.optString("description").orEmpty()
        val modelSummary = listOf(model, releaseDesc).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { null }

        val clients = queryClients(baseUrl, rpcSessionId, client)
        val clientsSupported = clients != null

        val dnsConfig = queryDns(baseUrl, rpcSessionId, client)
        val dnsSupported = dnsConfig != null

        val wifiSummary = queryWifi(baseUrl, rpcSessionId, client)
        val wifiSupported = wifiSummary != null

        val acls = sessionObj?.optJSONObject("acls")?.optJSONObject("ubus")
        val canReboot = acls?.has("system") == true || acls?.has("*") == true

        val confirmed = RouterCapabilities(
            connectedDevices = clientsSupported,
            dnsSettings = dnsSupported,
            wifiSettings = wifiSupported,
            reboot = canReboot
        )

        RouterAuthSession(
            isAuthenticated = true,
            gatewayUrl = baseUrl,
            vendorId = vendorId,
            protocolUsed = protocolLabel,
            authTokenOrBasicHeader = rpcSessionId,
            confirmedCapabilities = confirmed,
            statusMessage = "Connected to OpenWrt via uBUS JSON-RPC.",
            modelOrFirmware = modelSummary,
            connectedClients = clients.orEmpty(),
            dnsConfig = dnsConfig,
            wifiSummary = wifiSummary
        )
    }

    override suspend fun fetchConnectedDevices(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): List<RouterDeviceClient> = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) return@withContext emptyList()
        queryClients(session.gatewayUrl, session.authTokenOrBasicHeader, httpClient).orEmpty()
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
            return@withContext RouterOperationOutcome(false, "Authenticate with OpenWrt first.", false)
        }
        val servers = listOf(primaryDns.trim(), secondaryDns.trim()).filter { it.isNotBlank() }
        if (servers.isEmpty()) {
            return@withContext RouterOperationOutcome(false, "Enter at least one valid DNS server IP.", true)
        }
        val serversArray = JSONArray().apply { servers.forEach { put(it) } }
        val setResp = callUbusRaw(
            baseUrl = session.gatewayUrl,
            sessionId = session.authTokenOrBasicHeader,
            obj = "uci",
            method = "set",
            arg = JSONObject().apply {
                put("config", "dhcp")
                put("type", "dnsmasq")
                put("values", JSONObject().apply {
                    put("server", serversArray)
                })
            },
            client = httpClient
        )
        val setStatus = setResp?.optJSONArray("result")?.optInt(0, -1) ?: -1
        if (setStatus != 0) {
            return@withContext RouterOperationOutcome(
                success = false,
                message = "Router rejected UCI DNS update (status $setStatus). Your OpenWrt user may lack UCI write ACL.",
                confirmedSupported = true
            )
        }

        val commitResp = callUbusRaw(
            baseUrl = session.gatewayUrl,
            sessionId = session.authTokenOrBasicHeader,
            obj = "uci",
            method = "commit",
            arg = JSONObject().apply { put("config", "dhcp") },
            client = httpClient
        )
        val commitStatus = commitResp?.optJSONArray("result")?.optInt(0, -1) ?: -1
        if (commitStatus != 0) {
            return@withContext RouterOperationOutcome(
                success = false,
                message = "UCI commit failed (status $commitStatus).",
                confirmedSupported = true
            )
        }
        // Best-effort dnsmasq reload
        callUbusRaw(
            baseUrl = session.gatewayUrl,
            sessionId = session.authTokenOrBasicHeader,
            obj = "luci",
            method = "setInitAction",
            arg = JSONObject().apply {
                put("name", "dnsmasq")
                put("action", "restart")
            },
            client = httpClient
        )
        RouterOperationOutcome(
            success = true,
            message = "Updated OpenWrt dnsmasq upstream DNS servers to ${servers.joinToString(", ")}.",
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

    override suspend fun rebootRouter(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || session.authTokenOrBasicHeader.isBlank()) {
            return@withContext RouterOperationOutcome(false, "Authenticate with OpenWrt first.", false)
        }
        val resp = callUbusRaw(
            baseUrl = session.gatewayUrl,
            sessionId = session.authTokenOrBasicHeader,
            obj = "system",
            method = "reboot",
            arg = JSONObject(),
            client = httpClient
        )
        val status = resp?.optJSONArray("result")?.optInt(0, -1) ?: -1
        if (status == 0) {
            RouterOperationOutcome(true, "Reboot command accepted by OpenWrt router.", true)
        } else {
            RouterOperationOutcome(false, "OpenWrt denied reboot command (uBUS status $status).", false)
        }
    }

    private fun queryClients(
        baseUrl: String,
        sessionId: String,
        client: OkHttpClient
    ): List<RouterDeviceClient>? {
        val hints = callUbusObject(baseUrl, sessionId, "luci-rpc", "getHostHints", JSONObject(), client)
        if (hints != null) {
            val out = mutableListOf<RouterDeviceClient>()
            val keys = hints.keys()
            while (keys.hasNext()) {
                val mac = keys.next()
                val item = hints.optJSONObject(mac) ?: continue
                val ipv4s = item.optJSONArray("ipaddrs")
                val ip = ipv4s?.optString(0).orEmpty().ifBlank {
                    item.optJSONArray("ip6addrs")?.optString(0).orEmpty()
                }
                val name = item.optString("name").ifBlank { "LAN Device" }
                if (ip.isNotBlank() || mac.isNotBlank()) {
                    out += RouterDeviceClient(
                        name = name,
                        ipAddress = ip.ifBlank { "Unknown IP" },
                        macAddress = mac.uppercase(),
                        interfaceHint = "OpenWrt Host Hint"
                    )
                }
            }
            return out
        }

        val dhcp = callUbusObject(baseUrl, sessionId, "luci-rpc", "getDHCPLeases", JSONObject(), client)
            ?: return null
        val leases = dhcp.optJSONArray("dhcp_leases") ?: JSONArray()
        val out = mutableListOf<RouterDeviceClient>()
        for (i in 0 until leases.length()) {
            val lease = leases.optJSONObject(i) ?: continue
            out += RouterDeviceClient(
                name = lease.optString("hostname").ifBlank { "DHCP Client" },
                ipAddress = lease.optString("ipaddr"),
                macAddress = lease.optString("macaddr").uppercase(),
                interfaceHint = "DHCP Lease"
            )
        }
        return out
    }

    private fun queryDns(
        baseUrl: String,
        sessionId: String,
        client: OkHttpClient
    ): RouterDnsConfig? {
        val uci = callUbusObject(
            baseUrl = baseUrl,
            sessionId = sessionId,
            obj = "uci",
            method = "get",
            arg = JSONObject().apply { put("config", "dhcp") },
            client = client
        ) ?: return null
        val values = uci.optJSONObject("values") ?: return null
        val servers = mutableListOf<String>()
        val keys = values.keys()
        while (keys.hasNext()) {
            val secKey = keys.next()
            val sec = values.optJSONObject(secKey) ?: continue
            if (sec.optString(".type") == "dnsmasq") {
                val srvArr = sec.optJSONArray("server")
                if (srvArr != null) {
                    for (i in 0 until srvArr.length()) {
                        val entry = srvArr.optString(i)
                        if (entry.isNotBlank()) servers += entry
                    }
                } else {
                    val single = sec.optString("server")
                    if (single.isNotBlank()) servers += single
                }
            }
        }
        return RouterDnsConfig(
            upstreamServers = servers.distinct(),
            sourceNote = if (servers.isEmpty()) "Using WAN / ISP default DNS in dnsmasq" else "Configured in OpenWrt /etc/config/dhcp"
        )
    }

    private fun queryWifi(
        baseUrl: String,
        sessionId: String,
        client: OkHttpClient
    ): RouterWifiSummary? {
        val uci = callUbusObject(
            baseUrl = baseUrl,
            sessionId = sessionId,
            obj = "uci",
            method = "get",
            arg = JSONObject().apply { put("config", "wireless") },
            client = client
        ) ?: return null
        val values = uci.optJSONObject("values") ?: return null
        var ssid = ""
        var encryption = ""
        var channel = ""
        var band = ""
        var enabled: Boolean? = null
        val keys = values.keys()
        while (keys.hasNext()) {
            val sec = values.optJSONObject(keys.next()) ?: continue
            when (sec.optString(".type")) {
                "wifi-iface" -> if (ssid.isBlank()) {
                    ssid = sec.optString("ssid")
                    encryption = sec.optString("encryption")
                    if (sec.has("disabled")) {
                        enabled = sec.optString("disabled") != "1"
                    }
                }
                "wifi-device" -> if (channel.isBlank()) {
                    channel = sec.optString("channel")
                    band = sec.optString("band").ifBlank { sec.optString("hwmode") }
                }
            }
        }
        return if (ssid.isNotBlank() || channel.isNotBlank()) {
            RouterWifiSummary(
                ssid = ssid.ifBlank { "Configured Wireless Interface" },
                band = band,
                channel = channel,
                encryption = encryption.ifBlank { "Standard" },
                enabled = enabled
            )
        } else {
            null
        }
    }

    private fun callUbusObject(
        baseUrl: String,
        sessionId: String,
        obj: String,
        method: String,
        arg: JSONObject,
        client: OkHttpClient
    ): JSONObject? {
        val raw = callUbusRaw(baseUrl, sessionId, obj, method, arg, client) ?: return null
        val res = raw.optJSONArray("result") ?: return null
        if (res.optInt(0, -1) != 0) return null
        return res.optJSONObject(1)
    }

    private fun callUbusRaw(
        baseUrl: String,
        sessionId: String,
        obj: String,
        method: String,
        arg: JSONObject,
        client: OkHttpClient
    ): JSONObject? {
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", "call")
            put("params", JSONArray().apply {
                put(sessionId)
                put(obj)
                put(method)
                put(arg)
            })
        }
        return executeUbus(baseUrl, payload, client)
    }

    private fun executeUbus(
        baseUrl: String,
        body: JSONObject,
        client: OkHttpClient
    ): JSONObject? = runCatching {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/ubus")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) null else JSONObject(raw)
        }
    }.getOrNull()

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
