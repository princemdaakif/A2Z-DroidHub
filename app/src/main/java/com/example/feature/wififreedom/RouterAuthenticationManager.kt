package com.example.feature.wififreedom

import com.example.feature.wififreedom.adapters.RouterAdapterRegistry
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates router login, TLS certificate trust verification, encrypted credential persistence,
 * and capability-gated router mutations (OpenWrt uBUS / MikroTik REST).
 * Never stores plaintext credentials or sends requests blindly to remote hosts.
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
                statusMessage = "Only local private gateway IPs (e.g. 192.168.1.1) or .local router hosts are allowed."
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
                    statusMessage = "Self-signed HTTPS router certificate requires your verification before login.",
                    pendingCertApproval = cert
                )
            }
            approvedFp = cert.sha256Fingerprint
        }

        val adapter = adapterRegistry.findByVendorId(currentProbe.detectedVendor)
        val session = adapter.authenticateAndProbeCapabilities(
            gatewayUrl = targetUrl,
            username = username,
            password = password,
            trustedSha256 = approvedFp,
            httpClientFactory = { fp -> discoveryEngine.buildClientForGateway(cleanHost, fp) }
        )

        if (session.isAuthenticated) {
            credentialManager.saveCredentials(cleanHost, username, password, saveMode)
        }

        return session.copy(saveMode = saveMode)
    }

    suspend fun approveCertificate(certInfo: CertificateTrustInfo) {
        credentialManager.saveTrustedCertificateFingerprint(certInfo.host, certInfo.sha256Fingerprint)
    }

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
                message = "DNS modification is not verified on this router.",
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

    suspend fun rebootRouter(session: RouterAuthSession): RouterOperationOutcome {
        if (!session.isAuthenticated || !session.confirmedCapabilities.reboot) {
            return RouterOperationOutcome(
                success = false,
                message = "Remote reboot is not verified on this router.",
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
        val probe = discoveryEngine.scanCurrentNetwork(host)
        val cert = probe.certificateInfo
        val fp = if (cert != null && credentialManager.isCertificateFingerprintTrusted(host, cert.sha256Fingerprint)) {
            cert.sha256Fingerprint
        } else {
            null
        }
        return discoveryEngine.buildClientForGateway(host, fp)
    }
}
