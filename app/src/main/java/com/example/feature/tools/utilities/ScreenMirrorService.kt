package com.example.feature.tools.utilities

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.network.LanServerRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference

/**
 * Local Wi-Fi Screen Mirror service (foregroundServiceType="mediaProjection").
 * Captures frames via MediaProjection + VirtualDisplay and serves an MJPEG stream
 * bound to 0.0.0.0 on ports 8080–8099 (trying 8088 first) for any browser on the same Wi-Fi.
 */
class ScreenMirrorService : Service() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private val latestJpeg = AtomicReference<ByteArray?>(null)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMirroring()
            return START_NOT_STICKY
        }

        createChannel()
        val notif = buildNotification(PREFERRED_PORT)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrDefault(false)
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }

        if (resultCode != Activity.RESULT_OK || data == null) {
            stopMirroring()
            return START_NOT_STICKY
        }

        startCaptureAndServer(resultCode, data)
        return START_NOT_STICKY
    }

    private fun startCaptureAndServer(resultCode: Int, data: Intent) {
        runCatching {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val proj = mpm.getMediaProjection(resultCode, data) ?: return
            projection = proj

            val dm = resources.displayMetrics
            val width = (dm.widthPixels / 2).coerceIn(360, 720)
            val height = (dm.heightPixels / 2).coerceIn(640, 1280)
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader

            reader.setOnImageAvailableListener({ r ->
                val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val plane = img.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val bmp = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
                    bmp.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(bmp, 0, 0, width, height)
                    val baos = ByteArrayOutputStream()
                    cropped.compress(Bitmap.CompressFormat.JPEG, 70, baos)
                    latestJpeg.set(baos.toByteArray())
                    cropped.recycle()
                    bmp.recycle()
                } catch (_: Throwable) {
                } finally {
                    img.close()
                }
            }, null)

            virtualDisplay = proj.createVirtualDisplay(
                "A2ZScreenMirror",
                width,
                height,
                dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                null
            )

            _isMirroring.value = true
            startHttpServer()
        }.onFailure {
            stopMirroring()
        }
    }

    private fun startHttpServer() {
        serverJob?.cancel()
        serverJob = scope.launch {
            runCatching {
                val (ss, boundPort) = LanServerRegistry.openBoundServerSocket(PREFERRED_PORT)
                serverSocket = ss
                _activePort.value = boundPort
                LanServerRegistry.registerServerStarted(
                    context = applicationContext,
                    serviceId = LanServerRegistry.SERVICE_SCREEN_MIRROR,
                    serviceLabel = "Screen Mirror",
                    port = boundPort
                )
                updateNotification(boundPort)
                while (isActive && !ss.isClosed) {
                    val client = ss.accept()
                    launch { handleClient(client, boundPort) }
                }
            }.onFailure {
                stopMirroring()
            }
        }
    }

    private suspend fun handleClient(socket: Socket, port: Int) {
        runCatching {
            socket.use { s ->
                val clientIp = s.inetAddress?.hostAddress
                val reqLine = s.getInputStream().bufferedReader().readLine().orEmpty()
                val parts = reqLine.split(" ")
                val method = parts.getOrNull(0).orEmpty().ifBlank { "GET" }
                val path = parts.getOrNull(1).orEmpty().ifBlank { "/" }
                val out = s.getOutputStream()

                when {
                    path.startsWith("/health") -> {
                        val json = LanServerRegistry.healthJsonResponse("Screen Mirror", port).toByteArray(Charsets.UTF_8)
                        val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${json.size}\r\nConnection: close\r\n\r\n"
                        out.write(resp.toByteArray(Charsets.UTF_8))
                        out.write(json)
                        out.flush()
                        LanServerRegistry.recordIncomingRequest(
                            serviceId = LanServerRegistry.SERVICE_SCREEN_MIRROR,
                            serviceLabel = "Screen Mirror",
                            clientIp = clientIp,
                            method = method,
                            path = path,
                            statusCode = 200
                        )
                    }
                    path.startsWith("/stream") -> {
                        LanServerRegistry.recordIncomingRequest(
                            serviceId = LanServerRegistry.SERVICE_SCREEN_MIRROR,
                            serviceLabel = "Screen Mirror",
                            clientIp = clientIp,
                            method = method,
                            path = path,
                            statusCode = 200
                        )
                        val header = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: multipart/x-mixed-replace; boundary=frame\r\n")
                            append("Cache-Control: no-cache\r\n\r\n")
                        }
                        out.write(header.toByteArray(Charsets.UTF_8))
                        out.flush()
                        while (_isMirroring.value && !s.isClosed) {
                            val frame = latestJpeg.get()
                            if (frame != null) {
                                val part = "--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.size}\r\n\r\n"
                                out.write(part.toByteArray(Charsets.UTF_8))
                                out.write(frame)
                                out.write("\r\n".toByteArray(Charsets.UTF_8))
                                out.flush()
                            }
                            delay(80L)
                        }
                    }
                    else -> {
                        LanServerRegistry.recordIncomingRequest(
                            serviceId = LanServerRegistry.SERVICE_SCREEN_MIRROR,
                            serviceLabel = "Screen Mirror",
                            clientIp = clientIp,
                            method = method,
                            path = path,
                            statusCode = 200
                        )
                        val html = """
                            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                            <title>A2Z DroidHub Mirror</title>
                            <style>body{margin:0;background:#0B0C10;display:flex;align-items:center;justify-content:center;height:100vh}img{max-width:100%;max-height:100vh;border-radius:12px}</style>
                            </head><body><img src="/stream" alt="Screen Mirror"/></body></html>
                        """.trimIndent().toByteArray(Charsets.UTF_8)
                        val resp = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n"
                        out.write(resp.toByteArray(Charsets.UTF_8))
                        out.write(html)
                        out.flush()
                    }
                }
            }
        }
    }

    private fun stopMirroring() {
        _isMirroring.value = false
        _activePort.value = 0
        serverJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
        LanServerRegistry.registerServerStopped(applicationContext, LanServerRegistry.SERVICE_SCREEN_MIRROR)
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { projection?.stop() }
        androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        _isMirroring.value = false
        _activePort.value = 0
        serverJob?.cancel()
        runCatching { serverSocket?.close() }
        LanServerRegistry.registerServerStopped(applicationContext, LanServerRegistry.SERVICE_SCREEN_MIRROR)
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { projection?.stop() }
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Wi-Fi Screen Mirror", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(port: Int): Notification {
        val stopPending = PendingIntent.getService(
            this,
            302,
            Intent(this, ScreenMirrorService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Screen Mirror active")
            .setContentText("Streaming to local Wi-Fi browser on port $port")
            .setOngoing(true)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private fun updateNotification(port: Int) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(port))
        }
    }

    companion object {
        const val PREFERRED_PORT = 8088
        private const val CHANNEL_ID = "a2z_screen_mirror_channel"
        private const val NOTIF_ID = 7206
        private const val ACTION_STOP = "com.example.mirror.STOP"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA = "result_data"

        private val _isMirroring = MutableStateFlow(false)
        val isMirroring: StateFlow<Boolean> = _isMirroring

        private val _activePort = MutableStateFlow(0)
        val activePort: StateFlow<Int> = _activePort

        fun start(context: Context, resultCode: Int, data: Intent) {
            runCatching {
                val intent = Intent(context, ScreenMirrorService::class.java).apply {
                    putExtra(EXTRA_RESULT_CODE, resultCode)
                    putExtra(EXTRA_DATA, data)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, ScreenMirrorService::class.java).apply { action = ACTION_STOP })
            }
        }
    }
}
