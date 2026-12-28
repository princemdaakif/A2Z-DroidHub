package com.example.feature.wififreedom.adapters

import com.example.feature.wififreedom.RouterAuthSession
import com.example.feature.wififreedom.RouterCapabilities
import com.example.feature.wififreedom.RouterProbeResult
import com.example.feature.wififreedom.RouterVendorId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

data class UpnpDeviceDescriptor(
    val locationUrl: String,
    val friendlyName: String?,
    val manufacturer: String?,
    val modelName: String?,
    val modelNumber: String?
)

/**
 * Standard UPnP / IGD SSDP gateway inspector (read-only metadata enrichment).
 * Strictly filters SSDP responses so only XML descriptors hosted on the local gateway IP are parsed.
 */
@Singleton
class UpnpIgdAdapter @Inject constructor() : RouterAdapter {

    override val vendorId: RouterVendorId = RouterVendorId.UPNP_IGD
    override val displayName: String = RouterVendorId.UPNP_IGD.displayName
    override val protocolLabel: String = "UPnP / IGD Descriptor (Read-Only)"
    override val isProtocolInteractive: Boolean = false

    override fun detectConfidence(probe: RouterProbeResult): Int {
        val hasUpnp = !probe.upnpFriendlyName.isNullOrBlank() ||
            !probe.upnpManufacturer.isNullOrBlank() ||
            !probe.upnpModelName.isNullOrBlank()
        return if (hasUpnp) 25 else 0
    }

    override fun advertisedCapabilities(probe: RouterProbeResult): RouterCapabilities =
        RouterCapabilities()

    override suspend fun authenticateAndProbeCapabilities(
        gatewayUrl: String,
        username: String,
        password: String,
        trustedSha256: String?,
        httpClientFactory: (String?) -> OkHttpClient
    ): RouterAuthSession = RouterAuthSession(
        isAuthenticated = false,
        gatewayUrl = gatewayUrl,
        vendorId = vendorId,
        protocolUsed = protocolLabel,
        statusMessage = "UPnP / IGD exposes read-only hardware identity only.",
        readOnlyReason = "Use 'Open Router Admin Page' to authenticate on your router's official portal."
    )

    suspend fun discoverGatewayUpnp(
        gatewayHost: String,
        httpClient: OkHttpClient
    ): UpnpDeviceDescriptor? = withContext(Dispatchers.IO) {
        val cleanHost = gatewayHost.trim()
        if (cleanHost.isBlank()) return@withContext null

        val locationUrls = querySsdpLocations(cleanHost)
        for (url in locationUrls) {
            val xml = fetchLocalXml(url, httpClient) ?: continue
            val parsed = parseUpnpXml(url, xml)
            if (parsed != null) return@withContext parsed
        }
        null
    }

    private fun querySsdpLocations(gatewayHost: String): List<String> = runCatching {
        val mSearch = buildString {
            append("M-SEARCH * HTTP/1.1\r\n")
            append("HOST: 239.255.255.250:1900\r\n")
            append("MAN: \"ssdp:discover\"\r\n")
            append("MX: 1\r\n")
            append("ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)

        val found = linkedSetOf<String>()
        DatagramSocket().use { socket ->
            socket.soTimeout = 1300
            val group = InetAddress.getByName("239.255.255.250")
            socket.send(DatagramPacket(mSearch, mSearch.size, group, 1900))
            val buf = ByteArray(2048)
            val deadline = System.currentTimeMillis() + 1500L
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val loc = text.lineSequence()
                        .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.trim()
                    if (!loc.isNullOrBlank()) {
                        val host = runCatching { URI(loc).host }.getOrNull()
                        if (host != null && host.equals(gatewayHost, ignoreCase = true)) {
                            found += loc
                        }
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }
        found.toList()
    }.getOrDefault(emptyList())

    private fun fetchLocalXml(url: String, client: OkHttpClient): String? = runCatching {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body?.string()?.take(32_000)
        }
    }.getOrNull()

    companion object {
        fun parseUpnpXml(locationUrl: String, xml: String): UpnpDeviceDescriptor? {
            fun tag(name: String): String? {
                val regex = Regex("<$name[^>]*>(.*?)</$name>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                return regex.find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
            }
            val friendly = tag("friendlyName")
            val mfg = tag("manufacturer")
            val model = tag("modelName")
            val modelNum = tag("modelNumber")
            if (friendly == null && mfg == null && model == null) return null
            return UpnpDeviceDescriptor(
                locationUrl = locationUrl,
                friendlyName = friendly,
                manufacturer = mfg,
                modelName = model,
                modelNumber = modelNum
            )
        }
    }
}
