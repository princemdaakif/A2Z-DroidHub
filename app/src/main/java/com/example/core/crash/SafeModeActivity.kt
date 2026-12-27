package com.example.core.crash

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Process
import android.provider.MediaStore
import android.content.ContentValues
import android.widget.Toast
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.feature.selfupdate.SelfUpdateManager
import java.io.File

/**
 * Isolated Safe Mode recovery Activity launched in `:crash` process when 3+ crashes occur
 * within 2 minutes on the same build. Offers 1-tap rollback to the previous APK, JSON backup
 * restore staging, crash report copy, and safe relaunch without loading Hilt/Room.
 */
class SafeModeActivity : ComponentActivity() {

    companion object {
        const val PENDING_RESTORE_REL_PATH = "rollback/pending_backup_restore.json"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        runCatching {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            )
            window?.decorView?.let { decor ->
                WindowCompat.getInsetsController(window, decor).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        super.onCreate(savedInstanceState)

        val extraReport = runCatching {
            intent?.getStringExtra(GlobalCrashHandler.EXTRA_CRASH_REPORT)
        }.getOrNull()
        val reportText = runCatching {
            GlobalCrashHandler.readLastCrashReport(this)?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: extraReport.orEmpty().ifBlank { "No crash trace available." }

        val rollbackApk = SelfUpdateManager.getRollbackApkFile(this)
        val rollbackMeta = SelfUpdateManager.readRollbackVersionLabel(this)

        setContent {
            val darkColors = remember {
                darkColorScheme(
                    primary = Color(0xFF818CF8),
                    onPrimary = Color.White,
                    secondary = Color(0xFF38BDF8),
                    background = Color(0xFF0B0C10),
                    surface = Color(0xFF14161D),
                    onBackground = Color(0xFFF3F4F6),
                    onSurface = Color(0xFFF3F4F6),
                    onSurfaceVariant = Color(0xFF9CA3AF),
                    error = Color(0xFFF87171)
                )
            }
            var statusMessage by remember { mutableStateOf<String?>(null) }
            val restoreLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    val staged = stageBackupForRestore(uri)
                    statusMessage = if (staged) {
                        "Backup staged. Tap 'Try normal launch' to restore it immediately."
                    } else {
                        "Could not read selected backup JSON file."
                    }
                }
            }

            MaterialTheme(colorScheme = darkColors) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0B0C10)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .widthIn(max = 760.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF28190B),
                            border = BorderStroke(1.dp, Color(0xFFFBBF24).copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = "Safe mode active",
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(30.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "A2Z DroidHub Safe Mode",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFEF3C7)
                                    )
                                    Text(
                                        text = "Detected 3 crashes within 2 minutes. Use a recovery option below before resuming.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFFDE68A)
                                    )
                                }
                            }
                        }

                        statusMessage?.let { msg ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF14212E),
                                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFE0F2FE),
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        if (rollbackApk != null) {
                            Button(
                                onClick = {
                                    statusMessage = launchRollbackInstall(rollbackApk)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("safe_mode_restore_previous_btn"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF111827)),
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Restore previous version${rollbackMeta?.let { " ($it)" } ?: ""}",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("safe_mode_restore_backup_btn"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Restore backup (.json)", fontWeight = FontWeight.SemiBold)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val ok = GlobalCrashHandler.copyCrashReport(this@SafeModeActivity, reportText)
                                    Toast.makeText(
                                        this@SafeModeActivity,
                                        if (ok) "Crash report copied" else "Copy failed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("safe_mode_copy_report_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy report")
                            }

                            Button(
                                onClick = { launchMainNormally() },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("safe_mode_normal_launch_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Try normal launch")
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF14161D),
                            border = BorderStroke(1.dp, Color(0xFF222634)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = reportText.take(6_000),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 17.sp
                                ),
                                color = Color(0xFFD1D5DB),
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun stageBackupForRestore(uri: Uri): Boolean = runCatching {
        val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?.takeIf { it.isNotBlank() } ?: return false
        val target = File(filesDir, PENDING_RESTORE_REL_PATH)
        target.parentFile?.mkdirs()
        target.writeText(raw, Charsets.UTF_8)
        true
    }.getOrDefault(false)

    private fun launchRollbackInstall(apkFile: File): String {
        val exportedName = "A2Z-DroidHub-rollback-${System.currentTimeMillis()}.apk"
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, exportedName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { outUri ->
                    contentResolver.openOutputStream(outUri)?.use { out ->
                        apkFile.inputStream().use { it.copyTo(out) }
                    }
                }
            }
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
            "Opened installer for previous build (also saved to Downloads/$exportedName if Android requires uninstalling before downgrade)."
        }.getOrElse {
            "Saved previous APK to Downloads/$exportedName. Uninstall this build and open that APK to downgrade."
        }
    }

    private fun launchMainNormally() {
        GlobalCrashHandler.clearSafeModeHistory(this)
        GlobalCrashHandler.markCrashRead(this)
        val launchIntent = runCatching {
            packageManager.getLaunchIntentForPackage(packageName)
        }.getOrNull()?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        if (launchIntent != null) {
            runCatching { startActivity(launchIntent) }
        }
        finish()
        runCatching { Process.killProcess(Process.myPid()) }
    }
}
