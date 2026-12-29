package com.example.feature.vpn

import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale

data class ParsedEndpoint(
    val host: String,
    val port: Int,
    val proto: String
)

/**
 * Pure Kotlin .ovpn decoder, endpoint extractor, and OpenVPN3 config sanitizer.
 * Strips desktop/Windows-only directives that cause OpenVPN3 eval_config warnings/errors
 * while preserving embedded <ca>, <cert>, <key>, and <tls-auth> / <tls-crypt> blocks.
 */
object VpnConfigSanitizer {

    private val remoteRegex = Regex("^remote\\s+([^\\s]+)(?:\\s+(\\d+))?(?:\\s+(tcp|udp|tcp-client|udp4|tcp4))?", RegexOption.IGNORE_CASE)
    private val protoRegex = Regex("^proto\\s+(tcp|udp|tcp-client|tcp4|udp4)", RegexOption.IGNORE_CASE)

    fun decodeBase64Config(base64Raw: String): String? {
        val cleaned = base64Raw.trim().replace("\\s+".toRegex(), "")
        if (cleaned.isBlank()) return null
        return runCatching {
            String(Base64.getDecoder().decode(cleaned), StandardCharsets.UTF_8)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun encodeConfigToBase64(ovpnRaw: String): String =
        Base64.getEncoder().encodeToString(ovpnRaw.toByteArray(StandardCharsets.UTF_8))

    fun extractEndpoint(ovpnRaw: String, fallbackIp: String = ""): ParsedEndpoint {
        var host = fallbackIp
        var port = 443
        var proto = "TCP"

        for (rawLine in ovpnRaw.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            if (line.startsWith("<")) break

            protoRegex.find(line)?.let { match ->
                val rawP = match.groupValues[1].uppercase(Locale.US)
                proto = if (rawP.startsWith("UDP")) "UDP" else "TCP"
            }

            remoteRegex.find(line)?.let { match ->
                host = match.groupValues[1].ifBlank { host }
                port = match.groupValues.getOrNull(2)?.toIntOrNull() ?: port
                val inlineProto = match.groupValues.getOrNull(3).orEmpty().uppercase(Locale.US)
                if (inlineProto.startsWith("UDP")) proto = "UDP"
                else if (inlineProto.startsWith("TCP")) proto = "TCP"
            }
        }
        return ParsedEndpoint(host = host, port = port, proto = proto)
    }

    fun sanitizeForOpenVpn3(rawOvpn: String): String {
        val normalized = rawOvpn
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        val out = ArrayList<String>(96)
        var inInlineBlock = false
        var hasClient = false
        var hasDevTun = false
        var hasDnsOption = false
        var hasAuthUserPass = false
        var hasDataCiphers = false
        var hasDataCiphersFallback = false
        var legacyCipherAlg: String? = null

        for (line in normalized.lineSequence()) {
            val trimmed = line.trim()
            if (inInlineBlock) {
                out.add(line)
                if (trimmed.startsWith("</")) {
                    inInlineBlock = false
                }
                continue
            }

            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) {
                continue
            }

            if (trimmed.startsWith("<")) {
                inInlineBlock = true
                out.add(trimmed)
                continue
            }

            val lower = trimmed.lowercase(Locale.US)
            val directive = lower.substringBefore(' ').substringBefore('\t')

            // Skip Windows/desktop-only or deprecated OpenVPN2 options rejected by OpenVPN3 Android
            when (directive) {
                "block-outside-dns",
                "register-dns",
                "route-method",
                "route-delay",
                "ip-win32",
                "win-sys",
                "tap-sleep",
                "pause-exit",
                "service",
                "up",
                "down",
                "script-security",
                "explicit-exit-notify",
                "persist-key",
                "persist-tun",
                "management",
                "management-query-passwords",
                "management-hold",
                "status",
                "log",
                "log-append",
                "daemon",
                "sndbuf",
                "rcvbuf",
                "fast-io" -> continue

                "resolv-retry" -> {
                    out.add("resolv-retry 10")
                    continue
                }

                "auth-user-pass" -> {
                    hasAuthUserPass = true
                    // Keep inline creds if handled, otherwise omit file-path arg for OpenVPN3
                    if (trimmed == "auth-user-pass") {
                        out.add(trimmed)
                    }
                    continue
                }

                "client" -> hasClient = true
                "dev" -> if (lower.contains("tun")) hasDevTun = true
                "dhcp-option" -> if (lower.contains("dns")) hasDnsOption = true
                "data-ciphers", "ncp-ciphers" -> hasDataCiphers = true
                "data-ciphers-fallback" -> hasDataCiphersFallback = true
                "cipher" -> {
                    val parts = trimmed.split(Regex("\\s+"), limit = 2)
                    if (parts.size >= 2 && parts[1].isNotBlank()) {
                        legacyCipherAlg = parts[1].trim().uppercase(Locale.US)
                    }
                }
            }

            out.add(trimmed)
        }

        val prefix = mutableListOf<String>()
        if (!hasClient) prefix.add("client")
        if (!hasDevTun) prefix.add("dev tun")
        if (!hasDnsOption) {
            prefix.add("dhcp-option DNS 1.1.1.1")
            prefix.add("dhcp-option DNS 1.0.0.1")
        }
        val cipherSuffix = mutableListOf<String>()
        if (!hasDataCiphers) {
            val baseList = buildList {
                if (legacyCipherAlg != null) add(legacyCipherAlg!!)
                add("AES-256-GCM")
                add("AES-128-GCM")
                add("CHACHA20-POLY1305")
                add("AES-128-CBC")
                add("AES-256-CBC")
            }.distinct().joinToString(":")
            cipherSuffix.add("data-ciphers $baseList")
        }
        if (!hasDataCiphersFallback) {
            cipherSuffix.add("data-ciphers-fallback ${legacyCipherAlg ?: "AES-128-CBC"}")
        }
        if (hasAuthUserPass && normalized.contains("<auth-user-pass>")) {
            // Keep inline block untouched
        }

        val headerOnly = prefix + cipherSuffix
        // Insert directives BEFORE inline blocks like <ca>
        val firstBlockIdx = out.indexOfFirst { it.startsWith("<") }
        return if (firstBlockIdx >= 0) {
            (out.subList(0, firstBlockIdx) + headerOnly + out.subList(firstBlockIdx, out.size)).joinToString("\n")
        } else {
            (headerOnly + out).joinToString("\n")
        }
    }

    fun buildCustomServerFromOvpn(
        rawOvpn: String,
        displayNameHint: String
    ): VpnServer? {
        if (!rawOvpn.contains("remote ", ignoreCase = true) ||
            (!rawOvpn.contains("<ca>", ignoreCase = true) && !rawOvpn.contains("ca ", ignoreCase = true))
        ) {
            return null
        }
        val endpoint = extractEndpoint(rawOvpn)
        if (endpoint.host.isBlank()) return null

        val cleanLabel = displayNameHint
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .ifBlank { endpoint.host }
            .take(40)

        val guessedCode = Regex("(?:^|[^A-Z0-9])([A-Z]{2})(?:$|[^A-Z0-9])")
            .find(cleanLabel.uppercase(Locale.US))
            ?.groupValues
            ?.getOrNull(1)
            ?.takeIf { it != "VP" && it != "OV" }
            ?: "XX"

        return VpnServer(
            id = "custom_${endpoint.host}_${endpoint.port}_${cleanLabel.hashCode()}",
            hostName = cleanLabel,
            ip = endpoint.host,
            score = 10_000_000L,
            reportedPingMs = 15,
            speedBps = 0L,
            countryLong = "Custom ($cleanLabel)",
            countryShort = guessedCode,
            numVpnSessions = 0,
            uptimeMs = 0L,
            totalUsers = 0L,
            totalTrafficBytes = 0L,
            logType = "Custom",
            operator = "Imported .ovpn profile",
            message = "",
            ovpnConfigBase64 = encodeConfigToBase64(rawOvpn),
            proto = endpoint.proto,
            port = endpoint.port,
            isCustom = true
        )
    }
}
