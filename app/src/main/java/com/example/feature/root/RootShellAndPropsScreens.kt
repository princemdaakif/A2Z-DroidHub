package com.example.feature.root

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.feature.dashboard.ObsidianPalette
import kotlinx.coroutines.launch

private data class ShellPreset(val label: String, val command: String)

private val shellPresets = listOf(
    ShellPreset("id", "id"),
    ShellPreset("SELinux", "getenforce"),
    ShellPreset("magisk -v", "command -v magisk >/dev/null 2>&1 && magisk -v || echo 'Magisk CLI not present'"),
    ShellPreset("ksud -V", "command -v ksud >/dev/null 2>&1 && ksud -V || ([ -x /data/adb/ksu/bin/ksud ] && /data/adb/ksu/bin/ksud -V || echo 'ksud not present')"),
    ShellPreset("Battery dump", "dumpsys battery | head -n 30"),
    ShellPreset("Trim /data", "fstrim -v /data"),
    ShellPreset("Dalvik/Cache size", "du -sh /data/dalvik-cache /data/cache 2>/dev/null || true"),
    ShellPreset("Active Modules", "ls -la /data/adb/modules 2>/dev/null || echo 'No /data/adb/modules'")
)

@Composable
fun RootShellScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()

    var isCheckingRoot by remember { mutableStateOf(false) }
    var commandText by rememberSaveable { mutableStateOf("id && getenforce") }
    var isRunning by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<RootCmdResult?>(null) }
    val history = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        if (rootEnv.lastCheckedMs == 0L) {
            isCheckingRoot = true
            RootManager.refreshRootStatus(context)
            isCheckingRoot = false
        }
    }

    fun executeCommand(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isBlank()) {
            onNotify("Enter a shell command first")
            return
        }
        scope.launch {
            isRunning = true
            if (!rootEnv.isGranted) {
                RootManager.refreshRootStatus(context, forceNewShell = true)
            }
            val result = RootManager.execRoot(trimmed)
            lastResult = result
            history.remove(trimmed)
            history.add(0, trimmed)
            if (history.size > 10) history.removeAt(history.lastIndex)
            isRunning = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RootAccessGuardBanner(
            rootEnv = rootEnv,
            isChecking = isCheckingRoot,
            onRecheckRoot = {
                scope.launch {
                    isCheckingRoot = true
                    RootManager.refreshRootStatus(context, forceNewShell = true)
                    isCheckingRoot = false
                }
            },
            onOpenManager = {
                if (!RootManager.openRootManagerOrLsposed(context)) {
                    onNotify("No root manager app found")
                }
            }
        )

        RootSectionCard(
            title = "Superuser Command Runner",
            subtitle = "Commands run via libsu root shell on background IO thread",
            accent = ObsidianPalette.CatRoot
        ) {
            OutlinedTextField(
                value = commandText,
                onValueChange = { commandText = it },
                label = { Text("Command (su)") },
                placeholder = { Text("e.g. id && ls /data/adb/modules") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = ObsidianPalette.TextPrimary
                ),
                singleLine = false,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ObsidianPalette.CatRoot,
                    unfocusedBorderColor = ObsidianPalette.BorderStrong,
                    focusedContainerColor = ObsidianPalette.SubCard,
                    unfocusedContainerColor = ObsidianPalette.SubCard
                ),
                trailingIcon = {
                    if (commandText.isNotEmpty()) {
                        IconButton(
                            onClick = { commandText = "" },
                            modifier = Modifier.testTag("root_shell_clear_btn")
                        ) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear command", tint = ObsidianPalette.TextMuted)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("root_shell_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { executeCommand(commandText) },
                    enabled = !isRunning,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatRoot,
                        contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF0E1220) else Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("root_shell_run_btn")
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF0E1220) else Color.White)
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isRunning) "Running..." else "Run as Root", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { lastResult = null },
                    border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("root_shell_clear_output_btn")
                ) {
                    Text("Clear Log", color = ObsidianPalette.TextSecondary)
                }
            }
        }

        RootSectionCard(
            title = "Quick Presets",
            subtitle = "Tap to load & execute safe inspection commands",
            accent = ObsidianPalette.CatTransfer
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                shellPresets.forEach { preset ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianPalette.SubCard,
                        border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                        modifier = Modifier
                            .clickable(enabled = !isRunning) {
                                commandText = preset.command
                                executeCommand(preset.command)
                            }
                            .testTag("root_shell_preset_${preset.label}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = ObsidianPalette.CatTransfer, modifier = Modifier.size(14.dp))
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = ObsidianPalette.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            RootSectionCard(
                title = "Recent Commands",
                accent = ObsidianPalette.TextSecondary
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    history.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianPalette.SubCard,
                            border = BorderStroke(1.dp, ObsidianPalette.Border),
                            modifier = Modifier.clickable { commandText = item }
                        ) {
                            Text(
                                text = item,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = ObsidianPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        val res = lastResult
        RootTerminalOutputBox(
            title = "Shell Output",
            outputText = res?.combinedOutput?.ifBlank { "(Command completed with empty output)" }
                ?: "Tap 'Run as Root' or pick a quick preset above.",
            exitCode = res?.exitCode,
            onCopy = {
                val content = res?.combinedOutput.orEmpty()
                if (content.isNotBlank()) {
                    copyRootTextToClipboard(context, "Root Shell Output", content)
                    onNotify("Shell output copied")
                } else {
                    onNotify("Nothing to copy yet")
                }
            }
        )

        Spacer(Modifier.height(16.dp))
    }
}

private data class BuildPropItem(val key: String, val value: String)

@Composable
fun RootBuildPropsScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()

    var isCheckingRoot by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var props by remember { mutableStateOf<List<BuildPropItem>>(emptyList()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var editingProp by remember { mutableStateOf<BuildPropItem?>(null) }
    var editValueText by remember { mutableStateOf("") }
    var pendingConfirmApply by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun loadProps() {
        scope.launch {
            isLoading = true
            if (!rootEnv.isGranted) {
                RootManager.refreshRootStatus(context)
            }
            val result = if (RootManager.envState.value.isGranted) {
                RootManager.execRoot("getprop")
            } else {
                // Fallback non-root read of public properties via getprop
                val out = runCatching {
                    ProcessBuilder("getprop").start().inputStream.bufferedReader().readText()
                }.getOrDefault("")
                RootCmdResult(0, out, "")
            }
            val regex = Regex("""^\[([^\]]+)\]:\s*\[(.*)\]$""")
            props = result.stdout.lineSequence()
                .mapNotNull { line ->
                    val m = regex.matchEntire(line.trim()) ?: return@mapNotNull null
                    BuildPropItem(m.groupValues[1], m.groupValues[2])
                }
                .sortedBy { it.key }
                .toList()
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { loadProps() }

    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQuery = q
        }
    }

    val filtered = remember(props, debouncedQuery) {
        val q = debouncedQuery
        if (q.isBlank()) props else props.filter {
            it.key.lowercase().contains(q) || it.value.lowercase().contains(q)
        }
    }

    editingProp?.let { prop ->
        AlertDialog(
            onDismissRequest = { editingProp = null },
            containerColor = ObsidianPalette.Surface,
            titleContentColor = ObsidianPalette.TextPrimary,
            textContentColor = ObsidianPalette.TextSecondary,
            title = { Text("Override Runtime Property", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = prop.key,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = ObsidianPalette.CatRootWarm
                    )
                    OutlinedTextField(
                        value = editValueText,
                        onValueChange = { editValueText = it },
                        label = { Text("New value") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("root_prop_edit_input")
                    )
                    Text(
                        text = "Uses resetprop (Magisk/KSU) when available, otherwise setprop. Changes persist until reboot unless set via boot script.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianPalette.TextMuted
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmApply = prop.key to editValueText
                        editingProp = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianPalette.CatRoot, contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF0E1220) else Color.White)
                ) {
                    Text("Apply", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingProp = null }) {
                    Text("Cancel", color = ObsidianPalette.TextSecondary)
                }
            }
        )
    }

    pendingConfirmApply?.let { (key, value) ->
        RootDangerConfirmDialog(
            title = "Apply Property Override?",
            message = "Set '$key' to '$value' at runtime? Invalid system property changes can cause UI instability until reboot.",
            confirmLabel = "Apply Override",
            onConfirm = {
                pendingConfirmApply = null
                scope.launch {
                    val safeKey = key.replace("'", "")
                    val safeVal = value.replace("'", "'\\''")
                    val cmd = "if command -v resetprop >/dev/null 2>&1; then resetprop '$safeKey' '$safeVal'; else setprop '$safeKey' '$safeVal'; fi"
                    val res = RootManager.execRoot(cmd)
                    if (res.isSuccess) {
                        onNotify("Updated $key")
                        loadProps()
                    } else {
                        onNotify(res.combinedOutput.ifBlank { "Failed to update property" })
                    }
                }
            },
            onDismiss = { pendingConfirmApply = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RootAccessGuardBanner(
            rootEnv = rootEnv,
            isChecking = isCheckingRoot,
            onRecheckRoot = {
                scope.launch {
                    isCheckingRoot = true
                    RootManager.refreshRootStatus(context, forceNewShell = true)
                    isCheckingRoot = false
                    loadProps()
                }
            },
            onOpenManager = { RootManager.openRootManagerOrLsposed(context) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search ${props.size} properties (e.g. ro.build, dalvik)") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ObsidianPalette.CatRoot,
                    unfocusedBorderColor = ObsidianPalette.BorderStrong,
                    focusedContainerColor = ObsidianPalette.Surface,
                    unfocusedContainerColor = ObsidianPalette.Surface
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("root_props_search_input")
            )
            IconButton(
                onClick = { loadProps() },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("root_props_refresh_btn")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh properties", tint = ObsidianPalette.TextPrimary)
            }
        }

        if (isLoading) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(color = ObsidianPalette.CatRoot)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.key }) { prop ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.Border)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = prop.key,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = ObsidianPalette.CatRootWarm,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = prop.value.ifBlank { "(empty)" },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = ObsidianPalette.TextPrimary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    copyRootTextToClipboard(context, prop.key, "${prop.key}=${prop.value}")
                                    onNotify("Copied ${prop.key}")
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy property", tint = ObsidianPalette.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    if (!rootEnv.isGranted) {
                                        onNotify("Grant root access first to override properties")
                                    } else {
                                        editingProp = prop
                                        editValueText = prop.value
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit property", tint = ObsidianPalette.CatRoot, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class PowerActionSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val command: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun RootPowerMenuScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()
    var isCheckingRoot by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<PowerActionSpec?>(null) }

    val cBattery = ObsidianPalette.CatBattery
    val cTransfer = ObsidianPalette.CatTransfer
    val cStorage = ObsidianPalette.CatStorage
    val cPro = ObsidianPalette.CatPro
    val cRootWarm = ObsidianPalette.CatRootWarm
    val cRoot = ObsidianPalette.CatRoot
    val actions = remember(cBattery, cTransfer, cStorage, cPro, cRootWarm, cRoot) {
        listOf(
            PowerActionSpec(
                id = "reboot_system",
                title = "Reboot System",
                subtitle = "Perform a clean Android OS restart",
                command = "svc power reboot || reboot",
                icon = Icons.Rounded.RestartAlt,
                accent = cBattery
            ),
            PowerActionSpec(
                id = "reboot_recovery",
                title = "Reboot to Recovery",
                subtitle = "Boot directly into TWRP / OrangeFox / Stock Recovery",
                command = "svc power reboot recovery || reboot recovery",
                icon = Icons.Rounded.PowerSettingsNew,
                accent = cTransfer
            ),
            PowerActionSpec(
                id = "reboot_bootloader",
                title = "Reboot to Bootloader / Fastboot",
                subtitle = "Boot directly into Fastboot / Bootloader mode",
                command = "svc power reboot bootloader || reboot bootloader",
                icon = Icons.Rounded.Bolt,
                accent = cStorage
            ),
            PowerActionSpec(
                id = "reboot_download",
                title = "Reboot to Download / EDL",
                subtitle = "Boot into OEM Download (Odin) or EDL flash mode",
                command = "svc power reboot download || reboot download || reboot edl",
                icon = Icons.Rounded.PowerSettingsNew,
                accent = cPro
            ),
            PowerActionSpec(
                id = "soft_reboot",
                title = "Soft Reboot (Restart Zygote)",
                subtitle = "Restart Android runtime & framework without full kernel reboot",
                command = "setprop ctl.restart zygote",
                icon = Icons.Rounded.Refresh,
                accent = cRootWarm
            ),
            PowerActionSpec(
                id = "restart_systemui",
                title = "Restart SystemUI",
                subtitle = "Reload status bar, QS panel & launcher surface immediately",
                command = "pkill -f com.android.systemui || killall com.android.systemui",
                icon = Icons.Rounded.Refresh,
                accent = cRoot
            )
        )
    }

    pendingAction?.let { act ->
        RootDangerConfirmDialog(
            title = "${act.title}?",
            message = "This will execute '${act.command}' as root right now. Unsaved work in other apps may be lost.",
            confirmLabel = act.title,
            accentColor = act.accent,
            onConfirm = {
                pendingAction = null
                scope.launch {
                    val res = RootManager.execRoot(act.command)
                    if (!res.isSuccess) {
                        onNotify(res.combinedOutput.ifBlank { "Power action failed" })
                    } else {
                        onNotify("${act.title} triggered")
                    }
                }
            },
            onDismiss = { pendingAction = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RootAccessGuardBanner(
            rootEnv = rootEnv,
            isChecking = isCheckingRoot,
            onRecheckRoot = {
                scope.launch {
                    isCheckingRoot = true
                    RootManager.refreshRootStatus(context, forceNewShell = true)
                    isCheckingRoot = false
                }
            },
            onOpenManager = { RootManager.openRootManagerOrLsposed(context) }
        )

        actions.forEach { act ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianPalette.Surface,
                border = BorderStroke(1.dp, ObsidianPalette.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!rootEnv.isGranted) {
                            onNotify("Grant root access first")
                        } else {
                            pendingAction = act
                        }
                    }
                    .testTag("root_power_${act.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = act.accent.copy(alpha = 0.15f)
                    ) {
                        Icon(
                            imageVector = act.icon,
                            contentDescription = act.title,
                            tint = act.accent,
                            modifier = Modifier.padding(10.dp).size(22.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = act.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianPalette.TextPrimary
                        )
                        Text(
                            text = act.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianPalette.TextSecondary
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (!rootEnv.isGranted) {
                                onNotify("Grant root access first")
                            } else {
                                pendingAction = act
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = act.accent.copy(alpha = 0.16f),
                            contentColor = act.accent
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Run", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
