package com.example.feature.tools.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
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
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import java.util.Locale

/**
 * Find My Phone by Ring SMS receiver: when enabled, listens for the user's secret trigger word
 * from a trusted number, rings at full volume on the alarm stream, and replies with last location if allowed.
 */
class FindMyPhoneSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP_RING -> {
                FindMyPhoneAlarmPlayer.stop(context)
                return
            }
            Telephony.Sms.Intents.SMS_RECEIVED_ACTION -> {
                val cfg = SystemToolsPrefs(context.applicationContext).getToolsSnapshot()
                if (!cfg.findByRingEnabled) return
                val triggerWord = cfg.findByRingTriggerWord.trim()
                if (triggerWord.length < 3) return
                val trusted = cfg.findByRingTrustedNumbersCsv
                    .split(",")
                    .map { normalizePhone(it) }
                    .filter { it.length >= 6 }
                if (trusted.isEmpty()) return

                val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
                for (msg in msgs) {
                    val sender = normalizePhone(msg.originatingAddress.orEmpty())
                    val body = msg.messageBody.orEmpty()
                    val isTrusted = trusted.any { sender.endsWith(it) || it.endsWith(sender) }
                    if (isTrusted && body.contains(triggerWord, ignoreCase = true)) {
                        FindMyPhoneAlarmPlayer.startFullVolumeRing(context.applicationContext)
                        val replyLoc = EmergencySosHelper.buildLocationLink(context.applicationContext)
                        val replyText = if (replyLoc != null) {
                            "A2Z DroidHub: Phone is ringing now. Location: $replyLoc"
                        } else {
                            "A2Z DroidHub: Phone is ringing now (location unavailable)."
                        }
                        msg.originatingAddress?.let {
                            EmergencySosHelper.sendSmsSafe(context.applicationContext, it, replyText)
                        }
                        break
                    }
                }
            }
        }
    }

    private fun normalizePhone(raw: String): String = raw.filter { it.isDigit() }

    companion object {
        const val ACTION_STOP_RING = "com.example.findmyphone.STOP_RING"
    }
}

object FindMyPhoneAlarmPlayer {
    private const val CHANNEL_ID = "a2z_find_phone_ch"
    private const val NOTIF_ID = 7424
    private var mediaPlayer: MediaPlayer? = null

    fun startFullVolumeRing(context: Context) {
        stop(context)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.let {
            val maxVol = it.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            runCatching { it.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0) }
        }
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        runCatching {
            mediaPlayer = MediaPlayer().apply {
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
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Find My Phone Ring", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val stopPi = PendingIntent.getBroadcast(
            context, 1, Intent(context, FindMyPhoneSmsReceiver::class.java).apply {
                action = FindMyPhoneSmsReceiver.ACTION_STOP_RING
            }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Find My Phone is ringing")
            .setContentText("Triggered by your trusted SMS word. Tap Stop to silence.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .addAction(0, "Stop ringing", stopPi)
            .build()
        nm.notify(NOTIF_ID, notif)
    }

    fun stop(context: Context) {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(NOTIF_ID)
    }
}

/**
 * Emergency SOS helper: sends location SMS to trusted contacts and dials/calls emergency number.
 */
object EmergencySosHelper {

    @SuppressLint("MissingPermission")
    fun buildLocationLink(context: Context): String? {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val best: Location? = lm.getProviders(true)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        return best?.let {
            String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", it.latitude, it.longitude)
        }
    }

    @Suppress("DEPRECATION")
    fun sendSmsSafe(context: Context, number: String, message: String): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        return runCatching {
            val sms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            sms?.sendTextMessage(number.trim(), null, message, null, null)
            true
        }.getOrDefault(false)
    }

    fun triggerSos(context: Context, contactsCsv: String, callNumber: String, testOnly: Boolean = false): String {
        val contacts = contactsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val loc = buildLocationLink(context)
        val body = buildString {
            append("EMERGENCY SOS from A2Z DroidHub.")
            if (loc != null) append(" My location: $loc") else append(" Location unavailable.")
        }
        if (testOnly) {
            return "Test SOS ready — would message ${contacts.size} contact(s): \"$body\""
        }
        var sentCount = 0
        contacts.forEach { num ->
            if (sendSmsSafe(context, num, body)) sentCount++
        }
        if (callNumber.isNotBlank()) {
            val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            val callIntent = Intent(if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:${callNumber.trim()}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(callIntent) }
        }
        return "SOS triggered: sent SMS to $sentCount/${contacts.size} contact(s)"
    }
}
