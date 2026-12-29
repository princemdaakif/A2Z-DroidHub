package com.example.feature.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.core.network.LanServerRegistry
import com.example.core.security.SafePathResolver
import com.example.core.security.SecurityPinHasher
import com.example.core.security.WebAccessRole
import com.example.core.security.WebServerRateLimiter
import com.example.core.security.WebSessionManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class WebSenderApprovalRequest(
    val requestId: String,
    val remoteIp: String,
    val userAgent: String,
    val fileName: String,
    val sizeBytes: Long
)

data class WebReceiveServerState(
    val isRunning: Boolean = false,
    val url: String = "",
    val port: Int = 0,
    val pin4: String = "",
    val maxFileSizeMb: Int = 1024,
    val receivedCount: Int = 0,
    val lastReceivedFileName: String = "",
    val pendingApproval: WebSenderApprovalRequest? = null
)

class LocalWebReceiveServer(
    private val context: Context,
    private val preferredPort: Int,
    private val pin4: String,
    private val maxSizeBytes: Long,
    private val saveDir: File,
    @Volatile var readOnly: Boolean = false,
    private val onRequestApproval: suspend (WebSenderApprovalRequest) -> Boolean,
    private val onFileSaved: (File) -> Unit
) {
    private val approvedClientIps = ConcurrentHashMap<String, Boolean>()
    private var httpServer: LocalShareHttpServer? = null
    private val rateLimiter = WebServerRateLimiter(
        maxRequestsPerMinute = 180,
        maxFailedAuthAttempts = 5,
        authLockoutMs = 60_000L
    )

    val listeningPort: Int
        get() = httpServer?.listeningPort ?: 0

    fun start(preferredIp: String? = null): Int {
        stop()
        WebSessionManager.init(context)
        val srv = LocalShareHttpServer(
            context = context.applicationContext,
            serviceId = LanServerRegistry.SERVICE_WEB_RECEIVE,
            serviceLabel = "Receive from any device",
            preferredPort = preferredPort,
            maxUploadBytes = maxSizeBytes,
            handler = object : LocalHttpHandler {
                override suspend fun handleGetOrHead(request: HttpRequestContext): LocalHttpResponse {
                    val cookieMap = parseCookieHeader(request.headers["cookie"])
                    val session = WebSessionManager.validate(cookieMap[RECEIVE_SESSION_COOKIE])
                    return when (request.path) {
                        "/logout" -> {
                            WebSessionManager.revoke(cookieMap[RECEIVE_SESSION_COOKIE])
                            LocalHttpResponse.Text(
                                statusCode = 200,
                                statusText = "OK",
                                contentType = "text/html; charset=utf-8",
                                body = buildUploadPageHtml("Signed out of browser upload session."),
                                extraHeaders = mapOf(
                                    "Set-Cookie" to WebSessionManager.buildClearCookieHeader(RECEIVE_SESSION_COOKIE)
                                )
                            )
                        }
                        "/" -> LocalHttpResponse.Text(
                            statusCode = 200,
                            statusText = "OK",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml(
                                if (session != null) "Authenticated session active (${session.role.label})." else ""
                            )
                        )
                        else -> LocalHttpResponse.Text(
                            statusCode = 404,
                            statusText = "Not Found",
                            contentType = "text/plain; charset=utf-8",
                            body = "Not found"
                        )
                    }
                }

                override suspend fun handlePostUpload(
                    request: HttpRequestContext,
                    upload: MultipartUploadResult
                ): LocalHttpResponse {
                    val remoteIp = request.clientIp.ifBlank { "unknown" }
                    val authAllowed = rateLimiter.checkAuthAllowed(remoteIp)
                    if (!authAllowed.allowed) {
                        return LocalHttpResponse.Text(
                            statusCode = 429,
                            statusText = "Too Many Requests",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml(authAllowed.reason, isError = true),
                            extraHeaders = mapOf("Retry-After" to authAllowed.retryAfterSeconds.toString())
                        )
                    }

                    if (readOnly) {
                        return LocalHttpResponse.Text(
                            statusCode = 403,
                            statusText = "Forbidden",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("Uploads are currently paused (Read-Only mode).", isError = true)
                        )
                    }

                    val cookieMap = parseCookieHeader(request.headers["cookie"])
                    val existingSession = WebSessionManager.validate(cookieMap[RECEIVE_SESSION_COOKIE])
                    val submittedPin = upload.fields["pin"]?.trim().orEmpty()

                    val authenticated = existingSession != null ||
                        SecurityPinHasher.constantTimeStringEquals(submittedPin, pin4)
                    if (existingSession == null) {
                        rateLimiter.recordAuthResult(remoteIp, authenticated)
                    }
                    if (!authenticated) {
                        return LocalHttpResponse.Text(
                            statusCode = 401,
                            statusText = "Unauthorized",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("Incorrect 4-digit PIN. Check the code on A2Z DroidHub.", isError = true)
                        )
                    }

                    val activeSession = existingSession ?: WebSessionManager.createSession(WebAccessRole.READ_WRITE, remoteIp)
                    val sessionCookieHeader = mapOf(
                        "Set-Cookie" to WebSessionManager.buildSessionCookieHeader(RECEIVE_SESSION_COOKIE, activeSession.token)
                    )
                    if (activeSession.role == WebAccessRole.READ_ONLY) {
                        return LocalHttpResponse.Text(
                            statusCode = 403,
                            statusText = "Forbidden",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("Read-Only session cannot upload files.", isError = true),
                            extraHeaders = sessionCookieHeader
                        )
                    }

                    val tempFile = upload.tempFile
                    if (tempFile == null || !tempFile.exists() || tempFile.length() <= 0L) {
                        return LocalHttpResponse.Text(
                            statusCode = 200,
                            statusText = "OK",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("Please choose a file first.", isError = true),
                            extraHeaders = sessionCookieHeader
                        )
                    }

                    if (tempFile.length() > maxSizeBytes) {
                        val maxMb = maxSizeBytes / (1024L * 1024L)
                        return LocalHttpResponse.Text(
                            statusCode = 200,
                            statusText = "OK",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("File exceeds the ${maxMb} MB size limit.", isError = true),
                            extraHeaders = sessionCookieHeader
                        )
                    }

                    val rawName = upload.originalFileName?.takeIf { it.isNotBlank() }
                        ?: "upload_${System.currentTimeMillis()}"
                    val safeBaseName = SafePathResolver.sanitizeSingleFileName(
                        rawName,
                        fallback = "file_${System.currentTimeMillis()}"
                    )

                    val ua = request.headers["user-agent"].orEmpty().take(80)

                    val approved = approvedClientIps[remoteIp] ?: withTimeoutOrNull(45_000L) {
                        onRequestApproval(
                            WebSenderApprovalRequest(
                                requestId = "${remoteIp}_${System.currentTimeMillis()}",
                                remoteIp = remoteIp,
                                userAgent = ua,
                                fileName = safeBaseName,
                                sizeBytes = tempFile.length()
                            )
                        )
                    } ?: false

                    if (!approved) {
                        return LocalHttpResponse.Text(
                            statusCode = 200,
                            statusText = "OK",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("Sender was declined or timed out on the phone.", isError = true),
                            extraHeaders = sessionCookieHeader
                        )
                    }
                    approvedClientIps[remoteIp] = true

                    if (!saveDir.exists()) saveDir.mkdirs()
                    val candidateTarget = TransferNetworkUtils.makeUniqueFile(saveDir, safeBaseName)
                    val target = SafePathResolver.resolveConfinedChildFile(saveDir, candidateTarget.name)
                        ?: return LocalHttpResponse.Text(
                            statusCode = 403,
                            statusText = "Forbidden",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("Invalid destination filename.", isError = true),
                            extraHeaders = sessionCookieHeader
                        )
                    val partFile = File(saveDir, "${target.name}.part")
                    val saved = runCatching {
                        if (!tempFile.renameTo(partFile)) {
                            tempFile.copyTo(partFile, overwrite = true)
                        }
                        if (!partFile.renameTo(target)) {
                            partFile.copyTo(target, overwrite = true)
                            partFile.delete()
                        }
                        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
                        persistReceivedReceipt(context, target.name, target.length(), remoteIp)
                        true
                    }.getOrDefault(false)

                    return if (saved) {
                        onFileSaved(target)
                        LocalHttpResponse.Text(
                            statusCode = 200,
                            statusText = "OK",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("Received \"${escapeHtml(target.name)}\" safely on your phone!"),
                            extraHeaders = sessionCookieHeader
                        )
                    } else {
                        runCatching { partFile.delete() }
                        LocalHttpResponse.Text(
                            statusCode = 200,
                            statusText = "OK",
                            contentType = "text/html; charset=utf-8",
                            body = buildUploadPageHtml("Could not save file on phone storage.", isError = true),
                            extraHeaders = sessionCookieHeader
                        )
                    }
                }
            },
            onSelfCheckResult = { passed, detail ->
                LanServerRegistry.recordSelfCheckResult(LanServerRegistry.SERVICE_WEB_RECEIVE, passed, detail)
            }
        )
        httpServer = srv
        return srv.start(preferredIp = preferredIp)
    }

    fun stop() {
        runCatching { httpServer?.stop() }
        httpServer = null
    }

    private fun parseCookieHeader(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(';').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            pair.substring(0, idx).trim() to pair.substring(idx + 1).trim()
        }.toMap()
    }

    companion object {
        private const val RECEIVE_SESSION_COOKIE = "droidhub_receive_session"

        fun persistReceivedReceipt(context: Context, fileName: String, sizeBytes: Long, remoteIp: String) {
            runCatching {
                val file = File(context.applicationContext.filesDir, "web_receive_history.json")
                val arr = if (file.exists()) runCatching { JSONArray(file.readText()) }.getOrDefault(JSONArray()) else JSONArray()
                val next = JSONArray()
                next.put(
                    JSONObject().apply {
                        put("name", fileName)
                        put("sizeBytes", sizeBytes)
                        put("remoteIp", remoteIp)
                        put("ts", System.currentTimeMillis())
                    }
                )
                for (i in 0 until minOf(arr.length(), 49)) {
                    next.put(arr.get(i))
                }
                file.writeText(next.toString())
            }
        }

        fun loadPersistedSummary(context: Context): Pair<Int, String> = runCatching {
            val file = File(context.applicationContext.filesDir, "web_receive_history.json")
            if (!file.exists()) return 0 to ""
            val arr = JSONArray(file.readText())
            val last = arr.optJSONObject(0)?.optString("name", "").orEmpty()
            arr.length() to last
        }.getOrDefault(0 to "")
    }

    private fun buildUploadPageHtml(statusMessage: String, isError: Boolean = false): String {
        val maxMb = (maxSizeBytes / (1024L * 1024L)).coerceAtLeast(1L)
        val statusHtml = if (statusMessage.isNotBlank()) {
            val bg = if (isError) "rgba(251,113,133,0.14)" else "rgba(52,211,153,0.14)"
            val fg = if (isError) "#FB7185" else "#34D399"
            val br = if (isError) "rgba(251,113,133,0.38)" else "rgba(52,211,153,0.38)"
            """<div style="padding:12px 14px;border-radius:12px;margin-bottom:16px;background:$bg;color:$fg;border:1px solid $br;font-weight:600;">${escapeHtml(statusMessage)}</div>"""
        } else ""

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>A2Z DroidHub — Send to Phone</title>
              <style>
                :root{color-scheme:dark}
                body{font-family:system-ui,-apple-system,sans-serif;background:#0B0C10;color:#F3F4F6;margin:0;padding:24px;display:flex;justify-content:center;align-items:center;min-height:92vh;}
                .card{background:#14161D;border:1px solid #222634;max-width:440px;width:100%;border-radius:20px;padding:24px;}
                h1{font-size:20px;margin:0 0 6px;}
                p{font-size:14px;color:#9CA3AF;margin:0 0 18px;}
                label{display:block;font-size:13px;font-weight:600;margin-bottom:6px;color:#D1D5DB;}
                input[type="text"],input[type="file"]{width:100%;box-sizing:border-box;padding:12px;background:#0B0C10;color:#F3F4F6;border:1px solid #222634;border-radius:12px;margin-bottom:14px;font-size:15px;}
                button{width:100%;padding:14px;border:none;border-radius:12px;background:#38BDF8;color:#0B0C10;font-size:16px;font-weight:700;cursor:pointer;}
                .meta{font-size:12px;color:#6B7280;margin-top:14px;text-align:center;}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Send files to A2Z DroidHub</h1>
                <p>Enter the 4-digit PIN shown on your phone, pick a file, and tap Send.</p>
                $statusHtml
                <form method="POST" action="/upload" enctype="multipart/form-data">
                  <label for="pin">4-digit PIN</label>
                  <input id="pin" name="pin" type="text" inputmode="numeric" maxlength="4" placeholder="1234" required />
                  <label for="file">Choose file (max $maxMb MB)</label>
                  <input id="file" name="file" type="file" required />
                  <button type="submit">Send to Phone</button>
                </form>
                <div class="meta">Local Wi-Fi only · No internet or cloud upload</div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}

class WebReceiveForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }
        val url = intent?.getStringExtra(EXTRA_URL).orEmpty()
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "Local Web Receive",
            importance = NotificationManager.IMPORTANCE_LOW
        )
        val pi = PendingIntent.getActivity(
            this,
            309,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_ROUTE, "transfer"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Receive from any device is active")
            .setContentText(if (url.isNotBlank()) "Open $url in any browser" else "Waiting for uploads over local Wi-Fi")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL_ID = "a2z_web_receive_channel"
        private const val NOTIF_ID = 7109
        private const val ACTION_STOP = "com.example.transfer.WEB_STOP"
        private const val EXTRA_URL = "url"

        fun start(context: Context, url: String) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, WebReceiveForegroundService::class.java).putExtra(EXTRA_URL, url)
                )
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, WebReceiveForegroundService::class.java).setAction(ACTION_STOP)
                )
            }
        }
    }
}

object WebReceiveServerController {
    private var server: LocalWebReceiveServer? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null

    private val _state = MutableStateFlow(WebReceiveServerState())
    val state: StateFlow<WebReceiveServerState> = _state.asStateFlow()

    fun start(
        context: Context,
        hostIp: String,
        saveDir: File,
        maxFileSizeMb: Int = 1024,
        port: Int = LanServerRegistry.PORT_MIN
    ): Result<String> = runCatching {
        stop(context)
        val snap = LanServerRegistry.refreshNetworkSnapshot(context)
        val resolvedHost = snap.preferred?.ipAddress
            ?: hostIp.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Connect to Wi-Fi, turn on Hotspot, or enable USB tethering first.")

        val pin = TransferCrypto.generateFourDigitCode()
        val srv = LocalWebReceiveServer(
            context = context.applicationContext,
            preferredPort = port,
            pin4 = pin,
            maxSizeBytes = maxFileSizeMb.toLong().coerceAtLeast(10L) * 1024L * 1024L,
            saveDir = saveDir,
            onRequestApproval = { req ->
                val d = CompletableDeferred<Boolean>()
                approvalDeferred = d
                _state.value = _state.value.copy(pendingApproval = req)
                val res = d.await()
                _state.value = _state.value.copy(pendingApproval = null)
                res
            },
            onFileSaved = { savedFile ->
                _state.value = _state.value.copy(
                    receivedCount = _state.value.receivedCount + 1,
                    lastReceivedFileName = savedFile.name
                )
            }
        )
        val chosenPort = srv.start(preferredIp = resolvedHost)
        val url = "http://$resolvedHost:$chosenPort"
        val (prevCount, prevLast) = LocalWebReceiveServer.loadPersistedSummary(context)
        server = srv
        _state.value = WebReceiveServerState(
            isRunning = true,
            url = url,
            port = chosenPort,
            pin4 = pin,
            maxFileSizeMb = maxFileSizeMb,
            receivedCount = prevCount,
            lastReceivedFileName = prevLast
        )
        WebReceiveForegroundService.start(context, url)
        url
    }

    fun respondToApproval(allow: Boolean) {
        approvalDeferred?.complete(allow)
        approvalDeferred = null
        _state.value = _state.value.copy(pendingApproval = null)
    }

    fun stop(context: Context) {
        approvalDeferred?.complete(false)
        approvalDeferred = null
        runCatching { server?.stop() }
        server = null
        WebReceiveForegroundService.stop(context)
        _state.value = WebReceiveServerState(isRunning = false)
    }
}
