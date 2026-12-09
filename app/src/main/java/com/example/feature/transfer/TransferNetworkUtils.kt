package com.example.feature.transfer

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * Holds URIs forwarded from Android's system Share sheet (ACTION_SEND / ACTION_SEND_MULTIPLE)
 * until TransferViewModel consumes them into Quick Share.
 */
object PendingQuickShareHolder {
    private val _pendingUris = MutableStateFlow<List<Uri>>(emptyList())
    val pendingUris: StateFlow<List<Uri>> = _pendingUris.asStateFlow()

    fun offer(uris: List<Uri>) {
        if (uris.isNotEmpty()) {
            _pendingUris.value = uris
        }
    }

    fun consume(): List<Uri> {
        val current = _pendingUris.value
        if (current.isNotEmpty()) {
            _pendingUris.value = emptyList()
        }
        return current
    }
}

/**
 * Pure, unit-testable networking helpers for Quick Share & Phone Clone.
 * Filters out cellular (rmnet/ccmni), VPN (tun/tap), and dummy interfaces so local transfers
 * never advertise an unreachable carrier IP.
 */
object TransferNetworkUtils {

    private val excludedPrefixes = listOf(
        "rmnet", "ccmni", "v4-rmnet", "clat", "tun", "tap", "ppp", "dummy", "lo", "r_rmnet", "seth_lte"
    )

    private val preferredPrefixes = listOf(
        "wlan", "swlan", "ap", "softap", "p2p", "wifi", "eth"
    )

    fun isExcludedInterface(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return excludedPrefixes.any { lower.startsWith(it) || lower.contains("rmnet") || lower.contains("ccmni") }
    }

    fun isWifiOrLocalInterface(name: String): Boolean {
        if (isExcludedInterface(name)) return false
        val lower = name.lowercase(Locale.US)
        return preferredPrefixes.any { lower.startsWith(it) }
    }

    fun isPrivateIpv4(ip: String): Boolean {
        val parts = ip.split(".")
        if (parts.size != 4) return false
        val a = parts[0].toIntOrNull() ?: return false
        val b = parts[1].toIntOrNull() ?: return false
        return when {
            a == 192 && b == 168 -> true
            a == 10 -> true
            a == 172 && b in 16..31 -> true
            else -> false
        }
    }

    /**
     * Picks the best reachable Wi-Fi / P2P / Hotspot IPv4 address from (interfaceName, ipv4) pairs.
     * Priority:
     * 1. Private IPv4 on wlan/swlan/ap/softap/p2p/eth
     * 2. Any non-loopback IPv4 on wlan/swlan/ap/softap/p2p/eth
     * 3. Private IPv4 on any non-excluded interface
     * Returns null if only cellular/VPN/loopback interfaces exist (forcing Direct Wi-Fi / Hotspot setup).
     */
    fun selectBestLocalWifiIp(interfaceIps: List<Pair<String, String>>): String? {
        val clean = interfaceIps.filter { (iface, ip) ->
            ip.isNotBlank() &&
                !ip.startsWith("127.") &&
                !ip.startsWith("169.254.") &&
                !isExcludedInterface(iface)
        }
        if (clean.isEmpty()) return null

        // Prioritize active Wi-Fi LAN (wlan) and P2P/Hotspot (p2p/ap/swlan) private IPs
        fun rank(iface: String, ip: String): Int {
            val lower = iface.lowercase(Locale.US)
            val privateBonus = if (isPrivateIpv4(ip)) 0 else 50
            val ifaceScore = when {
                lower.startsWith("wlan") -> 0
                lower.startsWith("swlan") || lower.startsWith("ap") || lower.startsWith("softap") -> 1
                lower.startsWith("p2p") -> 2
                lower.startsWith("wifi") -> 3
                lower.startsWith("eth") -> 4
                else -> 20
            }
            return ifaceScore + privateBonus
        }

        val best = clean.minByOrNull { (iface, ip) -> rank(iface, ip) } ?: return null
        // Only accept non-preferred interfaces if they are strictly private LAN IPs
        return if (isWifiOrLocalInterface(best.first) || isPrivateIpv4(best.second)) {
            best.second
        } else {
            null
        }
    }

    /**
     * Android 10+ WifiP2pConfig.Builder.setNetworkName requires strictly "DIRECT-XY-<suffix>"
     * where XY is exactly two ASCII alphanumeric characters.
     */
    fun isValidWifiDirectSsid(ssid: String): Boolean {
        return Regex("^DIRECT-[0-9A-Za-z]{2}-.{1,22}$").matches(ssid)
    }

    /**
     * Ensures received files never silently overwrite existing files with the same name.
     */
    fun makeUniqueFile(parent: File, fileName: String): File {
        val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file_${System.currentTimeMillis()}" }
        var candidate = File(parent, safeName)
        if (!candidate.exists()) return candidate

        val dotIdx = safeName.lastIndexOf('.')
        val base = if (dotIdx > 0) safeName.substring(0, dotIdx) else safeName
        val ext = if (dotIdx > 0) safeName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists() && counter < 999) {
            candidate = File(parent, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    /**
     * Resolves a relative path strictly inside [baseDir], stripping any "../" traversal
     * segments and verifying canonical path confinement.
     */
    fun resolveConfinedChildFile(baseDir: File, relativePath: String): File {
        val sanitizedSegments = relativePath
            .replace('\\', '/')
            .split('/')
            .map { seg -> seg.trim().replace(Regex("[:*?\"<>|]"), "_") }
            .filter { it.isNotBlank() && it != "." && it != ".." }
        val cleanRel = if (sanitizedSegments.isEmpty()) "file_${System.currentTimeMillis()}" else sanitizedSegments.joinToString("/")
        val baseCanonical = baseDir.canonicalFile
        val target = File(baseCanonical, cleanRel).canonicalFile
        val basePrefix = baseCanonical.path.trimEnd(File.separatorChar) + File.separatorChar
        return if (target.path.startsWith(basePrefix)) {
            target
        } else {
            makeUniqueFile(baseCanonical, File(cleanRel).name)
        }
    }
}
