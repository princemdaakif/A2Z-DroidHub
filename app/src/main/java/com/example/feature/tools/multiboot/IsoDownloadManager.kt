package com.example.feature.tools.multiboot

import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Resumable HTTP `Range` ISO downloader with strict SHA-256 verification and free-space checks.
 * Downloads to app-private cache/files folder first (never overwrites user phone storage),
 * verifies SHA-256, and then streams cleanly to the USB drive.
 */
class IsoDownloadManager(
    private val httpClient: OkHttpClient,
    private val downloadDir: File
) {
    init {
        downloadDir.mkdirs()
    }

    fun targetFileFor(fileName: String): File = File(downloadDir, ExFatVolume.sanitizeFileName(fileName))
    fun partFileFor(fileName: String): File = File(downloadDir, "${ExFatVolume.sanitizeFileName(fileName)}.part")

    fun availablePhoneBytes(): Long = runCatching {
        downloadDir.mkdirs()
        StatFs(downloadDir.absolutePath).availableBytes
    }.getOrDefault(0L)

    suspend fun downloadWithResume(
        release: OfficialIsoRelease,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        isCancelled: () -> Boolean
    ): File = withContext(Dispatchers.IO) {
        val target = targetFileFor(release.fileName)
        val part = partFileFor(release.fileName)

        // Reuse existing completed & verified file
        if (target.exists() && verifySha256(target, release.sha256)) {
            onProgress(target.length(), target.length())
            return@withContext target
        }

        val existingBytes = if (part.exists()) part.length() else 0L
        val neededExtra = if (release.sizeBytes > 0L) (release.sizeBytes - existingBytes).coerceAtLeast(0L) else 0L
        val freeBytes = availablePhoneBytes()
        if (neededExtra > 0L && freeBytes < neededExtra + 64L * 1024 * 1024) {
            throw LowSpaceException(
                requiredBytes = neededExtra + 64L * 1024 * 1024,
                availableBytes = freeBytes,
                message = "Not enough phone space to download ${release.fileName}. Free ${formatBinarySize(neededExtra + 64L * 1024 * 1024)} first."
            )
        }

        val reqBuilder = Request.Builder()
            .url(release.downloadUrl)
            .header("User-Agent", "A2Z-DroidHub-MultibootUSB")
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) {
                if (resp.code == 416 && part.exists()) {
                    // Range past EOF: check if already complete
                    if (verifySha256(part, release.sha256)) {
                        part.renameTo(target)
                        return@withContext target
                    }
                    part.delete()
                }
                throw IOException("Server returned HTTP ${resp.code} while downloading ${release.fileName}.")
            }

            val body = resp.body ?: throw IOException("Empty download stream.")
            val appendMode = resp.code == 206 && existingBytes > 0L
            var downloaded = if (appendMode) existingBytes else 0L
            val total = when {
                appendMode -> {
                    val contentRange = resp.header("Content-Range")
                    parseTotalFromContentRange(contentRange) ?: (downloaded + body.contentLength().coerceAtLeast(0L))
                }
                body.contentLength() > 0L -> body.contentLength()
                else -> release.sizeBytes
            }

            if (total > 0L && freeBytes < (total - downloaded).coerceAtLeast(0L) + 32L * 1024 * 1024) {
                throw LowSpaceException(
                    requiredBytes = total - downloaded,
                    availableBytes = freeBytes,
                    message = "Not enough phone space to finish downloading ${release.fileName}."
                )
            }

            FileOutputStream(part, appendMode).use { out ->
                body.byteStream().use { src ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        if (isCancelled()) {
                            out.flush()
                            throw OperationCancelledException("Paused.")
                        }
                        val n = src.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        onProgress(downloaded, total)
                    }
                    out.flush()
                }
            }
        }

        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        target
    }

    suspend fun verifySha256(file: File, expectedSha256: String): Boolean = withContext(Dispatchers.IO) {
        if (expectedSha256.isBlank() || !file.exists()) return@withContext false
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        val actual = md.digest().joinToString("") { "%02x".format(it) }
        actual.equals(expectedSha256.trim(), ignoreCase = true)
    }

    fun deleteCachedIso(fileName: String) {
        runCatching { targetFileFor(fileName).delete() }
        runCatching { partFileFor(fileName).delete() }
    }

    companion object {
        fun parseTotalFromContentRange(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val slash = header.substringAfter('/', "")
            return slash.trim().toLongOrNull()
        }
    }
}
