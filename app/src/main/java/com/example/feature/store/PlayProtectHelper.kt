package com.example.feature.store

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.feature.shizuku.ProActionLogEntry
import com.example.feature.shizuku.ProActionsLogStore
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.shizuku.UndoSnapshotStore
import com.example.ui.theme.SyncModalSystemBars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

object PlayProtectHelper {
    private const val CHANNEL_ID = "play_protect_reminder"
    private const val WORK_NAME = "turn_play_protect_back_on_reminder"

    fun isPlayProtectBlocked(
        status: Int?,
        statusMessage: String? = null,
        details: String? = null
    ): Boolean {
        if (status == PackageInstaller.STATUS_FAILURE_BLOCKED) return true
        val combined = "${statusMessage.orEmpty()} ${details.orEmpty()}".lowercase()
        return combined.contains("play protect") ||
            combined.contains("verification") ||
            combined.contains("verify") ||
            combined.contains("blocked") ||
            combined.contains("status_failure_blocked")
    }

    fun openPlayStore(context: Context): Boolean {
        scheduleReminderNotification(context)
        val vendingLaunch = context.packageManager.getLaunchIntentForPackage("com.android.vending")?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (vendingLaunch != null && runCatching { context.startActivity(vendingLaunch); true }.getOrDefault(false)) {
            return true
        }
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(marketIntent); true }.getOrDefault(false)
    }

    fun openSecuritySettings(context: Context): Boolean {
        scheduleReminderNotification(context)
        val secIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(secIntent); true }.getOrDefault(false)) {
            return true
        }
        val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(fallback); true }.getOrDefault(false)
    }

    fun scheduleReminderNotification(context: Context) {
        runCatching {
            val req = OneTimeWorkRequestBuilder<PlayProtectReminderWorker>()
                .setInitialDelay(10L, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }

    internal fun showReminderNotificationNow(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Play Protect Reminder",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminds you to turn Play Protect scanning back on after installing an APK"
            }
            nm.createNotificationChannel(channel)
        }

        val tapIntent = context.packageManager.getLaunchIntentForPackage("com.android.vending")?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val pi = PendingIntent.getActivity(
            context,
            9450,
            tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Turn Play Protect back on")
            .setContentText("If you turned off Play Protect scanning to install an app, tap here to turn it back on.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "If you turned off 'Scan apps with Play Protect' in Play Store settings to finish an install, turn it back on now to stay protected."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        nm.notify(9450, notification)
    }
}

class PlayProtectReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        PlayProtectHelper.showReminderNotificationNow(applicationContext)
        return Result.success()
    }
}

data class ProInstallExecutionResult(
    val success: Boolean,
    val stillBlockedByPlayProtect: Boolean,
    val message: String,
    val commandLogs: List<String>
)

/**
 * Installs APK/split APK files via Shizuku shell `pm install` / `pm install-create`,
 * optionally skipping the ADB install verifier scan strictly for this single install
 * and ALWAYS restoring exact previous global verifier settings in a `finally` block.
 */
object ShizukuInstallerHelper {
    private const val TOOL_NAME = "Pro Installer"

    suspend fun installWithShizuku(
        context: Context,
        apkFiles: List<File>,
        skipInstallScanPro: Boolean,
        grantAllPermissions: Boolean = false,
        replaceKeepData: Boolean = true,
        allowDowngrade: Boolean = false,
        bypassLowTargetSdk: Boolean = false,
        currentUserOnly: Boolean = true
    ): ProInstallExecutionResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val logs = mutableListOf<String>()
        if (apkFiles.isEmpty()) {
            return@withContext ProInstallExecutionResult(false, false, "No APK files selected.", logs)
        }
        if (ShizukuManager.refreshStatus(appCtx) != ShizukuStatus.READY) {
            return@withContext ProInstallExecutionResult(
                false,
                false,
                "Shizuku is not running or permission has not been granted.",
                logs
            )
        }

        val previousAdbVerify: String? = if (skipInstallScanPro) {
            val res = ShizukuManager.runLoggedShellCommand(appCtx, TOOL_NAME, "settings get global verifier_verify_adb_installs", verified = true)
            res.stdout.trim().takeIf { res.isSuccess }
        } else null

        val previousPkgVerifier: String? = if (skipInstallScanPro) {
            val res = ShizukuManager.runLoggedShellCommand(appCtx, TOOL_NAME, "settings get global package_verifier_enable", verified = true)
            res.stdout.trim().takeIf { res.isSuccess }
        } else null

        if (skipInstallScanPro) {
            UndoSnapshotStore.saveSnapshot(
                context = appCtx,
                key = "install_verifier_snapshot",
                toolName = TOOL_NAME,
                title = "Installer scan verifier settings",
                items = buildMap {
                    if (previousAdbVerify != null) put("verifier_verify_adb_installs", previousAdbVerify)
                    if (previousPkgVerifier != null) put("package_verifier_enable", previousPkgVerifier)
                },
                preserveExisting = false
            )
            logs += "Saved verifier snapshot: adb_verify=${previousAdbVerify ?: "null"}, pkg_verifier=${previousPkgVerifier ?: "null"}"
            val offAdb = ShizukuManager.runLoggedShellCommand(
                appCtx,
                TOOL_NAME,
                "settings put global verifier_verify_adb_installs 0",
                verified = true,
                note = "Temporarily skip install scan for this single install"
            )
            logs += "settings put global verifier_verify_adb_installs 0 -> exit=${offAdb.exitCode}"
        }

        val createdSessionId = mutableListOf<String>()
        var committedSuccessfully = false
        try {
            val flags = buildList {
                if (replaceKeepData) add("-r")
                if (grantAllPermissions) add("-g")
                if (allowDowngrade) add("-d")
                if (currentUserOnly) add("--user 0")
                if (bypassLowTargetSdk && Build.VERSION.SDK_INT >= 34) add("--bypass-low-target-sdk-block")
            }.joinToString(" ")

            val totalBytes = apkFiles.sumOf { it.length() }.coerceAtLeast(1L)
            val createCmd = "pm install-create -S $totalBytes $flags".trim()
            val createRes = ShizukuManager.runLoggedShellCommand(appCtx, TOOL_NAME, createCmd, timeoutSec = 20L)
            logs += "$createCmd -> exit=${createRes.exitCode} ${createRes.stdout} ${createRes.stderr}".trim()

            val sessionId = Regex("\\[(\\d+)]").find(createRes.stdout)?.groupValues?.getOrNull(1)
            if (!createRes.isSuccess || sessionId.isNullOrBlank()) {
                val combined = "${createRes.stdout} ${createRes.stderr}"
                val blocked = PlayProtectHelper.isPlayProtectBlocked(null, combined)
                return@withContext ProInstallExecutionResult(
                    success = false,
                    stillBlockedByPlayProtect = blocked,
                    message = if (blocked) "This phone still blocks the install" else "Could not create install session: ${createRes.stderr.ifBlank { createRes.stdout }}",
                    commandLogs = logs
                )
            }
            createdSessionId.add(sessionId)

            apkFiles.forEachIndexed { idx, file ->
                if (!file.isFile || !file.canRead() || file.length() <= 0L) {
                    return@withContext ProInstallExecutionResult(
                        success = false,
                        stillBlockedByPlayProtect = false,
                        message = "APK file is missing or unreadable: ${file.name}",
                        commandLogs = logs
                    )
                }
                // Stream bytes directly over Shizuku process stdin so Android 14-17 SELinux rules on /data/user/0 never break `cat`
                val writeCmd = "pm install-write -S ${file.length()} $sessionId split_$idx.apk -"
                var writeRes = ShizukuManager.runShellCommandWithInputFile(
                    command = writeCmd,
                    inputFile = file,
                    timeoutSec = 45L
                )
                if (!writeRes.isSuccess && writeRes.exitCode != -2) {
                    val escapedPath = file.absolutePath.replace("'", "'\\''")
                    val fallbackCmd = "cat '$escapedPath' | pm install-write -S ${file.length()} $sessionId split_$idx.apk -"
                    writeRes = ShizukuManager.runLoggedShellCommand(appCtx, TOOL_NAME, fallbackCmd, timeoutSec = 45L)
                }
                logs += "pm install-write (${file.name}, ${file.length()} B) -> exit=${writeRes.exitCode}"
                if (!writeRes.isSuccess) {
                    val combined = "${writeRes.stdout} ${writeRes.stderr}"
                    val blocked = PlayProtectHelper.isPlayProtectBlocked(null, combined)
                    return@withContext ProInstallExecutionResult(
                        success = false,
                        stillBlockedByPlayProtect = blocked,
                        message = if (blocked) "This phone still blocks the install" else "Write failed on ${file.name}: ${writeRes.stderr.ifBlank { writeRes.stdout }}",
                        commandLogs = logs
                    )
                }
            }

            val commitCmd = "pm install-commit $sessionId"
            val commitRes = ShizukuManager.runLoggedShellCommand(appCtx, TOOL_NAME, commitCmd, timeoutSec = 45L, verified = true)
            val combinedOut = "${commitRes.stdout} ${commitRes.stderr}".trim()
            logs += "$commitCmd -> exit=${commitRes.exitCode} $combinedOut"

            val succeeded = commitRes.isSuccess && (combinedOut.contains("Success", ignoreCase = true) || combinedOut.isBlank())
            committedSuccessfully = succeeded
            val blocked = !succeeded && PlayProtectHelper.isPlayProtectBlocked(null, combinedOut)
            return@withContext ProInstallExecutionResult(
                success = succeeded,
                stillBlockedByPlayProtect = blocked,
                message = when {
                    succeeded -> "Installed successfully via Shizuku${if (skipInstallScanPro) " (install scan restored)" else ""}."
                    blocked -> "This phone still blocks the install"
                    else -> combinedOut.ifBlank { "Install failed with exit code ${commitRes.exitCode}." }
                },
                commandLogs = logs
            )
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                if (!committedSuccessfully) {
                    createdSessionId.lastOrNull()?.let { sid ->
                        runCatching {
                            ShizukuManager.runLoggedShellCommand(
                                appCtx,
                                TOOL_NAME,
                                "pm install-abandon $sid",
                                timeoutSec = 10L
                            )
                        }
                    }
                }
                if (skipInstallScanPro) {
                    // ALWAYS restore exact previous settings immediately even on exception, timeout, or cancellation
                    restoreVerifierSetting(appCtx, "verifier_verify_adb_installs", previousAdbVerify, logs)
                    if (previousPkgVerifier != null) {
                        restoreVerifierSetting(appCtx, "package_verifier_enable", previousPkgVerifier, logs)
                    }
                    UndoSnapshotStore.removeSnapshot(appCtx, "install_verifier_snapshot")
                }
            }
        }
    }

    private suspend fun restoreVerifierSetting(
        context: Context,
        key: String,
        previousValue: String?,
        logs: MutableList<String>
    ) {
        val cmd = if (previousValue.isNullOrBlank() || previousValue.equals("null", ignoreCase = true)) {
            "settings delete global $key"
        } else {
            val safe = previousValue.replace(Regex("[^a-zA-Z0-9._-]"), "")
            "settings put global $key $safe"
        }
        val res = ShizukuManager.runLoggedShellCommand(
            context,
            TOOL_NAME,
            cmd,
            verified = true,
            note = "Restored exact previous install scan setting"
        )
        ProActionsLogStore.append(
            context,
            ProActionLogEntry(
                toolName = TOOL_NAME,
                command = "verify-restore $key",
                exitCode = res.exitCode,
                stdout = res.stdout,
                stderr = res.stderr,
                verified = res.isSuccess,
                supported = res.isSuccess,
                note = "Always-restore guarantee executed"
            )
        )
        logs += "$cmd -> exit=${res.exitCode}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayProtectBlockedSheet(
    title: String = "Play Protect blocked this install",
    subtitle: String? = null,
    onRetry: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier
            .statusBarsPadding()
            .testTag("play_protect_blocked_sheet")
    ) {
        SyncModalSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.GppMaybe,
                    contentDescription = "Play Protect Warning",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Text(
                text = "Google Play Protect stopped this APK installation. Follow these 3 quick steps to install safely if you trust the source:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "1. If the prompt shows \"More details\", tap it, then tap \"Install anyway\" (or \"Install without scanning\").",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "2. Otherwise open Play Store -> tap your profile picture -> Play Protect -> gear icon -> turn off \"Scan apps with Play Protect\", install the app, and turn it back on right after.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "3. Come back here and tap Retry.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Turning off Play Protect lowers device protection. We will schedule a 10-minute reminder notification to remind you to turn it back on.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "Note: Some phones, child accounts, and work/enterprise managed devices do not allow turning Play Protect off.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { PlayProtectHelper.openPlayStore(context) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("play_protect_open_play_store_btn")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Open Play Store")
                }
                OutlinedButton(
                    onClick = { PlayProtectHelper.openSecuritySettings(context) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("play_protect_open_security_btn")
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Security settings")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onRetry != null) {
                    Button(
                        onClick = {
                            onDismiss()
                            onRetry()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_protect_retry_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Retry install")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = if (onRetry == null) Modifier.fillMaxWidth() else Modifier
                ) {
                    Text("Close")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun PlayProtectHelpDialog(
    onRetry: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    PlayProtectBlockedSheet(onRetry = onRetry, onDismiss = onDismiss)
}
