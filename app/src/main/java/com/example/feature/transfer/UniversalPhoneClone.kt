package com.example.feature.transfer

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.core.flavor.FlavorFeatures
import com.example.core.flavor.PlatformBridge
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class UniversalCloneExportResult(
    val zipFile: File,
    val contactsCount: Int,
    val calendarCount: Int,
    val callsCount: Int,
    val smsCount: Int,
    val apkCount: Int
)

data class UniversalCloneImportReport(
    val contactsImported: Int = 0,
    val contactsSkipped: Int = 0,
    val calendarImported: Int = 0,
    val calendarSkipped: Int = 0,
    val callsImported: Int = 0,
    val extractedApkFiles: List<File> = emptyList(),
    val summaryMessage: String = ""
)

/**
 * Universal cross-platform Phone Clone engine using open standard file formats:
 * - Contacts: .vcf (vCard 3.0)
 * - Calendar: .ics (iCalendar 2.0)
 * - SMS & Call Logs: .xml
 * - Installed User Apps: .apk
 * Packages everything into a portable .zip transferable to any device (Android, iPhone, PC)
 * and supports idempotent import back into Android.
 */
@Singleton
class UniversalPhoneClone @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun hasPerm(p: String): Boolean =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    suspend fun exportUniversalCloneZip(
        includeContacts: Boolean = true,
        includeCalendar: Boolean = true,
        includeCalls: Boolean = true,
        includeSms: Boolean = true,
        includeApps: Boolean = true
    ): UniversalCloneExportResult = withContext(Dispatchers.IO) {
        val exportDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "DroidHub_Clone"
        ).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val zipFile = File(exportDir, "DroidHub_UniversalClone_$stamp.zip")

        var contactsCount = 0
        var calendarCount = 0
        var callsCount = 0
        var smsCount = 0
        var apkCount = 0

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            if (includeContacts && hasPerm(Manifest.permission.READ_CONTACTS)) {
                val (vcfText, count) = buildContactsVcf()
                contactsCount = count
                if (count > 0) writeTextEntry(zos, "contacts.vcf", vcfText)
            }
            if (includeCalendar && hasPerm(Manifest.permission.READ_CALENDAR)) {
                val (icsText, count) = buildCalendarIcs()
                calendarCount = count
                if (count > 0) writeTextEntry(zos, "calendar.ics", icsText)
            }
            if (includeCalls && hasPerm(Manifest.permission.READ_CALL_LOG)) {
                val (xmlText, count) = buildCallLogsXml()
                callsCount = count
                if (count > 0) writeTextEntry(zos, "call_logs.xml", xmlText)
            }
            if (FlavorFeatures.isFullVersion && includeSms && PlatformBridge.hasReadSmsPermission(context)) {
                val (xmlText, count) = PlatformBridge.buildSmsXml(context)
                smsCount = count
                if (count > 0) writeTextEntry(zos, "sms_messages.xml", xmlText)
            }
            if (includeApps) {
                apkCount = writeUserApks(zos)
            }
        }

        UniversalCloneExportResult(
            zipFile = zipFile,
            contactsCount = contactsCount,
            calendarCount = calendarCount,
            callsCount = callsCount,
            smsCount = smsCount,
            apkCount = apkCount
        )
    }

    suspend fun importFromUri(uri: Uri): UniversalCloneImportReport = withContext(Dispatchers.IO) {
        val stagingDir = File(context.cacheDir, "clone_import_${System.currentTimeMillis()}").apply { mkdirs() }
        val downloadedApkDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "DroidHub_Clone/Imported_APKs"
        ).apply { mkdirs() }

        var contactsImp = 0
        var contactsSkip = 0
        var calImp = 0
        var calSkip = 0
        var callsImp = 0
        val apks = mutableListOf<File>()

        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@withContext UniversalCloneImportReport(summaryMessage = "Could not open selected file.")

        val isZip = rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()

        if (isZip) {
            val tmpZip = File(stagingDir, "bundle.zip").apply { writeBytes(rawBytes) }
            ZipInputStream(FileInputStream(tmpZip)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = File(entry.name.replace('\\', '/')).name
                        when {
                            name.endsWith(".vcf", true) -> {
                                val text = zis.readBytes().toString(Charsets.UTF_8)
                                val (imp, skip) = importContactsVcf(text)
                                contactsImp += imp
                                contactsSkip += skip
                            }
                            name.endsWith(".ics", true) -> {
                                val text = zis.readBytes().toString(Charsets.UTF_8)
                                val (imp, skip) = importCalendarIcs(text)
                                calImp += imp
                                calSkip += skip
                            }
                            name.endsWith(".xml", true) && name.contains("call", true) -> {
                                val text = zis.readBytes().toString(Charsets.UTF_8)
                                callsImp += importCallLogsXml(text)
                            }
                            name.endsWith(".apk", true) -> {
                                val target = TransferNetworkUtils.resolveConfinedChildFile(downloadedApkDir, name)
                                target.parentFile?.mkdirs()
                                FileOutputStream(target).use { fos -> zis.copyTo(fos) }
                                apks += target
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } else {
            val text = rawBytes.toString(Charsets.UTF_8)
            when {
                text.contains("BEGIN:VCARD", ignoreCase = true) -> {
                    val (imp, skip) = importContactsVcf(text)
                    contactsImp += imp
                    contactsSkip += skip
                }
                text.contains("BEGIN:VCALENDAR", ignoreCase = true) -> {
                    val (imp, skip) = importCalendarIcs(text)
                    calImp += imp
                    calSkip += skip
                }
                text.contains("<calls", ignoreCase = true) -> {
                    callsImp += importCallLogsXml(text)
                }
            }
        }

        runCatching { stagingDir.deleteRecursively() }

        val summary = buildString {
            append("Imported: ")
            append("$contactsImp contacts ($contactsSkip skipped), ")
            append("$calImp events ($calSkip skipped), ")
            append("$callsImp calls, ")
            append("${apks.size} APKs extracted.")
        }

        UniversalCloneImportReport(
            contactsImported = contactsImp,
            contactsSkipped = contactsSkip,
            calendarImported = calImp,
            calendarSkipped = calSkip,
            callsImported = callsImp,
            extractedApkFiles = apks,
            summaryMessage = summary
        )
    }

    private fun buildContactsVcf(): Pair<String, Int> {
        val sb = StringBuilder()
        var count = 0
        runCatching {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                null
            )
            cursor?.use { c ->
                val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val seen = HashSet<String>()
                while (c.moveToNext()) {
                    val name = c.getString(nameIdx)?.trim().orEmpty()
                    val phone = c.getString(numIdx)?.trim().orEmpty()
                    if (name.isBlank() && phone.isBlank()) continue
                    val key = "${name.lowercase(Locale.US)}|${phone.replace(Regex("\\s+"), "")}"
                    if (!seen.add(key)) continue
                    sb.appendLine("BEGIN:VCARD")
                    sb.appendLine("VERSION:3.0")
                    sb.appendLine("FN:${name.ifBlank { phone }}")
                    sb.appendLine("TEL;TYPE=CELL:$phone")
                    sb.appendLine("END:VCARD")
                    count++
                }
            }
        }
        return sb.toString() to count
    }

    private fun buildCalendarIcs(): Pair<String, Int> {
        val sb = StringBuilder()
        sb.appendLine("BEGIN:VCALENDAR")
        sb.appendLine("VERSION:2.0")
        sb.appendLine("PRODID:-//A2Z DroidHub//Universal Clone//EN")
        var count = 0
        val fmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        runCatching {
            val cursor = context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.DTEND,
                    CalendarContract.Events.DESCRIPTION
                ),
                null,
                null,
                null
            )
            cursor?.use { c ->
                val tIdx = c.getColumnIndex(CalendarContract.Events.TITLE)
                val sIdx = c.getColumnIndex(CalendarContract.Events.DTSTART)
                val eIdx = c.getColumnIndex(CalendarContract.Events.DTEND)
                val dIdx = c.getColumnIndex(CalendarContract.Events.DESCRIPTION)
                while (c.moveToNext() && count < 1000) {
                    val title = c.getString(tIdx)?.trim().orEmpty()
                    val start = c.getLong(sIdx)
                    val end = c.getLong(eIdx).let { if (it <= start) start + 3600_000L else it }
                    val desc = c.getString(dIdx)?.replace("\n", "\\n").orEmpty()
                    if (title.isBlank() || start <= 0L) continue
                    sb.appendLine("BEGIN:VEVENT")
                    sb.appendLine("SUMMARY:$title")
                    sb.appendLine("DTSTART:${fmt.format(Date(start))}")
                    sb.appendLine("DTEND:${fmt.format(Date(end))}")
                    if (desc.isNotBlank()) sb.appendLine("DESCRIPTION:$desc")
                    sb.appendLine("END:VEVENT")
                    count++
                }
            }
        }
        sb.appendLine("END:VCALENDAR")
        return sb.toString() to count
    }

    private fun buildCallLogsXml(): Pair<String, Int> {
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<calls>\n")
        var count = 0
        runCatching {
            val cursor = context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.TYPE),
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )
            cursor?.use { c ->
                val nIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
                val dIdx = c.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = c.getColumnIndex(CallLog.Calls.DURATION)
                val tIdx = c.getColumnIndex(CallLog.Calls.TYPE)
                while (c.moveToNext() && count < 1500) {
                    val num = escapeXml(c.getString(nIdx).orEmpty())
                    val date = c.getLong(dIdx)
                    val dur = c.getLong(durIdx)
                    val type = c.getInt(tIdx)
                    sb.appendLine("""  <call number="$num" date="$date" duration="$dur" type="$type" />""")
                    count++
                }
            }
        }
        sb.appendLine("</calls>")
        return sb.toString() to count
    }

    private fun writeUserApks(zos: ZipOutputStream): Int {
        val pm = context.packageManager
        val installed = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        var count = 0
        for (app in installed) {
            if ((app.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
            val src = File(app.sourceDir ?: continue)
            if (!src.exists() || src.length() > 150L * 1024L * 1024L) continue
            runCatching {
                zos.putNextEntry(ZipEntry("apps/${app.packageName}.apk"))
                FileInputStream(src).use { fis -> fis.copyTo(zos, 65536) }
                zos.closeEntry()
                count++
            }
            if (count >= 25) break
        }
        return count
    }

    private fun importContactsVcf(vcf: String): Pair<Int, Int> {
        if (!hasPerm(Manifest.permission.WRITE_CONTACTS) || !hasPerm(Manifest.permission.READ_CONTACTS)) {
            return 0 to 0
        }
        val existingNumbers = HashSet<String>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    existingNumbers += c.getString(0).orEmpty().filter { it.isDigit() }
                }
            }
        }

        var imported = 0
        var skipped = 0
        val blocks = vcf.split("BEGIN:VCARD")
        for (block in blocks) {
            val fn = Regex("FN[^:]*:(.+)").find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val tel = Regex("TEL[^:]*:(.+)").find(block)?.groupValues?.get(1)?.trim().orEmpty()
            if (fn.isBlank() && tel.isBlank()) continue
            val digits = tel.filter { it.isDigit() }
            if (digits.isNotBlank() && digits in existingNumbers) {
                skipped++
                continue
            }
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, fn.ifBlank { tel })
                    .build()
            )
            if (tel.isNotBlank()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, tel)
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                        .build()
                )
            }
            val ok = runCatching {
                context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
                true
            }.getOrDefault(false)
            if (ok) {
                if (digits.isNotBlank()) existingNumbers += digits
                imported++
            }
        }
        return imported to skipped
    }

    private fun importCalendarIcs(ics: String): Pair<Int, Int> {
        if (!hasPerm(Manifest.permission.WRITE_CALENDAR) || !hasPerm(Manifest.permission.READ_CALENDAR)) {
            return 0 to 0
        }
        val calId = runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                null,
                null,
                null
            )?.use { if (it.moveToFirst()) it.getLong(0) else null }
        }.getOrNull() ?: return 0 to 0

        val fmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        var imported = 0
        var skipped = 0
        val events = ics.split("BEGIN:VEVENT")
        for (ev in events.drop(1)) {
            val summary = Regex("SUMMARY:(.+)").find(ev)?.groupValues?.get(1)?.trim().orEmpty()
            val dtStartRaw = Regex("DTSTART[^:]*:(.+)").find(ev)?.groupValues?.get(1)?.trim().orEmpty()
            val dtEndRaw = Regex("DTEND[^:]*:(.+)").find(ev)?.groupValues?.get(1)?.trim().orEmpty()
            val startMs = runCatching { fmt.parse(dtStartRaw)?.time }.getOrNull() ?: continue
            val endMs = runCatching { fmt.parse(dtEndRaw)?.time }.getOrNull() ?: (startMs + 3600_000L)

            val dup = runCatching {
                context.contentResolver.query(
                    CalendarContract.Events.CONTENT_URI,
                    arrayOf(CalendarContract.Events._ID),
                    "${CalendarContract.Events.TITLE}=? AND ${CalendarContract.Events.DTSTART}=?",
                    arrayOf(summary, startMs.toString()),
                    null
                )?.use { it.count > 0 } ?: false
            }.getOrDefault(false)

            if (dup) {
                skipped++
                continue
            }
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.TITLE, summary)
                put(CalendarContract.Events.DTSTART, startMs)
                put(CalendarContract.Events.DTEND, endMs)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            }
            if (runCatching { context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null }.getOrDefault(false)) {
                imported++
            }
        }
        return imported to skipped
    }

    private fun importCallLogsXml(xml: String): Int {
        if (!hasPerm(Manifest.permission.WRITE_CALL_LOG)) return 0
        var imported = 0
        val regex = Regex("""<call number="([^"]*)" date="(\d+)" duration="(\d+)" type="(\d+)"\s*/>""")
        for (m in regex.findAll(xml)) {
            val values = ContentValues().apply {
                put(CallLog.Calls.NUMBER, m.groupValues[1])
                put(CallLog.Calls.DATE, m.groupValues[2].toLongOrNull() ?: 0L)
                put(CallLog.Calls.DURATION, m.groupValues[3].toLongOrNull() ?: 0L)
                put(CallLog.Calls.TYPE, m.groupValues[4].toIntOrNull() ?: CallLog.Calls.INCOMING_TYPE)
            }
            if (runCatching { context.contentResolver.insert(CallLog.Calls.CONTENT_URI, values) != null }.getOrDefault(false)) {
                imported++
            }
        }
        return imported
    }

    private fun writeTextEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
