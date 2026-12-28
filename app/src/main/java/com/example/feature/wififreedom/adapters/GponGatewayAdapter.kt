package com.example.feature.wififreedom.adapters

import com.example.feature.wififreedom.MappedAdminPasswordForm
import com.example.feature.wififreedom.MappedButton
import com.example.feature.wififreedom.MappedFilterEntry
import com.example.feature.wififreedom.MappedFormField
import com.example.feature.wififreedom.MappedGenericForm
import com.example.feature.wififreedom.MappedRouterPage
import com.example.feature.wififreedom.MappedTableDescriptor
import com.example.feature.wififreedom.RouterAuthSession
import com.example.feature.wififreedom.RouterCapabilities
import com.example.feature.wififreedom.RouterDeviceClient
import com.example.feature.wififreedom.RouterMapSanitizer
import com.example.feature.wififreedom.RouterProbeResult
import com.example.feature.wififreedom.RouterSettingType
import com.example.feature.wififreedom.RouterStatusEntry
import com.example.feature.wififreedom.RouterVendorId
import com.example.feature.wififreedom.RouterWifiSummary
import com.example.feature.wififreedom.WebMenuDestination
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure-Kotlin inspection result parsed from the live in-app WebView DOM (never guessed URLs or invented fields).
 */
data class WebDomEvaluationSnapshot(
    val currentUrl: String = "",
    val hasLoginForm: Boolean = false,
    val hasLoginError: Boolean = false,
    val loginErrorMessage: String = "",
    val hasLogoutControl: Boolean = false,
    val menuLinks: List<WebMenuDestination> = emptyList(),
    val statusEntries: List<RouterStatusEntry> = emptyList(),
    val connectedClients: List<RouterDeviceClient> = emptyList(),
    val wifiSummary: RouterWifiSummary? = null,
    val rebootControlFound: Boolean = false,
    val rebootDocKey: String = "",
    val rebootElementSelector: String = "",
    val mappedPages: List<MappedRouterPage> = emptyList(),
    val macFilterForm: MappedGenericForm? = null,
    val macFilterEntries: List<MappedFilterEntry> = emptyList(),
    val urlFilterForm: MappedGenericForm? = null,
    val urlFilterEntries: List<MappedFilterEntry> = emptyList(),
    val adminPasswordForm: MappedAdminPasswordForm? = null,
    val dnsForm: MappedGenericForm? = null,
    val parentalControlForm: MappedGenericForm? = null,
    val portForwardingForm: MappedGenericForm? = null,
    val qosForm: MappedGenericForm? = null,
    val guestWifiForm: MappedGenericForm? = null
) {
    val isLikelyLoggedIn: Boolean
        get() = !hasLoginForm && !hasLoginError && (
            hasLogoutControl ||
                menuLinks.size >= 2 ||
                statusEntries.isNotEmpty() ||
                wifiSummary != null ||
                connectedClients.isNotEmpty() ||
                macFilterForm != null ||
                urlFilterForm != null ||
                adminPasswordForm != null ||
                dnsForm != null ||
                parentalControlForm != null ||
                portForwardingForm != null ||
                qosForm != null ||
                guestWifiForm != null
            )
}

/**
 * GPON Home Gateway adapter (e.g. 192.168.1.254 /login.cgi and similar ONT web portals).
 * All interactive reading, menu navigation, Wi-Fi edits, and restart actions are driven
 * directly from the real DOM loaded inside the persistent in-app WebView—never invented endpoints.
 */
@Singleton
class GponGatewayAdapter @Inject constructor() : RouterAdapter {

    override val vendorId: RouterVendorId = RouterVendorId.GPON_GATEWAY
    override val displayName: String = RouterVendorId.GPON_GATEWAY.displayName
    override val protocolLabel: String = "WebView Portal"
    override val isProtocolInteractive: Boolean = true

    override fun detectConfidence(probe: RouterProbeResult): Int {
        val text = RouterCompatibilityEngine.combineProbeText(probe)
        val urlText = "${probe.preferredAdminUrl.orEmpty()} ${probe.reachableHttpUrl.orEmpty()} ${probe.reachableHttpsUrl.orEmpty()}".lowercase()
        val gw = probe.gatewayIp.orEmpty().trim()
        var score = 0
        if (text.contains("gpon home gateway") || (text.contains("gpon") && text.contains("home gateway"))) {
            score = maxOf(score, 94)
        }
        if (text.contains("login.cgi") || urlText.contains("login.cgi")) {
            score = maxOf(score, 92)
        }
        if (gw == GPON_DEFAULT_GATEWAY && (text.contains("gpon") || text.contains("gateway") || text.contains("ont") || text.isBlank())) {
            score = maxOf(score, 87)
        }
        if (text.contains("gpon") && (text.contains("boa") || text.contains("mini_httpd"))) {
            score = maxOf(score, 89)
        }
        return score
    }

    override fun advertisedCapabilities(probe: RouterProbeResult): RouterCapabilities =
        RouterCapabilities() // Unlocked strictly after WebView login & real DOM discovery

    override suspend fun authenticateAndProbeCapabilities(
        gatewayUrl: String,
        username: String,
        password: String,
        trustedSha256: String?,
        httpClientFactory: (String?) -> OkHttpClient
    ): RouterAuthSession {
        // GPON Home Gateway authentication executes inside the persistent in-app WebView
        // via RouterAuthenticationManager + RouterWebSessionController.
        return RouterAuthSession(
            isAuthenticated = false,
            gatewayUrl = gatewayUrl,
            vendorId = vendorId,
            protocolUsed = protocolLabel,
            statusMessage = "Sign in through the router web page.",
            readOnlyReason = "GPON Home Gateway uses its interactive WebView login portal."
        )
    }

    companion object {
        const val GPON_DEFAULT_GATEWAY = "192.168.1.254"

        private val MAC_REGEX = Regex("\\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\\b")
        private val IPV4_REGEX = Regex("\\b(?:(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\b")

        fun parseDomSnapshotJson(rawJson: String): WebDomEvaluationSnapshot? {
            val cleaned = rawJson.trim().let { raw ->
                if (raw.startsWith("\"") && raw.endsWith("\"")) {
                    runCatching { JSONObject("{\"v\":$raw}").getString("v") }.getOrNull() ?: raw
                } else {
                    raw
                }
            }
            val obj = runCatching { JSONObject(cleaned) }.getOrNull() ?: return null
            val menuLinks = parseMenuArray(obj.optJSONArray("menuLinks"))
            val statusEntries = parseStatusArray(obj.optJSONArray("statusRows"))
            val clients = parseClientsArray(obj.optJSONArray("deviceRows"))
            val wifiObj = obj.optJSONObject("wifiForm")
            val wifiSummary = if (wifiObj != null && wifiObj.optString("ssidField").isNotBlank()) {
                RouterWifiSummary(
                    ssid = wifiObj.optString("ssidValue"),
                    band = wifiObj.optString("bandValue"),
                    channel = wifiObj.optString("channelValue"),
                    encryption = wifiObj.optString("securityValue"),
                    enabled = if (wifiObj.has("enabledValue")) wifiObj.optBoolean("enabledValue") else null,
                    formIndex = wifiObj.optInt("formIndex", -1),
                    docKey = wifiObj.optString("docKey"),
                    ssidFieldName = wifiObj.optString("ssidField"),
                    passwordFieldName = wifiObj.optString("passwordField"),
                    enabledFieldName = wifiObj.optString("enabledField"),
                    submitLabel = wifiObj.optString("submitLabel")
                )
            } else {
                null
            }
            return WebDomEvaluationSnapshot(
                currentUrl = obj.optString("url"),
                hasLoginForm = obj.optBoolean("hasLoginForm", false),
                hasLoginError = obj.optBoolean("hasLoginError", false),
                loginErrorMessage = obj.optString("loginErrorMessage"),
                hasLogoutControl = obj.optBoolean("hasLogoutControl", false),
                menuLinks = menuLinks,
                statusEntries = statusEntries,
                connectedClients = clients,
                wifiSummary = wifiSummary,
                rebootControlFound = obj.optBoolean("rebootFound", false),
                rebootDocKey = obj.optString("rebootDocKey"),
                rebootElementSelector = obj.optString("rebootSelector"),
                mappedPages = parseMappedPages(obj.optJSONArray("mappedPages")),
                macFilterForm = parseGenericForm(obj.optJSONObject("macFilterForm")),
                macFilterEntries = parseFilterEntries(obj.optJSONArray("macFilterEntries")),
                urlFilterForm = parseGenericForm(obj.optJSONObject("urlFilterForm")),
                urlFilterEntries = parseFilterEntries(obj.optJSONArray("urlFilterEntries")),
                adminPasswordForm = parseAdminPasswordForm(obj.optJSONObject("adminPasswordForm")),
                dnsForm = parseGenericForm(obj.optJSONObject("dnsForm")),
                parentalControlForm = parseGenericForm(obj.optJSONObject("parentalForm")),
                portForwardingForm = parseGenericForm(obj.optJSONObject("portForwardForm")),
                qosForm = parseGenericForm(obj.optJSONObject("qosForm")),
                guestWifiForm = parseGenericForm(obj.optJSONObject("guestWifiForm"))
            )
        }

        private fun parseMappedPages(arr: JSONArray?): List<MappedRouterPage> {
            if (arr == null) return emptyList()
            val out = mutableListOf<MappedRouterPage>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fields = mutableListOf<MappedFormField>()
                val fArr = obj.optJSONArray("fields")
                if (fArr != null) {
                    for (j in 0 until fArr.length()) {
                        val fo = fArr.optJSONObject(j) ?: continue
                        fields += MappedFormField(
                            name = fo.optString("name"),
                            id = fo.optString("id"),
                            type = fo.optString("type", "text"),
                            label = fo.optString("label"),
                            formIndex = fo.optInt("formIndex", 0),
                            isSensitive = fo.optBoolean("sensitive", false)
                        )
                    }
                }
                val buttons = mutableListOf<MappedButton>()
                val bArr = obj.optJSONArray("buttons")
                if (bArr != null) {
                    for (j in 0 until bArr.length()) {
                        val bo = bArr.optJSONObject(j) ?: continue
                        buttons += MappedButton(
                            label = bo.optString("label"),
                            name = bo.optString("name"),
                            id = bo.optString("id"),
                            type = bo.optString("type", "button"),
                            formIndex = bo.optInt("formIndex", -1)
                        )
                    }
                }
                val tables = mutableListOf<MappedTableDescriptor>()
                val tArr = obj.optJSONArray("tables")
                if (tArr != null) {
                    for (j in 0 until tArr.length()) {
                        val to = tArr.optJSONObject(j) ?: continue
                        val hArr = to.optJSONArray("headers")
                        val headers = if (hArr != null) {
                            (0 until hArr.length()).mapNotNull { hIdx -> hArr.optString(hIdx).takeIf { it.isNotBlank() } }
                        } else {
                            emptyList()
                        }
                        tables += MappedTableDescriptor(headers = headers, rowCount = to.optInt("rowCount", 0))
                    }
                }
                val sanitized = RouterMapSanitizer.sanitizePage(
                    MappedRouterPage(
                        pagePath = obj.optString("path"),
                        frameKey = obj.optString("frame", "0"),
                        pageTitle = obj.optString("title"),
                        fields = fields,
                        buttons = buttons,
                        tables = tables,
                        detectedCategory = obj.optString("category")
                    )
                )
                if (sanitized.fields.isNotEmpty() || sanitized.buttons.isNotEmpty() || sanitized.tables.isNotEmpty()) {
                    out += sanitized
                }
            }
            return out
        }

        private fun parseGenericForm(obj: JSONObject?): MappedGenericForm? {
            if (obj == null) return null
            val fArr = obj.optJSONArray("fields")
            val fields = mutableListOf<MappedFormField>()
            if (fArr != null) {
                for (i in 0 until fArr.length()) {
                    val fo = fArr.optJSONObject(i) ?: continue
                    fields += RouterMapSanitizer.sanitizeField(
                        MappedFormField(
                            name = fo.optString("name"),
                            id = fo.optString("id"),
                            type = fo.optString("type", "text"),
                            label = fo.optString("label"),
                            formIndex = fo.optInt("formIndex", obj.optInt("formIndex", 0)),
                            isSensitive = fo.optBoolean("sensitive", false)
                        )
                    )
                }
            }
            if (fields.isEmpty()) return null
            return MappedGenericForm(
                formIndex = obj.optInt("formIndex", 0),
                docKey = obj.optString("docKey", "0"),
                pagePath = RouterMapSanitizer.sanitizePath(obj.optString("pagePath")),
                actionPath = RouterMapSanitizer.sanitizePath(obj.optString("actionPath")),
                fields = fields,
                submitLabel = obj.optString("submitLabel"),
                category = obj.optString("category")
            )
        }

        private fun parseAdminPasswordForm(obj: JSONObject?): MappedAdminPasswordForm? {
            if (obj == null) return null
            val newField = obj.optString("newPasswordField").trim()
            if (newField.isBlank()) return null
            return MappedAdminPasswordForm(
                formIndex = obj.optInt("formIndex", 0),
                docKey = obj.optString("docKey", "0"),
                pagePath = RouterMapSanitizer.sanitizePath(obj.optString("pagePath")),
                currentPasswordField = obj.optString("currentPasswordField").trim(),
                newPasswordField = newField,
                confirmPasswordField = obj.optString("confirmPasswordField").trim(),
                usernameField = obj.optString("usernameField").trim(),
                submitLabel = obj.optString("submitLabel").trim()
            )
        }

        private fun parseFilterEntries(arr: JSONArray?): List<MappedFilterEntry> {
            if (arr == null) return emptyList()
            val out = mutableListOf<MappedFilterEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val value = o.optString("value").trim()
                if (value.isBlank()) continue
                out += MappedFilterEntry(
                    id = o.optString("id").ifBlank { "${i}_$value" },
                    value = value,
                    label = o.optString("label").trim(),
                    enabled = o.optBoolean("enabled", true),
                    docKey = o.optString("docKey", "0"),
                    deleteSelector = o.optString("deleteSelector"),
                    toggleSelector = o.optString("toggleSelector")
                )
            }
            return out
        }

        private fun parseMenuArray(arr: JSONArray?): List<WebMenuDestination> {
            if (arr == null) return emptyList()
            val out = mutableListOf<WebMenuDestination>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val label = item.optString("label").trim()
                val url = item.optString("url").trim()
                val docKey = item.optString("docKey").trim()
                val domId = item.optString("domId").trim()
                if (label.isBlank() || (url.isBlank() && domId.isBlank())) continue
                val key = "${label.lowercase()}|$url|$domId"
                if (seen.add(key)) {
                    out += WebMenuDestination(
                        label = label,
                        url = url,
                        docKey = docKey,
                        domId = domId,
                        settingType = classifySettingType(label, url)
                    )
                }
            }
            return out
        }

        fun classifySettingType(label: String, url: String = ""): RouterSettingType? {
            val combined = "$label $url".lowercase()
            return when {
                combined.contains("reboot") || combined.contains("restart") -> RouterSettingType.RESTART_ROUTER
                combined.contains("admin password") || combined.contains("account") || combined.contains("user manage") || combined.contains("change password") || combined.contains("login password") -> RouterSettingType.ADMIN_PASSWORD
                combined.contains("url filter") || combined.contains("website") || combined.contains("domain filter") || combined.contains("web filter") -> RouterSettingType.URL_FILTER
                combined.contains("wlan") || combined.contains("wi-fi") || combined.contains("wifi") || combined.contains("wireless") || combined.contains("ssid") -> RouterSettingType.WIFI_NAME_PASSWORD
                combined.contains("mac filter") || combined.contains("access control") || combined.contains("blacklist") || combined.contains("block") -> RouterSettingType.BLOCKED_DEVICES
                combined.contains("parent") || combined.contains("schedule") || combined.contains("time limit") -> RouterSettingType.PARENTAL_CONTROL
                combined.contains("qos") || combined.contains("bandwidth") || combined.contains("speed") || combined.contains("traffic") -> RouterSettingType.SPEED_LIMITS
                combined.contains("dns") -> RouterSettingType.DNS
                combined.contains("port") || combined.contains("virtual server") || combined.contains("nat") || combined.contains("dmz") -> RouterSettingType.PORT_FORWARDING
                combined.contains("firewall") || combined.contains("security") || combined.contains("alg") || combined.contains("dos") -> RouterSettingType.FIREWALL
                combined.contains("backup") || combined.contains("restore") || combined.contains("config") -> RouterSettingType.BACKUP_RESTORE
                combined.contains("status") || combined.contains("device info") || combined.contains("summary") || combined.contains("pon") -> RouterSettingType.STATUS
                else -> null
            }
        }

        fun findBestMenuDestination(
            links: List<WebMenuDestination>,
            vararg keywords: String
        ): WebMenuDestination? {
            for (kw in keywords) {
                val lower = kw.lowercase()
                links.firstOrNull { it.label.lowercase() == lower }?.let { return it }
            }
            for (kw in keywords) {
                val lower = kw.lowercase()
                links.firstOrNull {
                    it.label.lowercase().contains(lower) || it.url.lowercase().contains(lower)
                }?.let { return it }
            }
            return null
        }

        private fun parseStatusArray(arr: JSONArray?): List<RouterStatusEntry> {
            if (arr == null) return emptyList()
            val out = mutableListOf<RouterStatusEntry>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val label = item.optString("label").trim().trimEnd(':').take(60)
                val value = item.optString("value").trim().take(120)
                if (label.isBlank() || value.isBlank()) continue
                if (label.equals(value, ignoreCase = true)) continue
                if (seen.add(label.lowercase())) {
                    out += RouterStatusEntry(label = label, value = value)
                }
            }
            return out
        }

        private fun parseClientsArray(arr: JSONArray?): List<RouterDeviceClient> {
            if (arr == null) return emptyList()
            val out = mutableListOf<RouterDeviceClient>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val cellsArr = arr.optJSONArray(i) ?: continue
                val cells = (0 until cellsArr.length()).map { idx ->
                    cellsArr.optString(idx).trim()
                }.filter { it.isNotBlank() }
                if (cells.isEmpty()) continue
                val joined = cells.joinToString(" | ")
                val mac = MAC_REGEX.find(joined)?.value?.uppercase().orEmpty()
                val ip = IPV4_REGEX.find(joined)?.value.orEmpty()
                if (mac.isBlank() && ip.isBlank()) continue
                val candidateName = cells.firstOrNull { cell ->
                    cell != mac &&
                        cell != ip &&
                        !MAC_REGEX.matches(cell) &&
                        !IPV4_REGEX.matches(cell) &&
                        !cell.all { it.isDigit() || it == ':' || it == '-' || it == ' ' } &&
                        !cell.equals("active", ignoreCase = true) &&
                        !cell.equals("online", ignoreCase = true) &&
                        !cell.equals("connected", ignoreCase = true) &&
                        !cell.equals("lan", ignoreCase = true) &&
                        !cell.equals("wlan", ignoreCase = true)
                } ?: "Device"
                val iface = cells.firstOrNull {
                    it.contains("wlan", ignoreCase = true) ||
                        it.contains("lan", ignoreCase = true) ||
                        it.contains("wifi", ignoreCase = true) ||
                        it.contains("eth", ignoreCase = true)
                }.orEmpty()
                val key = "${ip.ifBlank { mac }}|$mac"
                if (seen.add(key)) {
                    out += RouterDeviceClient(
                        name = candidateName,
                        ipAddress = ip.ifBlank { "Unknown IP" },
                        macAddress = mac,
                        interfaceHint = iface
                    )
                }
            }
            return out
        }
    }
}
