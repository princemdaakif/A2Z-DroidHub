package com.example.feature.shizuku

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.feature.tools.battery.ChargeGuardService
import com.example.feature.tools.system.SystemToolsPrefs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    READY
}

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

data class ChargeNodeCandidate(
    val path: String,
    val disableValue: String,
    val enableValue: String
)

data class ChargeStopVerificationResult(
    val supported: Boolean,
    val verified: Boolean,
    val message: String,
    val nodePath: String = "",
    val originalValue: String = ""
)

/**
 * Centralized manager for Shizuku binder lifecycle, permission checks,
 * logged command execution, and reflection-safe privileged shell execution without root.
 */
object ShizukuManager {
    private const val TAG = "ShizukuManager"
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val REQUEST_CODE_SHIZUKU = 9412

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _binderUid = MutableStateFlow(-1)
    val binderUid: StateFlow<Int> = _binderUid.asStateFlow()

    private val listenersRegistered = AtomicBoolean(false)
    private val shizukuScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            if (com.example.BuildConfig.DEBUG) Log.w(TAG, "Shizuku background init error", throwable)
        }
    )

    private val chargeNodeCandidates = listOf(
        ChargeNodeCandidate("/sys/class/power_supply/battery/charging_enabled", "0", "1"),
        ChargeNodeCandidate("/sys/class/power_supply/battery/input_suspend", "1", "0"),
        ChargeNodeCandidate("/sys/class/power_supply/battery/battery_charging_enabled", "0", "1"),
        ChargeNodeCandidate("/sys/class/power_supply/battery/batt_slate_mode", "1", "0"),
        ChargeNodeCandidate("/sys/class/power_supply/battery/store_mode", "1", "0"),
        ChargeNodeCandidate("/sys/class/power_supply/battery/charge_disable", "1", "0"),
        ChargeNodeCandidate("/sys/class/power_supply/battery/mmi_charging_enable", "0", "1"),
        ChargeNodeCandidate("/sys/class/power_supply/battery/charge_control_limit", "1", "0"),
        ChargeNodeCandidate("/sys/class/power_supply/usb/input_suspend", "1", "0"),
        ChargeNodeCandidate("/sys/class/power_supply/main/charging_enabled", "0", "1")
    )

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        runCatching { refreshStatus() }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _status.value = ShizukuStatus.NOT_RUNNING
        _binderUid.value = -1
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                _status.value = ShizukuStatus.READY
            } else {
                _status.value = ShizukuStatus.PERMISSION_REQUIRED
            }
        }
    }

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        shizukuScope.launch {
            runCatching { ProActionsLogStore.ensureLoaded(appContext) }
            runCatching { UndoSnapshotStore.ensureLoaded(appContext) }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                _status.value = ShizukuStatus.NOT_INSTALLED
                return@launch
            }
            if (listenersRegistered.compareAndSet(false, true)) {
                runCatching {
                    Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                    Shizuku.addBinderDeadListener(binderDeadListener)
                    Shizuku.addRequestPermissionResultListener(permissionResultListener)
                }.onFailure {
                    listenersRegistered.set(false)
                    if (com.example.BuildConfig.DEBUG) Log.w(TAG, "Shizuku listener init failed", it)
                }
            }
            refreshStatus(appContext)
        }
    }

    fun isShizukuInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    }.getOrDefault(false)

    fun refreshStatus(context: Context? = null): ShizukuStatus {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            _status.value = ShizukuStatus.NOT_INSTALLED
            return ShizukuStatus.NOT_INSTALLED
        }
        val installed = context?.let { isShizukuInstalled(it) } ?: true
        val pingOk = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val next = when {
            !pingOk && !installed -> ShizukuStatus.NOT_INSTALLED
            !pingOk -> ShizukuStatus.NOT_RUNNING
            else -> {
                _binderUid.value = runCatching { Shizuku.getUid() }.getOrDefault(-1)
                val granted = runCatching {
                    if (Shizuku.isPreV11()) false
                    else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                }.getOrDefault(false)
                if (granted) ShizukuStatus.READY else ShizukuStatus.PERMISSION_REQUIRED
            }
        }
        _status.value = next
        return next
    }

    fun requestPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return runCatching {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                _status.value = ShizukuStatus.READY
                return true
            }
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            true
        }.getOrDefault(false)
    }

    /**
     * Executes a shell command through Shizuku using reflection-safe invocation of
     * `Shizuku.newProcess(String[], String[], String)` so compilation succeeds cleanly
     * against Shizuku API 13.1.5 without hidden-API stub errors.
     */
    suspend fun runShellCommand(command: String, timeoutSec: Long = 15L): ShellResult =
        executeShizukuProcess(command = command, inputFile = null, timeoutSec = timeoutSec)

    /**
     * Executes a shell command through Shizuku and streams [inputFile] directly into the
     * remote process stdin (e.g., `pm install-write -S <size> <sessionId> split_0.apk -`),
     * avoiding Android 14-17 SELinux / app-private directory restrictions on `cat /data/user/0/...`.
     */
    suspend fun runShellCommandWithInputFile(
        command: String,
        inputFile: File,
        timeoutSec: Long = 45L
    ): ShellResult = executeShizukuProcess(
        command = command,
        inputFile = inputFile,
        timeoutSec = timeoutSec
    )

    private suspend fun executeShizukuProcess(
        command: String,
        inputFile: File?,
        timeoutSec: Long
    ): ShellResult = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) {
            return@withContext ShellResult(
                exitCode = -1,
                stdout = "",
                stderr = "Shizuku is not running or permission has not been granted."
            )
        }
        val safeTimeoutSec = timeoutSec.coerceAtLeast(3L)
        val result = withTimeoutOrNull((safeTimeoutSec + 4L) * 1000L) {
            var process: ShizukuRemoteProcess? = null
            try {
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                method.isAccessible = true
                val proc = method.invoke(
                    null,
                    arrayOf("sh", "-c", command),
                    null,
                    null
                ) as ShizukuRemoteProcess
                process = proc

                val stdout = StringBuilder()
                val stderr = StringBuilder()
                val outThread = Thread {
                    runCatching {
                        BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                stdout.appendLine(line)
                            }
                        }
                    }
                }.apply { isDaemon = true; start() }
                val errThread = Thread {
                    runCatching {
                        BufferedReader(InputStreamReader(proc.errorStream)).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                stderr.appendLine(line)
                            }
                        }
                    }
                }.apply { isDaemon = true; start() }

                val writeError = StringBuilder()
                val inThread = if (inputFile != null) {
                    Thread {
                        runCatching {
                            FileInputStream(inputFile).use { fis ->
                                proc.outputStream.use { os ->
                                    val buffer = ByteArray(64 * 1024)
                                    var read: Int
                                    while (fis.read(buffer).also { read = it } != -1) {
                                        os.write(buffer, 0, read)
                                    }
                                    os.flush()
                                }
                            }
                        }.onFailure { ex ->
                            writeError.append(ex.message ?: "stdin write error")
                            runCatching { proc.outputStream.close() }
                        }
                    }.apply { isDaemon = true; start() }
                } else {
                    runCatching { proc.outputStream.close() }
                    null
                }

                val finished = proc.waitFor(safeTimeoutSec, TimeUnit.SECONDS)
                if (!finished) {
                    runCatching { proc.destroy() }
                }
                inThread?.join(750L)
                outThread.join(750L)
                errThread.join(750L)
                val code = if (finished) runCatching { proc.exitValue() }.getOrDefault(-1) else -2
                val errOut = buildString {
                    val se = stderr.toString().trim()
                    if (se.isNotBlank()) append(se)
                    if (writeError.isNotEmpty()) {
                        if (isNotEmpty()) append(" | ")
                        append(writeError.toString())
                    }
                    if (!finished && isEmpty()) {
                        append("Command timed out after ${safeTimeoutSec}s")
                    }
                }
                ShellResult(code, stdout.toString().trim(), errOut)
            } catch (ex: Throwable) {
                if (ex is kotlinx.coroutines.CancellationException) throw ex
                ShellResult(-1, "", ex.message ?: "Shizuku execution error")
            } finally {
                runCatching { process?.destroy() }
            }
        }
        result ?: ShellResult(-2, "", "Command timed out after ${safeTimeoutSec}s")
    }

    suspend fun runLoggedShellCommand(
        context: Context,
        toolName: String,
        command: String,
        timeoutSec: Long = 15L,
        verified: Boolean = false,
        note: String = ""
    ): ShellResult {
        val result = runShellCommand(command, timeoutSec)
        ProActionsLogStore.append(
            context = context,
            entry = ProActionLogEntry(
                toolName = toolName,
                command = command,
                exitCode = result.exitCode,
                stdout = result.stdout,
                stderr = result.stderr,
                verified = verified && result.isSuccess,
                supported = result.isSuccess,
                note = note
            )
        )
        return result
    }

    suspend fun setRealBatterySaver(context: Context, enabled: Boolean): ShellResult {
        val value = if (enabled) 1 else 0
        val cmd = "settings put global low_power $value && settings put global low_power_sticky $value"
        val res = runLoggedShellCommand(context, "Real Battery Saver", cmd)
        if (res.isSuccess) {
            val verify = runShellCommand("settings get global low_power")
            val ok = verify.isSuccess && verify.stdout.trim() == value.toString()
            ProActionsLogStore.append(
                context,
                ProActionLogEntry(
                    toolName = "Real Battery Saver",
                    command = "settings get global low_power",
                    exitCode = verify.exitCode,
                    stdout = verify.stdout,
                    stderr = verify.stderr,
                    verified = ok,
                    supported = ok,
                    note = if (ok) "Verified low_power=$value" else "low_power value did not match"
                )
            )
        }
        return res
    }

    suspend fun forceStopApp(context: Context, packageName: String): ShellResult {
        val reason = ProtectedAppsGuard.protectionReason(context, packageName)
        if (reason != null) {
            return ShellResult(-1, "", "Protected app ($reason) cannot be stopped.")
        }
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        return runLoggedShellCommand(context, "Apps & Freeze", "am force-stop $safePkg", verified = true)
    }

    suspend fun setAppFrozen(context: Context, packageName: String, freeze: Boolean): ShellResult {
        if (freeze) {
            val reason = ProtectedAppsGuard.protectionReason(context, packageName)
            if (reason != null) {
                return ShellResult(-1, "", "Protected app ($reason) cannot be frozen.")
            }
        }
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        val action = if (freeze) "disable-user --user 0" else "enable"
        val res = runLoggedShellCommand(context, "Apps & Freeze", "pm $action $safePkg")
        return res
    }

    suspend fun grantPermission(context: Context, packageName: String, permission: String): ShellResult {
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        val safePerm = permission.replace(Regex("[^a-zA-Z0-9._]"), "")
        return runLoggedShellCommand(context, "Apps & Freeze", "pm grant $safePkg $safePerm", verified = true)
    }

    suspend fun batchGrantPermissions(
        context: Context,
        packageName: String,
        permissions: List<String>
    ): List<Pair<String, ShellResult>> {
        return permissions.map { perm ->
            perm to grantPermission(context, packageName, perm)
        }
    }

    /**
     * Attempts to pause charging via writable sysfs power_supply control files only,
     * waits 10 seconds to verify real BatteryManager status / charge current drop,
     * and never reports charging as stopped unless verified.
     *
     * If no writable sysfs node exists or charging does not stop within 10 seconds:
     * - Restores any modified node immediately
     * - Switches Auto Charge Turn-off toggle OFF
     * - Enables Alert Mode (ChargeGuardService)
     * - Returns "This phone does not allow stopping charging"
     */
    suspend fun stopChargingVerified(context: Context): ChargeStopVerificationResult =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            if (refreshStatus(appCtx) != ShizukuStatus.READY) {
                ProActionsLogStore.append(
                    appCtx,
                    ProActionLogEntry(
                        toolName = "Auto Charge Turn-off",
                        command = "verify-sysfs-charge-stop",
                        exitCode = -1,
                        stdout = "",
                        stderr = "Shizuku not active",
                        verified = false,
                        supported = false,
                        note = "Shizuku permission required"
                    )
                )
                return@withContext ChargeStopVerificationResult(
                    supported = false,
                    verified = false,
                    message = "This phone does not allow stopping charging (Shizuku is not ready)."
                )
            }

            if (!isChargerPlugged(appCtx)) {
                return@withContext ChargeStopVerificationResult(
                    supported = false,
                    verified = false,
                    message = "Plug in a charger first so charging stop can be verified for 10 seconds."
                )
            }

            val (initialStatus, initialCurrentMa) = readBatteryStatusAndCurrentMa(appCtx)
            val alreadyStopped = initialStatus == BatteryManager.BATTERY_STATUS_NOT_CHARGING ||
                initialStatus == BatteryManager.BATTERY_STATUS_DISCHARGING

            val writableCandidates = chargeNodeCandidates.filter { cand ->
                val check = runShellCommand("[ -w '${cand.path}' ] && echo WRITABLE")
                check.isSuccess && check.stdout.contains("WRITABLE")
            }

            for (candidate in writableCandidates) {
                val originalRes = runShellCommand("cat '${candidate.path}'")
                val originalVal = originalRes.stdout.trim()
                if (!originalRes.isSuccess || originalVal.isEmpty()) continue

                UndoSnapshotStore.saveSnapshot(
                    context = appCtx,
                    key = "auto_charge_node",
                    toolName = "Auto Charge Turn-off",
                    title = candidate.path,
                    items = mapOf(candidate.path to originalVal),
                    preserveExisting = false
                )

                val writeCmd = "printf '%s' '${candidate.disableValue}' > '${candidate.path}' && echo WRITTEN"
                val writeRes = runLoggedShellCommand(
                    context = appCtx,
                    toolName = "Auto Charge Turn-off",
                    command = writeCmd,
                    note = "Original value was '$originalVal'; waiting 10s to verify charging stops"
                )
                if (!writeRes.isSuccess || !writeRes.stdout.contains("WRITTEN")) {
                    continue
                }

                // Mandatory 10-second verification wait
                delay(10_000L)

                val (afterStatus, afterCurrentMa) = readBatteryStatusAndCurrentMa(appCtx)
                val statusStopped = afterStatus == BatteryManager.BATTERY_STATUS_NOT_CHARGING ||
                    afterStatus == BatteryManager.BATTERY_STATUS_DISCHARGING
                val currentDropped = abs(initialCurrentMa) >= 150 &&
                    abs(afterCurrentMa) <= (abs(initialCurrentMa) * 0.35).toInt()
                val verified = if (alreadyStopped) {
                    statusStopped
                } else {
                    statusStopped || currentDropped
                }

                if (verified) {
                    AutoChargeLimitPrefs.saveActiveNode(appCtx, candidate.path, originalVal, candidate.enableValue)
                    AutoChargeLimitPrefs.setLastAction(
                        appCtx,
                        "Charging stopped & verified via ${candidate.path.substringAfterLast('/')} (${afterCurrentMa} mA)"
                    )
                    ProActionsLogStore.append(
                        appCtx,
                        ProActionLogEntry(
                            toolName = "Auto Charge Turn-off",
                            command = "verify-battery-10s (${candidate.path})",
                            exitCode = 0,
                            stdout = "status=$afterStatus current=${afterCurrentMa}mA",
                            stderr = "",
                            verified = true,
                            supported = true,
                            note = "Verified charging actually stopped after 10 seconds"
                        )
                    )
                    return@withContext ChargeStopVerificationResult(
                        supported = true,
                        verified = true,
                        message = "Charging stopped and verified after 10 seconds.",
                        nodePath = candidate.path,
                        originalValue = originalVal
                    )
                }

                // Did NOT actually stop charging -> immediately restore original value
                val restoreCmd = "printf '%s' '${originalVal.replace("'", "")}' > '${candidate.path}'"
                runLoggedShellCommand(
                    context = appCtx,
                    toolName = "Auto Charge Turn-off",
                    command = restoreCmd,
                    verified = true,
                    note = "Charging did not stop after 10s; restored original value"
                )
            }

            // Verification failed or no writable sysfs node -> turn toggle OFF and switch to Alert Mode
            fallbackToAlertMode(appCtx)
            ProActionsLogStore.append(
                appCtx,
                ProActionLogEntry(
                    toolName = "Auto Charge Turn-off",
                    command = "probe-sysfs-power-supply",
                    exitCode = 1,
                    stdout = "writableNodes=${writableCandidates.size}",
                    stderr = "This phone does not allow stopping charging",
                    verified = false,
                    supported = false,
                    note = "Turned Auto Charge Turn-off off and enabled Charge Guard Alert Mode"
                )
            )
            ChargeStopVerificationResult(
                supported = false,
                verified = false,
                message = "This phone does not allow stopping charging"
            )
        }

    suspend fun resetChargingState(context: Context): ShellResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val savedPath = AutoChargeLimitPrefs.getSavedNodePath(appCtx)
        val savedOrig = AutoChargeLimitPrefs.getSavedOriginalValue(appCtx)
        val savedEnable = AutoChargeLimitPrefs.getSavedEnableValue(appCtx)

        var lastResult = ShellResult(0, "No active charge stop node needed restoring.", "")
        if (savedPath.isNotBlank()) {
            val targetVal = savedOrig.ifBlank { savedEnable }.ifBlank { "1" }
            val cmd = "[ -w '$savedPath' ] && printf '%s' '${targetVal.replace("'", "")}' > '$savedPath' && echo RESTORED"
            lastResult = runLoggedShellCommand(
                context = appCtx,
                toolName = "Auto Charge Turn-off",
                command = cmd,
                verified = true,
                note = "Restored original charging node value"
            )
            AutoChargeLimitPrefs.clearActiveNode(appCtx)
        } else {
            val snap = UndoSnapshotStore.getSnapshot(appCtx, "auto_charge_node")
            snap?.items?.forEach { (path, orig) ->
                val safePath = path.replace("'", "")
                val safeVal = orig.replace("'", "")
                if (safeVal.isNotBlank()) {
                    lastResult = runLoggedShellCommand(
                        context = appCtx,
                        toolName = "Auto Charge Turn-off",
                        command = "[ -w '$safePath' ] && printf '%s' '$safeVal' > '$safePath'",
                        verified = true,
                        note = "Restored from undo snapshot"
                    )
                }
            }
        }
        UndoSnapshotStore.removeSnapshot(appCtx, "auto_charge_node")
        lastResult
    }

    private fun fallbackToAlertMode(context: Context) {
        AutoChargeLimitPrefs.setEnabled(context, false)
        AutoChargeLimitPrefs.setTriggered(context, false)
        AutoChargeLimitPrefs.clearActiveNode(context)
        AutoChargeLimitPrefs.setLastAction(
            context,
            "This phone does not allow stopping charging — switched to alert mode"
        )
        val limitPct = AutoChargeLimitPrefs.getLimitPercent(context)
        runCatching {
            val sysPrefs = SystemToolsPrefs(context)
            sysPrefs.updateChargeGuard { it.copy(enabled = true, targetPct = limitPct) }
            ChargeGuardService.start(context)
        }
    }

    private fun isChargerPlugged(context: Context): Boolean {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return plugged != 0
    }

    private fun readBatteryStatusAndCurrentMa(context: Context): Pair<Int, Int> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val raw = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val ma = if (raw == Int.MIN_VALUE) 0 else if (abs(raw) > 10_000) raw / 1000 else raw
        return status to ma
    }
}

object AutoChargeLimitPrefs {
    private const val PREFS = "shizuku_auto_charge_limit"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LIMIT = "limit_pct"
    private const val KEY_TRIGGERED = "triggered_this_cycle"
    private const val KEY_LAST_ACTION = "last_action"
    private const val KEY_NODE_PATH = "active_node_path"
    private const val KEY_NODE_ORIGINAL = "active_node_original"
    private const val KEY_NODE_ENABLE = "active_node_enable"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getLimitPercent(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_LIMIT, 80).coerceIn(50, 100)

    fun setLimitPercent(context: Context, percent: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_LIMIT, percent.coerceIn(50, 100)).apply()
    }

    fun wasTriggered(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_TRIGGERED, false)

    fun setTriggered(context: Context, triggered: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_TRIGGERED, triggered).apply()
    }

    fun getLastAction(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_ACTION, "Idle") ?: "Idle"

    fun setLastAction(context: Context, msg: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LAST_ACTION, msg).apply()
    }

    fun saveActiveNode(context: Context, path: String, original: String, enableVal: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_NODE_PATH, path)
            .putString(KEY_NODE_ORIGINAL, original)
            .putString(KEY_NODE_ENABLE, enableVal)
            .apply()
    }

    fun clearActiveNode(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_NODE_PATH)
            .remove(KEY_NODE_ORIGINAL)
            .remove(KEY_NODE_ENABLE)
            .apply()
    }

    fun getSavedNodePath(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NODE_PATH, "").orEmpty()

    fun getSavedOriginalValue(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NODE_ORIGINAL, "").orEmpty()

    fun getSavedEnableValue(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NODE_ENABLE, "").orEmpty()
}

class AutoChargeStopWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (!AutoChargeLimitPrefs.isEnabled(applicationContext)) return Result.success()
        val result = ShizukuManager.stopChargingVerified(applicationContext)
        if (!result.verified) {
            AutoChargeLimitPrefs.setLastAction(
                applicationContext,
                "This phone does not allow stopping charging — switched to alert mode"
            )
        }
        return Result.success()
    }
}

class AutoChargeResetWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ShizukuManager.resetChargingState(applicationContext)
        AutoChargeLimitPrefs.setLastAction(applicationContext, "Unplugged — charging state restored")
        return Result.success()
    }
}

/**
 * Monitors battery level and power disconnect broadcasts to enforce the user's
 * Shizuku Auto Charge Turn-off threshold via WorkManager so 10-second verification completes safely.
 */
class AutoChargeLimitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!AutoChargeLimitPrefs.isEnabled(context)) return

        when (intent.action) {
            Intent.ACTION_POWER_DISCONNECTED -> {
                AutoChargeLimitPrefs.setTriggered(context, false)
                runCatching {
                    WorkManager.getInstance(context).enqueueUniqueWork(
                        "auto_charge_reset_work",
                        ExistingWorkPolicy.REPLACE,
                        OneTimeWorkRequestBuilder<AutoChargeResetWorker>().build()
                    )
                }
            }

            Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_POWER_CONNECTED -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                if (level < 0 || plugged == 0) return

                val pct = (level * 100) / scale
                val limit = AutoChargeLimitPrefs.getLimitPercent(context)
                if (pct >= limit && !AutoChargeLimitPrefs.wasTriggered(context)) {
                    AutoChargeLimitPrefs.setTriggered(context, true)
                    AutoChargeLimitPrefs.setLastAction(context, "Limit $limit% reached ($pct%) — checking charge stop (10s)...")
                    runCatching {
                        WorkManager.getInstance(context).enqueueUniqueWork(
                            "auto_charge_stop_verify_work",
                            ExistingWorkPolicy.KEEP,
                            OneTimeWorkRequestBuilder<AutoChargeStopWorker>().build()
                        )
                    }
                }
            }
        }
    }
}
