package com.example.core.network

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class LanInterfaceType(
    val label: String,
    val priority: Int
) {
    WIFI("Wi-Fi", 0),
    HOTSPOT("Hotspot", 1),
    USB_TETHER("USB tethering", 2),
    WIFI_DIRECT("Wi-Fi Direct", 3),
    ETHERNET("Ethernet", 4),
    OTHER("LAN", 5)
}

data class LanAddressEntry(
    val interfaceName: String,
    val ipAddress: String,
    val prefixLength: Short = 24,
    val subnetMask: String = "255.255.255.0",
    val type: LanInterfaceType,
    val label: String,
    val priority: Int = type.priority
) {
    val displayTitle: String
        get() = "$label ($interfaceName)"

    fun httpUrl(port: Int, path: String = ""): String {
        val normalizedPath = when {
            path.isBlank() -> ""
            path.startsWith("/") -> path
            else -> "/$path"
        }
        return "http://$ipAddress:$port$normalizedPath"
    }
}

data class RawInterfaceIp(
    val interfaceName: String,
    val ipAddress: String,
    val prefixLength: Short = 24,
    val isUp: Boolean = true,
    val isLoopback: Boolean = false
)

data class LanNetworkSnapshot(
    val addresses: List<LanAddressEntry> = emptyList(),
    val preferred: LanAddressEntry? = addresses.firstOrNull(),
    val isWifiConnected: Boolean = false,
    val isHotspotActive: Boolean = false,
    val isExternalVpnActive: Boolean = false,
    val isOwnDnsVpnActive: Boolean = false,
    val wifiSsid: String = "",
    val subnetMask: String = preferred?.subnetMask ?: "Unknown",
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val anyVpnActive: Boolean get() = isExternalVpnActive || isOwnDnsVpnActive
}

/**
 * Shared IPv4 interface resolver and reactive connectivity monitor for all DroidHub LAN servers
 * (PC Link, FTP Server, Quick Share over Wi-Fi, APK Share over Wi-Fi, Web Receive, Screen Mirror).
 */
@Singleton
class NetworkAddressResolver @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _snapshot = MutableStateFlow(LanNetworkSnapshot())
    val snapshot: StateFlow<LanNetworkSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var activeWifiNetwork: Network? = null

    private var callbackRegistered = false
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refresh()
        }

        override fun onLost(network: Network) {
            refresh()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            refresh()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            refresh()
        }
    }

    init {
        ensureCallbackRegistered()
        refresh()
    }

    @SuppressLint("MissingPermission")
    fun ensureCallbackRegistered() {
        if (callbackRegistered) return
        val cm = connectivityManager ?: return
        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .build()
            cm.registerNetworkCallback(request, networkCallback)
            callbackRegistered = true
        }.onFailure {
            runCatching {
                cm.registerDefaultNetworkCallback(networkCallback)
                callbackRegistered = true
            }
        }
    }

    fun refresh(): LanNetworkSnapshot {
        val raw = collectActiveInterfaceIps()
        val entries = buildEntriesFromRaw(raw)

        val (wifiConnected, vpnActive, wifiNet) = inspectConnectivityNetworks()
        activeWifiNetwork = wifiNet

        val hasWifiIp = entries.any { it.type == LanInterfaceType.WIFI }
        val hotspotActive = entries.any { it.type == LanInterfaceType.HOTSPOT } || isWifiApEnabledSafe()

        val newSnapshot = LanNetworkSnapshot(
            addresses = entries,
            preferred = entries.firstOrNull(),
            isWifiConnected = wifiConnected || hasWifiIp,
            isHotspotActive = hotspotActive,
            isExternalVpnActive = vpnActive,
            isOwnDnsVpnActive = com.example.feature.tools.network.LocalAdBlockVpnService.isRunning.value,
            wifiSsid = resolveWifiSsidSafe(),
            subnetMask = entries.firstOrNull()?.subnetMask ?: "Unknown",
            updatedAtMs = System.currentTimeMillis()
        )
        _snapshot.value = newSnapshot
        return newSnapshot
    }

    fun currentPreferredIp(): String? = refresh().preferred?.ipAddress

    fun currentAllUrls(port: Int, path: String = ""): List<Pair<LanAddressEntry, String>> {
        return refresh().addresses.map { entry -> entry to entry.httpUrl(port, path) }
    }

    /**
     * Binds an outbound/peer socket strictly to the active Wi-Fi Network when available,
     * ensuring LAN health probes and transfers bypass active cellular/VPN routes.
     */
    fun bindSocketToWifiNetwork(socket: Socket): Boolean {
        val wifiNet = activeWifiNetwork ?: return false
        return runCatching {
            wifiNet.bindSocket(socket)
            true
        }.getOrDefault(false)
    }

    /**
     * Returns the bound Wi-Fi Network handle for SocketFactory / local HTTP probes.
     */
    fun getActiveWifiNetwork(): Network? {
        inspectConnectivityNetworks()
        return activeWifiNetwork
    }

    @Suppress("DEPRECATION")
    private fun inspectConnectivityNetworks(): Triple<Boolean, Boolean, Network?> {
        val cm = connectivityManager ?: return Triple(false, false, null)
        var wifiConnected = false
        var externalVpnActive = false
        var foundWifiNetwork: Network? = null
        val ownDnsVpnActive = com.example.feature.tools.network.LocalAdBlockVpnService.isRunning.value

        runCatching {
            for (network in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    wifiConnected = true
                    if (foundWifiNetwork == null) {
                        foundWifiNetwork = network
                    }
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    if (!ownDnsVpnActive) {
                        externalVpnActive = true
                    } else {
                        // Even when DroidHub DNS VPN is on, another VPN or non-DNS route could exist; check routes
                        val lp = cm.getLinkProperties(network)
                        val isOnlyDroidHubDns = lp?.interfaceName?.contains("tun") == true &&
                            lp.routes.size <= 1
                        if (!isOnlyDroidHubDns) {
                            externalVpnActive = true
                        }
                    }
                }
            }
        }
        return Triple(wifiConnected, externalVpnActive, foundWifiNetwork)
    }

    private fun isWifiApEnabledSafe(): Boolean {
        return runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return false
            val method = wm.javaClass.getDeclaredMethod("isWifiApEnabled")
            method.isAccessible = true
            (method.invoke(wm) as? Boolean) == true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun resolveWifiSsidSafe(): String {
        return runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return ""
            val raw = wm.connectionInfo?.ssid?.trim()?.removeSurrounding("\"") ?: ""
            if (raw == "<unknown ssid>" || raw.isBlank()) "" else raw
        }.getOrDefault("")
    }

    private fun collectActiveInterfaceIps(): List<RawInterfaceIp> {
        val result = mutableListOf<RawInterfaceIp>()
        runCatching {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces() ?: return emptyList())
            for (iface in interfaces) {
                val isUp = runCatching { iface.isUp }.getOrDefault(false)
                val isLoopback = runCatching { iface.isLoopback }.getOrDefault(false)
                if (!isUp || isLoopback) continue

                val ifAddrs = iface.interfaceAddresses
                if (ifAddrs.isNotEmpty()) {
                    for (ifAddr in ifAddrs) {
                        val addr = ifAddr.address
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            val prefix = ifAddr.networkPrefixLength.takeIf { it in 1..32 } ?: 24
                            result += RawInterfaceIp(
                                interfaceName = iface.name.orEmpty(),
                                ipAddress = ip,
                                prefixLength = prefix,
                                isUp = true,
                                isLoopback = false
                            )
                        }
                    }
                } else {
                    for (addr in Collections.list(iface.inetAddresses)) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            result += RawInterfaceIp(
                                interfaceName = iface.name.orEmpty(),
                                ipAddress = ip,
                                prefixLength = 24,
                                isUp = true,
                                isLoopback = false
                            )
                        }
                    }
                }
            }
        }
        return result
    }

    companion object {
        private val excludedPrefixes = listOf(
            "rmnet", "ccmni", "v4-rmnet", "r_rmnet", "seth_lte",
            "clat", "tun", "tap", "ppp", "dummy", "lo", "ipsec", "vti"
        )

        fun isExcludedInterface(name: String): Boolean {
            val lower = name.trim().lowercase(Locale.US)
            if (lower.isBlank()) return true
            return excludedPrefixes.any { prefix ->
                lower.startsWith(prefix) ||
                    lower.contains("rmnet") ||
                    lower.contains("ccmni") ||
                    lower.contains("tun")
            }
        }

        fun classifyInterface(name: String): LanInterfaceType? {
            if (isExcludedInterface(name)) return null
            val lower = name.trim().lowercase(Locale.US)
            return when {
                lower.startsWith("wlan") || lower.startsWith("wifi") -> LanInterfaceType.WIFI
                lower.startsWith("ap") || lower.startsWith("swlan") || lower.startsWith("softap") -> LanInterfaceType.HOTSPOT
                lower.startsWith("rndis") || lower.startsWith("usb") -> LanInterfaceType.USB_TETHER
                lower.startsWith("p2p") -> LanInterfaceType.WIFI_DIRECT
                lower.startsWith("eth") || lower.startsWith("en") -> LanInterfaceType.ETHERNET
                else -> LanInterfaceType.OTHER
            }
        }

        fun isUsableLanIpv4(ip: String): Boolean {
            if (ip.isBlank()) return false
            if (ip.startsWith("127.") || ip.startsWith("0.") || ip.startsWith("169.254.")) return false
            val parts = ip.split('.')
            if (parts.size != 4) return false
            return parts.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
        }

        fun isPrivateIpv4(ip: String): Boolean {
            val parts = ip.split('.')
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

        fun computeSubnetMask(prefixLength: Short): String {
            val clamped = prefixLength.toInt().coerceIn(0, 32)
            val mask = if (clamped == 0) 0 else (-1 shl (32 - clamped))
            return "${(mask ushr 24) and 0xFF}.${(mask ushr 16) and 0xFF}.${(mask ushr 8) and 0xFF}.${mask and 0xFF}"
        }

        fun isSameSubnet(ipA: String, ipB: String, prefixLength: Short = 24): Boolean {
            val a = ipv4ToInt(ipA) ?: return false
            val b = ipv4ToInt(ipB) ?: return false
            val clamped = prefixLength.toInt().coerceIn(0, 32)
            val mask = if (clamped == 0) 0 else (-1 shl (32 - clamped))
            return (a and mask) == (b and mask)
        }

        private fun ipv4ToInt(ip: String): Int? {
            val parts = ip.split('.')
            if (parts.size != 4) return null
            var result = 0
            for (p in parts) {
                val octet = p.toIntOrNull() ?: return null
                if (octet !in 0..255) return null
                result = (result shl 8) or octet
            }
            return result
        }

        fun buildEntriesFromRaw(raw: List<RawInterfaceIp>): List<LanAddressEntry> {
            return raw
                .asSequence()
                .filter { it.isUp && !it.isLoopback && isUsableLanIpv4(it.ipAddress) }
                .mapNotNull { item ->
                    val type = classifyInterface(item.interfaceName) ?: return@mapNotNull null
                    val acceptOther = type != LanInterfaceType.OTHER || isPrivateIpv4(item.ipAddress)
                    if (!acceptOther) return@mapNotNull null
                    LanAddressEntry(
                        interfaceName = item.interfaceName,
                        ipAddress = item.ipAddress,
                        prefixLength = item.prefixLength,
                        subnetMask = computeSubnetMask(item.prefixLength),
                        type = type,
                        label = type.label,
                        priority = type.priority + if (isPrivateIpv4(item.ipAddress)) 0 else 20
                    )
                }
                .distinctBy { it.ipAddress }
                .sortedWith(compareBy<LanAddressEntry> { it.priority }.thenBy { it.interfaceName }.thenBy { it.ipAddress })
                .toList()
        }
    }
}
