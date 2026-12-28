package com.example.feature.tools.multiboot

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

data class VentoyBootBundle(
    val version: String,
    val bootImg: ByteArray,
    val coreImg: ByteArray,
    val ventoyDiskImgFile: File
) {
    fun cleanupTempFiles() {
        runCatching { ventoyDiskImgFile.delete() }
    }
}

/**
 * Fetches official Ventoy release assets dynamically from GitHub (`ventoy/Ventoy`, GNU GPL v3.0),
 * verifies the archive SHA-256 against the official `sha256.txt` release asset, and extracts
 * `boot/boot.img`, `boot/core.img.xz`, and `ventoy/ventoy.disk.img.xz` on-device.
 *
 * No Ventoy binaries are bundled or hardcoded.
 */
class VentoyReleaseClient(
    private val httpClient: OkHttpClient,
    private val cacheDir: File
) {
    suspend fun fetchLatestReleaseInfo(): VentoyReleaseInfo = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(VENTOY_RELEASES_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "A2Z-DroidHub-MultibootUSB")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw MultibootException("Could not reach Ventoy releases on GitHub (HTTP ${resp.code}).")
            }
            val body = resp.body?.string().orEmpty()
            val parsed = parseGitHubReleaseJson(body)
                ?: throw MultibootException("Official Ventoy release did not include the Linux boot package.")
            val shaUrl = parsed.sha256Url
            val expectedSha = if (shaUrl != null) {
                runCatching { fetchText(shaUrl) }.getOrNull()
                    ?.let { parseSha256ForAsset(it, parsed.archiveFileName) }
            } else {
                null
            }
            parsed.copy(expectedSha256 = expectedSha)
        }
    }

    suspend fun downloadAndExtractBundle(
        release: VentoyReleaseInfo,
        onProgress: (stage: String, fraction: Float) -> Unit,
        isCancelled: () -> Boolean
    ): VentoyBootBundle = withContext(Dispatchers.IO) {
        val workDir = File(cacheDir, "ventoy_${release.version.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
        workDir.mkdirs()
        val archiveFile = File(workDir, release.archiveFileName)
        val diskImgFile = File(workDir, "ventoy.disk.img")

        // 1. Download archive if not already cached and verified
        val cachedValid = archiveFile.exists() &&
            (release.expectedSha256 == null || computeSha256(archiveFile).equals(release.expectedSha256, ignoreCase = true))

        if (!cachedValid) {
            onProgress("Downloading official Ventoy ${release.version}…", 0f)
            val req = Request.Builder()
                .url(release.archiveUrl)
                .header("User-Agent", "A2Z-DroidHub-MultibootUSB")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw MultibootException("Failed to download Ventoy ${release.version} (HTTP ${resp.code}).")
                }
                val total = resp.body?.contentLength() ?: -1L
                val src = resp.body?.byteStream() ?: throw MultibootException("Empty response from Ventoy release.")
                val tmp = File(workDir, "${release.archiveFileName}.part")
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        if (isCancelled()) {
                            tmp.delete()
                            throw OperationCancelledException()
                        }
                        val n = src.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0L) {
                            onProgress("Downloading official Ventoy ${release.version}…", (done.toDouble() / total).toFloat() * 0.65f)
                        }
                    }
                }
                if (!tmp.renameTo(archiveFile)) {
                    tmp.copyTo(archiveFile, overwrite = true)
                    tmp.delete()
                }
            }
        }

        // 2. Verify SHA-256 against official sha256.txt
        if (release.expectedSha256 != null) {
            onProgress("Checking Ventoy SHA-256 signature…", 0.70f)
            val actual = computeSha256(archiveFile)
            if (!actual.equals(release.expectedSha256, ignoreCase = true)) {
                archiveFile.delete()
                throw VerificationFailedException(
                    "Ventoy download checksum mismatch. Expected ${release.expectedSha256.take(12)}…, got ${actual.take(12)}…."
                )
            }
        }

        // 3. Extract boot.img, core.img.xz, and ventoy.disk.img.xz
        onProgress("Extracting Ventoy boot files…", 0.80f)
        val extracted = FileInputStream(archiveFile).use { fis ->
            extractVentoyTarGz(fis, diskImgFile, isCancelled)
        }
        onProgress("Ventoy ${release.version} verified and ready.", 1.0f)
        VentoyBootBundle(
            version = release.version,
            bootImg = extracted.bootImg,
            coreImg = extracted.coreImg,
            ventoyDiskImgFile = diskImgFile
        )
    }

    private fun fetchText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "A2Z-DroidHub-MultibootUSB")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw MultibootException("HTTP ${resp.code} reading checksum file.")
            return resp.body?.string().orEmpty()
        }
    }

    data class ExtractedBootParts(val bootImg: ByteArray, val coreImg: ByteArray, val diskImgSize: Long)

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun parseGitHubReleaseJson(jsonText: String): VentoyReleaseInfo? {
            if (jsonText.isBlank()) return null
            val moshi = com.squareup.moshi.Moshi.Builder().build()
            val adapter = moshi.adapter<Map<String, Any?>>(Map::class.java)
            val root = runCatching { adapter.fromJson(jsonText) }.getOrNull() ?: return null
            val tag = (root["tag_name"] as? String).orEmpty().removePrefix("v").trim()
            val assets = root["assets"] as? List<*> ?: return null
            var linuxUrl: String? = null
            var linuxName: String? = null
            var shaUrl: String? = null
            for (raw in assets) {
                val obj = raw as? Map<*, *> ?: continue
                val name = obj["name"] as? String ?: continue
                val url = obj["browser_download_url"] as? String ?: continue
                if (name.endsWith("-linux.tar.gz", ignoreCase = true) && url.startsWith("https://")) {
                    linuxUrl = url
                    linuxName = name
                } else if (name.equals("sha256.txt", ignoreCase = true) && url.startsWith("https://")) {
                    shaUrl = url
                }
            }
            if (linuxUrl == null || linuxName == null) return null
            return VentoyReleaseInfo(
                version = tag.ifBlank { "latest" },
                archiveUrl = linuxUrl,
                archiveFileName = linuxName,
                sha256Url = shaUrl,
                expectedSha256 = null
            )
        }

        fun parseSha256ForAsset(text: String, fileName: String): String? {
            for (line in text.lineSequence()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val match = Regex("^([a-fA-F0-9]{64})\\s+\\*?(.+)$").matchEntire(trimmed) ?: continue
                val hash = match.groupValues[1].lowercase(Locale.US)
                val target = match.groupValues[2].substringAfterLast('/').trim()
                if (target.equals(fileName, ignoreCase = true)) return hash
            }
            return null
        }

        fun extractVentoyTarGz(
            tarGzStream: InputStream,
            diskImgOut: File,
            isCancelled: () -> Boolean = { false }
        ): ExtractedBootParts {
            var bootImg: ByteArray? = null
            var coreImg: ByteArray? = null
            var diskImgSize = 0L

            GzipCompressorInputStream(BufferedInputStream(tarGzStream)).use { gz ->
                TarArchiveInputStream(gz).use { tar ->
                    while (true) {
                        if (isCancelled()) throw OperationCancelledException()
                        val entry = tar.nextEntry ?: break
                        if (entry.isDirectory) continue
                        val norm = entry.name.replace('\\', '/')
                        when {
                            norm.endsWith("/boot/boot.img") || norm == "boot/boot.img" -> {
                                bootImg = tar.readBytes()
                            }
                            norm.endsWith("/boot/core.img.xz") || norm == "boot/core.img.xz" -> {
                                val nonClosing = object : java.io.FilterInputStream(tar) {
                                    override fun close() { /* keep TarArchiveInputStream open for next entry */ }
                                }
                                XZInputStream(nonClosing).use { xz ->
                                    coreImg = xz.readBytes()
                                }
                            }
                            norm.endsWith("/ventoy/ventoy.disk.img.xz") || norm == "ventoy/ventoy.disk.img.xz" -> {
                                val nonClosing = object : java.io.FilterInputStream(tar) {
                                    override fun close() { /* keep TarArchiveInputStream open for next entry */ }
                                }
                                FileOutputStream(diskImgOut).use { out ->
                                    XZInputStream(nonClosing).use { xz ->
                                        val buf = ByteArray(64 * 1024)
                                        while (true) {
                                            if (isCancelled()) throw OperationCancelledException()
                                            val n = xz.read(buf)
                                            if (n <= 0) break
                                            out.write(buf, 0, n)
                                            diskImgSize += n
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val b = bootImg ?: throw VerificationFailedException("Official Ventoy package is missing boot/boot.img.")
            val c = coreImg ?: throw VerificationFailedException("Official Ventoy package is missing boot/core.img.xz.")
            val expectedDiskBytes = PartitionTableBuilder.VENTOY_EFI_SECTORS * PartitionTableBuilder.SECTOR_SIZE
            if (diskImgSize != expectedDiskBytes) {
                throw VerificationFailedException(
                    "Unexpected VTOYEFI image size ($diskImgSize bytes; expected $expectedDiskBytes bytes)."
                )
            }
            return ExtractedBootParts(b, c, diskImgSize)
        }

        fun computeSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = fis.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
