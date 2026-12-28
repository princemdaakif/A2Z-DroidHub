package com.example.feature.wififreedom

import androidx.compose.runtime.Immutable

enum class WiFiFreedomSection(val label: String) {
    OVERVIEW("Overview"),
    SCAN_ROUTER("Scan Router"),
    CONNECT_ROUTER("Connect Router"),
    ROUTER_SETTINGS("Router Settings"),
    CONNECTED_DEVICES("Connected Devices"),
    NETWORK_DIAGNOSTICS("Network Diagnostics"),
    AUTOMATIC_FIX("Automatic Fix"),
    SECURITY_AUDIT("Security Audit")
}

enum class RouterVendorId(val displayName: String, val isOpenProtocolCapable: Boolean) {
    OPENWRT("OpenWrt (LuCI / uBUS)", true),
    MIKROTIK("MikroTik RouterOS", true),
    UPNP_IGD("UPnP / IGD Gateway", false),
    TP_LINK("TP-Link", false),
    D_LINK("D-Link", false),
    TENDA("Tenda", false),
    NETGEAR("Netgear", false),
    ASUS("ASUS", false),
    HUAWEI("Huawei", false),
    ZTE("ZTE", false),
    NOKIA("Nokia", false),
    UBIQUITI("Ubiquiti UniFi / EdgeOS", false),
    LINKSYS("Linksys", false),
    MERCUSYS("Mercusys", false),
    XIAOMI("Xiaomi / Mi Router", false),
    JIOFIBER("JioFiber", false),
    AIRTEL_XSTREAM("Airtel Xstream Fiber", false),
    DD_WRT("DD-WRT", false),
    FRESHTOMATO("FreshTomato", false),
    PFSENSE("pfSense", false),
    GENERIC("Generic Router", false)
}

@Immutable
data class RouterCapabilities(
    val connectedDevices: Boolean = false,
    val dnsSettings: Boolean = false,
    val firewall: Boolean = false,
    val parentalControls: Boolean = false,
    val macFilter: Boolean = false,
    val qosBandwidth: Boolean = false,
    val portForwarding: Boolean = false,
    val dhcpSettings: Boolean = false,
    val wifiSettings: Boolean = false,
    val reboot: Boolean = false,
    val configBackup: Boolean = false
) {
    fun confirmedFeatures(): List<String> = buildList {
        if (connectedDevices) add("Connected Devices")
        if (dnsSettings) add("DNS Settings")
        if (firewall) add("Firewall")
        if (parentalControls) add("Parental Controls")
        if (macFilter) add("MAC Filter")
        if (qosBandwidth) add("QoS / Bandwidth")
        if (portForwarding) add("Port Forwarding")
        if (dhcpSettings) add("DHCP Settings")
        if (wifiSettings) add("Wi-Fi Settings")
        if (reboot) add("Reboot")
        if (configBackup) add("Config Backup")
    }

    fun capabilityEntries(): List<Pair<String, Boolean>> = listOf(
        "Connected Devices" to connectedDevices,
        "DNS Settings" to dnsSettings,
        "Firewall" to firewall,
        "Parental Controls" to parentalControls,
        "MAC Filter" to macFilter,
        "QoS / Bandwidth" to qosBandwidth,
        "Port Forwarding" to portForwarding,
        "DHCP Settings" to dhcpSettings,
        "Wi-Fi Settings" to wifiSettings,
        "Reboot" to reboot,
        "Config Backup" to configBackup
    )

    fun hasAnyControl(): Boolean =
        connectedDevices || dnsSettings || firewall || parentalControls || macFilter ||
            qosBandwidth || portForwarding || dhcpSettings || wifiSettings || reboot || configBackup
}

@Immutable
data class CertificateTrustInfo(
    val host: String,
    val port: Int,
    val sha256Fingerprint: String,
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validUntil: String,
    val isTrustedBySystem: Boolean,
    val isApprovedByUser: Boolean = false
)

@Immutable
data class RouterProbeResult(
    val wifiConnected: Boolean = false,
    val ssid: String? = null,
    val ssidPermissionMissing: Boolean = false,
    val bssidMasked: String? = null,
    val securityLabel: String = "Unknown",
    val signalDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val gatewayIp: String? = null,
    val localIp: String? = null,
    val dnsServers: List<String> = emptyList(),
    val hasValidatedInternet: Boolean = false,
    val isCaptivePortal: Boolean = false,
    val isVpnActive: Boolean = false,
    val reachableHttpUrl: String? = null,
    val reachableHttpsUrl: String? = null,
    val preferredAdminUrl: String? = null,
    val httpStatusCode: Int? = null,
    val serverHeader: String = "",
    val wwwAuthenticateHeader: String = "",
    val pageTitle: String = "",
    val htmlSnippet: String = "",
    val detectedVendor: RouterVendorId = RouterVendorId.GENERIC,
    val detectedModel: String = "Unknown",
    val protocolLabel: String = "Web Admin / Signature",
    val upnpFriendlyName: String? = null,
    val upnpManufacturer: String? = null,
    val upnpModelName: String? = null,
    val certificateInfo: CertificateTrustInfo? = null,
    val confirmedCapabilities: RouterCapabilities = RouterCapabilities(),
    val compatibilitySummary: String = "Scan router to inspect capabilities.",
    val probedAtMs: Long = 0L
)

enum class CredentialSaveMode {
    SESSION_ONLY,
    SAVE_SECURELY
}

@Immutable
data class SavedVaultMeta(
    val hasSavedCredentials: Boolean = false,
    val gatewayHost: String = "",
    val savedUsernamePreview: String = "",
    val trustedCertCount: Int = 0
)

@Immutable
data class RouterDeviceClient(
    val name: String,
    val ipAddress: String,
    val macAddress: String,
    val interfaceHint: String = "",
    val isStaticLease: Boolean = false
)

@Immutable
data class RouterDnsConfig(
    val upstreamServers: List<String> = emptyList(),
    val sourceNote: String = ""
)

@Immutable
data class RouterWifiSummary(
    val ssid: String = "",
    val band: String = "",
    val channel: String = "",
    val encryption: String = "",
    val enabled: Boolean? = null
)

@Immutable
data class RouterAuthSession(
    val isAuthenticated: Boolean = false,
    val gatewayUrl: String = "",
    val vendorId: RouterVendorId = RouterVendorId.GENERIC,
    val protocolUsed: String = "",
    val authTokenOrBasicHeader: String = "",
    val saveMode: CredentialSaveMode = CredentialSaveMode.SESSION_ONLY,
    val confirmedCapabilities: RouterCapabilities = RouterCapabilities(),
    val statusMessage: String = "",
    val readOnlyReason: String? = null,
    val modelOrFirmware: String? = null,
    val connectedClients: List<RouterDeviceClient> = emptyList(),
    val dnsConfig: RouterDnsConfig? = null,
    val wifiSummary: RouterWifiSummary? = null,
    val pendingCertApproval: CertificateTrustInfo? = null
)

@Immutable
data class RouterOperationOutcome(
    val success: Boolean,
    val message: String,
    val confirmedSupported: Boolean = true
)

enum class DiagStatus {
    PASS,
    WARN,
    FAIL,
    INFO
}

@Immutable
data class DiagCheckItem(
    val id: String,
    val title: String,
    val status: DiagStatus,
    val summary: String,
    val detail: String = ""
)

@Immutable
data class NetworkDiagnosticsReport(
    val completedAtMs: Long = 0L,
    val checks: List<DiagCheckItem> = emptyList(),
    val gatewayReachable: Boolean = false,
    val gatewayLatencyMs: Long? = null,
    val averageLatencyMs: Long? = null,
    val packetLossPct: Int = 0,
    val downloadMbps: Double? = null,
    val dnsWorking: Boolean = false,
    val internetReachable: Boolean = false,
    val captivePortalDetected: Boolean = false,
    val proxyConfigured: String? = null,
    val vpnActive: Boolean = false,
    val filteringSuspected: Boolean = false,
    val summaryLine: String = "Tap Run Full Diagnostics to test your Wi-Fi and internet path."
)

enum class AuditSeverity {
    GOOD,
    ADVISORY,
    RISK
}

@Immutable
data class SecurityAuditFinding(
    val id: String,
    val title: String,
    val severity: AuditSeverity,
    val description: String,
    val recommendation: String = ""
)

@Immutable
data class SecurityAuditReport(
    val completedAtMs: Long = 0L,
    val openAdminPorts: List<Int> = emptyList(),
    val httpsSupported: Boolean = false,
    val wifiEncryptionStatus: String = "Unknown",
    val dnsPrivacyStatus: String = "Standard ISP / Router DNS",
    val findings: List<SecurityAuditFinding> = emptyList()
)

enum class FixActionType {
    OPEN_WIFI_PANEL,
    OPEN_CAPTIVE_PORTAL_SIGNIN,
    OPEN_PRIVATE_DNS_SETTINGS,
    OPEN_VPN_SETTINGS,
    REPROBE_ROUTER,
    REBOOT_ROUTER
}

@Immutable
data class FixSuggestion(
    val id: String,
    val title: String,
    val reason: String,
    val actionLabel: String,
    val actionType: FixActionType,
    val requiresRouterAuth: Boolean = false,
    val requiresConfirmation: Boolean = false
)
