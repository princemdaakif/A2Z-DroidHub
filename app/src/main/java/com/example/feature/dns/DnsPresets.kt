package com.example.feature.dns

import androidx.compose.runtime.Immutable

@Immutable
data class DnsPreset(
    val id: String,
    val name: String,
    val hostname: String,
    val description: String,
    val category: String,
    val requiresConfigId: Boolean = false
)

object DnsPresets {
    val all: List<DnsPreset> = listOf(
        DnsPreset(
            id = "adguard",
            name = "AdGuard DNS",
            hostname = "dns.adguard-dns.com",
            description = "Blocks ads, trackers, and analytics",
            category = "Ad-block"
        ),
        DnsPreset(
            id = "adguard_family",
            name = "AdGuard Family",
            hostname = "family.adguard-dns.com",
            description = "Blocks ads, trackers, and adult content",
            category = "Family"
        ),
        DnsPreset(
            id = "adguard_unfiltered",
            name = "AdGuard Non-filtering",
            hostname = "unfiltered.adguard-dns.com",
            description = "Fast encrypted DNS with no filtering",
            category = "Speed"
        ),
        DnsPreset(
            id = "cloudflare",
            name = "Cloudflare",
            hostname = "one.one.one.one",
            description = "Fast, privacy-first global resolver",
            category = "Speed"
        ),
        DnsPreset(
            id = "cloudflare_security",
            name = "Cloudflare Security",
            hostname = "security.cloudflare-dns.com",
            description = "Blocks malware and phishing domains",
            category = "Security"
        ),
        DnsPreset(
            id = "cloudflare_family",
            name = "Cloudflare Family",
            hostname = "family.cloudflare-dns.com",
            description = "Blocks malware and adult content",
            category = "Family"
        ),
        DnsPreset(
            id = "google",
            name = "Google DNS",
            hostname = "dns.google",
            description = "Reliable high-availability resolver",
            category = "Speed"
        ),
        DnsPreset(
            id = "quad9",
            name = "Quad9",
            hostname = "dns.quad9.net",
            description = "Threat-blocking privacy DNS (no logging)",
            category = "Security"
        ),
        DnsPreset(
            id = "nextdns",
            name = "NextDNS",
            hostname = "dns.nextdns.io",
            description = "Customizable DNS using your profile config ID",
            category = "Custom",
            requiresConfigId = true
        ),
        DnsPreset(
            id = "cleanbrowsing",
            name = "CleanBrowsing",
            hostname = "security-filter-dns.cleanbrowsing.org",
            description = "Blocks phishing, malware, and malicious domains",
            category = "Security"
        ),
        DnsPreset(
            id = "mullvad",
            name = "Mullvad",
            hostname = "dns.mullvad.net",
            description = "No-logs encrypted privacy DNS by Mullvad",
            category = "Privacy"
        )
    )

    private val hostnameRegex = Regex(
        "^(?=.{3,253}$)(?!-)[a-zA-Z0-9-]{1,63}(?<!-)(\\.[a-zA-Z0-9-]{1,63})+$"
    )

    private val ipv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    fun isValidHostname(raw: String): Boolean {
        val candidate = raw.trim().lowercase()
        if (candidate.isBlank() || candidate.contains("://") || candidate.contains("/")) return false
        if (ipv4Regex.matches(candidate)) return false
        return hostnameRegex.matches(candidate)
    }
}
