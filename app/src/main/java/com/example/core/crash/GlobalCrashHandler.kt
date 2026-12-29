package com.example.core.crash

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import com.example.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * Global uncaught exception handler that persists crash diagnostics to internal storage
 * (`filesDir/last_crash.txt` + `cacheDir/last_crash.txt`) and launches [CrashReportActivity]
 * in an isolated `:crash` process so users see the exact stack trace instead of a silent crash.
 */
object GlobalCrashHandler {

    private const val CRASH_FILE_NAME = "last_crash.txt"
    private const val LEGACY_CRASH_FILE_NAME = "last_crash_report.txt"
    private const val PREFS_NAME = "a2z_droidhub_crash_prefs"
    private const val KEY_HAS_UNREAD_CRASH = "has_unread_crash"
    private const val KEY_LAST_CRASH_LAUNCH_MS = "last_crash_launch_ms"
    private const val KEY_CRASH_TIMESTAMPS = "crash_loop_timestamps_csv"
    private const val KEY_CRASH_VERSION_CODE = "crash_loop_version_code"
    private const val CRASH_LOOP_WINDOW_MS = 3_000L
    private const val CRASH_ACTIVITY_HANDOFF_MS = 250L
    const val SAFE_MODE_WINDOW_MS = 120_000L
    const val SAFE_MODE_THRESHOLD = 3
    private const val MAX_INTENT_REPORT_CHARS = 32_768
    const val EXTRA_CRASH_REPORT = "extra_crash_report"

    private val installed = AtomicBoolean(false)
    private val lifecycleRegistered = AtomicBoolean(false)

    @Volatile
    private var currentScreen: String = "dashboard"

    @Volatile
    private var lastActivityRef: WeakReference<Activity>? = null

    fun recordCurrentScreen(screen: String) {
        if (screen.isNotBlank()) {
            currentScreen = screen
        }
    }

    fun isCrashProcess(): Boolean = runCatching {
        val name = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            Application.getProcessName().orEmpty()
        } else {
            java.io.File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n', '\r')
        }
        name.endsWith(":crash")
    }.getOrDefault(false)

    fun install(context: Context) {
        if (isCrashProcess()) return
        val appContext = context.applicationContext
        if (appContext is Application && lifecycleRegistered.compareAndSet(false, true)) {
            appContext.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    lastActivityRef = WeakReference(activity)
                }
                override fun onActivityStarted(activity: Activity) {
                    lastActivityRef = WeakReference(activity)
                }
                override fun onActivityResumed(activity: Activity) {
                    lastActivityRef = WeakReference(activity)
                }
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) {
                    if (lastActivityRef?.get() === activity) {
                        lastActivityRef = null
                    }
                }
            })
        }
        if (!installed.compareAndSet(false, true)) return
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            var launchedCrashUi = false
            try {
                val report = writeCrashReport(appContext, thread, throwable)
                launchedCrashUi = maybeLaunchCrashReportActivity(appContext, report)
            } catch (_: Throwable) {
                // Never throw from the crash handler itself
            }

            if (launchedCrashUi && !isRunningUnderTest()) {
                // Allow AMS/OEM window manager a brief window to hand off to the :crash process
                runCatching { Thread.sleep(CRASH_ACTIVITY_HANDOFF_MS) }
                runCatching { Process.killProcess(Process.myPid()) }
                runCatching { exitProcess(10) }
            } else {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun recordHandledCrash(context: Context, throwable: Throwable, thread: Thread = Thread.currentThread()): String {
        val appContext = context.applicationContext
        val report = buildCrashReport(thread, throwable)
        runCatching {
            persistCrashReport(appContext, report, launchTimestampMs = null)
        }
        return report
    }

    internal fun writeCrashReport(appContext: Context, thread: Thread, throwable: Throwable): String {
        val report = buildCrashReport(thread, throwable)
        persistCrashReport(appContext, report, launchTimestampMs = null)
        return report
    }

    internal fun shouldLaunchCrashActivity(
        nowMs: Long,
        lastLaunchMs: Long,
        inCrashProcess: Boolean = isCrashProcess()
    ): Boolean {
        if (inCrashProcess) return false
        if (lastLaunchMs > 0L && (nowMs - lastLaunchMs) < CRASH_LOOP_WINDOW_MS) {
            return false
        }
        return true
    }

    internal fun recordCrashAndCheckSafeMode(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        versionCode: Int = BuildConfig.VERSION_CODE
    ): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val recordedVersion = prefs.getInt(KEY_CRASH_VERSION_CODE, -1)
        val existing = if (recordedVersion == versionCode) {
            prefs.getString(KEY_CRASH_TIMESTAMPS, "")
                .orEmpty()
                .split(',')
                .mapNotNull { it.trim().toLongOrNull() }
                .filter { ts -> nowMs >= ts && (nowMs - ts) <= SAFE_MODE_WINDOW_MS }
        } else {
            emptyList()
        }
        val updated = (existing + nowMs).takeLast(10)
        prefs.edit()
            .putInt(KEY_CRASH_VERSION_CODE, versionCode)
            .putString(KEY_CRASH_TIMESTAMPS, updated.joinToString(","))
            .commit()
        return updated.size >= SAFE_MODE_THRESHOLD
    }

    fun clearSafeModeHistory(context: Context) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_CRASH_TIMESTAMPS)
                .commit()
        }
    }

    private fun maybeLaunchCrashReportActivity(appContext: Context, report: String): Boolean {
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastLaunchMs = prefs.getLong(KEY_LAST_CRASH_LAUNCH_MS, 0L)
        val nowMs = System.currentTimeMillis()
        val triggerSafeMode = recordCrashAndCheckSafeMode(appContext, nowMs, BuildConfig.VERSION_CODE)
        if (!triggerSafeMode && !shouldLaunchCrashActivity(nowMs, lastLaunchMs)) {
            return false
        }

        prefs.edit()
            .putLong(KEY_LAST_CRASH_LAUNCH_MS, nowMs)
            .commit()

        val targetClass = if (triggerSafeMode) SafeModeActivity::class.java else CrashReportActivity::class.java
        val intent = Intent(appContext, targetClass).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            putExtra(EXTRA_CRASH_REPORT, report.take(MAX_INTENT_REPORT_CHARS))
        }
        val liveActivity = lastActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        val launchedFromActivity = if (liveActivity != null) {
            runCatching {
                liveActivity.startActivity(intent)
                true
            }.getOrDefault(false)
        } else {
            false
        }
        return launchedFromActivity || runCatching {
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun persistCrashReport(appContext: Context, report: String, launchTimestampMs: Long?) {
        runCatching {
            primaryCrashFile(appContext).parentFile?.mkdirs()
            primaryCrashFile(appContext).writeText(report, Charsets.UTF_8)
        }
        runCatching {
            cacheCrashFile(appContext).parentFile?.mkdirs()
            cacheCrashFile(appContext).writeText(report, Charsets.UTF_8)
        }
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAS_UNREAD_CRASH, true)
            .apply {
                if (launchTimestampMs != null) {
                    putLong(KEY_LAST_CRASH_LAUNCH_MS, launchTimestampMs)
                }
            }
            .commit()
    }

    fun readLastCrashReport(context: Context): String? {
        return runCatching {
            val appContext = context.applicationContext
            listOf(
                primaryCrashFile(appContext),
                cacheCrashFile(appContext),
                legacyCrashFile(appContext)
            ).firstOrNull { it.exists() && it.length() > 0L }
                ?.readText(Charsets.UTF_8)
        }.getOrNull()
    }

    fun hasCrashReport(context: Context): Boolean {
        return runCatching {
            val appContext = context.applicationContext
            listOf(
                primaryCrashFile(appContext),
                cacheCrashFile(appContext),
                legacyCrashFile(appContext)
            ).any { it.exists() && it.length() > 0L }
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
        runCatching { primaryCrashFile(appContext).delete() }
        runCatching { cacheCrashFile(appContext).delete() }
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

    internal fun primaryCrashFile(context: Context): File = File(context.filesDir, CRASH_FILE_NAME)

    private fun cacheCrashFile(context: Context): File = File(context.cacheDir, CRASH_FILE_NAME)

    private fun legacyCrashFile(context: Context): File = File(context.filesDir, LEGACY_CRASH_FILE_NAME)

    private fun isRunningUnderTest(): Boolean =
        Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    internal fun buildCrashReport(thread: Thread, throwable: Throwable): String {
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
