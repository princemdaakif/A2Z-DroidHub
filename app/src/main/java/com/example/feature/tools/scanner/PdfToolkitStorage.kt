package com.example.feature.tools.scanner

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipException

/**
 * Offline streaming I/O, 100 MB limit enforcement, MediaStore saving to Documents/DroidHub
 * (no MANAGE_EXTERNAL_STORAGE), SAF "Save as" export, and guaranteed temp-file cleanup.
 */
object PdfToolkitStorage {

    const val MAX_FILE_BYTES: Long = 100L * 1024L * 1024L // 100 MB
    private const val STREAM_BUFFER_BYTES = 64 * 1024
    private const val TEMP_DIR_NAME = "pdf_toolkit_work"

    fun tempWorkDir(context: Context): File =
        File(context.cacheDir, TEMP_DIR_NAME).apply { mkdirs() }

    fun createTempFile(context: Context, prefix: String, suffix: String): File =
        File.createTempFile(prefix, suffix, tempWorkDir(context))

    fun cleanupTempFiles(vararg files: File?) {
        files.forEach { file ->
            if (file != null && file.exists()) {
                runCatching { file.delete() }
            }
        }
    }

    fun cleanupTempList(files: Collection<File>) {
        files.forEach { file ->
            if (file.exists()) runCatching { file.delete() }
        }
    }

    fun sweepOldTempFiles(context: Context, maxAgeMs: Long = 30L * 60L * 1000L) {
        val dir = File(context.cacheDir, TEMP_DIR_NAME)
        if (!dir.exists()) return
        val cutoff = System.currentTimeMillis() - maxAgeMs
        dir.listFiles()?.forEach { f ->
            if (f.lastModified() < cutoff) runCatching { f.delete() }
        }
    }

    fun queryDisplayName(context: Context, uri: Uri, fallback: String = "document"): String {
        if (uri.scheme == "file") {
            return File(uri.path.orEmpty()).name.ifBlank { fallback }
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: fallback
    }

    fun queryFileSize(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            return File(uri.path.orEmpty()).length()
        }
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
            }
        }.getOrNull() ?: -1L
        if (queried >= 0L) return queried
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }.getOrDefault(0L).coerceAtLeast(0L)
    }

    /**
     * Streams a content/file URI to a temporary file inside cacheDir/pdf_toolkit_work while enforcing
     * the 100 MB safety ceiling, empty-file rejection, and cooperative coroutine cancellation.
     */
    suspend fun copyUriToTempStreaming(
        context: Context,
        uri: Uri,
        prefix: String = "in_",
        suffix: String = ".tmp",
        maxBytes: Long = MAX_FILE_BYTES,
        onProgress: ((Long, Long) -> Unit)? = null
    ): File {
        val reportedSize = queryFileSize(context, uri)
        if (reportedSize > maxBytes) {
            throw PdfToolkitException(PdfToolkitError.FileTooLarge(reportedSize, maxBytes))
        }
        val dest = createTempFile(context, prefix, suffix)
        var total = 0L
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw PdfToolkitException(PdfToolkitError.CorruptedFile("Could not open the selected file."))
            input.use { ins ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = ins.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) {
                            throw PdfToolkitException(PdfToolkitError.FileTooLarge(total, maxBytes))
                        }
                        out.write(buf, 0, read)
                        onProgress?.invoke(total, reportedSize.coerceAtLeast(total))
                    }
                    out.flush()
                }
            }
            if (total == 0L || dest.length() == 0L) {
                cleanupTempFiles(dest)
                throw PdfToolkitException(PdfToolkitError.EmptyFile())
            }
            return dest
        } catch (ce: CancellationException) {
            cleanupTempFiles(dest)
            throw ce
        } catch (e: PdfToolkitException) {
            cleanupTempFiles(dest)
            throw e
        } catch (t: Throwable) {
            cleanupTempFiles(dest)
            throw PdfToolkitException(classifyError(t), t)
        }
    }

    /**
     * Saves a completed output file to Documents/DroidHub using scoped MediaStore on API 29+
     * (no MANAGE_EXTERNAL_STORAGE) and app-scoped Documents + FileProvider on API 28.
     */
    fun saveFileToDroidHubDocuments(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String
    ): Uri {
        val safeName = sanitizeFilename(displayName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/DroidHub")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Files.getContentUri("external")
            val uri = context.contentResolver.insert(collection, values)
            if (uri != null) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { ins -> ins.copyTo(out, STREAM_BUFFER_BYTES) }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                    return uri
                } catch (_: Throwable) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
            }
        }
        val docsDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "DroidHub").apply { mkdirs() }
        val target = uniqueFile(docsDir, safeName)
        sourceFile.inputStream().use { ins ->
            FileOutputStream(target).use { out -> ins.copyTo(out, STREAM_BUFFER_BYTES) }
        }
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }.getOrElse { Uri.fromFile(target) }
    }

    /**
     * Copies a saved result URI to a user-picked SAF destination ("Save as").
     */
    suspend fun copyUriToDestinationUri(context: Context, sourceUri: Uri, targetUri: Uri): Long {
        var total = 0L
        val ins = context.contentResolver.openInputStream(sourceUri)
            ?: throw PdfToolkitException(PdfToolkitError.CorruptedFile("Could not read saved output file."))
        val out = context.contentResolver.openOutputStream(targetUri, "wt")
            ?: throw PdfToolkitException(PdfToolkitError.Unknown("Could not write to chosen destination."))
        ins.use { input ->
            out.use { output ->
                val buf = ByteArray(STREAM_BUFFER_BYTES)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                    total += n
                }
                output.flush()
            }
        }
        return total
    }

    fun classifyError(t: Throwable): PdfToolkitError {
        if (t is PdfToolkitException) return t.error
        if (t is CancellationException) return PdfToolkitError.Cancelled()
        val msg = t.message.orEmpty()
        val lower = msg.lowercase()
        return when {
            t is InvalidPasswordException || lower.contains("password") || lower.contains("decrypt") || lower.contains("encrypted") ->
                PdfToolkitError.EncryptedPdf(
                    if (lower.contains("incorrect") || lower.contains("cannot decrypt")) {
                        "Incorrect password or encrypted PDF. Enter the right password or unlock it first."
                    } else {
                        "This PDF is password-protected. Unlock it first using Unlock PDF."
                    }
                )
            t is ZipException || t is EOFException || lower.contains("header doesn't contain versioninfo") ||
                lower.contains("missing root object") || lower.contains("not a valid") ||
                lower.contains("corrupt") || lower.contains("cannot parse") || lower.contains("invalid header") ->
                PdfToolkitError.CorruptedFile("The selected file is damaged or not in the expected format.")
            t is OutOfMemoryError ->
                PdfToolkitError.Unknown("Not enough memory on device to process this page. Try a lower DPI or smaller file.")
            t is SecurityException ->
                PdfToolkitError.Unknown("Permission to read this file expired. Please pick the file again.")
            t is IOException ->
                PdfToolkitError.CorruptedFile(msg.ifBlank { "Unable to read or write the file." })
            else ->
                PdfToolkitError.Unknown(msg.ifBlank { "Unexpected error while processing file." })
        }
    }

    fun sanitizeFilename(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").trim()
        return cleaned.ifBlank { "DroidHub_${System.currentTimeMillis()}.pdf" }
    }

    private fun uniqueFile(dir: File, name: String): File {
        val candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            val next = File(dir, "${base}_$i$ext")
            if (!next.exists()) return next
            i++
        }
    }
}
