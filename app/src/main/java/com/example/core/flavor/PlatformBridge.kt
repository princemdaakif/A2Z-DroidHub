package com.example.core.flavor

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.role.RoleManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.example.data.local.NotificationLogDao
import com.example.feature.tools.system.DroidHubAccessibilityService
import com.example.feature.tools.system.DroidHubNotificationListenerService
import com.example.feature.tools.system.EmergencySosHelper
import com.example.feature.tools.system.FindMyPhoneAlarmPlayer
import com.example.feature.transfer.CategoryRestoreResult
import com.example.feature.transfer.CloneCategory
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Full-feature platform bridge exposing SMS Phone Clone, Emergency SMS, Find My Phone SMS,
 * Accessibility actions, and NotificationListenerService features.
 */
object PlatformBridge {
    val isFullVersion: Boolean = true

    val extraDangerousPermissions: Set<String> = setOf(
        Manifest.permission.READ_SMS,
        Manifest.permission.SEND_SMS
    )

    val clonePersonalDataPermissions: Array<String> = arrayOf(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.READ_SMS,
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR
    )

    val sosPermissions: Array<String> = arrayOf(
        Manifest.permission.SEND_SMS,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.CALL_PHONE
    )

    val findByRingPermissions: Array<String> = arrayOf(
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.ACCESS_FINE_LOCATION
    )

    val smsPermissionFilterKey: String? = "READ_SMS"

    val isAccessibilityConnected: StateFlow<Boolean>
        get() = DroidHubAccessibilityService.isConnected

    val isNotificationListenerConnected: StateFlow<Boolean>
        get() = DroidHubNotificationListenerService.isConnected

    val activeNotificationCount: StateFlow<Int>
        get() = DroidHubNotificationListenerService.activeCount

    fun getDefaultSmsPackage(context: Context): String? =
        runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()

    fun isDefaultSmsApp(context: Context): Boolean =
        runCatching { Telephony.Sms.getDefaultSmsPackage(context) == context.packageName }.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun createRequestDefaultSmsIntent(context: Context): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS) && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
                rm.createRequestRoleIntent(RoleManager.ROLE_SMS)
            } else null
        } else {
            Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).apply {
                putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, context.packageName)
            }
        }
    }

    fun hasReadSmsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun querySmsCount(context: Context): Int {
        if (!hasReadSmsPermission(context)) return 0
        return runCatching {
            context.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("_id"), null, null, null)?.use { it.count } ?: 0
        }.getOrDefault(0)
    }

    fun exportSmsJson(context: Context): JSONArray {
        val arr = JSONArray()
        if (!hasReadSmsPermission(context)) return arr
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { c ->
                var cap = 0
                while (c.moveToNext() && cap++ < 2500) {
                    arr.put(
                        JSONObject().apply {
                            put("address", c.getString(0).orEmpty())
                            put("body", c.getString(1).orEmpty())
                            put("date", c.getLong(2))
                            put("type", c.getInt(3))
                            put("read", c.getInt(4))
                        }
                    )
                }
            }
        }
        return arr
    }

    fun restoreSmsMessages(context: Context, file: File): CategoryRestoreResult {
        if (!isDefaultSmsApp(context)) {
            return CategoryRestoreResult(CloneCategory.SMS_MMS, failed = 1)
        }
        val existingKeys = mutableSetOf<String>()
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE, Telephony.Sms.BODY),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val addr = c.getString(0).orEmpty().trim()
                    val dt = c.getLong(1)
                    val bodyHash = c.getString(2).orEmpty().hashCode()
                    existingKeys += "$addr:$dt:$bodyHash"
                }
            }
        }
        var restored = 0
        var skipped = 0
        var failed = 0
        val arr = runCatching { JSONArray(file.readText()) }.getOrDefault(JSONArray())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val addr = obj.optString("address").trim()
            val body = obj.optString("body")
            val dt = obj.optLong("date")
            val key = "$addr:$dt:${body.hashCode()}"
            if (key in existingKeys) {
                skipped++
                continue
            }
            val cv = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, addr)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, dt)
                put(Telephony.Sms.TYPE, obj.optInt("type", Telephony.Sms.MESSAGE_TYPE_INBOX))
                put(Telephony.Sms.READ, obj.optInt("read", 1))
            }
            runCatching {
                context.contentResolver.insert(Telephony.Sms.CONTENT_URI, cv)
                restored++
                existingKeys += key
            }.onFailure { failed++ }
        }
        return CategoryRestoreResult(CloneCategory.SMS_MMS, restored, skipped, failed)
    }

    fun buildSmsXml(context: Context): Pair<String, Int> {
        if (!hasReadSmsPermission(context)) return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<smses>\n</smses>\n" to 0
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<smses>\n")
        var count = 0
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.BODY),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { c ->
                val aIdx = c.getColumnIndex(Telephony.Sms.ADDRESS)
                val dIdx = c.getColumnIndex(Telephony.Sms.DATE)
                val tIdx = c.getColumnIndex(Telephony.Sms.TYPE)
                val bIdx = c.getColumnIndex(Telephony.Sms.BODY)
                while (c.moveToNext() && count < 2000) {
                    val addr = escapeXml(c.getString(aIdx).orEmpty())
                    val date = c.getLong(dIdx)
                    val type = c.getInt(tIdx)
                    val body = escapeXml(c.getString(bIdx).orEmpty())
                    sb.appendLine("""  <sms address="$addr" date="$date" type="$type" body="$body" />""")
                    count++
                }
            }
        }
        sb.appendLine("</smses>")
        return sb.toString() to count
    }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    fun performGlobalHome(): Boolean =
        DroidHubAccessibilityService.performGlobal(AccessibilityService.GLOBAL_ACTION_HOME)

    fun performGlobalBack(): Boolean =
        DroidHubAccessibilityService.performGlobal(AccessibilityService.GLOBAL_ACTION_BACK)

    fun performGlobalRecents(): Boolean =
        DroidHubAccessibilityService.performGlobal(AccessibilityService.GLOBAL_ACTION_RECENTS)

    fun performGlobalLockScreen(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            DroidHubAccessibilityService.performGlobal(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        } else false

    fun performGlobalTakeScreenshot(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            DroidHubAccessibilityService.performGlobal(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else false

    suspend fun deliverSummaryDigest(context: Context, notifDao: NotificationLogDao): Int =
        DroidHubNotificationListenerService.deliverSummaryDigest(context, notifDao)

    fun triggerEmergencySos(
        context: Context,
        contactsCsv: String,
        callNumber: String,
        testOnly: Boolean
    ): String = EmergencySosHelper.triggerSos(context, contactsCsv, callNumber, testOnly)

    fun startFindPhoneRing(context: Context) {
        FindMyPhoneAlarmPlayer.startFullVolumeRing(context)
    }

    fun stopFindPhoneRing(context: Context) {
        FindMyPhoneAlarmPlayer.stop(context)
    }
}
