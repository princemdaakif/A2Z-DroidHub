package com.example.core.crash

import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Isolated crash-catcher Activity running in the `:crash` process (`android:process=":crash"`).
 * Deliberately free of Hilt, Room, libsu, and Shizuku so it reliably displays the full stack trace
 * even if startup or DI initialization throws an uncaught exception.
 */
class CrashReportActivity : ComponentActivity() {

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
        }.getOrNull()
            ?: extraReport?.takeIf { it.isNotBlank() }
            ?: "No crash details were written to files/last_crash.txt."

        setContent {
            val darkColors = remember {
                darkColorScheme(
                    primary = Color(0xFF818CF8),
                    onPrimary = Color.White,
                    secondary = Color(0xFF38BDF8),
                    background = Color(0xFF0B0C10),
                    surface = Color(0xFF14161D),
                    surfaceContainerHighest = Color(0xFF161922),
                    onBackground = Color(0xFFF3F4F6),
                    onSurface = Color(0xFFF3F4F6),
                    onSurfaceVariant = Color(0xFF9CA3AF),
                    error = Color(0xFFF87171),
                    errorContainer = Color(0xFF3B1219),
                    onErrorContainer = Color(0xFFFECACA),
                    outline = Color(0xFF222634)
                )
            }
            MaterialTheme(colorScheme = darkColors) {
                CrashReportScreen(
                    report = reportText,
                    onCopy = {
                        val ok = GlobalCrashHandler.copyCrashReport(this, reportText)
                        Toast.makeText(
                            this,
                            if (ok) "Crash log copied to clipboard" else "Could not copy crash log",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onRestart = {
                        restartMainApp()
                    }
                )
            }
        }
    }

    private fun restartMainApp() {
        runCatching { GlobalCrashHandler.markCrashRead(this) }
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

@Composable
private fun CrashReportScreen(
    report: String,
    onCopy: () -> Unit,
    onRestart: () -> Unit
) {
    val summaryLine = remember(report) {
        report.lineSequence()
            .firstOrNull { it.startsWith("Error:") }
            ?.removePrefix("Error:")
            ?.trim()
            ?: "Unexpected error"
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0B0C10)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF231117),
                border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = "App crash report",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(28.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "A2Z DroidHub Stopped Unexpectedly",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFEE2E2)
                        )
                        Text(
                            text = summaryLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFCA5A5)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCopy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("crash_activity_copy_btn"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF818CF8),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Crash Log", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onRestart,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("crash_activity_restart_btn"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Restart App", color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold)
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("crash_activity_trace_surface"),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF14161D),
                border = BorderStroke(1.dp, Color(0xFF222634))
            ) {
                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()
                SelectionContainer {
                    Text(
                        text = report,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 18.sp
                        ),
                        color = Color(0xFFE5E7EB),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(vScroll)
                            .horizontalScroll(hScroll)
                            .padding(14.dp)
                    )
                }
            }

            Spacer(Modifier.height(2.dp))
        }
    }
}
