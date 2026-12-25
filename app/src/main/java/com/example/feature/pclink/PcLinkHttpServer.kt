package com.example.feature.pclink

import android.content.Context
import android.media.MediaScannerConnection
import com.example.core.logging.LocalStructuredLogger
import com.example.core.logging.LogLevel
import com.example.core.network.LanServerRegistry
import com.example.core.perf.PerformanceMonitor
import com.example.core.security.GzipResponseHelper
import com.example.core.security.SafePathResolver
import com.example.core.security.SecurityPinHasher
import com.example.core.security.WebAccessRole
import com.example.core.security.WebServerRateLimiter
import com.example.core.security.WebSessionManager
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

    private val rateLimiter = WebServerRateLimiter(
        maxRequestsPerMinute = 240,
        maxFailedAuthAttempts = 5,
        authLockoutMs = 60_000L
    )

    override fun useGzipWhenAccepted(r: Response): Boolean {
        val mime = r.mimeType.orEmpty()
        return GzipResponseHelper.shouldCompressMime(mime, 1024)
    }

    override fun serve(session: IHTTPSession): Response {
        val startedNs = System.nanoTime()
        val reqId = LocalStructuredLogger.nextRequestId("pc")
        val uri = session.uri.orEmpty().ifBlank { "/" }
        val methodName = session.method?.name ?: "GET"
        val clientIp = session.remoteIpAddress.orEmpty().ifBlank { "unknown" }

        context?.let { WebSessionManager.init(it) }

        if (uri == "/health" || uri == "/api/ping") {
            recordLanEvent(clientIp, methodName, uri, 200, reqId, startedNs)
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json; charset=utf-8",
                LanServerRegistry.healthJsonResponse("PC Link", listeningPort)
            )
        }

        val rateDecision = rateLimiter.checkRequestAllowed(clientIp)
        if (!rateDecision.allowed) {
            val resp = newFixedLengthResponse(
                Response.Status.TOO_MANY_REQUESTS,
                "application/json; charset=utf-8",
                """{"error":"${PcLinkLogic.escapeJson(rateDecision.reason)}"}"""
            ).apply {
                addHeader("Retry-After", rateDecision.retryAfterSeconds.toString())
            }
            recordLanEvent(clientIp, methodName, uri, 429, reqId, startedNs)
            return resp
        }

        val response = run {
            var activeRole = if (readOnly) WebAccessRole.READ_ONLY else WebAccessRole.READ_WRITE

            if (requirePin) {
                val cookieSession = WebSessionManager.validate(session.cookies.read(SESSION_COOKIE_NAME))
                val queryPin = session.parameters["pin"]?.firstOrNull()?.trim()
                val headerPin = (session.headers["x-droidhub-pin"] ?: session.headers["X-DroidHub-Pin"])?.trim()
                val requestedRoleParam = (session.parameters["role"]?.firstOrNull()
                    ?: session.headers["x-droidhub-role"]
                    ?: session.headers["X-DroidHub-Role"]).orEmpty().trim().uppercase(Locale.US)
                val requestedRole = if (readOnly || requestedRoleParam == "RO" || requestedRoleParam == "READ_ONLY") {
                    WebAccessRole.READ_ONLY
                } else {
                    WebAccessRole.READ_WRITE
                }

                if (uri == "/login" && session.method == Method.POST) {
                    val authAllowed = rateLimiter.checkAuthAllowed(clientIp)
                    if (!authAllowed.allowed) {
                        return@run newFixedLengthResponse(
                            Response.Status.TOO_MANY_REQUESTS,
                            "text/html; charset=utf-8",
                            PcLinkWebAssets.loginPage(authAllowed.reason)
                        ).apply { addHeader("Retry-After", authAllowed.retryAfterSeconds.toString()) }
                    }
                    val files = HashMap<String, String>()
                    runCatching { session.parseBody(files) }
                    val submittedPin = session.parameters["pin"]?.firstOrNull()?.trim().orEmpty()
                    val pinOk = SecurityPinHasher.constantTimeStringEquals(submittedPin, pin4)
                    rateLimiter.recordAuthResult(clientIp, pinOk)
                    return@run if (pinOk) {
                        val rec = WebSessionManager.createSession(requestedRole, clientIp)
                        onActivity("auth", "PC browser unlocked session (${rec.role.label})")
                        redirect("/").apply {
                            addHeader("Set-Cookie", WebSessionManager.buildSessionCookieHeader(SESSION_COOKIE_NAME, rec.token))
                        }
                    } else {
                        newFixedLengthResponse(
                            Response.Status.UNAUTHORIZED,
                            "text/html; charset=utf-8",
                            PcLinkWebAssets.loginPage("Incorrect 4-digit PIN.")
                        )
                    }
                }

                val pinMatch = when {
                    cookieSession != null -> {
                        activeRole = if (readOnly) WebAccessRole.READ_ONLY else cookieSession.role
                        true
                    }
                    !queryPin.isNullOrEmpty() -> {
                        val ok = SecurityPinHasher.constantTimeStringEquals(queryPin, pin4)
                        rateLimiter.recordAuthResult(clientIp, ok)
                        ok
                    }
                    !headerPin.isNullOrEmpty() -> {
                        val ok = SecurityPinHasher.constantTimeStringEquals(headerPin, pin4)
                        rateLimiter.recordAuthResult(clientIp, ok)
                        ok
                    }
                    else -> false
                }

                if (!pinMatch) {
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

                var issuedHeader: String? = null
                if (cookieSession == null && (!queryPin.isNullOrEmpty() || !headerPin.isNullOrEmpty())) {
                    val rec = WebSessionManager.createSession(requestedRole, clientIp)
                    activeRole = rec.role
                    issuedHeader = WebSessionManager.buildSessionCookieHeader(SESSION_COOKIE_NAME, rec.token)
                }

                val routed = routeAuthorizedRequest(session, uri, activeRole)
                if (issuedHeader != null) {
                    routed.addHeader("Set-Cookie", issuedHeader)
                }
                return@run routed
            }

            routeAuthorizedRequest(session, uri, activeRole)
        }

        recordLanEvent(clientIp, methodName, uri, response.status?.requestStatus ?: 200, reqId, startedNs)
        return response
    }

    private fun routeAuthorizedRequest(
        session: IHTTPSession,
        uri: String,
        activeRole: WebAccessRole
    ): Response = when {
        uri == "/logout" && requirePin -> {
            WebSessionManager.revoke(session.cookies.read(SESSION_COOKIE_NAME))
            session.cookies.delete(SESSION_COOKIE_NAME)
            newFixedLengthResponse(
                Response.Status.OK,
                "text/html; charset=utf-8",
                PcLinkWebAssets.loginPage("Signed out.")
            ).apply {
                addHeader("Set-Cookie", WebSessionManager.buildClearCookieHeader(SESSION_COOKIE_NAME))
            }
        }
        uri == "/api/list" && session.method == Method.GET -> handleApiList(session, activeRole)
        uri == "/api/clipboard" && session.method == Method.GET -> handleClipboardGet()
        uri == "/api/clipboard" && session.method == Method.POST -> guardWritable(activeRole) { handleClipboardPost(session) }
        uri == "/download" && session.method == Method.GET -> handleDownload(session, asAttachment = true)
        uri == "/stream" && session.method == Method.GET -> handleStream(session)
        uri == "/zip" && session.method == Method.GET -> handleZip(session)
        uri == "/upload" && session.method == Method.POST -> guardWritable(activeRole) { handleUpload(session) }
        uri == "/mkdir" && session.method == Method.POST -> guardWritable(activeRole) { handleMkdir(session) }
        uri == "/rename" && session.method == Method.POST -> guardWritable(activeRole) { handleRename(session) }
        uri == "/move" && session.method == Method.POST -> guardWritable(activeRole) { handleMove(session) }
        uri == "/delete" && session.method == Method.POST -> guardWritable(activeRole) { handleDelete(session) }
        else -> newFixedLengthResponse(
            Response.Status.OK,
            "text/html; charset=utf-8",
            PcLinkWebAssets.dashboardPage(
                rootLabel = rootLabel,
                requirePin = requirePin,
                readOnly = readOnly || activeRole == WebAccessRole.READ_ONLY
            )
        )
    }

    private fun recordLanEvent(
        clientIp: String?,
        method: String,
        path: String,
        statusCode: Int,
        reqId: String,
        startedNs: Long
    ) {
        val durationMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
        PerformanceMonitor.recordHttpLatency(durationMs)
        LocalStructuredLogger.record(
            level = if (statusCode >= 500) LogLevel.ERROR else if (statusCode == 429 || statusCode == 401) LogLevel.WARN else LogLevel.INFO,
            tag = "PcLinkHttp",
            message = "$method $path -> $statusCode (${durationMs}ms)",
            reqId = reqId
        )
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

    private inline fun guardWritable(activeRole: WebAccessRole, block: () -> Response): Response {
        if (!PcLinkLogic.isMutationAllowed(readOnly) || activeRole == WebAccessRole.READ_ONLY) {
            return newFixedLengthResponse(
                Response.Status.FORBIDDEN,
                MIME_PLAINTEXT,
                "Read-only mode is enabled"
            )
        }
        return block()
    }

    private fun resolveTarget(rawRelPath: String?): File? {
        val cleaned = rawRelPath.orEmpty().trim().trimStart('/')
        if (cleaned.isBlank()) return rootDir.canonicalFile
        return SafePathResolver.resolveConfinedChildFile(rootDir, cleaned)
    }

    private fun relativePathOf(file: File): String {
        val base = rootDir.canonicalFile.path.trimEnd(File.separatorChar)
        val path = file.canonicalFile.path
        return if (path == base) "" else path.removePrefix(base).trimStart(File.separatorChar).replace('\\', '/')
    }

    private fun handleApiList(session: IHTTPSession, activeRole: WebAccessRole): Response {
        val rel = session.parameters["path"]?.firstOrNull().orEmpty()
        val resolved = resolveTarget(rel)
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, "application/json; charset=utf-8", """{"error":"Invalid path"}""")
        val dir = if (resolved.exists() && resolved.isDirectory) resolved else rootDir.canonicalFile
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
        val effectiveRo = readOnly || activeRole == WebAccessRole.READ_ONLY
        val json = """{"path":"${PcLinkLogic.escapeJson(currentRel)}","rootLabel":"${PcLinkLogic.escapeJson(rootLabel)}","readOnly":$effectiveRo,"role":"${activeRole.name}","items":[$itemsJson]}"""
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
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid path")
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
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid path")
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
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid path")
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
        val resolvedDir = resolveTarget(queryMap["path"])
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid path")
        val targetDir = if (resolvedDir.exists() && resolvedDir.isDirectory) resolvedDir else rootDir.canonicalFile
        val files = HashMap<String, String>()
        if (!runCatching { session.parseBody(files); true }.getOrDefault(false)) {
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Upload parse failed")
        }
        val tempFile = files["file"]?.let { File(it) }
            ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing file")
        val rawName = queryMap["name"]?.takeIf { it.isNotBlank() }
            ?: session.parameters["file"]?.firstOrNull().orEmpty()
                .ifBlank { "upload_${System.currentTimeMillis()}" }
        val safeName = SafePathResolver.sanitizeSingleFileName(rawName, "upload_${System.currentTimeMillis()}")
        val candidate = TransferNetworkUtils.makeUniqueFile(targetDir, safeName)
        val dest = SafePathResolver.resolveConfinedChildFile(targetDir, candidate.name)
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid destination")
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
        val resolvedParent = resolveTarget(session.parameters["parent"]?.firstOrNull())
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid parent path")
        val parentDir = if (resolvedParent.exists() && resolvedParent.isDirectory) resolvedParent else rootDir.canonicalFile
        val name = SafePathResolver.sanitizeSingleFileName(session.parameters["name"]?.firstOrNull().orEmpty(), "")
        if (name.isBlank()) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid folder name")
        }
        val created = SafePathResolver.resolveConfinedChildFile(parentDir, name)
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid folder path")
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
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid path")
        if (!source.exists() || source.canonicalPath == rootDir.canonicalPath) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Item not found")
        }
        val newName = SafePathResolver.sanitizeSingleFileName(session.parameters["name"]?.firstOrNull().orEmpty(), "")
        if (newName.isBlank()) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid name")
        }
        val parent = source.parentFile ?: rootDir.canonicalFile
        val dest = SafePathResolver.resolveConfinedChildFile(parent, newName)
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid target name")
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
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid source path")
        if (!source.exists() || source.canonicalPath == rootDir.canonicalPath) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Item not found")
        }
        val destDir = resolveTarget(session.parameters["dest"]?.firstOrNull())
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid destination path")
        if (!destDir.exists() || !destDir.isDirectory) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Destination folder not found")
        }
        if (source.isDirectory && destDir.canonicalPath.startsWith(source.canonicalPath)) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Cannot move folder into itself")
        }
        val dest = SafePathResolver.resolveConfinedChildFile(destDir, source.name)
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid destination")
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
            ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Invalid path")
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

    companion object {
        private const val SESSION_COOKIE_NAME = "droidhub_session"
    }
}
