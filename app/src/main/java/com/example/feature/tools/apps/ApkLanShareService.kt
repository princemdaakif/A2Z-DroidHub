package com.example.feature.tools.apps

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.network.LanServerRegistry
import com.example.feature.tools.InstalledAppRecord
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground Service keeping APK Share over Wi-Fi alive in the background across screen-off
 * and app switches, binding 0.0.0.0 inside safe browser ports 8080..8099 with WifiLock/WakeLock.
 */
class ApkLanShareService : Service() {

    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServerAndSelf()
            return START_NOT_STICKY
        }

        val appName = intent?.getStringExtra(EXTRA_APP_NAME).orEmpty().ifBlank { "App" }
        val versionName = intent?.getStringExtra(EXTRA_APP_VERSION).orEmpty()
        val apkPath = intent?.getStringExtra(EXTRA_APK_PATH).orEmpty()

        val startFgOk = startForegroundCompat("Preparing APK Share for $appName…")
        if (!startFgOk) {
            ApkLanShareController.reportError("Foreground service could not start.")
            stopSelf()
            return START_NOT_STICKY
        }

        executor.execute {
            runCatching {
                stopServerOnly()
                val apkFile = File(apkPath)
                if (!apkFile.exists() || !apkFile.canRead()) {
                    throw IllegalStateException("Cannot read APK for $appName")
                }

                val snap = LanServerRegistry.refreshNetworkSnapshot(applicationContext)
                val hostIp = snap.preferred?.ipAddress
                    ?: throw IllegalStateException("Connect to Wi-Fi, turn on Hotspot, or plug in USB tethering first.")

                val (ss, port) = LanServerRegistry.openBoundServerSocket(LanServerRegistry.PORT_MIN)
                serverSocket = ss
                running.set(true)

                LanServerRegistry.registerServerStarted(
                    context = applicationContext,
                    serviceId = LanServerRegistry.SERVICE_APK_SHARE,
                    serviceLabel = "APK Share",
                    port = port,
                    preferredIp = hostIp
                )

                val baseUrl = "http://$hostIp:$port"
                ApkLanShareController.updateRunning(appName = appName, url = baseUrl, port = port)
                updateNotification("Sharing $appName at $baseUrl")

                val safeName = appName.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk"
                while (running.get() && !ss.isClosed) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    executor.execute {
                        handleClient(client, appName, versionName, safeName, apkFile, port)
                    }
                }
            }.onFailure { err ->
                ApkLanShareController.reportError(err.localizedMessage ?: "APK Share error")
                stopServerAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun handleClient(
        sock: java.net.Socket,
        appName: String,
        versionName: String,
        safeName: String,
        apkFile: File,
        port: Int
    ) {
        runCatching {
            sock.use { s ->
                val clientIp = s.inetAddress?.hostAddress
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val reqLine = reader.readLine().orEmpty()
                val parts = reqLine.split(" ")
                val method = parts.getOrNull(0).orEmpty().ifBlank { "GET" }
                val path = parts.getOrNull(1).orEmpty().ifBlank { "/" }
                val out = s.getOutputStream()

                when {
                    path.startsWith("/health") -> {
                        val json = LanServerRegistry.healthJsonResponse("APK Share", port).toByteArray(Charsets.UTF_8)
                        val header = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/json; charset=utf-8\r\n" +
                            "Content-Length: ${json.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(header.toByteArray(Charsets.UTF_8))
                        out.write(json)
                        out.flush()
                        LanServerRegistry.recordIncomingRequest(
                            serviceId = LanServerRegistry.SERVICE_APK_SHARE,
                            serviceLabel = "APK Share",
                            clientIp = clientIp,
                            method = method,
                            path = path,
                            statusCode = 200
                        )
                    }
                    path.startsWith("/download") -> {
                        val header = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/vnd.android.package-archive\r\n" +
                            "Content-Disposition: attachment; filename=\"$safeName\"\r\n" +
                            "Content-Length: ${apkFile.length()}\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(header.toByteArray(Charsets.UTF_8))
                        apkFile.inputStream().use { it.copyTo(out) }
                        out.flush()
                        ApkLanShareController.incrementDownloads()
                        LanServerRegistry.recordIncomingRequest(
                            serviceId = LanServerRegistry.SERVICE_APK_SHARE,
                            serviceLabel = "APK Share",
                            clientIp = clientIp,
                            method = method,
                            path = path,
                            statusCode = 200
                        )
                    }
                    else -> {
                        val sizeLabel = "%.1f MB".format(apkFile.length() / (1024.0 * 1024.0))
                        val html = """
                            <!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                            <title>$appName - A2Z DroidHub</title>
                            <style>:root{color-scheme:dark}body{font-family:system-ui,-apple-system,sans-serif;background:#0B0C10;color:#F3F4F6;min-height:92vh;display:flex;align-items:center;justify-content:center;margin:0;padding:18px}
                            .card{background:#14161D;border:1px solid #222634;border-radius:20px;padding:28px 22px;max-width:420px;width:100%;text-align:center}
                            .badge{display:inline-block;padding:4px 10px;border-radius:999px;background:rgba(56,189,248,0.14);color:#38BDF8;font-size:12px;font-weight:700;margin-bottom:10px}
                            h2{margin:6px 0 4px;font-size:22px}.meta{color:#9CA3AF;font-size:14px;margin-bottom:22px}
                            a.btn{display:block;padding:14px 24px;background:#38BDF8;color:#0B0C10;text-decoration:none;border-radius:14px;font-weight:700;font-size:15px}
                            .foot{color:#6B7280;font-size:12px;margin-top:20px}</style></head>
                            <body><div class="card"><div class="badge">APK WI-FI SHARE</div><h2>$appName</h2>
                            <div class="meta">Version $versionName · $sizeLabel</div>
                            <a class="btn" href="/download">Download APK</a>
                            <div class="foot">Direct local Wi-Fi transfer via A2Z DroidHub · No app needed</div></div></body></html>
                        """.trimIndent().toByteArray(Charsets.UTF_8)
                        val header = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${html.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(header.toByteArray(Charsets.UTF_8))
                        out.write(html)
                        out.flush()
                        LanServerRegistry.recordIncomingRequest(
                            serviceId = LanServerRegistry.SERVICE_APK_SHARE,
                            serviceLabel = "APK Share",
                            clientIp = clientIp,
                            method = method,
                            path = path,
                            statusCode = 200
                        )
                    }
                }
            }
        }
    }

    private fun stopServerOnly() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        LanServerRegistry.registerServerStopped(applicationContext, LanServerRegistry.SERVICE_APK_SHARE)
    }

    private fun stopServerAndSelf() {
        stopServerOnly()
        ApkLanShareController.markStopped()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        stopServerOnly()
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun buildNotification(text: String): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "APK Wi-Fi Share", NotificationManager.IMPORTANCE_LOW)
        )
        val openPi = PendingIntent.getActivity(
            this,
            312,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_ROUTE, "tool/apk_lan_share"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPi = PendingIntent.getService(
            this,
            313,
            Intent(this, ApkLanShareService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("APK Share over Wi-Fi")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    private fun updateNotification(text: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(text))
        }
    }

    private fun startForegroundCompat(text: String): Boolean {
        val notif = buildNotification(text)
        return runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                    try {
                        startForeground(
                            NOTIF_ID,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                        )
                    } catch (_: SecurityException) {
                        startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    }
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                }
                else -> startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrDefault(false)
    }

    companion object {
        private const val CHANNEL_ID = "a2z_apk_share_channel"
        private const val NOTIF_ID = 7112
        private const val ACTION_START = "com.example.apps.APK_SHARE_START"
        private const val ACTION_STOP = "com.example.apps.APK_SHARE_STOP"
        private const val EXTRA_APP_NAME = "app_name"
        private const val EXTRA_APP_VERSION = "app_version"
        private const val EXTRA_APK_PATH = "apk_path"

        fun start(context: Context, app: InstalledAppRecord) {
            runCatching {
                val intent = Intent(context, ApkLanShareService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_APP_NAME, app.name)
                    putExtra(EXTRA_APP_VERSION, app.versionName)
                    putExtra(EXTRA_APK_PATH, app.sourceApkPath)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, ApkLanShareService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}

object ApkLanShareController {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(LanShareState())
    val state: kotlinx.coroutines.flow.StateFlow<LanShareState> = _state

    fun updateRunning(appName: String, url: String, port: Int) {
        _state.value = LanShareState(
            isRunning = true,
            appName = appName,
            url = url,
            port = port,
            downloadsServed = 0,
            error = null
        )
    }

    fun incrementDownloads() {
        _state.value = _state.value.copy(downloadsServed = _state.value.downloadsServed + 1)
    }

    fun reportError(message: String) {
        _state.value = LanShareState(error = message)
    }

    fun markStopped() {
        _state.value = LanShareState()
    }
}
