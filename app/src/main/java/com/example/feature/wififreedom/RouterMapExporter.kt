package com.example.feature.wififreedom

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

@Immutable
data class MappedFormField(
    val name: String,
    val id: String = "",
    val type: String = "text",
    val label: String = "",
    val formIndex: Int = 0,
    val isSensitive: Boolean = false
)

@Immutable
data class MappedButton(
    val label: String,
    val name: String = "",
    val id: String = "",
    val type: String = "button",
    val formIndex: Int = -1
)

@Immutable
data class MappedTableDescriptor(
    val headers: List<String> = emptyList(),
    val rowCount: Int = 0
)

@Immutable
data class MappedRouterPage(
    val pagePath: String,
    val frameKey: String = "0",
    val pageTitle: String = "",
    val fields: List<MappedFormField> = emptyList(),
    val buttons: List<MappedButton> = emptyList(),
    val tables: List<MappedTableDescriptor> = emptyList(),
    val detectedCategory: String = ""
)

@Immutable
data class MappedGenericForm(
    val formIndex: Int = -1,
    val docKey: String = "0",
    val pagePath: String = "",
    val actionPath: String = "",
    val fields: List<MappedFormField> = emptyList(),
    val submitLabel: String = "",
    val category: String = ""
)

@Immutable
data class MappedAdminPasswordForm(
    val formIndex: Int = -1,
    val docKey: String = "0",
    val pagePath: String = "",
    val currentPasswordField: String = "",
    val newPasswordField: String = "",
    val confirmPasswordField: String = "",
    val usernameField: String = "",
    val submitLabel: String = ""
)

@Immutable
data class MappedFilterEntry(
    val id: String,
    val value: String,
    val label: String = "",
    val enabled: Boolean = true,
    val docKey: String = "0",
    val deleteSelector: String = "",
    val toggleSelector: String = ""
)

/**
 * Sanitizes router map captures so passwords, tokens, serial numbers, MAC addresses,
 * IP addresses, and query string values are NEVER included in exported maps.
 */
object RouterMapSanitizer {
    private val IPV4_REGEX = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")
    private val IPV6_REGEX = Regex("""\b(?:[0-9A-Fa-f]{1,4}:){2,7}[0-9A-Fa-f]{0,4}\b""")
    private val MAC_REGEX = Regex("""\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b""")
    private val LONG_HEX_OR_TOKEN_REGEX = Regex("""\b[0-9A-Fa-f]{16,}\b|\b[A-Za-z0-9_-]{24,}\b""")
    private val SERIAL_VALUE_REGEX = Regex("""(?i)\b(?:sn|serial|gpon[_-]?sn|imei|ont[_-]?id)[:=\s#-]*[A-Za-z0-9_-]{6,}\b""")

    private val SENSITIVE_FIELD_KEYWORDS = listOf(
        "pass", "pwd", "psk", "wpa", "wep", "pin", "secret", "token", "csrf",
        "nonce", "session", "sid", "auth", "cookie", "key", "serial", "gpon_sn",
        "mac", "bssid", "imei", "loid"
    )

    fun isSensitiveName(nameOrLabel: String): Boolean {
        val low = nameOrLabel.lowercase()
        return SENSITIVE_FIELD_KEYWORDS.any { low.contains(it) }
    }

    /**
     * Strips scheme, host, IP, port, query values, and fragments — keeping only the clean page path.
     * Query parameter keys are sanitized to `[param]` placeholders only if needed; values are dropped.
     */
    fun sanitizePath(rawUrlOrPath: String): String {
        val trimmed = rawUrlOrPath.trim()
        if (trimmed.isBlank()) return "/"
        val parsedPath = runCatching {
            val uri = URI(trimmed)
            uri.rawPath?.takeIf { it.isNotBlank() } ?: "/"
        }.getOrElse {
            trimmed
                .replace(Regex("""^https?://[^/]+""", RegexOption.IGNORE_CASE), "")
                .substringBefore('?')
                .substringBefore('#')
                .ifBlank { "/" }
        }
        val clean = sanitizeText(parsedPath)
        return if (clean.startsWith("/")) clean else "/$clean"
    }

    fun sanitizeText(raw: String, maxLen: Int = 80): String {
        if (raw.isBlank()) return ""
        var s = raw.replace(Regex("""\s+"""), " ").trim()
        s = MAC_REGEX.replace(s, "[MAC]")
        s = IPV4_REGEX.replace(s, "[IP]")
        s = IPV6_REGEX.replace(s, "[IP6]")
        s = SERIAL_VALUE_REGEX.replace(s, "[SERIAL]")
        s = LONG_HEX_OR_TOKEN_REGEX.replace(s, "[REDACTED]")
        if (s.length > maxLen) s = s.take(maxLen).trimEnd()
        return s
    }

    fun sanitizeField(field: MappedFormField): MappedFormField {
        val sensitive = field.isSensitive ||
            field.type.equals("password", ignoreCase = true) ||
            isSensitiveName(field.name) ||
            isSensitiveName(field.id) ||
            isSensitiveName(field.label)
        return MappedFormField(
            name = sanitizeText(field.name, 64),
            id = sanitizeText(field.id, 64),
            type = sanitizeText(field.type.lowercase(), 24).ifBlank { "text" },
            label = sanitizeText(field.label, 64),
            formIndex = field.formIndex.coerceAtLeast(0),
            isSensitive = sensitive
        )
    }

    fun sanitizeButton(btn: MappedButton): MappedButton = MappedButton(
        label = sanitizeText(btn.label, 48),
        name = sanitizeText(btn.name, 64),
        id = sanitizeText(btn.id, 64),
        type = sanitizeText(btn.type.lowercase(), 24).ifBlank { "button" },
        formIndex = btn.formIndex
    )

    fun sanitizePage(page: MappedRouterPage): MappedRouterPage {
        val cleanFields = page.fields
            .map { sanitizeField(it) }
            .filter { it.name.isNotBlank() || it.id.isNotBlank() || it.label.isNotBlank() }
            .distinctBy { "${it.formIndex}|${it.name}|${it.id}|${it.type}" }
            .take(80)
        val cleanButtons = page.buttons
            .map { sanitizeButton(it) }
            .filter { it.label.isNotBlank() || it.name.isNotBlank() || it.id.isNotBlank() }
            .distinctBy { "${it.formIndex}|${it.label}|${it.name}|${it.type}" }
            .take(40)
        val cleanTables = page.tables
            .map { tbl ->
                MappedTableDescriptor(
                    headers = tbl.headers
                        .map { sanitizeText(it, 40) }
                        .filter { it.isNotBlank() }
                        .take(12),
                    rowCount = tbl.rowCount.coerceAtLeast(0)
                )
            }
            .filter { it.headers.isNotEmpty() }
            .take(12)

        return MappedRouterPage(
            pagePath = sanitizePath(page.pagePath),
            frameKey = page.frameKey.ifBlank { "0" },
            pageTitle = sanitizeText(page.pageTitle, 64),
            fields = cleanFields,
            buttons = cleanButtons,
            tables = cleanTables,
            detectedCategory = sanitizeText(page.detectedCategory, 32)
        )
    }

    fun mergePage(
        existing: List<MappedRouterPage>,
        incoming: MappedRouterPage
    ): List<MappedRouterPage> {
        val clean = sanitizePage(incoming)
        if (clean.fields.isEmpty() && clean.buttons.isEmpty() && clean.tables.isEmpty()) {
            return existing
        }
        val key = "${clean.pagePath}|${clean.frameKey}"
        val idx = existing.indexOfFirst { "${it.pagePath}|${it.frameKey}" == key }
        if (idx < 0) return (existing + clean).takeLast(60)
        val old = existing[idx]
        val merged = old.copy(
            pageTitle = clean.pageTitle.ifBlank { old.pageTitle },
            detectedCategory = clean.detectedCategory.ifBlank { old.detectedCategory },
            fields = (old.fields + clean.fields)
                .distinctBy { "${it.formIndex}|${it.name}|${it.id}|${it.type}" }
                .take(80),
            buttons = (old.buttons + clean.buttons)
                .distinctBy { "${it.formIndex}|${it.label}|${it.name}|${it.type}" }
                .take(40),
            tables = (old.tables + clean.tables)
                .distinctBy { it.headers.joinToString("|").lowercase() }
                .take(12)
        )
        return existing.toMutableList().apply { set(idx, merged) }
    }
}

object RouterMapExporter {
    fun exportToJson(
        routerLabel: String,
        pages: List<MappedRouterPage>,
        menuPaths: List<WebMenuDestination> = emptyList()
    ): String {
        val root = JSONObject()
        root.put("schema", "a2z_router_map_v1")
        root.put("sanitized", true)
        root.put(
            "privacyNote",
            "Passwords, tokens, serial numbers, MAC addresses, IP addresses, query values, and field values have been removed."
        )
        root.put("routerType", RouterMapSanitizer.sanitizeText(routerLabel, 64))
        root.put("pageCount", pages.size)

        val menuArr = JSONArray()
        menuPaths
            .map { dest ->
                RouterMapSanitizer.sanitizeText(dest.label, 48) to
                    if (dest.url.isNotBlank()) RouterMapSanitizer.sanitizePath(dest.url) else ""
            }
            .distinctBy { "${it.first.lowercase()}|${it.second}" }
            .take(80)
            .forEach { (label, path) ->
                if (label.isNotBlank()) {
                    menuArr.put(
                        JSONObject()
                            .put("label", label)
                            .put("path", path)
                    )
                }
            }
        root.put("menuItems", menuArr)

        val pagesArr = JSONArray()
        pages.forEach { raw ->
            val p = RouterMapSanitizer.sanitizePage(raw)
            val pObj = JSONObject()
            pObj.put("path", p.pagePath)
            pObj.put("frame", p.frameKey)
            if (p.pageTitle.isNotBlank()) pObj.put("title", p.pageTitle)
            if (p.detectedCategory.isNotBlank()) pObj.put("category", p.detectedCategory)

            val fArr = JSONArray()
            p.fields.forEach { f ->
                fArr.put(
                    JSONObject()
                        .put("name", f.name)
                        .put("id", f.id)
                        .put("type", f.type)
                        .put("label", f.label)
                        .put("formIndex", f.formIndex)
                        .put("sensitive", f.isSensitive)
                )
            }
            pObj.put("fields", fArr)

            val bArr = JSONArray()
            p.buttons.forEach { b ->
                bArr.put(
                    JSONObject()
                        .put("label", b.label)
                        .put("name", b.name)
                        .put("id", b.id)
                        .put("type", b.type)
                        .put("formIndex", b.formIndex)
                )
            }
            pObj.put("buttons", bArr)

            val tArr = JSONArray()
            p.tables.forEach { t ->
                val hArr = JSONArray()
                t.headers.forEach { hArr.put(it) }
                tArr.put(
                    JSONObject()
                        .put("headers", hArr)
                        .put("rowCount", t.rowCount)
                )
            }
            pObj.put("tables", tArr)
            pagesArr.put(pObj)
        }
        root.put("pages", pagesArr)
        return root.toString(2).replace("\\/", "/")
    }

    /**
     * Masks sensitive values for old -> new confirmation dialogs so raw passwords are never shown or logged.
     */
    fun formatConfirmationChangeRow(
        label: String,
        oldValue: String,
        newValue: String,
        isSecret: Boolean = false
    ): String {
        return if (isSecret) {
            val status = if (newValue.isNotBlank()) "Changed" else "Unchanged"
            "$label: (hidden) -> $status"
        } else {
            val oldClean = oldValue.ifBlank { "(empty)" }
            val newClean = newValue.ifBlank { "(empty)" }
            "$label: $oldClean -> $newClean"
        }
    }

    /**
     * Hard safety check: never allow MAC filter to block this phone.
     */
    fun isBlockingThisPhone(
        targetMac: String,
        targetIp: String?,
        phoneLocalIp: String?,
        knownDevices: List<LocalSubnetDevice>
    ): Boolean {
        val normTargetMac = targetMac.trim().uppercase()
        val normTargetIp = targetIp?.trim().orEmpty()
        val normPhoneIp = phoneLocalIp?.trim().orEmpty()

        if (normTargetIp.isNotBlank() && normPhoneIp.isNotBlank() && normTargetIp == normPhoneIp) {
            return true
        }
        val thisPhoneDevice = knownDevices.firstOrNull { it.isThisPhone }
        if (thisPhoneDevice != null) {
            if (normTargetIp.isNotBlank() && thisPhoneDevice.ipAddress == normTargetIp) {
                return true
            }
            if (normTargetMac.isNotBlank() &&
                thisPhoneDevice.macAddress.isNotBlank() &&
                thisPhoneDevice.macAddress.equals(normTargetMac, ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }
}
