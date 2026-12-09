package com.example.core.crash

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import com.example.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Global uncaught exception handler that persists crash diagnostics to internal storage
 * so the user can inspect and copy the "Last crash report" on the next app launch.
 */
object GlobalCrashHandler {

    private const val CACHE_CRASH_FILE_NAME = "last_crash.txt"
    private const val LEGACY_CRASH_FILE_NAME = "last_crash_report.txt"
    private const val PREFS_NAME = "a2z_droidhub_crash_prefs"
    private const val KEY_HAS_UNREAD_CRASH = "has_unread_crash"

    private val installed = AtomicBoolean(false)

    @Volatile
    private var currentScreen: String = "dashboard"

    fun recordCurrentScreen(screen: String) {
        if (screen.isNotBlank()) {
            currentScreen = screen
        }
    }

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashReport(appContext, thread, throwable)
            } catch (_: Throwable) {
                // Never throw from the crash handler itself
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun recordHandledCrash(context: Context, throwable: Throwable, thread: Thread = Thread.currentThread()): String {
        val appContext = context.applicationContext
        val report = buildCrashReport(thread, throwable)
        runCatching {
            crashFile(appContext).writeText(report, Charsets.UTF_8)
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HAS_UNREAD_CRASH, true)
                .apply()
        }
        return report
    }

    private fun writeCrashReport(appContext: Context, thread: Thread, throwable: Throwable) {
        val report = buildCrashReport(thread, throwable)
        crashFile(appContext).writeText(report, Charsets.UTF_8)
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAS_UNREAD_CRASH, true)
            .commit()
    }

    fun readLastCrashReport(context: Context): String? {
        return runCatching {
            val appContext = context.applicationContext
            val primary = crashFile(appContext)
            if (primary.exists() && primary.length() > 0L) {
                return@runCatching primary.readText(Charsets.UTF_8)
            }
            val legacy = legacyCrashFile(appContext)
            if (legacy.exists() && legacy.length() > 0L) {
                legacy.readText(Charsets.UTF_8)
            } else {
                null
            }
        }.getOrNull()
    }

    fun hasCrashReport(context: Context): Boolean {
        return runCatching {
            val appContext = context.applicationContext
            val primary = crashFile(appContext)
            val legacy = legacyCrashFile(appContext)
            (primary.exists() && primary.length() > 0L) || (legacy.exists() && legacy.length() > 0L)
        }.getOrDefault(false)
    }

    fun hasUnreadCrash(context: Context): Boolean {
        return runCatching {
            val appContext = context.applicationContext
            val flagged = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_HAS_UNREAD_CRASH, false)
            flagged && hasCrashReport(appContext)
        }.getOrDefault(false)
    }

    fun markCrashRead(context: Context) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HAS_UNREAD_CRASH, false)
                .apply()
        }
    }

    fun clearCrashReport(context: Context) {
        val appContext = context.applicationContext
        runCatching { crashFile(appContext).delete() }
        runCatching { legacyCrashFile(appContext).delete() }
        markCrashRead(appContext)
    }

    fun copyCrashReport(context: Context, report: String): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            cm.setPrimaryClip(ClipData.newPlainText("A2Z DroidHub Crash Report", report))
            true
        }.getOrDefault(false)
    }

    private fun crashFile(context: Context): File = File(context.cacheDir, CACHE_CRASH_FILE_NAME)

    private fun legacyCrashFile(context: Context): File = File(context.filesDir, LEGACY_CRASH_FILE_NAME)

    private fun buildCrashReport(thread: Thread, throwable: Throwable): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val abis = Build.SUPPORTED_ABIS?.joinToString(", ").orEmpty().ifBlank { "unknown" }

        return buildString {
            appendLine("=== A2Z DroidHub Crash Report ===")
            appendLine("Time: $timestamp")
            appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) [${BuildConfig.APPLICATION_ID}]")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("ABI: $abis")
            appendLine("Screen: $currentScreen")
            appendLine("Thread: ${thread.name} (id=${thread.id})")
            appendLine("Error: ${throwable::class.java.name}: ${throwable.message ?: "No message"}")
            appendLine()
            appendLine("--- Stack Trace ---")
            append(sw.toString())
        }
    }
}
