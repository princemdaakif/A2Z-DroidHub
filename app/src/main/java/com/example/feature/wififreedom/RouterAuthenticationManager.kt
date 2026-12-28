package com.example.feature.wififreedom

import com.example.feature.wififreedom.adapters.RouterAdapterRegistry
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates router login, TLS certificate trust verification, encrypted credential persistence,
 * and capability-gated router mutations (OpenWrt / MikroTik verified first).
 * Never guesses passwords, tries defaults, or claims unsupported controls.
 */
@Singleton
class RouterAuthenticationManager @Inject constructor(
    private val credentialManager: SecureCredentialManager,
    private val discoveryEngine: RouterDiscoveryEngine,
    private val adapterRegistry: RouterAdapterRegistry
) {
    suspend fun authenticate(
        probe: RouterProbeResult?,
        gatewayInput: String,
        username: String,
        password: String,
        saveMode: CredentialSaveMode
    ): RouterAuthSession {
        val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(
            gatewayInput.ifBlank { probe?.gatewayIp.orEmpty() }
        )
        if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanHost)) {
            return RouterAuthSession(
                isAuthenticated = false,
                statusMessage = "Only private local router addresses (like 192.168.1.1) are allowed."
            )
        }
        if (username.isBlank()) {
            return RouterAuthSession(
                isAuthenticated = false,
                statusMessage = "Enter your router admin username."
            )
        }

        val currentProbe = if (probe == null || !cleanHost.equals(probe.gatewayIp, ignoreCase = true)) {
            discoveryEngine.scanCurrentNetwork(cleanHost)
        } else {
            probe
        }

        val targetUrl = currentProbe.preferredAdminUrl
            ?: if (gatewayInput.startsWith("https://", ignoreCase = true)) "https://$cleanHost" else "http://$cleanHost"

        val isHttps = targetUrl.startsWith("https://", ignoreCase = true)
        val cert = currentProbe.certificateInfo
        var approvedFp: String? = null

        if (isHttps && cert != null && !cert.isTrustedBySystem) {
            val trusted = credentialManager.isCertificateFingerprintTrusted(cleanHost, cert.sha256Fingerprint)
            if (!trusted) {
                return RouterAuthSession(
                    isAuthenticated = false,
                    gatewayUrl = targetUrl,
                    vendorId = currentProbe.detectedVendor,
                    protocolUsed = currentProbe.protocolLabel,
                    statusMessage = "Verify the router HTTPS certificate before logging in.",
                    pendingCertApproval = cert
                )
            }
            approvedFp = cert.sha256Fingerprint
        }

        val wifiNet = discoveryEngine.findActiveWifiNetwork()
        val adapter = adapterRegistry.findByVendorId(currentProbe.detectedVendor)
        val session = adapter.authenticateAndProbeCapabilities(
            gatewayUrl = targetUrl,
            username = username,
            password = password,
            trustedSha256 = approvedFp,
            httpClientFactory = { fp -> discoveryEngine.buildClientForGateway(cleanHost, fp, wifiNet) }
        )

        if (session.isAuthenticated) {
            credentialManager.saveCredentials(cleanHost, username, password, saveMode)
        }

        return session.copy(saveMode = saveMode)
    }

    suspend fun saveVerifiedWebCredentials(
        gatewayHost: String,
        username: String,
        password: String,
        saveMode: CredentialSaveMode
    ) {
        val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(gatewayHost)
        if (cleanHost.isBlank() || username.isBlank()) return
        credentialManager.saveCredentials(cleanHost, username, password, saveMode)
    }

    suspend fun approveCertificate(certInfo: CertificateTrustInfo) {
        credentialManager.saveTrustedCertificateFingerprint(certInfo.host, certInfo.sha256Fingerprint)
    }

    suspend fun isCertificateApproved(host: String, sha256: String): Boolean =
        credentialManager.isCertificateFingerprintTrusted(host, sha256)

    suspend fun loadSavedCredential(gatewayHost: String): DecryptedRouterCredential? =
        credentialManager.loadSavedCredentialsFor(RouterDiscoveryEngine.sanitizeGatewayHost(gatewayHost))

    suspend fun refreshConnectedDevices(session: RouterAuthSession): List<RouterDeviceClient> {
        if (!session.isAuthenticated || !session.confirmedCapabilities.connectedDevices) return emptyList()
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId).fetchConnectedDevices(session, client)
    }

    suspend fun fetchDnsConfig(session: RouterAuthSession): RouterDnsConfig? {
        if (!session.isAuthenticated || !session.confirmedCapabilities.dnsSettings) return null
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId).fetchDnsConfig(session, client)
    }

    suspend fun updateDnsConfig(
        session: RouterAuthSession,
        primaryDns: String,
        secondaryDns: String
    ): RouterOperationOutcome {
        if (!session.isAuthenticated || !session.confirmedCapabilities.dnsSettings) {
            return RouterOperationOutcome(
                success = false,
                message = "DNS changes open the router web page for this router.",
                verifiedAfterChange = false,
                confirmedSupported = false
            )
        }
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId)
            .updateDnsConfig(session, primaryDns, secondaryDns, client)
    }

    suspend fun fetchWifiSummary(session: RouterAuthSession): RouterWifiSummary? {
        if (!session.isAuthenticated || !session.confirmedCapabilities.wifiSettings) return null
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId).fetchWifiSummary(session, client)
    }

    suspend fun updateWifiSettings(
        session: RouterAuthSession,
        newSsid: String,
        newKey: String?
    ): RouterOperationOutcome {
        if (!session.isAuthenticated || !session.confirmedCapabilities.wifiSettings) {
            return RouterOperationOutcome(
                success = false,
                message = "Wi-Fi changes open the router web page for this router.",
                verifiedAfterChange = false,
                confirmedSupported = false
            )
        }
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId)
            .updateWifiSettings(session, newSsid, newKey, client)
    }

    suspend fun updateGuestWifi(
        session: RouterAuthSession,
        enabled: Boolean,
        guestSsid: String,
        guestKey: String?
    ): RouterOperationOutcome {
        if (!session.isAuthenticated || !session.confirmedCapabilities.wifiSettings) {
            return RouterOperationOutcome(
                success = false,
                message = "Guest Wi-Fi opens the router web page for this router.",
                verifiedAfterChange = false,
                confirmedSupported = false
            )
        }
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId)
            .updateGuestWifi(session, enabled, guestSsid, guestKey, client)
    }

    suspend fun fetchBlockedMacs(session: RouterAuthSession): List<MappedFilterEntry> {
        if (!session.isAuthenticated || !session.confirmedCapabilities.macFilter) return emptyList()
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId).fetchBlockedMacs(session, client)
    }

    suspend fun blockMacAddress(
        session: RouterAuthSession,
        macAddress: String,
        label: String
    ): RouterOperationOutcome {
        if (!session.isAuthenticated || !session.confirmedCapabilities.macFilter) {
            return RouterOperationOutcome(
                success = false,
                message = "MAC blocking opens the router web page for this router.",
                verifiedAfterChange = false,
                confirmedSupported = false
            )
        }
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId)
            .blockMacAddress(session, macAddress, label, client)
    }

    suspend fun unblockMacAddress(
        session: RouterAuthSession,
        macAddress: String
    ): RouterOperationOutcome {
        if (!session.isAuthenticated || !session.confirmedCapabilities.macFilter) {
            return RouterOperationOutcome(
                success = false,
                message = "MAC unblocking opens the router web page for this router.",
                verifiedAfterChange = false,
                confirmedSupported = false
            )
        }
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId)
            .unblockMacAddress(session, macAddress, client)
    }

    suspend fun rebootRouter(session: RouterAuthSession): RouterOperationOutcome {
        if (!session.isAuthenticated || !session.confirmedCapabilities.reboot) {
            return RouterOperationOutcome(
                success = false,
                message = "Restart opens the router web page for this router.",
                verifiedAfterChange = false,
                confirmedSupported = false
            )
        }
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(session.gatewayUrl)
        val client = buildClientForSession(host)
        return adapterRegistry.findByVendorId(session.vendorId).rebootRouter(session, client)
    }

    suspend fun logoutAndWipe(wipeTrustedCerts: Boolean = false) {
        credentialManager.logoutAndWipe(wipeTrustedCerts)
    }

    private suspend fun buildClientForSession(host: String): okhttp3.OkHttpClient {
        val wifiNet = discoveryEngine.findActiveWifiNetwork()
        val probe = discoveryEngine.scanCurrentNetwork(host)
        val cert = probe.certificateInfo
        val fp = if (cert != null && credentialManager.isCertificateFingerprintTrusted(host, cert.sha256Fingerprint)) {
            cert.sha256Fingerprint
        } else {
            null
        }
        return discoveryEngine.buildClientForGateway(host, fp, wifiNet)
    }
}
