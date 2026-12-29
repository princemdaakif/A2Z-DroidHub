package com.example.feature.vpn

import androidx.compose.runtime.Immutable
import java.util.Locale

enum class VpnConnectionStage {
    DISCONNECTED,
    PREPARING,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR;

    val isActiveOrTransitioning: Boolean
        get() = this == PREPARING || this == CONNECTING || this == CONNECTED
}

enum class VpnFilterMode(val label: String) {
    ALL("All Countries"),
    FASTEST("Fastest"),
    TOP_SPEED("Top Speed"),
    FAVORITES("Favorites"),
    CUSTOM("Imported")
}

enum class VpnRegion(val label: String) {
    ALL("All Regions"),
    ASIA_PACIFIC("Asia Pacific"),
    AMERICAS("Americas"),
    EUROPE("Europe"),
    MIDDLE_EAST_AFRICA("Middle East & Africa")
}

enum class VpnSplitTunnelMode(val label: String, val subtitle: String) {
    ALL_APPS("All Apps", "Route every app on this device through the VPN tunnel"),
    BYPASS_SELECTED("Bypass Selected", "Let selected apps use direct internet while everything else uses VPN"),
    ONLY_SELECTED("Only Selected", "Route only chosen apps through VPN; all other apps bypass")
}

@Immutable
data class InstalledAppChoice(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean
)

@Immutable
data class VpnServer(
    val id: String,
    val hostName: String,
    val ip: String,
    val score: Long,
    val reportedPingMs: Int,
    val speedBps: Long,
    val countryLong: String,
    val countryShort: String,
    val numVpnSessions: Int,
    val uptimeMs: Long,
    val totalUsers: Long,
    val totalTrafficBytes: Long,
    val logType: String,
    val operator: String,
    val message: String,
    val ovpnConfigBase64: String,
    val proto: String = "TCP",
    val port: Int = 443,
    val livePingMs: Int? = null,
    val isReachable: Boolean? = null,
    val isCustom: Boolean = false
) {
    val flagEmoji: String
        get() = VpnCountryUtils.countryCodeToFlagEmoji(countryShort)

    val displayCountry: String
        get() = VpnCountryUtils.normalizeCountryName(countryShort, countryLong)

    val region: VpnRegion
        get() = VpnCountryUtils.regionForCountry(countryShort)

    val effectivePingMs: Int
        get() = livePingMs ?: reportedPingMs.takeIf { it in 1..4999 } ?: 999

    val speedMbps: Double
        get() = speedBps / 1_000_000.0
}

@Immutable
data class VpnCountryGroup(
    val countryCode: String,
    val countryName: String,
    val flagEmoji: String,
    val region: VpnRegion,
    val servers: List<VpnServer>,
    val bestPingMs: Int,
    val bestSpeedBps: Long,
    val totalSessions: Int
) {
    val primaryServer: VpnServer
        get() = servers.first()
}

@Immutable
data class VpnTrafficStats(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val connectedSinceMs: Long = 0L
)

@Immutable
data class VpnPublicIpInfo(
    val ip: String,
    val country: String,
    val countryCode: String,
    val city: String,
    val isp: String,
    val checkedAtMs: Long
) {
    val flagEmoji: String
        get() = VpnCountryUtils.countryCodeToFlagEmoji(countryCode)
}

@Immutable
data class VpnActiveMeta(
    val serverId: String = "",
    val hostName: String = "",
    val countryName: String = "",
    val countryCode: String = "",
    val flagEmoji: String = "🌐",
    val ip: String = "",
    val port: Int = 443,
    val proto: String = "TCP",
    val pingMs: Int = 0,
    val stageName: String = VpnConnectionStage.DISCONNECTED.name,
    val connectedSinceMs: Long = 0L,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L
)

object VpnCountryUtils {

    fun countryCodeToFlagEmoji(rawCode: String?): String {
        val code = rawCode.orEmpty().trim().uppercase(Locale.US)
        if (code.length != 2 || code.any { it !in 'A'..'Z' } || code == "XX") {
            return "🌐"
        }
        val first = Character.toChars(0x1F1E6 + (code[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (code[1] - 'A'))
        return String(first) + String(second)
    }

    fun normalizeCountryName(countryShort: String, rawLong: String): String {
        val code = countryShort.trim().uppercase(Locale.US)
        return when (code) {
            "KR" -> "South Korea"
            "KP" -> "North Korea"
            "VN" -> "Vietnam"
            "RU" -> "Russia"
            "TW" -> "Taiwan"
            "IR" -> "Iran"
            "GB", "UK" -> "United Kingdom"
            "US" -> "United States"
            "CZ" -> "Czechia"
            "MD" -> "Moldova"
            "BO" -> "Bolivia"
            "VE" -> "Venezuela"
            "TZ" -> "Tanzania"
            else -> rawLong.trim().ifBlank {
                if (code.length == 2) Locale("", code).displayCountry.ifBlank { code }
                else "Custom Server"
            }
        }
    }

    fun regionForCountry(countryShort: String): VpnRegion {
        return when (countryShort.trim().uppercase(Locale.US)) {
            "JP", "KR", "VN", "TH", "ID", "SG", "IN", "TW", "HK", "MY", "PH", "CN",
            "PK", "BD", "LK", "KH", "MM", "LA", "MN", "KZ", "UZ", "AU", "NZ" ->
                VpnRegion.ASIA_PACIFIC

            "US", "CA", "MX", "BR", "AR", "CL", "CO", "PE", "VE", "EC", "PA", "CR",
            "GD", "DO", "JM", "PR", "UY", "BO", "PY", "GT" ->
                VpnRegion.AMERICAS

            "GB", "UK", "DE", "FR", "NL", "RO", "PL", "IT", "ES", "SE", "CH", "NO",
            "FI", "DK", "AT", "BE", "PT", "IE", "CZ", "UA", "RU", "BG", "HU", "GR",
            "SK", "LT", "LV", "EE", "RS", "HR", "MD", "LU", "IS", "AL", "SI" ->
                VpnRegion.EUROPE

            "AE", "SA", "TR", "IL", "EG", "ZA", "NG", "KE", "MA", "QA", "KW", "OM",
            "BH", "JO", "TN", "DZ", "ET", "GH" ->
                VpnRegion.MIDDLE_EAST_AFRICA

            else -> VpnRegion.ALL
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "${bytes.coerceAtLeast(0L)} B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        val kbps = bytesPerSec / 1024.0
        if (kbps < 1024.0) return String.format(Locale.US, "%.0f KB/s", kbps)
        return String.format(Locale.US, "%.2f MB/s", kbps / 1024.0)
    }

    fun formatDuration(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val hrs = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
