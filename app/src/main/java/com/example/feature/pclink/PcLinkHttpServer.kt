package com.example.feature.pclink

import android.content.Context
import android.media.MediaScannerConnection
import com.example.core.network.LanServerRegistry
import com.example.feature.transfer.TransferNetworkUtils
import fi.iki.elonen.NanoHTTPD
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.URLDecoder
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PcLinkHttpServer(
    private val context: Context?,
    port: Int,
    private val rootDir: File,
    private val rootLabel: String = "Internal Storage",
    private val pin4: String,
    private val requirePin: Boolean = true,
    @Volatile var readOnly: Boolean = false,
    private val onGetClipboard: () -> Pair<String, List<PcLinkClipboardItem>> = { "" to emptyList() },
    private val onSetClipboardFromPc: (String) -> Unit = {},
    private val onActivity: (kind: String, message: String) -> Unit = { _, _ -> }
) : NanoHTTPD("0.0.0.0", port) {

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri.orEmpty().ifBlank { "/" }
        val methodName = session.method?.name ?: "GET"
        val clientIp = session.remoteIpAddress

        if (uri == "/health" || uri == "/api/ping") {
            recordLanEvent(clientIp, methodName, uri, 200)
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json; charset=utf-8",
                LanServerRegistry.healthJsonResponse("PC Link", listeningPort)
            )
        }

        val response = run {
            if (requirePin) {
                val cookiePin = session.cookies.read("droidhub_pin")
                val queryPin = session.parameters["pin"]?.firstOrNull()?.trim()
                val headerPin = (session.headers["x-droidhub-pin"] ?: session.headers["X-DroidHub-Pin"])?.trim()

                if (uri == "/login" && session.method == Method.POST) {
                    val files = HashMap<String, String>()
                    runCatching { session.parseBody(files) }
                    val submittedPin = session.parameters["pin"]?.firstOrNull()?.trim().orEmpty()
                    return@run if (submittedPin == pin4) {
                        session.cookies.set("droidhub_pin", pin4, 1)
                        onActivity("auth", "PC browser unlocked session")
                        redirect("/")
                    } else {
                        newFixedLengthResponse(
                            Response.Status.UNAUTHORIZED,
                            "text/html; charset=utf-8",
                            PcLinkWebAssets.loginPage("Incorrect 4-digit PIN.")
                        )
                    }
                }

                if (cookiePin != pin4 && queryPin != pin4 && headerPin != pin4) {
                    return@run if (uri.startsWith("/api/")) {
                        newFixedLengthResponse(
                            Response.Status.UNAUTHORIZED,
                            "application/json; charset=utf-8",
                            """{"error":"PIN required"}"""
                        )
                    } else {
                        newFixedLengthResponse(
                            Response.Status.OK,
                            "text/html; charset=utf-8",
                            PcLinkWebAssets.loginPage()
                        )
                    }
                }
                if (queryPin == pin4 || headerPin == pin4) {
                    session.cookies.set("droidhub_pin", pin4, 1)
                }
            }

            when {
                uri == "/logout" && requirePin -> {
                    session.cookies.delete("droidhub_pin")
                    newFixedLengthResponse(
                        Response.Status.OK,
                        "text/html; charset=utf-8",
                        PcLinkWebAssets.loginPage("Signed out.")
                    )
                }
                uri == "/api/list" && session.method == Method.GET -> handleApiList(session)
                uri == "/api/clipboard" && session.method == Method.GET -> handleClipboardGet()
                uri == "/api/clipboard" && session.method == Method.POST -> handleClipboardPost(session)
                uri == "/download" && session.method == Method.GET -> handleDownload(session, asAttachment = true)
                uri == "/stream" && session.method == Method.GET -> handleStream(session)
                uri == "/zip" && session.method == Method.GET -> handleZip(session)
                uri == "/upload" && session.method == Method.POST -> guardWritable { handleUpload(session) }
                uri == "/mkdir" && session.method == Method.POST -> guardWritable { handleMkdir(session) }
                uri == "/rename" && session.method == Method.POST -> guardWritable { handleRename(session) }
                uri == "/move" && session.method == Method.POST -> guardWritable { handleMove(session) }
                uri == "/delete" && session.method == Method.POST -> guardWritable { handleDelete(session) }
                else -> newFixedLengthResponse(
                    Response.Status.OK,
                    "text/html; charset=utf-8",
                    PcLinkWebAssets.dashboardPage(rootLabel = rootLabel, requirePin = requirePin, readOnly = readOnly)
                )
            }
        }

        recordLanEvent(clientIp, methodName, uri, response.status?.requestStatus ?: 200)
        return response
    }

    private fun recordLanEvent(clientIp: String?, method: String, path: String, statusCode: Int) {
        runCatching {
            LanServerRegistry.recordIncomingRequest(
                serviceId = LanServerRegistry.SERVICE_PC_LINK,
                serviceLabel = "PC Link",
                clientIp = clientIp,
                method = method,
                path = path,
                statusCode = statusCode
            )
        }
    }

    private inline fun guardWritable(block: () -> Response): Response {
        if (!PcLinkLogic.isMutationAllowed(readOnly)) {
            return newFixedLengthResponse(
                Response.Status.FORBIDDEN,
                MIME_PLAINTEXT,
                "Read-only mode is enabled on the phone"
            )
        }
        return block()
    }

    private fun resolveTarget(rawRelPath: String?): File {
        val cleaned = rawRelPath.orEmpty().trim().trimStart('/')
        if (cleaned.isBlank()) return rootDir.canonicalFile
        return TransferNetworkUtils.resolveConfinedChildFile(rootDir, cleaned)
    }

    private fun relativePathOf(file: File): String {
        val base = rootDir.canonicalFile.path.trimEnd(File.separatorChar)
        val path = file.canonicalFile.path
        return if (path == base) "" else path.removePrefix(base).trimStart(File.separatorChar).replace('\\', '/')
    }

    private fun handleApiList(session: IHTTPSession): Response {
        val rel = session.parameters["path"]?.firstOrNull().orEmpty()
        val dir = resolveTarget(rel).let { if (it.exists() && it.isDirectory) it else rootDir.canonicalFile }
        val currentRel = relativePathOf(dir)
        val entries = (dir.listFiles()?.toList() ?: emptyList())
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.US) })

        val itemsJson = entries.joinToString(",") { f ->
            val childRel = relativePathOf(f)
            val kind = if (f.isDirectory) "dir" else PcLinkLogic.previewKindOf(f.name)
            buildString {
                append("{")
                append("\"name\":\"").append(PcLinkLogic.escapeJson(f.name)).append("\",")
                append("\"rel\":\"").append(PcLinkLogic.escapeJson(childRel)).append("\",")
                append("\"isDir\":").append(f.isDirectory).append(",")
                append("\"size\":").append(if (f.isDirectory) 0L else f.length()).append(",")
                append("\"mtime\":").append(f.lastModified()).append(",")
                append("\"kind\":\"").append(kind).append("\"")
                append("}")
            }
        }
        val json = """{"path":"${PcLinkLogic.escapeJson(currentRel)}","rootLabel":"${PcLinkLogic.escapeJson(rootLabel)}","readOnly":$readOnly,"items":[$itemsJson]}"""
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", json)
    }

    private fun handleClipboardGet(): Response {
        val (current, history) = onGetClipboard()
        val histJson = history.joinToString(",") { item ->
            """{"id":${item.id},"ts":${item.timestampMs},"source":"${PcLinkLogic.escapeJson(item.source)}","text":"${PcLinkLogic.escapeJson(item.text)}"}"""
        }
        val json = """{"current":"${PcLinkLogic.escapeJson(current)}","history":[$histJson]}"""
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", json)
    }

    private fun handleClipboardPost(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val text = session.parameters["text"]?.firstOrNull().orEmpty().trim()
        if (text.isBlank()) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Empty clipboard text")
        }
        onSetClipboardFromPc(text.take(20_000))
        onActivity("clipboard", "Received clipboard text from PC")
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", """{"ok":true}""")
    }

    private fun handleDownload(session: IHTTPSession, asAttachment: Boolean): Response {
        val file = resolveTarget(session.parameters["path"]?.firstOrNull())
        if (!file.exists() || !file.isFile) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File not found")
        }
        val mime = PcLinkLogic.mimeTypeOf(file.name)
        onActivity("download", "Downloaded ${file.name}")
        return newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(file), file.length()).apply {
            if (asAttachment) {
                addHeader("Content-Disposition", "attachment; filename=\"${file.name.replace("\"", "_")}\"")
            }
            addHeader("Accept-Ranges", "bytes")
        }
    }

    private fun handleStream(session: IHTTPSession): Response {
        val file = resolveTarget(session.parameters["path"]?.firstOrNull())
        if (!file.exists() || !file.isFile) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File not found")
        }
        val totalLen = file.length()
        val mime = PcLinkLogic.mimeTypeOf(file.name)
        val kind = PcLinkLogic.previewKindOf(file.name)

        if (kind == "text" && totalLen > PcLinkLogic.MAX_TEXT_PREVIEW_BYTES) {
            val bytes = ByteArray(PcLinkLogic.MAX_TEXT_PREVIEW_BYTES.toInt())
            FileInputStream(file).use { it.read(bytes) }
            onActivity("preview", "Previewed ${file.name}")
            return newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", String(bytes, Charsets.UTF_8))
        }

        val rangeHeader = session.headers["range"] ?: session.headers["Range"]
        val byteRange = PcLinkLogic.parseHttpRange(rangeHeader, totalLen)
        if (byteRange != null) {
            val start = byteRange.first
            val end = byteRange.last
            val contentLength = end - start + 1L
            val fis = FileInputStream(file)
            if (start > 0L) fis.skip(start)
            val bounded = object : FilterInputStream(fis) {
                private var remaining = contentLength
                override fun read(): Int {
                    if (remaining <= 0L) return -1
                    val b = super.read()
                    if (b >= 0) remaining--
                    return b
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (remaining <= 0L) return -1
                    val toRead = minOf(len.toLong(), remaining).toInt()
                    val r = super.read(b, off, toRead)
                    if (r > 0) remaining -= r.toLong()
                    return r
                }
            }
            return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mime, bounded, contentLength).apply {
                addHeader("Content-Range", "bytes $start-$end/$totalLen")
                addHeader("Accept-Ranges", "bytes")
            }
        }

        onActivity("preview", "Streamed ${file.name}")
        return newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(file), totalLen).apply {
            addHeader("Accept-Ranges", "bytes")
        }
    }

    private fun handleZip(session: IHTTPSession): Response {
        val target = resolveTarget(session.parameters["path"]?.firstOrNull())
        if (!target.exists() || !target.isDirectory) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Folder not found")
        }
        val zipName = PcLinkLogic.sanitizeName(
            if (target.canonicalPath == rootDir.canonicalPath) rootLabel else target.name,
            "folder"
        ) + ".zip"
        onActivity("zip", "Zipped folder ${target.name}")

        val pis = PipedInputStream(64 * 1024)
        val pos = PipedOutputStream(pis)
        Thread({
            var fileCount = 0
            var totalBytes = 0L
            runCatching {
                ZipOutputStream(pos).use { zos ->
                    val base = target.canonicalFile.path.trimEnd(File.separatorChar)
                    target.walkTopDown()
                        .onEnter { dir -> dir == target || !dir.name.startsWith(".") }
                        .filter { it.isFile && !it.name.startsWith(".") }
                        .forEach { file ->
                            if (fileCount >= PcLinkLogic.MAX_ZIP_FILES) return@forEach
                            if (totalBytes + file.length() > PcLinkLogic.MAX_ZIP_BYTES) return@forEach
                            val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return@forEach
                            if (!canonical.startsWith(base)) return@forEach
                            val entryName = canonical.removePrefix(base).trimStart(File.separatorChar).replace('\\', '/')
                            if (entryName.isBlank()) return@forEach
                            zos.putNextEntry(ZipEntry(entryName))
                            BufferedInputStream(FileInputStream(file)).use { it.copyTo(zos, 32 * 1024) }
                            zos.closeEntry()
                            fileCount++
                            totalBytes += file.length()
                        }
                    zos.finish()
                }
            }.onFailure {
                runCatching { pos.close() }
            }
        }, "pclink-zip-${zipName}").apply { isDaemon = true }.start()

        return newChunkedResponse(Response.Status.OK, "application/zip", pis).apply {
            addHeader("Content-Disposition", "attachment; filename=\"$zipName\"")
        }
    }

    private fun handleUpload(session: IHTTPSession): Response {
        val queryMap = parseQueryParams(session.queryParameterString)
        val targetDir = resolveTarget(queryMap["path"]).let { if (it.exists() && it.isDirectory) it else rootDir.canonicalFile }
        val files = HashMap<String, String>()
        if (!runCatching { session.parseBody(files); true }.getOrDefault(false)) {
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Upload parse failed")
        }
        val tempFile = files["file"]?.let { File(it) }
            ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing file")
        val rawName = queryMap["name"]?.takeIf { it.isNotBlank() }
            ?: session.parameters["file"]?.firstOrNull().orEmpty()
                .ifBlank { "upload_${System.currentTimeMillis()}" }
        val safeName = PcLinkLogic.sanitizeName(rawName, "upload_${System.currentTimeMillis()}")
        val dest = TransferNetworkUtils.makeUniqueFile(targetDir, safeName)
        val copied = runCatching {
            tempFile.copyTo(dest, overwrite = true)
            context?.let { ctx ->
                MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), null, null)
            }
            onActivity("upload", "Uploaded ${dest.name}")
            true
        }.getOrDefault(false)
        runCatching { tempFile.delete() }
        return if (copied) {
            newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", """{"ok":true,"name":"${PcLinkLogic.escapeJson(dest.name)}"}""")
        } else {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Could not save uploaded file")
        }
    }

    private fun handleMkdir(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val parentDir = resolveTarget(session.parameters["parent"]?.firstOrNull()).let {
            if (it.exists() && it.isDirectory) it else rootDir.canonicalFile
        }
        val name = PcLinkLogic.sanitizeName(session.parameters["name"]?.firstOrNull().orEmpty(), "")
        if (name.isBlank()) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid folder name")
        }
        val created = TransferNetworkUtils.resolveConfinedChildFile(parentDir, name)
        return if (created.exists() || created.mkdirs()) {
            onActivity("mkdir", "Created folder ${created.name}")
            newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK")
        } else {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Could not create folder")
        }
    }

    private fun handleRename(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val source = resolveTarget(session.parameters["path"]?.firstOrNull())
        if (!source.exists() || source.canonicalPath == rootDir.canonicalPath) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Item not found")
        }
        val newName = PcLinkLogic.sanitizeName(session.parameters["name"]?.firstOrNull().orEmpty(), "")
        if (newName.isBlank()) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid name")
        }
        val parent = source.parentFile ?: rootDir.canonicalFile
        val dest = TransferNetworkUtils.resolveConfinedChildFile(parent, newName)
        if (dest.exists()) {
            return newFixedLengthResponse(Response.Status.CONFLICT, MIME_PLAINTEXT, "Name already exists")
        }
        return if (source.renameTo(dest)) {
            onActivity("rename", "Renamed ${source.name} to ${dest.name}")
            newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK")
        } else {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Rename failed")
        }
    }

    private fun handleMove(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val source = resolveTarget(session.parameters["path"]?.firstOrNull())
        if (!source.exists() || source.canonicalPath == rootDir.canonicalPath) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Item not found")
        }
        val destDir = resolveTarget(session.parameters["dest"]?.firstOrNull())
        if (!destDir.exists() || !destDir.isDirectory) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Destination folder not found")
        }
        if (source.isDirectory && destDir.canonicalPath.startsWith(source.canonicalPath)) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Cannot move folder into itself")
        }
        val dest = TransferNetworkUtils.resolveConfinedChildFile(destDir, source.name)
        if (dest.exists()) {
            return newFixedLengthResponse(Response.Status.CONFLICT, MIME_PLAINTEXT, "Item already exists in destination")
        }
        return if (source.renameTo(dest)) {
            onActivity("move", "Moved ${source.name}")
            newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK")
        } else {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Move failed")
        }
    }

    private fun handleDelete(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val target = resolveTarget(session.parameters["path"]?.firstOrNull())
        if (!target.exists() || target.canonicalPath == rootDir.canonicalPath) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Item not found")
        }
        val deleted = if (target.isDirectory) target.deleteRecursively() else target.delete()
        return if (deleted) {
            onActivity("delete", "Deleted ${target.name}")
            newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK")
        } else {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Delete failed")
        }
    }

    private fun redirect(location: String): Response =
        newFixedLengthResponse(Response.Status.REDIRECT, MIME_PLAINTEXT, "").apply {
            addHeader("Location", location)
        }

    private fun parseQueryParams(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrNull() ?: return@mapNotNull null
            val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
            k to v
        }.toMap()
    }
}
