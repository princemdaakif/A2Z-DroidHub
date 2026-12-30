package com.example.feature.tools.pchid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostics card + live copyable Bluetooth HID log screen showing registration,
 * discoverability, pairing request types, bond transitions, HID state, and errors.
 */
@Composable
fun BluetoothLogAndDiagnosticsScreen(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val diag = state.btDiagnostics
    val formattedAll = remember(state.btLogs, diag) {
        BluetoothPairingFormatter.formatLogs(state.btLogs, diag)
    }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("pc_bt_log_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "diag_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.cardBg,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth().testTag("pc_bt_diagnostics_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Phone Diagnostics",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    DiagRow("Android version", diag?.let { "${it.androidRelease} (SDK ${it.sdkInt})" } ?: "Unknown", colors)
                    DiagRow("Phone brand", diag?.let { "${it.brand} ${it.model}".trim() } ?: state.localDeviceName.ifBlank { "Unknown" }, colors)
                    DiagRow("HID supported", if (diag?.hidSupported == true) "Yes" else "No", colors)
                    DiagRow("HID registered", if (diag?.appRegistered == true) "Yes" else "No", colors)
                    DiagRow("Discoverable", if (diag?.discoverableActive == true) "Active (5 min)" else "Off", colors)
                    DiagRow("Pairing failures", "${state.btFailureCount}", colors)
                }
            }
        }

        item(key = "log_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(formattedAll))
                        copied = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pc_bt_copy_log_btn")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (copied) "Copied log" else "Copy log", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        onClearLogs()
                        copied = false
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pc_bt_clear_log_btn")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear logs", tint = colors.textSecondary)
                }
            }
        }

        item(key = "log_header") {
            Text(
                text = "Events (${state.btLogs.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary
            )
        }

        if (state.btLogs.isEmpty()) {
            item(key = "log_empty") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardBg,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No Bluetooth events logged yet. Open Bluetooth mode or tap Pair new PC to record registration, pairing requests, bond changes, and HID connection states.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            itemsIndexed(state.btLogs, key = { idx, e -> "${e.timestampMs}_$idx" }) { _, entry ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.cardBg,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.category,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = colors.primary
                            )
                            Text(
                                text = timeFmt.format(Date(entry.timestampMs)),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.textSecondary
                            )
                        }
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary
                        )
                    }
                }
            }
        }

        item(key = "log_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun DiagRow(label: String, value: String, colors: PcHidVisualTokens) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary
        )
    }
}
