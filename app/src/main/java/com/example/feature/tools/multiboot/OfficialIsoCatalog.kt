package com.example.feature.tools.multiboot

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

/**
 * Official OS ISO catalog and live release resolver.
 *
 * - Windows 11 & 10: official Microsoft download pages only (no mirrors, no direct scraping).
 * - Windows 8.1, 7, XP: "Add my ISO" only (no unofficial mirrors).
 * - Ubuntu, Linux Mint, Kali Linux, Parrot OS, Fedora, Debian: dynamically queries each
 *   project's official release directory & SHA-256 checksum manifest — zero hardcoded ISO URLs.
 */
class OfficialIsoCatalog(
    private val httpClient: OkHttpClient
) {
    fun baseCatalog(): List<IsoCatalogItem> = listOf(
        IsoCatalogItem(
            id = "windows_11",
            title = "Windows 11",
            subtitle = "From Microsoft",
            badgeLetter = "W",
            category = IsoCategory.WINDOWS,
            actionKind = IsoActionKind.MICROSOFT_PAGE,
            officialPageUrl = MICROSOFT_WIN11_URL
        ),
        IsoCatalogItem(
            id = "windows_10",
            title = "Windows 10",
            subtitle = "From Microsoft, support ended",
            badgeLetter = "W",
            category = IsoCategory.WINDOWS,
            actionKind = IsoActionKind.MICROSOFT_PAGE,
            officialPageUrl = MICROSOFT_WIN10_URL,
            isSupportEnded = true
        ),
        IsoCatalogItem(
            id = "ubuntu",
            title = "Ubuntu",
            subtitle = "Latest official release",
            badgeLetter = "U",
            category = IsoCategory.LINUX,
            actionKind = IsoActionKind.DIRECT_OFFICIAL,
            officialPageUrl = "https://releases.ubuntu.com/"
        ),
        IsoCatalogItem(
            id = "linux_mint",
            title = "Linux Mint",
            subtitle = "Latest official release",
            badgeLetter = "L",
            category = IsoCategory.LINUX,
            actionKind = IsoActionKind.DIRECT_OFFICIAL,
            officialPageUrl = "https://linuxmint.com/download.php"
        ),
        IsoCatalogItem(
            id = "kali",
            title = "Kali Linux",
            subtitle = "Latest official release",
            badgeLetter = "K",
            category = IsoCategory.LINUX,
            actionKind = IsoActionKind.DIRECT_OFFICIAL,
            officialPageUrl = "https://www.kali.org/get-kali/"
        ),
        IsoCatalogItem(
            id = "parrot",
            title = "Parrot OS",
            subtitle = "Latest official release",
            badgeLetter = "P",
            category = IsoCategory.TOOLS,
            actionKind = IsoActionKind.DIRECT_OFFICIAL,
            officialPageUrl = "https://parrotsec.org/download/"
        ),
        IsoCatalogItem(
            id = "fedora",
            title = "Fedora",
            subtitle = "Latest official release",
            badgeLetter = "F",
            category = IsoCategory.LINUX,
            actionKind = IsoActionKind.DIRECT_OFFICIAL,
            officialPageUrl = "https://fedoraproject.org/workstation/download/"
        ),
        IsoCatalogItem(
            id = "debian",
            title = "Debian",
            subtitle = "Latest official release",
            badgeLetter = "D",
            category = IsoCategory.LINUX,
            actionKind = IsoActionKind.DIRECT_OFFICIAL,
            officialPageUrl = "https://www.debian.org/CD/http-ftp/"
        ),
        IsoCatalogItem(
            id = "windows_legacy",
            title = "Windows 8.1, 7, XP",
            subtitle = "Add your own licensed ISO file",
            badgeLetter = "W",
            category = IsoCategory.WINDOWS,
            actionKind = IsoActionKind.ADD_MY_ISO_ONLY
        )
    )

    suspend fun resolveLatestRelease(distroId: String): OfficialIsoRelease = withContext(Dispatchers.IO) {
        when (distroId) {
            "ubuntu" -> resolveUbuntu()
            "linux_mint" -> resolveLinuxMint()
            "kali" -> resolveKali()
            "parrot" -> resolveParrot()
            "fedora" -> resolveFedora()
            "debian" -> resolveDebian()
            else -> throw MultibootException("No automatic official source for $distroId.")
        }
    }

    private fun resolveUbuntu(): OfficialIsoRelease {
        val index = fetchText("https://releases.ubuntu.com/")
        val versions = parseVersionDirs(index).sortedWith(::compareVersionsDesc)
        for (ver in versions) {
            val base = "https://releases.ubuntu.com/$ver/"
            val sums = runCatching { fetchText("${base}SHA256SUMS") }.getOrNull() ?: continue
            val parsed = parseSha256File(sums) { name ->
                name.endsWith("-desktop-amd64.iso", ignoreCase = true)
            } ?: continue
            val size = headContentLength("${base}${parsed.fileName}")
            return OfficialIsoRelease(
                version = ver,
                fileName = parsed.fileName,
                downloadUrl = "${base}${parsed.fileName}",
                sha256 = parsed.sha256,
                sizeBytes = size,
                sourcePageUrl = base
            )
        }
        throw MultibootException("Could not find the latest official Ubuntu desktop ISO.")
    }

    private fun resolveLinuxMint(): OfficialIsoRelease {
        val roots = listOf(
            "https://mirrors.kernel.org/linuxmint/stable/",
            "https://ftp.heanet.ie/mirrors/linuxmint.com/stable/",
            "https://mirrors.layeronline.com/linuxmint/stable/"
        )
        var lastErr: Throwable? = null
        for (root in roots) {
            try {
                val index = fetchText(root)
                val versions = parseVersionDirs(index).sortedWith(::compareVersionsDesc)
                for (ver in versions) {
                    val base = "$root$ver/"
                    val sums = runCatching { fetchText("${base}sha256sum.txt") }.getOrNull() ?: continue
                    val parsed = parseSha256File(sums) { name ->
                        name.contains("cinnamon-64bit", ignoreCase = true) && name.endsWith(".iso", ignoreCase = true)
                    } ?: continue
                    val size = headContentLength("${base}${parsed.fileName}")
                    return OfficialIsoRelease(
                        version = ver,
                        fileName = parsed.fileName,
                        downloadUrl = "${base}${parsed.fileName}",
                        sha256 = parsed.sha256,
                        sizeBytes = size,
                        sourcePageUrl = base
                    )
                }
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw MultibootException("Could not reach an official Linux Mint mirror.", lastErr)
    }

    private fun resolveKali(): OfficialIsoRelease {
        val base = "https://cdimage.kali.org/current/"
        val sums = fetchText("${base}SHA256SUMS")
        val parsed = parseSha256File(sums) { name ->
            name.contains("installer-amd64", ignoreCase = true) && name.endsWith(".iso", ignoreCase = true)
        } ?: parseSha256File(sums) { name ->
            name.contains("live-amd64", ignoreCase = true) && name.endsWith(".iso", ignoreCase = true)
        } ?: throw MultibootException("Could not find Kali Linux installer ISO in official SHA256SUMS.")
        val ver = extractVersionFromFileName(parsed.fileName) ?: "current"
        val size = headContentLength("${base}${parsed.fileName}")
        return OfficialIsoRelease(
            version = ver,
            fileName = parsed.fileName,
            downloadUrl = "${base}${parsed.fileName}",
            sha256 = parsed.sha256,
            sizeBytes = size,
            sourcePageUrl = base
        )
    }

    private fun resolveParrot(): OfficialIsoRelease {
        val root = "https://deb.parrot.sh/parrot/iso/"
        val index = fetchText(root)
        val versions = parseVersionDirs(index).sortedWith(::compareVersionsDesc)
        for (ver in versions) {
            val base = "$root$ver/"
            val hashCandidates = listOf("signed-hashes.txt", "sha256sums.txt", "SHA256SUMS")
            for (hashFile in hashCandidates) {
                val sums = runCatching { fetchText("$base$hashFile") }.getOrNull() ?: continue
                val parsed = parseSha256File(sums) { name ->
                    name.contains("security", ignoreCase = true) &&
                        name.contains("amd64", ignoreCase = true) &&
                        name.endsWith(".iso", ignoreCase = true)
                } ?: parseSha256File(sums) { name ->
                    name.contains("home", ignoreCase = true) &&
                        name.contains("amd64", ignoreCase = true) &&
                        name.endsWith(".iso", ignoreCase = true)
                } ?: continue
                val size = headContentLength("${base}${parsed.fileName}")
                return OfficialIsoRelease(
                    version = ver,
                    fileName = parsed.fileName,
                    downloadUrl = "${base}${parsed.fileName}",
                    sha256 = parsed.sha256,
                    sizeBytes = size,
                    sourcePageUrl = base
                )
            }
        }
        throw MultibootException("Could not find the latest official Parrot OS ISO.")
    }

    private fun resolveFedora(): OfficialIsoRelease {
        val root = "https://download.fedoraproject.org/pub/fedora/linux/releases/"
        val index = fetchText(root)
        val versions = parseVersionDirs(index)
            .filter { it.all(Char::isDigit) }
            .sortedWith(::compareVersionsDesc)
        for (ver in versions) {
            val isoDir = "${root}${ver}/Workstation/x86_64/iso/"
            val dirHtml = runCatching { fetchText(isoDir) }.getOrNull() ?: continue
            val checksumFile = parseFedoraChecksumFileName(dirHtml) ?: continue
            val checksumText = runCatching { fetchText("$isoDir$checksumFile") }.getOrNull() ?: continue
            val parsed = parseFedoraChecksum(checksumText) ?: continue
            val size = headContentLength("$isoDir${parsed.fileName}")
            return OfficialIsoRelease(
                version = ver,
                fileName = parsed.fileName,
                downloadUrl = "$isoDir${parsed.fileName}",
                sha256 = parsed.sha256,
                sizeBytes = size,
                sourcePageUrl = isoDir
            )
        }
        throw MultibootException("Could not find the latest official Fedora Workstation ISO.")
    }

    private fun resolveDebian(): OfficialIsoRelease {
        val base = "https://cdimage.debian.org/debian-cd/current/amd64/iso-cd/"
        val sums = fetchText("${base}SHA256SUMS")
        val parsed = parseSha256File(sums) { name ->
            name.endsWith("-amd64-netinst.iso", ignoreCase = true) && !name.contains("edu") && !name.contains("mac")
        } ?: throw MultibootException("Could not find the official Debian amd64 netinst ISO.")
        val ver = extractVersionFromFileName(parsed.fileName) ?: "current"
        val size = headContentLength("$base${parsed.fileName}")
        return OfficialIsoRelease(
            version = ver,
            fileName = parsed.fileName,
            downloadUrl = "$base${parsed.fileName}",
            sha256 = parsed.sha256,
            sizeBytes = size,
            sourcePageUrl = base
        )
    }

    private fun fetchText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "A2Z-DroidHub-MultibootUSB")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} from $url")
            return resp.body?.string().orEmpty()
        }
    }

    private fun headContentLength(url: String): Long = runCatching {
        val req = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", "A2Z-DroidHub-MultibootUSB")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.header("Content-Length")?.toLongOrNull() ?: -1L else -1L
        }
    }.getOrDefault(-1L)

    data class ChecksumEntry(val fileName: String, val sha256: String)

    companion object {
        fun parseVersionDirs(html: String): List<String> {
            val regex = Regex("""href=["'](\d+(?:\.\d+)*)/?["']""")
            return regex.findAll(html)
                .map { it.groupValues[1] }
                .distinct()
                .toList()
        }

        fun compareVersionsDesc(a: String, b: String): Int {
            val pa = a.split('.').map { it.toIntOrNull() ?: 0 }
            val pb = b.split('.').map { it.toIntOrNull() ?: 0 }
            val max = maxOf(pa.size, pb.size)
            for (i in 0 until max) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return vb.compareTo(va)
            }
            return 0
        }

        fun parseSha256File(text: String, matcher: (fileName: String) -> Boolean): ChecksumEntry? {
            val lineRegex = Regex("""^([a-fA-F0-9]{64})\s+\*?([^\s]+)$""")
            for (line in text.lineSequence()) {
                val trimmed = line.trim()
                val m = lineRegex.matchEntire(trimmed) ?: continue
                val hash = m.groupValues[1].lowercase(Locale.US)
                val name = m.groupValues[2].substringAfterLast('/').trim()
                if (matcher(name)) return ChecksumEntry(name, hash)
            }
            return null
        }

        fun parseFedoraChecksumFileName(html: String): String? {
            val regex = Regex("""href=["']([^"'/]*CHECKSUM)["']""")
            return regex.find(html)?.groupValues?.get(1)
        }

        /**
         * Parses Red Hat / Fedora BSD-style checksum manifests:
         * `SHA256 (Fedora-Workstation-Live-42-1.1.x86_64.iso) = <64 hex>`
         */
        fun parseFedoraChecksum(text: String): ChecksumEntry? {
            val bsdRegex = Regex("""^SHA256\s*\(([^)]+\.iso)\)\s*=\s*([a-fA-F0-9]{64})$""", RegexOption.IGNORE_CASE)
            for (line in text.lineSequence()) {
                val m = bsdRegex.matchEntire(line.trim()) ?: continue
                val name = m.groupValues[1].trim()
                if (name.contains("x86_64", ignoreCase = true) || !name.contains("aarch64", ignoreCase = true)) {
                    return ChecksumEntry(name, m.groupValues[2].lowercase(Locale.US))
                }
            }
            return null
        }

        fun extractVersionFromFileName(name: String): String? {
            return Regex("""(\d+\.\d+(?:\.\d+)?)""").find(name)?.groupValues?.get(1)
        }
    }
}
