package com.example.feature.wififreedom

import androidx.compose.runtime.Immutable

@Immutable
data class DnsPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val primary: String,
    val secondary: String
)

@Immutable
data class QuickPresetOption(
    val label: String,
    val value: String
)

sealed interface UndoableRouterAction {
    val label: String

    data class RestoreDns(
        val previousPrimary: String,
        val previousSecondary: String,
        override val label: String = "Undo DNS"
    ) : UndoableRouterAction

    data class UnblockMac(
        val macAddress: String,
        val entry: MappedFilterEntry? = null,
        override val label: String = "Undo"
    ) : UndoableRouterAction

    data class BlockMac(
        val macAddress: String,
        val deviceLabel: String,
        override val label: String = "Undo"
    ) : UndoableRouterAction

    data class RemoveUrlBlock(
        val urlOrHost: String,
        val entry: MappedFilterEntry? = null,
        override val label: String = "Undo"
    ) : UndoableRouterAction

    data class AddUrlBlock(
        val urlOrHost: String,
        override val label: String = "Undo"
    ) : UndoableRouterAction
}

object WiFiFreedomPresets {
    val dnsPresets: List<DnsPreset> = listOf(
        DnsPreset(
            id = "cloudflare",
            label = "Cloudflare",
            subtitle = "Fast & private",
            primary = "1.1.1.1",
            secondary = "1.0.0.1"
        ),
        DnsPreset(
            id = "google",
            label = "Google",
            subtitle = "Reliable global",
            primary = "8.8.8.8",
            secondary = "8.8.4.4"
        ),
        DnsPreset(
            id = "quad9",
            label = "Quad9",
            subtitle = "Malware blocking",
            primary = "9.9.9.9",
            secondary = "149.112.112.112"
        ),
        DnsPreset(
            id = "adguard",
            label = "AdGuard",
            subtitle = "Ad & tracker block",
            primary = "94.140.14.14",
            secondary = "94.140.15.15"
        )
    )

    val quickBlockDomains: List<String> = listOf(
        "youtube.com",
        "tiktok.com",
        "instagram.com",
        "facebook.com",
        "reddit.com",
        "roblox.com"
    )

    val qosSpeedPresets: List<QuickPresetOption> = listOf(
        QuickPresetOption("5 Mbps", "5120"),
        QuickPresetOption("10 Mbps", "10240"),
        QuickPresetOption("25 Mbps", "25600"),
        QuickPresetOption("50 Mbps", "51200"),
        QuickPresetOption("100 Mbps", "102400")
    )

    val parentalTimerPresets: List<QuickPresetOption> = listOf(
        QuickPresetOption("30 min", "00:30"),
        QuickPresetOption("1 hour", "01:00"),
        QuickPresetOption("2 hours", "02:00"),
        QuickPresetOption("Bedtime 22:00", "22:00"),
        QuickPresetOption("Morning 07:00", "07:00")
    )

    /**
     * Validates an IPv4 DNS address strictly so bogus values never get sent to routers.
     */
    fun isValidIpv4(raw: String): Boolean {
        val parts = raw.trim().split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            if (part.isEmpty() || part.length > 3 || !part.all(Char::isDigit)) return@all false
            val n = part.toIntOrNull() ?: return@all false
            n in 0..255
        }
    }

    /**
     * Pre-fills numeric/rate fields on a mapped QoS form with the selected preset value (kbps).
     */
    fun applySpeedPresetToForm(form: MappedGenericForm, kbpsValue: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        form.fields.forEach { field ->
            val key = field.name.ifBlank { field.id }
            if (key.isBlank()) return@forEach
            val hint = "${field.name} ${field.label}".lowercase()
            if (hint.contains("rate") || hint.contains("limit") || hint.contains("speed") ||
                hint.contains("down") || hint.contains("up") || hint.contains("bw") || hint.contains("bandwidth")
            ) {
                out[key] = kbpsValue
            }
        }
        if (out.isEmpty()) {
            form.fields.firstOrNull { it.type == "text" || it.type == "number" }?.let { f ->
                val key = f.name.ifBlank { f.id }
                if (key.isNotBlank()) out[key] = kbpsValue
            }
        }
        return out
    }

    /**
     * Pre-fills time/schedule fields on a mapped parental control form.
     */
    fun applyParentalPresetToForm(form: MappedGenericForm, timeValue: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        form.fields.forEach { field ->
            val key = field.name.ifBlank { field.id }
            if (key.isBlank()) return@forEach
            val hint = "${field.name} ${field.label}".lowercase()
            if (hint.contains("time") || hint.contains("start") || hint.contains("end") ||
                hint.contains("limit") || hint.contains("duration") || hint.contains("hour")
            ) {
                out[key] = timeValue
            }
        }
        return out
    }

    /**
     * Builds a sanitized diagnostic + router map export string (zero secrets/IPs/MACs/serials).
     */
    fun buildDiagnosticsAndBackupExport(
        routerLabel: String,
        probe: RouterProbeResult,
        report: NetworkDiagnosticsReport,
        mappedPages: List<MappedRouterPage>,
        menuPaths: List<WebMenuDestination>
    ): String {
        val safeSecurity = RouterMapSanitizer.sanitizeText(probe.securityLabel, 48)
        val mapJson = RouterMapExporter.exportToJson(
            routerLabel = routerLabel,
            pages = mappedPages,
            menuPaths = menuPaths
        )
        return buildString {
            appendLine("=== A2Z DroidHub Router Diagnostics & Map (Sanitized) ===")
            appendLine("Router type: ${RouterMapSanitizer.sanitizeText(routerLabel, 64)}")
            appendLine("Wi-Fi connected: ${probe.wifiConnected}")
            appendLine("Security: $safeSecurity")
            appendLine("Gateway reachable: ${report.gatewayReachable}")
            appendLine("Gateway ping: ${report.gatewayLatencyMs?.let { "${it} ms" } ?: "N/A"}")
            appendLine("DNS working: ${report.dnsWorking}")
            appendLine("Internet reachable: ${report.internetReachable}")
            appendLine("Captive portal: ${report.captivePortalDetected}")
            appendLine("VPN active: ${report.vpnActive}")
            appendLine("Packet loss: ${report.packetLossPct}%")
            if (report.checks.isNotEmpty()) {
                appendLine("Checks:")
                report.checks.forEach { c ->
                    appendLine("  - [${c.status.name}] ${RouterMapSanitizer.sanitizeText(c.title, 48)}: ${RouterMapSanitizer.sanitizeText(c.summary, 80)}")
                }
            }
            appendLine()
            appendLine("Privacy: Passwords, tokens, serial numbers, MAC addresses, and IP addresses are stripped.")
            appendLine()
            append(mapJson)
        }
    }
}
