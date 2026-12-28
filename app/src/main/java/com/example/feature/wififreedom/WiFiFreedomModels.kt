package com.example.feature.wififreedom

import androidx.compose.runtime.Immutable

enum class WiFiFreedomSection(val title: String) {
    HOME("WiFi Freedom"),
    LOGIN("Router login"),
    DEVICES("Devices"),
    SPEED_TEST("Speed test"),
    FIX_SAFETY("Fix and safety"),
    ROUTER_SETTINGS("Router settings"),
    WEB_PORTAL("Router web page")
}

enum class RouterVendorId(val displayName: String, val isOpenProtocolCapable: Boolean) {
    OPENWRT("OpenWrt (LuCI / uBUS)", true),
    MIKROTIK("MikroTik RouterOS", true),
    GPON_GATEWAY("GPON Home Gateway", true),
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
    val statusReadback: Boolean = false,
    val connectedDevices: Boolean = false,
    val dnsSettings: Boolean = false,
    val firewall: Boolean = false,
    val parentalControls: Boolean = false,
    val macFilter: Boolean = false,
    val urlFilter: Boolean = false,
    val qosBandwidth: Boolean = false,
    val portForwarding: Boolean = false,
    val dhcpSettings: Boolean = false,
    val wifiSettings: Boolean = false,
    val adminPassword: Boolean = false,
    val reboot: Boolean = false,
    val configBackup: Boolean = false
) {
    fun confirmedFeatures(): List<String> = buildList {
        if (statusReadback) add("Router Status")
        if (connectedDevices) add("Connected Devices")
        if (dnsSettings) add("DNS")
        if (firewall) add("Firewall")
        if (parentalControls) add("Parental control")
        if (macFilter) add("Blocked devices")
        if (urlFilter) add("Website block")
        if (qosBandwidth) add("Speed limits")
        if (portForwarding) add("Port forwarding")
        if (dhcpSettings) add("DHCP")
        if (wifiSettings) add("Wi-Fi name and password")
        if (adminPassword) add("Admin password")
        if (reboot) add("Restart router")
        if (configBackup) add("Backup and restore")
    }

    fun capabilityEntries(): List<Pair<String, Boolean>> = listOf(
        "Router Status" to statusReadback,
        "Connected Devices" to connectedDevices,
        "DNS" to dnsSettings,
        "Firewall" to firewall,
        "Parental control" to parentalControls,
        "Blocked devices" to macFilter,
        "Website block" to urlFilter,
        "Speed limits" to qosBandwidth,
        "Port forwarding" to portForwarding,
        "DHCP" to dhcpSettings,
        "Wi-Fi name and password" to wifiSettings,
        "Admin password" to adminPassword,
        "Restart router" to reboot,
        "Backup and restore" to configBackup
    )

    fun hasAnyControl(): Boolean =
        statusReadback || connectedDevices || dnsSettings || firewall || parentalControls ||
            macFilter || urlFilter || qosBandwidth || portForwarding || dhcpSettings || wifiSettings ||
            adminPassword || reboot || configBackup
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
    val shortSecurityLabel: String = "--",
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
    val protocolLabel: String = "Web page",
    val upnpFriendlyName: String? = null,
    val upnpManufacturer: String? = null,
    val upnpModelName: String? = null,
    val certificateInfo: CertificateTrustInfo? = null,
    val confirmedCapabilities: RouterCapabilities = RouterCapabilities(),
    val compatibilitySummary: String = "Scan router to inspect your network.",
    val probedAtMs: Long = 0L,
    val probeError: String? = null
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
data class LocalSubnetDevice(
    val displayName: String,
    val ipAddress: String,
    val macAddress: String = "",
    val badgeChar: String = "D",
    val isThisPhone: Boolean = false,
    val isRouter: Boolean = false,
    val isNew: Boolean = false,
    val responseMs: Long? = null,
    val detailNote: String = ""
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
    val enabled: Boolean? = null,
    val formIndex: Int = -1,
    val docKey: String = "",
    val ssidFieldName: String = "",
    val passwordFieldName: String = "",
    val enabledFieldName: String = "",
    val submitLabel: String = "",
    val guestEnabled: Boolean? = null,
    val guestSsid: String = "",
    val guestSectionKey: String = ""
)

@Immutable
data class RouterStatusEntry(
    val label: String,
    val value: String
)

@Immutable
data class WebMenuDestination(
    val label: String,
    val url: String = "",
    val docKey: String = "",
    val domId: String = "",
    val settingType: RouterSettingType? = null
)

enum class WebLoginPhase {
    IDLE,
    LOADING_PAGE,
    AWAITING_MANUAL_LOGIN,
    LOGGED_IN,
    FAILED
}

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
    val statusEntries: List<RouterStatusEntry> = emptyList(),
    val discoveredMenuLinks: List<WebMenuDestination> = emptyList(),
    val pendingCertApproval: CertificateTrustInfo? = null
)

@Immutable
data class RouterOperationOutcome(
    val success: Boolean,
    val message: String,
    val verifiedAfterChange: Boolean = false,
    val confirmedSupported: Boolean = true
)

@Immutable
data class SpeedTestReport(
    val completedAtMs: Long = 0L,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val pingMs: Long? = null,
    val packetLossPct: Int? = null,
    val errorMessage: String? = null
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
    val detail: String = "",
    val fixActionType: FixActionType? = null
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
    val uploadMbps: Double? = null,
    val dnsWorking: Boolean = false,
    val internetReachable: Boolean = false,
    val captivePortalDetected: Boolean = false,
    val proxyConfigured: String? = null,
    val vpnActive: Boolean = false,
    val filteringSuspected: Boolean = false,
    val summaryLine: String = "Tap Check again to inspect your Wi-Fi and safety.",
    val errorMessage: String? = null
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
    val dnsPrivacyStatus: String = "Standard Router / ISP DNS",
    val findings: List<SecurityAuditFinding> = emptyList()
)

enum class FixActionType {
    OPEN_WIFI_PANEL,
    OPEN_CAPTIVE_PORTAL_SIGNIN,
    OPEN_PRIVATE_DNS_SETTINGS,
    OPEN_VPN_SETTINGS,
    OPEN_ROUTER_WEB_PAGE,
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

enum class RouterSettingType(val title: String, val subtitle: String) {
    STATUS("Router status", "Model, PON & WAN info"),
    WIFI_NAME_PASSWORD("Wi-Fi name and password", "Change your network"),
    BLOCKED_DEVICES("Blocked devices", "Allow or block by MAC"),
    URL_FILTER("Website block", "Block sites or domains"),
    PARENTAL_CONTROL("Parental control", "Internet time limits"),
    SPEED_LIMITS("Speed limits", "QoS"),
    DNS("DNS", "Choose a server"),
    PORT_FORWARDING("Port forwarding", "Advanced"),
    FIREWALL("Firewall", "Advanced"),
    ADMIN_PASSWORD("Admin password", "Change router login"),
    RESTART_ROUTER("Restart router", "Takes about a minute"),
    BACKUP_RESTORE("Backup and restore", "Router settings")
}
