package com.example.feature.wififreedom

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local security audit & actionable Android network fix assistant.
 * Phone-side fixes launch standard Android Settings / Captive Portal APIs (zero root).
 * Router-side actions (e.g. reboot) are gated behind verified open-protocol authentication.
 */
@Singleton
class AutomaticFixAssistant @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun runSecurityAudit(probe: RouterProbeResult): SecurityAuditReport =
        withContext(Dispatchers.IO) {
            val findings = mutableListOf<SecurityAuditFinding>()

            // 1. Wi-Fi encryption check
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
                title = "Wi-Fi Encryption",
                severity = wifiSeverity,
                description = if (probe.wifiConnected) "Active mode: $sec" else "Not currently on Wi-Fi",
                recommendation = if (wifiSeverity == AuditSeverity.RISK) {
                    "Switch router wireless encryption to WPA2-AES or WPA3-SAE immediately."
                } else {
                    "Keep WPA2/WPA3 enabled with a strong passphrase."
                }
            )

            // 2. Gateway HTTPS & certificate status
            val httpsSupported = !probe.reachableHttpsUrl.isNullOrBlank()
            val cert = probe.certificateInfo
            val httpsSeverity = when {
                !httpsSupported -> AuditSeverity.ADVISORY
                cert != null && (cert.isTrustedBySystem || cert.isApprovedByUser) -> AuditSeverity.GOOD
                else -> AuditSeverity.ADVISORY
            }
            findings += SecurityAuditFinding(
                id = "gateway_https",
                title = "Router HTTPS Admin Support",
                severity = httpsSeverity,
                description = when {
                    !httpsSupported -> "Gateway HTTPS did not respond; admin portal is HTTP-only on LAN."
                    cert?.isTrustedBySystem == true -> "Gateway serves a system-trusted HTTPS certificate."
                    cert?.isApprovedByUser == true -> "Gateway HTTPS active with user-verified SHA-256 fingerprint."
                    else -> "Gateway supports HTTPS with an unverified self-signed certificate."
                },
                recommendation = if (!httpsSupported) {
                    "Avoid administering the router over shared untrusted Wi-Fi; prefer wired/private LAN."
                } else {
                    "Verify the certificate SHA-256 fingerprint in Connect Router before entering credentials."
                }
            )

            // 3. Bounded open local admin ports scan (strictly on validated local gateway IP)
            val openPorts = mutableListOf<Int>()
            val gw = probe.gatewayIp
            if (!gw.isNullOrBlank() && RouterDiscoveryEngine.isAllowedLocalGatewayHost(gw)) {
                val portsToCheck = listOf(22, 23, 53, 80, 443, 8080, 8443)
                for (port in portsToCheck) {
                    val isOpen = runCatching {
                        Socket().use { sock ->
                            sock.connect(InetSocketAddress(gw, port), 450)
                            true
                        }
                    }.getOrDefault(false)
                    if (isOpen) openPorts += port
                }
            }
            val telnetOpen = 23 in openPorts
            findings += SecurityAuditFinding(
                id = "open_ports",
                title = "Open Gateway Ports",
                severity = if (telnetOpen) AuditSeverity.RISK else AuditSeverity.GOOD,
                description = if (openPorts.isEmpty()) {
                    "No common admin ports responded on gateway."
                } else {
                    "Responding LAN ports: ${openPorts.joinToString(", ")}"
                },
                recommendation = if (telnetOpen) {
                    "Port 23 (Telnet) sends credentials unencrypted. Disable Telnet in your router firmware."
                } else {
                    "Ensure remote WAN administration remains disabled on your router."
                }
            )

            // 4. DNS Privacy (Android Private DNS setting)
            val privateDnsMode = readAndroidPrivateDnsMode()
            val dnsPrivacyLabel = when (privateDnsMode) {
                "hostname" -> "Private DNS Enabled (DNS-over-TLS)"
                "opportunistic" -> "Automatic Private DNS (Opportunistic)"
                "off" -> "Private DNS Off (Plain UDP DNS)"
                else -> "Standard Router / ISP DNS"
            }
            findings += SecurityAuditFinding(
                id = "dns_privacy",
                title = "DNS Privacy Status",
                severity = if (privateDnsMode == "hostname") AuditSeverity.GOOD else AuditSeverity.ADVISORY,
                description = dnsPrivacyLabel,
                recommendation = if (privateDnsMode != "hostname") {
                    "Configure Encrypted Private DNS (e.g. one.one.one.one or dns.quad9.net) in Android Network Settings."
                } else {
                    "DNS queries from this device use encrypted DNS-over-TLS."
                }
            )

            SecurityAuditReport(
                completedAtMs = System.currentTimeMillis(),
                openAdminPorts = openPorts,
                httpsSupported = httpsSupported,
                wifiEncryptionStatus = sec,
                dnsPrivacyStatus = dnsPrivacyLabel,
                findings = findings
            )
        }

    fun buildSuggestions(
        probe: RouterProbeResult,
        diag: NetworkDiagnosticsReport?,
        session: RouterAuthSession
    ): List<FixSuggestion> = buildList {
        if (!probe.wifiConnected || diag?.gatewayReachable == false) {
            add(
                FixSuggestion(
                    id = "wifi_panel",
                    title = "Open Wi-Fi Connection Panel",
                    reason = "Wi-Fi is disconnected or gateway is unreachable. Toggling Wi-Fi refreshes DHCP and gateway routes.",
                    actionLabel = "Open Wi-Fi Panel",
                    actionType = FixActionType.OPEN_WIFI_PANEL
                )
            )
        }

        if (probe.isCaptivePortal || diag?.captivePortalDetected == true) {
            add(
                FixSuggestion(
                    id = "captive_portal",
                    title = "Complete Wi-Fi Sign-In Portal",
                    reason = "Your network returned a captive portal redirect blocking normal internet traffic.",
                    actionLabel = "Sign In to Wi-Fi",
                    actionType = FixActionType.OPEN_CAPTIVE_PORTAL_SIGNIN
                )
            )
        }

        if (diag?.dnsWorking == false || diag?.filteringSuspected == true) {
            add(
                FixSuggestion(
                    id = "private_dns",
                    title = "Check Android Private DNS",
                    reason = "DNS resolution failed or returned unexpected results. Review Private DNS in Android network settings.",
                    actionLabel = "Open DNS Settings",
                    actionType = FixActionType.OPEN_PRIVATE_DNS_SETTINGS
                )
            )
        }

        if (probe.isVpnActive || diag?.vpnActive == true || diag?.proxyConfigured != null) {
            add(
                FixSuggestion(
                    id = "vpn_proxy",
                    title = "Inspect Active VPN / Proxy",
                    reason = "An active VPN or proxy can block access to local gateway IPs (like 192.168.1.1) or route DNS elsewhere.",
                    actionLabel = "Open VPN Settings",
                    actionType = FixActionType.OPEN_VPN_SETTINGS
                )
            )
        }

        add(
            FixSuggestion(
                id = "reprobe",
                title = "Re-Scan Router & Refresh Network State",
                reason = "Re-read active Android LinkProperties, DNS servers, and router admin availability.",
                actionLabel = "Re-Scan Now",
                actionType = FixActionType.REPROBE_ROUTER
            )
        )

        if (session.isAuthenticated && session.confirmedCapabilities.reboot) {
            add(
                FixSuggestion(
                    id = "reboot_router",
                    title = "Reboot Authenticated Router",
                    reason = "Confirmed supported on ${session.vendorId.displayName}. Safely restarts router WAN/DHCP services.",
                    actionLabel = "Reboot Router",
                    actionType = FixActionType.REBOOT_ROUTER,
                    requiresRouterAuth = true,
                    requiresConfirmation = true
                )
            )
        }
    }

    fun launchSystemAction(type: FixActionType, probe: RouterProbeResult): Boolean = when (type) {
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
            openBrowserUrl("http://connectivitycheck.gstatic.com/generate_204")
        }
        FixActionType.OPEN_PRIVATE_DNS_SETTINGS -> {
            launchIntentSafe(Intent(Settings.ACTION_WIRELESS_SETTINGS)) ||
                launchIntentSafe(Intent(Settings.ACTION_SETTINGS))
        }
        FixActionType.OPEN_VPN_SETTINGS -> {
            launchIntentSafe(Intent(Settings.ACTION_VPN_SETTINGS)) ||
                launchIntentSafe(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
        FixActionType.REPROBE_ROUTER, FixActionType.REBOOT_ROUTER -> false
    }

    fun openRouterAdminInBrowser(url: String?): Boolean {
        val target = url?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: return false
        return openBrowserUrl(target)
    }

    private fun openBrowserUrl(url: String): Boolean =
        launchIntentSafe(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    private fun launchIntentSafe(intent: Intent): Boolean = runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    private fun readAndroidPrivateDnsMode(): String = runCatching {
        Settings.Global.getString(context.contentResolver, "private_dns_mode").orEmpty().lowercase()
    }.getOrDefault("")
}
