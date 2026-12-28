package com.example.feature.wififreedom

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PoppinsFontFamily

@Composable
internal fun NativePresetMappedFormDialog(
    title: String,
    subtitle: String,
    presetsLabel: String,
    presets: List<QuickPresetOption>,
    form: MappedGenericForm,
    tokens: WiFiFreedomVisualTokens,
    presetMapper: (MappedGenericForm, String) -> Map<String, String>,
    onRequestSubmit: (Map<String, String>) -> Unit,
    onOpenWebPage: () -> Unit,
    onDismiss: () -> Unit
) {
    val values = remember(form) {
        mutableStateMapOf<String, String>().apply {
            form.fields.forEach { f ->
                val key = f.name.ifBlank { f.id }
                if (key.isNotBlank()) put(key, "")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text(title, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(subtitle, fontFamily = PoppinsFontFamily, fontSize = 12.5.sp)
                Text(
                    text = presetsLabel,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = tokens.textPrimary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { option ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                val mapped = presetMapper(form, option.value)
                                mapped.forEach { (k, v) -> values[k] = v }
                            },
                            label = {
                                Text(
                                    text = option.label,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 12.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = tokens.fieldBg,
                                labelColor = tokens.textPrimary
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Text(
                    text = "Mapped path: ${form.pagePath}",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 11.sp,
                    color = tokens.textSecondary
                )
                form.fields.take(10).forEach { field ->
                    val key = field.name.ifBlank { field.id }
                    if (key.isBlank()) return@forEach
                    val labelText = field.label.ifBlank { key }
                    OutlinedTextField(
                        value = values[key].orEmpty(),
                        onValueChange = { values[key] = it },
                        label = { Text(labelText, fontFamily = PoppinsFontFamily) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = tokens.textPrimary,
                            unfocusedTextColor = tokens.textPrimary,
                            focusedBorderColor = tokens.accent,
                            unfocusedBorderColor = tokens.divider,
                            focusedLabelColor = tokens.accent,
                            unfocusedLabelColor = tokens.textSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val nonEmpty = values.filterValues { it.isNotBlank() }
                    if (nonEmpty.isNotEmpty()) onRequestSubmit(nonEmpty)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("wifi_preset_form_submit_btn")
            ) {
                Text("Continue", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onOpenWebPage, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Open web page", fontFamily = PoppinsFontFamily, color = tokens.textSecondary)
            }
        }
    )
}

@Composable
internal fun NativeBackupDiagnosticsDialog(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onRunDiagnostics: () -> Unit,
    onShareExport: () -> Unit,
    onOpenWebBackup: () -> Unit,
    onDismiss: () -> Unit
) {
    val report = state.diagnosticsReport
    val probe = state.probe

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Backup & Diagnostics", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Export a sanitized router map & diagnostics summary (passwords, tokens, MACs, IPs, and serials stripped), or open your router's full config backup page.",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.5.sp
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = tokens.fieldBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiagLine("Router", probe.detectedVendor.displayName, tokens)
                        DiagLine("Gateway ping", report.gatewayLatencyMs?.let { "$it ms" } ?: "Not run", tokens)
                        DiagLine("DNS check", if (report.completedAtMs == 0L) "Pending" else if (report.dnsWorking) "Working" else "Issue", tokens)
                        DiagLine("Internet", if (probe.hasValidatedInternet) "Online" else "Offline / Check", tokens)
                        DiagLine("Security", probe.securityLabel, tokens)
                        DiagLine("Mapped pages", "${state.mappedPages.size} pages · ${state.mappedControlsCount} controls", tokens)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onRunDiagnostics,
                        enabled = !state.isRunningSafetyCheck,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("wifi_backup_run_diag_btn")
                    ) {
                        Text(
                            text = if (state.isRunningSafetyCheck) "Checking..." else "Run diagnostics",
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.accent
                        )
                    }
                    TextButton(
                        onClick = onOpenWebBackup,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Router backup page",
                            fontFamily = PoppinsFontFamily,
                            color = tokens.textSecondary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onShareExport,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("wifi_backup_share_btn")
            ) {
                Text("Share report", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close", fontFamily = PoppinsFontFamily, color = tokens.textSecondary)
            }
        }
    )
}

@Composable
private fun DiagLine(label: String, value: String, tokens: WiFiFreedomVisualTokens) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontFamily = PoppinsFontFamily,
            fontSize = 12.sp,
            color = tokens.textSecondary
        )
        Text(
            text = value,
            fontFamily = PoppinsFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = tokens.textPrimary
        )
    }
}
