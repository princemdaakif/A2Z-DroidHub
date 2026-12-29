package com.example.feature.tools.device

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.log10
import kotlin.math.sqrt

@Immutable
data class DecibelSnapshot(
    val isRunning: Boolean = false,
    val currentDb: Float = 0f,
    val minDb: Float = 0f,
    val maxDb: Float = 0f,
    val avgDb: Float = 0f,
    val history: List<Float> = emptyList()
)

/**
 * Foreground service (microphone type) that measures live sound pressure level (approx dB SPL)
 * locally without recording or saving any audio.
 */
class DecibelMeterService : Service() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var captureJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCapture()
                AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESET -> {
                _snapshot.value = DecibelSnapshot(isRunning = captureJob?.isActive == true)
            }
            else -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundWithNotification("Measuring sound level…")
                startCapture()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopCapture()
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundWithNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Decibel Meter", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, DecibelMeterService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("A2Z DroidHub Decibel Meter")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCapture() {
        if (captureJob?.isActive == true) return
        captureJob = scope.launch {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            }.getOrNull()

            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                _snapshot.value = _snapshot.value.copy(isRunning = false)
                stopSelf()
                return@launch
            }

            val buf = ShortArray(minBuf / 2)
            var minVal = Float.MAX_VALUE
            var maxVal = 0f
            var sumVal = 0.0
            var count = 0L
            val history = ArrayDeque<Float>(60)
            var lastNotifMs = 0L

            _snapshot.value = DecibelSnapshot(isRunning = true)

            runCatching {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val s = buf[i].toDouble()
                            sumSq += s * s
                        }
                        val rms = sqrt(sumSq / read).coerceAtLeast(1.0)
                        // Reference calibration: ~90 dB SPL near full-scale 16-bit PCM
                        val db = (20.0 * log10(rms / 32767.0) + 90.0).toFloat().coerceIn(0f, 110f)
                        if (db < minVal) minVal = db
                        if (db > maxVal) maxVal = db
                        sumVal += db
                        count++
                        if (history.size >= 60) history.removeFirst()
                        history.addLast(db)

                        _snapshot.value = DecibelSnapshot(
                            isRunning = true,
                            currentDb = db,
                            minDb = if (minVal == Float.MAX_VALUE) db else minVal,
                            maxDb = maxVal,
                            avgDb = (sumVal / count).toFloat(),
                            history = history.toList()
                        )

                        val now = System.currentTimeMillis()
                        if (now - lastNotifMs >= 1_500L) {
                            lastNotifMs = now
                            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            val text = String.format(Locale.US, "Current: %.1f dB · Peak: %.1f dB", db, maxVal)
                            val updated = NotificationCompat.Builder(this@DecibelMeterService, CHANNEL_ID)
                                .setSmallIcon(R.drawable.ic_stat_droidhub)
                                .setContentTitle("A2Z DroidHub Decibel Meter")
                                .setContentText(text)
                                .setOngoing(true)
                                .build()
                            nm.notify(NOTIF_ID, updated)
                        }
                    }
                }
            }
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            _snapshot.value = _snapshot.value.copy(isRunning = false)
        }
    }

    private fun stopCapture() {
        captureJob?.cancel()
        captureJob = null
        _snapshot.value = _snapshot.value.copy(isRunning = false)
    }

    companion object {
        private const val CHANNEL_ID = "decibel_meter_channel"
        private const val NOTIF_ID = 4109
        private const val ACTION_START = "com.example.DECIBEL_START"
        private const val ACTION_STOP = "com.example.DECIBEL_STOP"
        private const val ACTION_RESET = "com.example.DECIBEL_RESET"

        private val _snapshot = MutableStateFlow(DecibelSnapshot())
        val snapshot: StateFlow<DecibelSnapshot> = _snapshot.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, DecibelMeterService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, DecibelMeterService::class.java).apply { action = ACTION_STOP }
            )
        }

        fun resetStats(context: Context) {
            if (_snapshot.value.isRunning) {
                context.startService(
                    Intent(context, DecibelMeterService::class.java).apply { action = ACTION_RESET }
                )
            } else {
                _snapshot.value = DecibelSnapshot()
            }
        }
    }
}
