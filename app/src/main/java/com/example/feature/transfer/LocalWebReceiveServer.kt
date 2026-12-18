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
import com.example.core.network.LanServerRegistry
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
    port: Int,
    private val pin4: String,
    private val maxSizeBytes: Long,
    private val saveDir: File,
    private val onRequestApproval: suspend (WebSenderApprovalRequest) -> Boolean,
    private val onFileSaved: (File) -> Unit
) : NanoHTTPD("0.0.0.0", port) {

    private val approvedClientIps = ConcurrentHashMap<String, Boolean>()

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri.orEmpty().ifBlank { "/" }
        val methodName = session.method?.name ?: "GET"
        val clientIp = session.remoteIpAddress

        val response = when {
            uri == "/health" -> newFixedLengthResponse(
                Response.Status.OK,
                "application/json; charset=utf-8",
                LanServerRegistry.healthJsonResponse("Receive from any device", listeningPort)
            )
            session.method == Method.GET && uri == "/" -> serveUploadPage("")
            session.method == Method.POST && uri == "/upload" -> handleUpload(session)
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        }

        LanServerRegistry.recordIncomingRequest(
            serviceId = LanServerRegistry.SERVICE_WEB_RECEIVE,
            serviceLabel = "Receive from any device",
            clientIp = clientIp,
            method = methodName,
            path = uri,
            statusCode = response.status?.requestStatus ?: 200
        )
        return response
    }

    private fun handleUpload(session: IHTTPSession): Response {
        val contentLength = session.headers["content-length"]?.toLongOrNull() ?: 0L
        if (contentLength > maxSizeBytes) {
            val maxMb = maxSizeBytes / (1024 * 1024)
            return serveUploadPage("File exceeds the ${maxMb} MB size limit set on the phone.", isError = true)
        }

        val files = HashMap<String, String>()
        val parseOk = runCatching {
            session.parseBody(files)
            true
        }.getOrDefault(false)
        if (!parseOk) {
            return serveUploadPage("Could not read uploaded file. Please try again.", isError = true)
        }

        val params = session.parameters
        val submittedPin = params["pin"]?.firstOrNull()?.trim().orEmpty()
        if (submittedPin != pin4) {
            return serveUploadPage("Incorrect 4-digit PIN. Check the code on A2Z DroidHub.", isError = true)
        }

        val tempPath = files["file"] ?: return serveUploadPage("Please choose a file first.", isError = true)
        val tempFile = File(tempPath)
        if (!tempFile.exists() || tempFile.length() <= 0L) {
            return serveUploadPage("Uploaded file was empty.", isError = true)
        }
        if (tempFile.length() > maxSizeBytes) {
            runCatching { tempFile.delete() }
            val maxMb = maxSizeBytes / (1024 * 1024)
            return serveUploadPage("File exceeds the ${maxMb} MB limit.", isError = true)
        }

        val rawName = params["file"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "upload_${System.currentTimeMillis()}"
        val safeBaseName = File(rawName.replace('\\', '/')).name
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .ifBlank { "file_${System.currentTimeMillis()}" }

        val remoteIp = session.remoteIpAddress ?: "unknown"
        val ua = session.headers["user-agent"].orEmpty().take(80)

        val approved = approvedClientIps[remoteIp] ?: runBlocking {
            withTimeoutOrNull(45_000L) {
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
        }

        if (!approved) {
            runCatching { tempFile.delete() }
            return serveUploadPage("Sender was declined or timed out on the phone.", isError = true)
        }
        approvedClientIps[remoteIp] = true

        if (!saveDir.exists()) saveDir.mkdirs()
        val target = TransferNetworkUtils.makeUniqueFile(saveDir, safeBaseName)
        val partFile = File(saveDir, "${target.name}.part")
        val saved = runCatching {
            tempFile.copyTo(partFile, overwrite = true)
            if (!partFile.renameTo(target)) {
                partFile.copyTo(target, overwrite = true)
                partFile.delete()
            }
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
            true
        }.getOrDefault(false)
        runCatching { tempFile.delete() }

        return if (saved) {
            onFileSaved(target)
            serveUploadPage("Received \"${escapeHtml(target.name)}\" safely on your phone!")
        } else {
            runCatching { partFile.delete() }
            serveUploadPage("Could not save file on phone storage.", isError = true)
        }
    }

    private fun serveUploadPage(statusMessage: String, isError: Boolean = false): Response {
        val maxMb = (maxSizeBytes / (1024 * 1024)).coerceAtLeast(1)
        val statusHtml = if (statusMessage.isNotBlank()) {
            val bg = if (isError) "rgba(251,113,133,0.14)" else "rgba(52,211,153,0.14)"
            val fg = if (isError) "#FB7185" else "#34D399"
            val br = if (isError) "rgba(251,113,133,0.38)" else "rgba(52,211,153,0.38)"
            """<div style="padding:12px 14px;border-radius:12px;margin-bottom:16px;background:$bg;color:$fg;border:1px solid $br;font-weight:600;">${escapeHtml(statusMessage)}</div>"""
        } else ""

        val html = """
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
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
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
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val url = intent?.getStringExtra(EXTRA_URL).orEmpty()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Local Web Receive", NotificationManager.IMPORTANCE_LOW)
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
        val chosenPort = LanServerRegistry.findAvailablePort(port, LanServerRegistry.SAFE_HTTP_PORT_RANGE)
        val url = "http://$resolvedHost:$chosenPort"
        val srv = LocalWebReceiveServer(
            context = context.applicationContext,
            port = chosenPort,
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
        srv.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
        server = srv
        LanServerRegistry.registerServerStarted(
            context = context,
            serviceId = LanServerRegistry.SERVICE_WEB_RECEIVE,
            serviceLabel = "Receive from any device",
            port = chosenPort,
            preferredIp = resolvedHost
        )
        _state.value = WebReceiveServerState(
            isRunning = true,
            url = url,
            port = chosenPort,
            pin4 = pin,
            maxFileSizeMb = maxFileSizeMb,
            receivedCount = 0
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
        LanServerRegistry.registerServerStopped(context, LanServerRegistry.SERVICE_WEB_RECEIVE)
        WebReceiveForegroundService.stop(context)
        _state.value = WebReceiveServerState(isRunning = false)
    }
}
