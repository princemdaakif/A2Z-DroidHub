package com.example.core.flavor

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.example.data.local.NotificationLogDao
import com.example.feature.transfer.CategoryRestoreResult
import com.example.feature.transfer.CloneCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File
import java.util.Locale

/**
 * Lite-flavor bridge providing safe fallback implementations for restricted features.
 */
object PlatformBridge {
    val isFullVersion: Boolean = false

    val extraDangerousPermissions: Set<String> = emptySet()

    val clonePersonalDataPermissions: Array<String> = arrayOf(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR
    )

    val sosPermissions: Array<String> = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.CALL_PHONE
    )

    val findByRingPermissions: Array<String> = emptyArray()

    val smsPermissionFilterKey: String? = null

    private val _falseFlow = MutableStateFlow(false)
    private val _zeroFlow = MutableStateFlow(0)

    val isAccessibilityConnected: StateFlow<Boolean> = _falseFlow.asStateFlow()
    val isNotificationListenerConnected: StateFlow<Boolean> = _falseFlow.asStateFlow()
    val activeNotificationCount: StateFlow<Int> = _zeroFlow.asStateFlow()

    fun getDefaultSmsPackage(context: Context): String? = runCatching {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    }.getOrNull()

    fun isDefaultSmsApp(context: Context): Boolean = false

    fun createRequestDefaultSmsIntent(context: Context): Intent? = null

    fun hasReadSmsPermission(context: Context): Boolean = false

    fun querySmsCount(context: Context): Int = 0

    fun exportSmsJson(context: Context): JSONArray = JSONArray()

    fun restoreSmsMessages(context: Context, file: File): CategoryRestoreResult =
        CategoryRestoreResult(CloneCategory.SMS_MMS, skipped = 1)

    fun buildSmsXml(context: Context): Pair<String, Int> =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<smses>\n</smses>\n" to 0

    fun performGlobalHome(): Boolean = false
    fun performGlobalBack(): Boolean = false
    fun performGlobalRecents(): Boolean = false
    fun performGlobalLockScreen(): Boolean = false
    fun performGlobalTakeScreenshot(): Boolean = false

    suspend fun deliverSummaryDigest(context: Context, notifDao: NotificationLogDao): Int = 0

    @SuppressLint("MissingPermission")
    fun triggerEmergencySos(
        context: Context,
        contactsCsv: String,
        callNumber: String,
        testOnly: Boolean
    ): String {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val loc = if (hasFine || hasCoarse) {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val best: Location? = lm?.getProviders(true)
                ?.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                ?.maxByOrNull { it.time }
            best?.let { String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", it.latitude, it.longitude) }
        } else null

        if (testOnly) {
            return if (callNumber.isNotBlank()) {
                "Test SOS ready — would dial ${callNumber.trim()} (SMS alerts available in the Full version)${loc?.let { " · $it" } ?: ""}"
            } else {
                "Automatic SMS alerts are available in the Full version. Set an emergency call number to place a quick call."
            }
        }
        if (callNumber.isNotBlank()) {
            val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            val callIntent = Intent(if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:${callNumber.trim()}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(callIntent) }
            return "Calling emergency number ${callNumber.trim()} (SMS alerts available in the Full version)"
        }
        return "Automatic SMS alerts are available in the Full version."
    }

    private var liteRingPlayer: MediaPlayer? = null

    fun startFindPhoneRing(context: Context) {
        stopFindPhoneRing(context)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.let {
            val maxVol = it.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            runCatching { it.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0) }
        }
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        runCatching {
            liteRingPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        }
    }

    fun stopFindPhoneRing(context: Context) {
        runCatching { liteRingPlayer?.stop() }
        runCatching { liteRingPlayer?.release() }
        liteRingPlayer = null
    }
}
