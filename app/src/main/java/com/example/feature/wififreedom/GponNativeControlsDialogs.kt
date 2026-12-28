package com.example.feature.wififreedom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PoppinsFontFamily

@Composable
internal fun NativeMacFilterDialog(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onRequestBlockMac: (String, String) -> Unit,
    onRequestUnblockEntry: (MappedFilterEntry) -> Unit,
    onOpenWebPage: () -> Unit,
    onDismiss: () -> Unit
) {
    var manualMac by rememberSaveable { mutableStateOf("") }
    val macForm = state.macFilterForm
    val rules = state.macFilterEntries
    val canBlockDirectly = macForm != null || state.authSession.confirmedCapabilities.macFilter

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Blocked devices (MAC filter)", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Block or unblock devices with one tap and instant Undo. This phone cannot be blocked.",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.5.sp
                )

                if (!canBlockDirectly && rules.isEmpty()) {
                    Text(
                        "Open your router's MAC filter page once so auto-map can detect it.",
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.5.sp,
                        color = tokens.warn
                    )
                }

                if (canBlockDirectly) {
                    OutlinedTextField(
                        value = manualMac,
                        onValueChange = { manualMac = it },
                        label = { Text("MAC address to block", fontFamily = PoppinsFontFamily) },
                        placeholder = { Text("AA:BB:CC:DD:EE:FF", fontFamily = PoppinsFontFamily) },
                        singleLine = true,
                        colors = gponDialogFieldColors(tokens),
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            if (manualMac.isNotBlank()) {
                                onRequestBlockMac(manualMac.trim(), "Manual MAC")
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Block MAC", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.danger)
                    }
                }

                if (state.devices.any { it.macAddress.isNotBlank() && !it.isThisPhone && !it.isRouter } && canBlockDirectly) {
                    Text(
                        "Connected devices",
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = tokens.textPrimary
                    )
                    state.devices.filter { it.macAddress.isNotBlank() && !it.isThisPhone && !it.isRouter }.forEach { dev ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = tokens.fieldBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.displayName, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = tokens.textPrimary)
                                    Text(dev.macAddress, fontFamily = PoppinsFontFamily, fontSize = 11.5.sp, color = tokens.textSecondary)
                                }
                                TextButton(
                                    onClick = { onRequestBlockMac(dev.macAddress, dev.displayName) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Block", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.danger)
                                }
                            }
                        }
                    }
                }

                if (rules.isNotEmpty()) {
                    Text(
                        "Current blocked list",
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = tokens.textPrimary
                    )
                    rules.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = tokens.fieldBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.value, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = tokens.textPrimary)
                                    if (entry.label.isNotBlank()) {
                                        Text(entry.label, fontFamily = PoppinsFontFamily, fontSize = 11.sp, color = tokens.textSecondary, maxLines = 1)
                                    }
                                }
                                TextButton(
                                    onClick = { onRequestUnblockEntry(entry) },
                                    enabled = entry.deleteSelector.isNotBlank() || state.authSession.protocolUsed != "WebView Portal",
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Unblock", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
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
internal fun NativeUrlFilterDialog(
    state: WiFiFreedomUiState,
    tokens: WiFiFreedomVisualTokens,
    onRequestAddUrl: (String) -> Unit,
    onRequestRemoveUrl: (MappedFilterEntry) -> Unit,
    onOpenWebPage: () -> Unit,
    onDismiss: () -> Unit
) {
    var hostInput by rememberSaveable { mutableStateOf("") }
    val form = state.urlFilterForm
    val rules = state.urlFilterEntries

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Website block (URL filter)", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Block or remove websites using the mapped URL filter page on your router.",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.5.sp
                )
                if (form != null) {
                    Text(
                        text = "Quick block",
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
                        WiFiFreedomPresets.quickBlockDomains.forEach { domain ->
                            FilterChip(
                                selected = hostInput.equals(domain, ignoreCase = true),
                                onClick = { hostInput = domain },
                                label = { Text(domain, fontFamily = PoppinsFontFamily, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = tokens.fieldBg,
                                    labelColor = tokens.textPrimary
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it },
                        label = { Text("Website or domain", fontFamily = PoppinsFontFamily) },
                        placeholder = { Text("example.com", fontFamily = PoppinsFontFamily) },
                        singleLine = true,
                        colors = gponDialogFieldColors(tokens),
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            if (hostInput.isNotBlank()) {
                                onRequestAddUrl(hostInput.trim())
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Block website", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
                    }
                } else {
                    Text(
                        "This page hasn't been mapped yet. Open it in the router web page to map it.",
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.5.sp,
                        color = tokens.warn
                    )
                }

                if (rules.isNotEmpty()) {
                    Text(
                        "Current blocked sites",
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = tokens.textPrimary
                    )
                    rules.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = tokens.fieldBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = entry.value,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 13.sp,
                                    color = tokens.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { onRequestRemoveUrl(entry) },
                                    enabled = entry.deleteSelector.isNotBlank(),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Remove", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.danger)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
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
internal fun NativeAdminPasswordDialog(
    tokens: WiFiFreedomVisualTokens,
    hasCurrentPasswordField: Boolean,
    onRequestChange: (currentPass: String, newPass: String) -> Unit,
    onDismiss: () -> Unit
) {
    var currentPass by rememberSaveable { mutableStateOf("") }
    var newPass by rememberSaveable { mutableStateOf("") }
    var confirmPass by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Router admin password", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Your saved login on this phone will be updated automatically after the router accepts the new password.",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.5.sp
                )
                if (hasCurrentPasswordField) {
                    OutlinedTextField(
                        value = currentPass,
                        onValueChange = { currentPass = it; localError = null },
                        label = { Text("Current password", fontFamily = PoppinsFontFamily) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = gponDialogFieldColors(tokens),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it; localError = null },
                    label = { Text("New password", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = gponDialogFieldColors(tokens),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPass,
                    onValueChange = { confirmPass = it; localError = null },
                    label = { Text("Confirm new password", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = gponDialogFieldColors(tokens),
                    modifier = Modifier.fillMaxWidth()
                )
                localError?.let {
                    Text(it, fontFamily = PoppinsFontFamily, fontSize = 12.sp, color = tokens.danger)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        newPass.length < 4 -> localError = "Enter a stronger password (at least 4 characters)."
                        newPass != confirmPass -> localError = "New passwords do not match."
                        else -> onRequestChange(currentPass, newPass)
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Continue", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", fontFamily = PoppinsFontFamily, color = tokens.textSecondary)
            }
        }
    )
}

@Composable
internal fun NativeMappedFormDialog(
    title: String,
    subtitle: String,
    form: MappedGenericForm,
    tokens: WiFiFreedomVisualTokens,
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
                Text("Mapped path: ${form.pagePath}", fontFamily = PoppinsFontFamily, fontSize = 11.sp, color = tokens.textSecondary)
                form.fields.take(10).forEach { field ->
                    val key = field.name.ifBlank { field.id }
                    if (key.isBlank()) return@forEach
                    val labelText = field.label.ifBlank { key }
                    OutlinedTextField(
                        value = values[key].orEmpty(),
                        onValueChange = { values[key] = it },
                        label = { Text(labelText, fontFamily = PoppinsFontFamily) },
                        singleLine = true,
                        visualTransformation = if (field.type == "password") PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                        colors = gponDialogFieldColors(tokens),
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
                    if (nonEmpty.isNotEmpty()) {
                        onRequestSubmit(nonEmpty)
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp)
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
private fun gponDialogFieldColors(tokens: WiFiFreedomVisualTokens) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = tokens.textPrimary,
    unfocusedTextColor = tokens.textPrimary,
    focusedBorderColor = tokens.accent,
    unfocusedBorderColor = tokens.divider,
    focusedLabelColor = tokens.accent,
    unfocusedLabelColor = tokens.textSecondary
)
