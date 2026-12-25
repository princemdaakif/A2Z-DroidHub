package com.example.feature.transfer

import android.content.Context
import android.webkit.MimeTypeMap
import com.example.core.logging.LocalStructuredLogger
import com.example.core.logging.LogLevel
import com.example.core.network.LanServerRegistry
import com.example.core.perf.PerformanceMonitor
import com.example.core.security.GzipResponseHelper
import com.example.core.security.WebServerRateLimiter
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class HttpRequestContext(
    val method: String,
    val rawTarget: String,
    val path: String,
    val queryParams: Map<String, String>,
    val headers: Map<String, String>,
    val clientIp: String
)

data class MultipartUploadResult(
    val fields: Map<String, String>,
    val tempFile: File?,
    val originalFileName: String?,
    val contentType: String?,
    val bytesWritten: Long
)

sealed interface LocalHttpResponse {
    val statusCode: Int
    val statusText: String
    val extraHeaders: Map<String, String>

    data class Text(
        override val statusCode: Int = 200,
        override val statusText: String = "OK",
        val contentType: String = "text/html; charset=utf-8",
        val body: String,
        override val extraHeaders: Map<String, String> = emptyMap()
    ) : LocalHttpResponse

    data class Empty(
        override val statusCode: Int = 204,
        override val statusText: String = "No Content",
        override val extraHeaders: Map<String, String> = emptyMap()
    ) : LocalHttpResponse

    data class FileStream(
        val file: File,
        val downloadName: String = file.name,
        val mimeType: String? = null,
        val asAttachment: Boolean = true,
        override val extraHeaders: Map<String, String> = emptyMap(),
        val onTransferCompleted: (() -> Unit)? = null
    ) : LocalHttpResponse {
        override val statusCode: Int = 200
        override val statusText: String = "OK"
    }
}

interface LocalHttpHandler {
    suspend fun handleGetOrHead(request: HttpRequestContext): LocalHttpResponse
    suspend fun handlePostUpload(
        request: HttpRequestContext,
        upload: MultipartUploadResult
    ): LocalHttpResponse = LocalHttpResponse.Text(
        statusCode = 404,
        statusText = "Not Found",
        contentType = "text/plain; charset=utf-8",
        body = "Upload not supported here"
    )
}

/**
 * Lightweight, zero-dependency raw [ServerSocket] HTTP/1.1 server bound explicitly to `0.0.0.0`
 * inside safe browser ports (8080..8099).
 */
class LocalShareHttpServer(
    private val context: Context?,
    private val serviceId: String,
    private val serviceLabel: String,
    private val preferredPort: Int = LanServerRegistry.PORT_MIN,
    private val maxUploadBytes: Long = 4L * 1024L * 1024L * 1024L,
    private val handler: LocalHttpHandler,
    private val onSelfCheckResult: ((passed: Boolean, detail: String) -> Unit)? = null
) {
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private var serverScope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private val rateLimiter = WebServerRateLimiter(
        maxRequestsPerMinute = 300,
        maxFailedAuthAttempts = 8,
        authLockoutMs = 60_000L
    )

    @Volatile
    var listeningPort: Int = 0
        private set

    fun start(preferredIp: String? = null, pathSuffix: String = ""): Int {
        stop()
        val (ss, port) = LanServerRegistry.openBoundServerSocket(preferredPort, LanServerRegistry.SAFE_HTTP_PORT_RANGE)
        serverSocket = ss
        listeningPort = port
        running.set(true)

        val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
        )
        serverScope = scope

        if (context != null) {
            LanServerRegistry.registerServerStarted(
                context = context,
                serviceId = serviceId,
                serviceLabel = serviceLabel,
                port = port,
                preferredIp = preferredIp,
                pathSuffix = pathSuffix
            )
        }

        acceptJob = scope.launch {
            while (isActive && running.get() && !ss.isClosed) {
                val client = runCatching { ss.accept() }.getOrNull() ?: continue
                launch {
                    handleClientSocket(client, port)
                }
            }
        }

        scope.launch {
            delay(500L)
            if (!running.get()) return@launch
            val (ok, detail) = performLocalhostHealthCheck(port)
            onSelfCheckResult?.invoke(ok, detail)
        }

        return port
    }

    fun stop() {
        running.set(false)
        acceptJob?.cancel()
        acceptJob = null
        serverScope?.cancel()
        serverScope = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        listeningPort = 0
        if (context != null) {
            LanServerRegistry.registerServerStopped(context, serviceId)
        }
    }

    private suspend fun handleClientSocket(socket: Socket, port: Int) {
        val startedNs = System.nanoTime()
        val reqId = LocalStructuredLogger.nextRequestId("lan")
        val clientIp = socket.inetAddress?.hostAddress.orEmpty().removePrefix("::ffff:")
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = NORMAL_SOCKET_TIMEOUT_MS

            val input = BufferedInputStream(socket.getInputStream(), IO_BUFFER_SIZE)
            val output = BufferedOutputStream(socket.getOutputStream(), IO_BUFFER_SIZE)

            val requestLine = readAsciiLine(input) ?: return
            if (requestLine.isBlank()) return
            val parts = requestLine.trim().split(Regex("\\s+"))
            val method = parts.getOrNull(0)?.uppercase(Locale.US)?.ifBlank { "GET" } ?: "GET"
            val rawTarget = parts.getOrNull(1).orEmpty().ifBlank { "/" }

            val headers = LinkedHashMap<String, String>()
            var headerLinesRead = 0
            while (headerLinesRead < MAX_HEADER_LINES) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                headerLinesRead++
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim().lowercase(Locale.US)
                    val value = line.substring(colon + 1).trim()
                    headers[name] = value
                }
            }

            val qIdx = rawTarget.indexOf('?')
            val rawPath = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val path = runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrDefault(rawPath).ifBlank { "/" }
            val queryParams = parseQueryParams(if (qIdx >= 0) rawTarget.substring(qIdx + 1) else "")

            val reqCtx = HttpRequestContext(
                method = method,
                rawTarget = rawTarget,
                path = path,
                queryParams = queryParams,
                headers = headers,
                clientIp = clientIp
            )

            val response: LocalHttpResponse = when {
                method == "OPTIONS" -> LocalHttpResponse.Empty(statusCode = 204, statusText = "No Content")
                path == "/favicon.ico" -> LocalHttpResponse.Empty(statusCode = 204, statusText = "No Content")
                path == "/health" -> {
                    val json = LanServerRegistry.healthJsonResponse(serviceLabel, port)
                    LocalHttpResponse.Text(
                        statusCode = 200,
                        statusText = "OK",
                        contentType = "application/json; charset=utf-8",
                        body = json
                    )
                }
                else -> {
                    val rateDecision = rateLimiter.checkRequestAllowed(clientIp)
                    if (!rateDecision.allowed) {
                        LocalHttpResponse.Text(
                            statusCode = 429,
                            statusText = "Too Many Requests",
                            contentType = "text/plain; charset=utf-8",
                            body = rateDecision.reason,
                            extraHeaders = mapOf("Retry-After" to rateDecision.retryAfterSeconds.toString())
                        )
                    } else if (method == "GET" || method == "HEAD") {
                        handler.handleGetOrHead(reqCtx)
                    } else if (method == "POST") {
                        handlePost(reqCtx, input, socket)
                    } else {
                        LocalHttpResponse.Text(
                            statusCode = 405,
                            statusText = "Method Not Allowed",
                            contentType = "text/plain; charset=utf-8",
                            body = "Method $method not allowed"
                        )
                    }
                }
            }

            val loggedStatus = writeHttpResponse(
                socket = socket,
                output = output,
                method = method,
                requestHeaders = headers,
                response = response
            )

            val durationMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
            PerformanceMonitor.recordHttpLatency(durationMs)
            LocalStructuredLogger.record(
                level = if (loggedStatus >= 500) LogLevel.ERROR else if (loggedStatus == 429) LogLevel.WARN else LogLevel.INFO,
                tag = "ShareHttp",
                message = "$serviceLabel $method $path -> $loggedStatus (${durationMs}ms)",
                reqId = reqId
            )

            LanServerRegistry.recordIncomingRequest(
                serviceId = serviceId,
                serviceLabel = serviceLabel,
                clientIp = clientIp,
                method = method,
                path = path,
                statusCode = loggedStatus
            )
        } catch (_: Throwable) {
            // Client aborted, timed out, or disconnected cleanly
        } finally {
            runCatching { socket.close() }
        }
    }

    private suspend fun handlePost(
        reqCtx: HttpRequestContext,
        input: BufferedInputStream,
        socket: Socket
    ): LocalHttpResponse {
        val contentLength = reqCtx.headers["content-length"]?.toLongOrNull() ?: -1L
        if (contentLength <= 0L) {
            return LocalHttpResponse.Text(
                statusCode = 411,
                statusText = "Length Required",
                contentType = "text/plain; charset=utf-8",
                body = "Content-Length header required"
            )
        }
        if (contentLength > maxUploadBytes) {
            val maxMb = (maxUploadBytes / (1024L * 1024L)).coerceAtLeast(1L)
            return LocalHttpResponse.Text(
                statusCode = 413,
                statusText = "Payload Too Large",
                contentType = "text/plain; charset=utf-8",
                body = "File exceeds ${maxMb} MB limit"
            )
        }

        val contentType = reqCtx.headers["content-type"].orEmpty()
        val boundary = extractBoundary(contentType)
            ?: return LocalHttpResponse.Text(
                statusCode = 400,
                statusText = "Bad Request",
                contentType = "text/plain; charset=utf-8",
                body = "Missing multipart boundary"
            )

        socket.soTimeout = TRANSFER_SOCKET_TIMEOUT_MS
        val baseTmp = context?.cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: "/tmp")
        val tempDir = File(baseTmp, "http_uploads").apply { mkdirs() }
        val upload = runCatching {
            parseMultipartStream(
                input = input,
                contentLength = contentLength,
                boundary = boundary,
                tempDir = tempDir
            )
        }.getOrElse {
            return LocalHttpResponse.Text(
                statusCode = 400,
                statusText = "Bad Request",
                contentType = "text/plain; charset=utf-8",
                body = "Interrupted or malformed upload"
            )
        }

        return try {
            handler.handlePostUpload(reqCtx, upload)
        } finally {
            upload.tempFile?.let { runCatching { if (it.exists()) it.delete() } }
        }
    }

    private fun writeHttpResponse(
        socket: Socket,
        output: OutputStream,
        method: String,
        requestHeaders: Map<String, String>,
        response: LocalHttpResponse
    ): Int {
        val isHead = method == "HEAD"
        return when (response) {
            is LocalHttpResponse.Empty -> {
                val hdr = buildHeaderBlock(
                    statusCode = response.statusCode,
                    statusText = response.statusText,
                    contentType = null,
                    contentLength = 0L,
                    extraHeaders = response.extraHeaders
                )
                output.write(hdr)
                output.flush()
                response.statusCode
            }

            is LocalHttpResponse.Text -> {
                val rawBytes = response.body.toByteArray(Charsets.UTF_8)
                val shouldGzip = !isHead &&
                    GzipResponseHelper.acceptsGzip(requestHeaders["accept-encoding"]) &&
                    GzipResponseHelper.shouldCompressMime(response.contentType, rawBytes.size)
                val payload = if (shouldGzip) GzipResponseHelper.gzipBytes(rawBytes) else rawBytes
                val headersOut = if (shouldGzip) {
                    response.extraHeaders + mapOf("Content-Encoding" to "gzip", "Vary" to "Accept-Encoding")
                } else response.extraHeaders
                val hdr = buildHeaderBlock(
                    statusCode = response.statusCode,
                    statusText = response.statusText,
                    contentType = response.contentType,
                    contentLength = payload.size.toLong(),
                    extraHeaders = headersOut
                )
                output.write(hdr)
                if (!isHead && payload.isNotEmpty()) {
                    output.write(payload)
                }
                output.flush()
                response.statusCode
            }

            is LocalHttpResponse.FileStream -> {
                val file = response.file
                if (!file.exists() || !file.canRead()) {
                    val err = "File not found".toByteArray(Charsets.UTF_8)
                    output.write(
                        buildHeaderBlock(
                            statusCode = 404,
                            statusText = "Not Found",
                            contentType = "text/plain; charset=utf-8",
                            contentLength = err.size.toLong(),
                            extraHeaders = emptyMap()
                        )
                    )
                    if (!isHead) output.write(err)
                    output.flush()
                    return 404
                }

                val totalLen = file.length()
                val parsedRange = parseByteRange(requestHeaders["range"], totalLen)
                if (requestHeaders.containsKey("range") && parsedRange == null) {
                    val hdr = buildHeaderBlock(
                        statusCode = 416,
                        statusText = "Range Not Satisfiable",
                        contentType = "text/plain; charset=utf-8",
                        contentLength = 0L,
                        extraHeaders = mapOf("Content-Range" to "bytes */$totalLen")
                    )
                    output.write(hdr)
                    output.flush()
                    return 416
                }

                val startOffset = parsedRange?.first ?: 0L
                val endOffset = parsedRange?.second ?: (totalLen - 1L).coerceAtLeast(0L)
                val sendLen = if (totalLen == 0L) 0L else (endOffset - startOffset + 1L).coerceAtLeast(0L)
                val statusCode = if (parsedRange != null) 206 else 200
                val statusText = if (parsedRange != null) "Partial Content" else "OK"

                val ext = file.extension.lowercase(Locale.US)
                val mime = response.mimeType
                    ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                    ?: if (ext == "apk") "application/vnd.android.package-archive" else "application/octet-stream"

                val safeName = response.downloadName.replace(Regex("[\"\\r\\n]"), "_")
                val fileHeaders = LinkedHashMap<String, String>(response.extraHeaders)
                fileHeaders["Accept-Ranges"] = "bytes"
                if (response.asAttachment) {
                    fileHeaders["Content-Disposition"] = "attachment; filename=\"$safeName\""
                }
                if (parsedRange != null) {
                    fileHeaders["Content-Range"] = "bytes $startOffset-$endOffset/$totalLen"
                }

                output.write(
                    buildHeaderBlock(
                        statusCode = statusCode,
                        statusText = statusText,
                        contentType = mime,
                        contentLength = sendLen,
                        extraHeaders = fileHeaders
                    )
                )

                if (!isHead && sendLen > 0L) {
                    socket.soTimeout = TRANSFER_SOCKET_TIMEOUT_MS
                    RandomAccessFile(file, "r").use { raf ->
                        raf.seek(startOffset)
                        val buf = ByteArray(IO_BUFFER_SIZE)
                        var remaining = sendLen
                        while (remaining > 0L) {
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val n = raf.read(buf, 0, toRead)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            remaining -= n
                        }
                    }
                    response.onTransferCompleted?.invoke()
                }
                output.flush()
                statusCode
            }
        }
    }

    private fun buildHeaderBlock(
        statusCode: Int,
        statusText: String,
        contentType: String?,
        contentLength: Long,
        extraHeaders: Map<String, String>
    ): ByteArray {
        val sb = StringBuilder(256)
        sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
        if (!contentType.isNullOrBlank()) {
            sb.append("Content-Type: ").append(contentType).append("\r\n")
        }
        sb.append("Content-Length: ").append(contentLength).append("\r\n")
        sb.append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("Access-Control-Allow-Methods: GET, POST, HEAD, OPTIONS\r\n")
        extraHeaders.forEach { (k, v) ->
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    companion object {
        private const val IO_BUFFER_SIZE = 64 * 1024
        private const val NORMAL_SOCKET_TIMEOUT_MS = 15_000
        private const val TRANSFER_SOCKET_TIMEOUT_MS = 120_000
        private const val MAX_HEADER_LINES = 128

        fun performLocalhostHealthCheck(port: Int, timeoutMs: Int = 1500): Pair<Boolean, String> {
            return runCatching {
                val url = URL("http://127.0.0.1:$port/health")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    useCaches = false
                }
                try {
                    val code = conn.responseCode
                    (code in 200..299) to "HTTP $code on 127.0.0.1:$port"
                } finally {
                    conn.disconnect()
                }
            }.getOrElse { err ->
                false to (err.message ?: err.javaClass.simpleName)
            }
        }

        internal fun parseByteRange(rangeHeader: String?, totalLen: Long): Pair<Long, Long>? {
            if (rangeHeader.isNullOrBlank() || totalLen <= 0L) return null
            val spec = rangeHeader.trim()
            if (!spec.startsWith("bytes=", ignoreCase = true)) return null
            val rangePart = spec.substring(6).substringBefore(',').trim()
            val dash = rangePart.indexOf('-')
            if (dash < 0) return null
            val startStr = rangePart.substring(0, dash).trim()
            val endStr = rangePart.substring(dash + 1).trim()
            return if (startStr.isEmpty()) {
                val suffixLen = endStr.toLongOrNull() ?: return null
                if (suffixLen <= 0L) return null
                val start = (totalLen - suffixLen).coerceAtLeast(0L)
                start to (totalLen - 1L)
            } else {
                val start = startStr.toLongOrNull() ?: return null
                val end = if (endStr.isEmpty()) totalLen - 1L else endStr.toLongOrNull() ?: return null
                if (start < 0L || start >= totalLen || end < start) return null
                start to end.coerceAtMost(totalLen - 1L)
            }
        }

        internal fun parseQueryParams(query: String): Map<String, String> {
            if (query.isBlank()) return emptyMap()
            val map = LinkedHashMap<String, String>()
            query.split('&').forEach { pair ->
                if (pair.isBlank()) return@forEach
                val eq = pair.indexOf('=')
                val k = if (eq >= 0) pair.substring(0, eq) else pair
                val v = if (eq >= 0) pair.substring(eq + 1) else ""
                val dk = runCatching { URLDecoder.decode(k, "UTF-8") }.getOrDefault(k)
                val dv = runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
                map[dk] = dv
            }
            return map
        }

        internal fun extractBoundary(contentType: String): String? {
            if (!contentType.contains("multipart/form-data", ignoreCase = true)) return null
            val idx = contentType.indexOf("boundary=", ignoreCase = true)
            if (idx < 0) return null
            var raw = contentType.substring(idx + 9).trim()
            val semi = raw.indexOf(';')
            if (semi >= 0) raw = raw.substring(0, semi).trim()
            if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length >= 2) {
                raw = raw.substring(1, raw.length - 1)
            }
            return raw.takeIf { it.isNotBlank() }
        }

        private fun readAsciiLine(input: InputStream, maxLen: Int = 8192): String? {
            val baos = ByteArrayOutputStream(128)
            while (baos.size() < maxLen) {
                val b = input.read()
                if (b == -1) {
                    return if (baos.size() == 0) null else baos.toString(Charsets.ISO_8859_1.name())
                }
                if (b == '\n'.code) break
                if (b != '\r'.code) baos.write(b)
            }
            return baos.toString(Charsets.ISO_8859_1.name())
        }

        private fun parseMultipartStream(
            input: BufferedInputStream,
            contentLength: Long,
            boundary: String,
            tempDir: File
        ): MultipartUploadResult {
            val bounded = BoundedInputStream(input, contentLength)
            val fields = LinkedHashMap<String, String>()
            var uploadedFile: File? = null
            var uploadedFileName: String? = null
            var uploadedContentType: String? = null
            var uploadedBytes = 0L

            val dashBoundary = "--$boundary".toByteArray(Charsets.ISO_8859_1)
            val partEndDelimiter = "\r\n--$boundary".toByteArray(Charsets.ISO_8859_1)

            // Skip preamble up to first "--boundary"
            if (!skipUntilMarker(bounded, dashBoundary)) {
                return MultipartUploadResult(fields, null, null, null, 0L)
            }

            while (bounded.remaining > 0L) {
                val tail1 = bounded.read()
                val tail2 = bounded.read()
                if (tail1 == '-'.code && tail2 == '-'.code) break // closing "--"
                if (tail1 == '\r'.code && tail2 == '\n'.code) {
                    // start of part headers
                } else if (tail1 == '\n'.code) {
                    // LF-only fallback: pushed back unnecessary if not needed
                } else if (tail1 == -1 || tail2 == -1) {
                    break
                }

                val partHeaders = LinkedHashMap<String, String>()
                while (true) {
                    val line = readAsciiLine(bounded) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        partHeaders[line.substring(0, colon).trim().lowercase(Locale.US)] =
                            line.substring(colon + 1).trim()
                    }
                }

                val disp = partHeaders["content-disposition"].orEmpty()
                val fieldName = extractQuotedParam(disp, "name")
                val fileName = extractQuotedParam(disp, "filename")

                if (fileName != null) {
                    val outFile = File(tempDir, "upload_${System.currentTimeMillis()}.part")
                    uploadedFile?.let { runCatching { it.delete() } }
                    uploadedFile = outFile
                    uploadedFileName = fileName
                    uploadedContentType = partHeaders["content-type"]
                    FileOutputStream(outFile).use { fos ->
                        uploadedBytes = streamUntilMarker(bounded, partEndDelimiter, fos)
                        fos.flush()
                    }
                } else if (fieldName != null) {
                    val baos = ByteArrayOutputStream(256)
                    streamUntilMarker(bounded, partEndDelimiter, baos, maxCaptureBytes = 64 * 1024L)
                    fields[fieldName] = baos.toString(Charsets.UTF_8.name())
                } else {
                    streamUntilMarker(bounded, partEndDelimiter, null)
                }
            }

            return MultipartUploadResult(
                fields = fields,
                tempFile = uploadedFile,
                originalFileName = uploadedFileName,
                contentType = uploadedContentType,
                bytesWritten = uploadedBytes
            )
        }

        private fun extractQuotedParam(headerValue: String, param: String): String? {
            val regex = Regex("""\b$param="([^"]*)"""", RegexOption.IGNORE_CASE)
            return regex.find(headerValue)?.groupValues?.getOrNull(1)
        }

        private fun skipUntilMarker(input: BoundedInputStream, marker: ByteArray): Boolean {
            val lps = buildKmpTable(marker)
            var matched = 0
            while (true) {
                val b = input.read()
                if (b == -1) return false
                val byteVal = b.toByte()
                while (matched > 0 && marker[matched] != byteVal) {
                    matched = lps[matched - 1]
                }
                if (marker[matched] == byteVal) {
                    matched++
                    if (matched == marker.size) return true
                }
            }
        }

        /**
         * Streams bytes from [input] into [out] (if non-null) until [marker] is matched,
         * never loading the whole upload into RAM and never writing the boundary delimiter to [out].
         */
        private fun streamUntilMarker(
            input: BoundedInputStream,
            marker: ByteArray,
            out: OutputStream?,
            maxCaptureBytes: Long = Long.MAX_VALUE
        ): Long {
            val mLen = marker.size
            val ring = ByteArray(mLen)
            var ringCount = 0
            var ringStart = 0
            var written = 0L

            val chunkBuf = ByteArray(IO_BUFFER_SIZE)
            var chunkPos = 0

            fun flushChunk() {
                if (chunkPos > 0 && out != null) {
                    out.write(chunkBuf, 0, chunkPos)
                }
                chunkPos = 0
            }

            fun emitByte(b: Byte) {
                if (written < maxCaptureBytes) {
                    if (out != null) {
                        chunkBuf[chunkPos++] = b
                        if (chunkPos == chunkBuf.size) flushChunk()
                    }
                    written++
                }
            }

            fun endsWithMarker(): Boolean {
                if (ringCount < mLen) return false
                for (i in 0 until mLen) {
                    if (ring[(ringStart + i) % mLen] != marker[i]) return false
                }
                return true
            }

            while (true) {
                val b = input.read()
                if (b == -1) {
                    for (i in 0 until ringCount) {
                        emitByte(ring[(ringStart + i) % mLen])
                    }
                    flushChunk()
                    return written
                }
                val byteVal = b.toByte()
                if (ringCount < mLen) {
                    ring[(ringStart + ringCount) % mLen] = byteVal
                    ringCount++
                } else {
                    emitByte(ring[ringStart])
                    ring[ringStart] = byteVal
                    ringStart = (ringStart + 1) % mLen
                }
                if (endsWithMarker()) {
                    flushChunk()
                    return written
                }
            }
        }

        private fun buildKmpTable(pattern: ByteArray): IntArray {
            val lps = IntArray(pattern.size)
            var len = 0
            var i = 1
            while (i < pattern.size) {
                if (pattern[i] == pattern[len]) {
                    len++
                    lps[i] = len
                    i++
                } else if (len != 0) {
                    len = lps[len - 1]
                } else {
                    lps[i] = 0
                    i++
                }
            }
            return lps
        }
    }

    private class BoundedInputStream(
        private val delegate: InputStream,
        private val totalLimit: Long
    ) : InputStream() {
        var remaining: Long = totalLimit
            private set

        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = delegate.read()
            if (b != -1) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = delegate.read(b, off, toRead)
            if (n > 0) remaining -= n
            return n
        }
    }
}
