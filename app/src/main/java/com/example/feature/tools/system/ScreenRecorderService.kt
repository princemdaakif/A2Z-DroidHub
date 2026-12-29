package com.example.feature.tools.system

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 18) Screen Recorder (MediaProjection + MediaRecorder) with 720p/1080p quality,
 * optional microphone audio, and floating Stop button. Saves to app Movies directory.
 */
class ScreenRecorderService : Service() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var timerJob: Job? = null
    private var wm: WindowManager? = null
    private var stopPillView: TextView? = null
    private var currentFile: File? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRecordingCleanly()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        val quality = intent?.getStringExtra(EXTRA_QUALITY) ?: "1080P"
        val withMic = intent?.getBooleanExtra(EXTRA_WITH_MIC, true) ?: true

        val started = runCatching {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = mpm.getMediaProjection(resultCode, resultData)
            startMediaRecorder(quality, withMic)
            true
        }.getOrDefault(false)

        if (!started) {
            _lastError.value = "Could not start screen recorder on this device"
            stopRecordingCleanly()
            return START_NOT_STICKY
        }

        _isRecording.value = true
        _lastError.value = null
        _elapsedSec.value = 0
        attachFloatingStopButton()

        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                _elapsedSec.value += 1
                stopPillView?.text = "■ REC ${formatRecTime(_elapsedSec.value)}"
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun startMediaRecorder(quality: String, withMic: Boolean) {
        val dm = resources.displayMetrics
        val targetWidth = if (quality == "720P") 720 else 1080
        val aspect = dm.heightPixels.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat()
        val width = (targetWidth / 2) * 2
        val height = (((targetWidth * aspect).toInt().coerceIn(720, 2400)) / 2) * 2

        val dir = recordingsDir(this)
        dir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(dir, "ScreenRec_$stamp.mp4")
        currentFile = outFile

        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else MediaRecorder()
        if (withMic) {
            runCatching { mr.setAudioSource(MediaRecorder.AudioSource.MIC) }
        }
        mr.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setOutputFile(outFile.absolutePath)
        mr.setVideoSize(width, height)
        mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        if (withMic) {
            runCatching {
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                mr.setAudioEncodingBitRate(128_000)
                mr.setAudioSamplingRate(44100)
            }
        }
        mr.setVideoEncodingBitRate(if (quality == "720P") 4_000_000 else 8_000_000)
        mr.setVideoFrameRate(30)
        mr.prepare()

        recorder = mr
        virtualDisplay = projection?.createVirtualDisplay(
            "DroidHubRecorder",
            width,
            height,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            mr.surface,
            null,
            null
        )
        mr.start()
    }

    private fun attachFloatingStopButton() {
        if (!Settings.canDrawOverlays(this)) return
        wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val pill = TextView(this).apply {
            text = "■ REC 00:00"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(28, 14, 28, 14)
            background = GradientDrawable().apply {
                setColor(Color.argb(230, 198, 40, 40))
                cornerRadius = 40f
            }
            setOnClickListener { stopRecordingCleanly() }
        }
        @Suppress("DEPRECATION")
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 140
        }
        runCatching {
            wm?.addView(pill, params)
            stopPillView = pill
        }
    }

    private fun stopRecordingCleanly() {
        timerJob?.cancel()
        stopPillView?.let { runCatching { wm?.removeView(it) } }
        stopPillView = null
        runCatching { recorder?.stop() }
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { projection?.stop() }
        projection = null
        currentFile?.takeIf { it.exists() && it.length() > 0L }?.let {
            _lastSavedPath.value = it.absolutePath
        }
        _isRecording.value = false
        androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        timerJob?.cancel()
        stopPillView?.let { runCatching { wm?.removeView(it) } }
        stopPillView = null
        runCatching { recorder?.release() }
        runCatching { virtualDisplay?.release() }
        runCatching { projection?.stop() }
        _isRecording.value = false
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Screen Recorder", NotificationManager.IMPORTANCE_LOW))
        }
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, ScreenRecorderService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Recording screen")
            .setContentText("Tap Stop to finish and save recording")
            .setOngoing(true)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    private fun formatRecTime(sec: Int): String = String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)

    companion object {
        private const val CHANNEL_ID = "a2z_screen_rec_ch"
        private const val NOTIF_ID = 7418
        private const val ACTION_STOP = "com.example.recorder.STOP"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_QUALITY = "quality"
        private const val EXTRA_WITH_MIC = "with_mic"

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _elapsedSec = MutableStateFlow(0)
        val elapsedSec: StateFlow<Int> = _elapsedSec.asStateFlow()

        private val _lastSavedPath = MutableStateFlow<String?>(null)
        val lastSavedPath: StateFlow<String?> = _lastSavedPath.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        fun recordingsDir(context: Context): File =
            File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "DroidHubRecordings")

        fun start(context: Context, resultCode: Int, data: Intent, quality: String, withMic: Boolean) {
            val intent = Intent(context, ScreenRecorderService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_QUALITY, quality)
                putExtra(EXTRA_WITH_MIC, withMic)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, ScreenRecorderService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}
