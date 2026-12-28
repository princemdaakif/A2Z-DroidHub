package com.example.feature.wififreedom

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory

/**
 * Local safety audit & actionable Android fix launcher.
 * Uses active Wi-Fi Network sockets for local gateway port checks.
 */
@Singleton
class AutomaticFixAssistant @Inject constructor(
    @ApplicationContext private val context: Context,
    private val discoveryEngine: RouterDiscoveryEngine
) {
    suspend fun runSecurityAudit(probe: RouterProbeResult): SecurityAuditReport =
        withContext(Dispatchers.IO) {
            val findings = mutableListOf<SecurityAuditFinding>()
            val wifiNet = discoveryEngine.findActiveWifiNetwork()
            val socketFactory = wifiNet?.socketFactory ?: SocketFactory.getDefault()

            val sec = probe.securityLabel
            val secLower = sec.lowercase()
            val wifiSeverity = when {
                !probe.wifiConnected -> AuditSeverity.ADVISORY
                secLower.contains("open") && !secLower.contains("enhanced") -> AuditSeverity.RISK
                secLower.contains("wep") -> AuditSeverity.RISK
                secLower.contains("wpa3") || secLower.contains("wpa2") -> AuditSeverity.GOOD
                else -> AuditSeverity.ADVISORY
            }
            findings += SecurityAuditFinding(
                id = "wifi_encryption",
                title = "Wi-Fi encryption",
                severity = wifiSeverity,
                description = if (probe.wifiConnected) probe.shortSecurityLabel else "Not connected",
                recommendation = if (wifiSeverity == AuditSeverity.RISK) {
                    "Switch to WPA2 or WPA3 in your router settings."
                } else {
                    "Protected wireless encryption is active."
                }
            )

            val httpsSupported = !probe.reachableHttpsUrl.isNullOrBlank()
            val httpOnly = !probe.reachableHttpUrl.isNullOrBlank() && !httpsSupported
            val cert = probe.certificateInfo
            val httpsSeverity = when {
                httpOnly -> AuditSeverity.ADVISORY
                httpsSupported && cert != null && (cert.isTrustedBySystem || cert.isApprovedByUser) -> AuditSeverity.GOOD
                httpsSupported -> AuditSeverity.ADVISORY
                else -> AuditSeverity.GOOD
            }
            findings += SecurityAuditFinding(
                id = "gateway_https",
                title = if (httpOnly) "Router page uses HTTP" else "Router web encryption",
                severity = httpsSeverity,
                description = when {
                    httpOnly -> "Use HTTPS if available"
                    cert?.isTrustedBySystem == true -> "Trusted HTTPS certificate"
                    cert?.isApprovedByUser == true -> "Verified router HTTPS certificate"
                    httpsSupported -> "Self-signed HTTPS active"
                    else -> "No web admin port responded"
                }
            )

            val openPorts = mutableListOf<Int>()
            val gw = probe.gatewayIp
            if (!gw.isNullOrBlank() && RouterDiscoveryEngine.isAllowedLocalGatewayHost(gw)) {
                val portsToCheck = listOf(22, 23, 53, 80, 443, 8080, 8443)
                for (port in portsToCheck) {
                    val isOpen = runCatching {
                        socketFactory.createSocket().use { sock ->
                            sock.connect(InetSocketAddress(gw, port), 400)
                            true
                        }
                    }.getOrDefault(false)
                    if (isOpen) openPorts += port
                }
            }
            if (23 in openPorts) {
                findings += SecurityAuditFinding(
                    id = "telnet_port",
                    title = "Telnet port 23 open",
                    severity = AuditSeverity.RISK,
                    description = "Port 23 is open on your router",
                    recommendation = "Turn off Telnet in your router settings."
                )
            }

            val privateDnsMode = readAndroidPrivateDnsMode()
            val dnsPrivacyLabel = when (privateDnsMode) {
                "hostname" -> "Private DNS on"
                "opportunistic" -> "Automatic Private DNS"
                "off" -> "Private DNS off"
                else -> "Standard DNS"
            }

            SecurityAuditReport(
                completedAtMs = System.currentTimeMillis(),
                openAdminPorts = openPorts,
                httpsSupported = httpsSupported,
                wifiEncryptionStatus = sec,
                dnsPrivacyStatus = dnsPrivacyLabel,
                findings = findings
            )
        }

    fun launchSystemAction(type: FixActionType): Boolean = when (type) {
        FixActionType.OPEN_WIFI_PANEL -> {
            val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            launchIntentSafe(panelIntent) || launchIntentSafe(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
        FixActionType.OPEN_CAPTIVE_PORTAL_SIGNIN -> {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            if (network != null) {
                runCatching { cm.reportNetworkConnectivity(network, false) }
            }
            launchIntentSafe(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
        FixActionType.OPEN_PRIVATE_DNS_SETTINGS -> {
            launchIntentSafe(Intent(Settings.ACTION_WIRELESS_SETTINGS)) ||
                launchIntentSafe(Intent(Settings.ACTION_SETTINGS))
        }
        FixActionType.OPEN_VPN_SETTINGS -> {
            launchIntentSafe(Intent(Settings.ACTION_VPN_SETTINGS)) ||
                launchIntentSafe(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
        else -> false
    }

    private fun launchIntentSafe(intent: Intent): Boolean = runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    private fun readAndroidPrivateDnsMode(): String = runCatching {
        Settings.Global.getString(context.contentResolver, "private_dns_mode").orEmpty().lowercase()
    }.getOrDefault("")
}
