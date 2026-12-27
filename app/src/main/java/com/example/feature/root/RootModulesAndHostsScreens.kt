package com.example.feature.root

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.feature.dashboard.ObsidianPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

private data class RootModuleItem(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val isDisabled: Boolean,
    val isMarkedRemove: Boolean
)

@Composable
fun RootModuleManagerScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()

    var isCheckingRoot by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var modules by remember { mutableStateOf<List<RootModuleItem>>(emptyList()) }
    var confirmRemoveModule by remember { mutableStateOf<RootModuleItem?>(null) }
    var confirmReboot by remember { mutableStateOf(false) }

    fun loadModules() {
        scope.launch {
            isLoading = true
            if (!rootEnv.isGranted) {
                RootManager.refreshRootStatus(context)
            }
            if (!RootManager.envState.value.isGranted) {
                modules = emptyList()
                isLoading = false
                return@launch
            }
            val script = """
                for d in /data/adb/modules/*; do
                  [ -d "${'$'}d" ] || continue
                  id=${'$'}(basename "${'$'}d")
                  dis=0; [ -f "${'$'}d/disable" ] && dis=1
                  rem=0; [ -f "${'$'}d/remove" ] && rem=1
                  echo "===MOD_START:${'$'}id:${'$'}dis:${'$'}rem==="
                  cat "${'$'}d/module.prop" 2>/dev/null || true
                  echo "===MOD_END==="
                done
            """.trimIndent()
            val res = RootManager.execRoot(script)
            modules = parseModulesOutput(res.stdout)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { loadModules() }

    confirmRemoveModule?.let { mod ->
        val actionText = if (mod.isMarkedRemove) "Cancel Removal" else "Queue Removal"
        RootDangerConfirmDialog(
            title = "$actionText: ${mod.name}?",
            message = if (mod.isMarkedRemove) {
                "Remove the deletion flag so ${mod.name} stays installed on next reboot."
            } else {
                "Creates /data/adb/modules/${mod.id}/remove so your root manager cleanly uninstalls ${mod.name} on next reboot."
            },
            confirmLabel = actionText,
            onConfirm = {
                confirmRemoveModule = null
                scope.launch {
                    val safeId = mod.id.replace("'", "")
                    val cmd = if (mod.isMarkedRemove) {
                        "rm -f '/data/adb/modules/$safeId/remove'"
                    } else {
                        "touch '/data/adb/modules/$safeId/remove'"
                    }
                    val r = RootManager.execRoot(cmd)
                    if (r.isSuccess) {
                        onNotify(if (mod.isMarkedRemove) "Removal cancelled for ${mod.name}" else "${mod.name} queued for removal on reboot")
                        loadModules()
                    } else {
                        onNotify(r.combinedOutput.ifBlank { "Operation failed" })
                    }
                }
            },
            onDismiss = { confirmRemoveModule = null }
        )
    }

    if (confirmReboot) {
        RootDangerConfirmDialog(
            title = "Reboot to Apply Module Changes?",
            message = "Magisk, KernelSU, and APatch apply module enable/disable/remove flags during boot.",
            confirmLabel = "Reboot Now",
            onConfirm = {
                confirmReboot = false
                scope.launch { RootManager.execRoot("svc power reboot || reboot") }
            },
            onDismiss = { confirmReboot = false }
        )
    }

    val activeCount = modules.count { !it.isDisabled && !it.isMarkedRemove }
    val disabledCount = modules.count { it.isDisabled }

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
                    loadModules()
                }
            },
            onOpenManager = { RootManager.openRootManagerOrLsposed(context) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RootMiniBadge("${modules.size} Total", ObsidianPalette.TextSecondary)
            RootMiniBadge("$activeCount Active", ObsidianPalette.CatBattery)
            if (disabledCount > 0) RootMiniBadge("$disabledCount Disabled", ObsidianPalette.CatStorage)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { loadModules() }, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh modules", tint = ObsidianPalette.TextPrimary)
            }
            FilledTonalButton(
                onClick = {
                    if (!rootEnv.isGranted) onNotify("Grant root access first") else confirmReboot = true
                },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = ObsidianPalette.CatRoot.copy(alpha = 0.18f),
                    contentColor = ObsidianPalette.CatRoot
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("root_modules_reboot_btn")
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reboot", fontWeight = FontWeight.SemiBold)
            }
        }

        when {
            isLoading -> Row(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalArrangement = Arrangement.Center
            ) { CircularProgressIndicator(color = ObsidianPalette.CatRoot) }

            modules.isEmpty() -> CleanEmptyState(
                icon = Icons.Rounded.Layers,
                title = if (rootEnv.isGranted) "No Modules Installed" else "Root Required to Read Modules",
                subtitle = if (rootEnv.isGranted) {
                    "No directories found inside /data/adb/modules/."
                } else {
                    "Grant superuser access to inspect Magisk / KernelSU / APatch modules."
                },
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp)
            )

            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(modules, key = { it.id }) { mod ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (mod.isMarkedRemove) ObsidianPalette.CatRoot.copy(alpha = 0.5f) else ObsidianPalette.Border
                        )
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mod.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${mod.version.ifBlank { "v?" }} • by ${mod.author.ifBlank { "Unknown" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianPalette.TextSecondary
                                    )
                                }
                                RootMiniBadge(
                                    label = when {
                                        mod.isMarkedRemove -> "Will Remove"
                                        mod.isDisabled -> "Disabled"
                                        else -> "Active"
                                    },
                                    accent = when {
                                        mod.isMarkedRemove -> ObsidianPalette.CatRoot
                                        mod.isDisabled -> ObsidianPalette.CatStorage
                                        else -> ObsidianPalette.CatBattery
                                    }
                                )
                            }
                            if (mod.description.isNotBlank()) {
                                Text(
                                    text = mod.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianPalette.TextSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                OutlinedButton(
                                    onClick = { confirmRemoveModule = mod },
                                    border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("root_mod_remove_${mod.id}")
                                ) {
                                    Icon(
                                        imageVector = if (mod.isMarkedRemove) Icons.Rounded.Restore else Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = ObsidianPalette.CatRoot,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (mod.isMarkedRemove) "Undo Remove" else "Remove",
                                        color = ObsidianPalette.CatRoot,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (mod.isDisabled) "Off" else "Enabled",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ObsidianPalette.TextSecondary
                                    )
                                    Switch(
                                        checked = !mod.isDisabled,
                                        onCheckedChange = { enable ->
                                            scope.launch {
                                                val safeId = mod.id.replace("'", "")
                                                val cmd = if (enable) {
                                                    "rm -f '/data/adb/modules/$safeId/disable'"
                                                } else {
                                                    "touch '/data/adb/modules/$safeId/disable'"
                                                }
                                                val r = RootManager.execRoot(cmd)
                                                if (r.isSuccess) {
                                                    onNotify("${mod.name} ${if (enable) "enabled" else "disabled"} (reboot to apply)")
                                                    loadModules()
                                                } else {
                                                    onNotify(r.combinedOutput.ifBlank { "Toggle failed" })
                                                }
                                            }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = ObsidianPalette.CatBattery
                                        ),
                                        modifier = Modifier.testTag("root_mod_switch_${mod.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseModulesOutput(raw: String): List<RootModuleItem> {
    val result = mutableListOf<RootModuleItem>()
    var currentId = ""
    var disabled = false
    var remove = false
    val propMap = mutableMapOf<String, String>()

    for (line in raw.lineSequence()) {
        when {
            line.startsWith("===MOD_START:") -> {
                val parts = line.removePrefix("===MOD_START:").removeSuffix("===").split(":")
                currentId = parts.getOrNull(0).orEmpty()
                disabled = parts.getOrNull(1) == "1"
                remove = parts.getOrNull(2) == "1"
                propMap.clear()
            }
            line == "===MOD_END===" -> {
                if (currentId.isNotBlank()) {
                    result += RootModuleItem(
                        id = currentId,
                        name = propMap["name"].orEmpty().ifBlank { currentId },
                        version = propMap["version"].orEmpty(),
                        author = propMap["author"].orEmpty(),
                        description = propMap["description"].orEmpty(),
                        isDisabled = disabled,
                        isMarkedRemove = remove
                    )
                }
                currentId = ""
            }
            currentId.isNotBlank() && line.contains('=') -> {
                val idx = line.indexOf('=')
                val k = line.substring(0, idx).trim()
                val v = line.substring(idx + 1).trim()
                propMap[k] = v
            }
        }
    }
    return result.sortedBy { it.name.lowercase() }
}

private data class HostsPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val url: String
)

private val hostsPresets = listOf(
    HostsPreset(
        id = "stevenblack",
        name = "StevenBlack Unified",
        subtitle = "Popular adware + malware consolidated hosts",
        url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
    ),
    HostsPreset(
        id = "oisd_small",
        name = "OISD Small Blocklist",
        subtitle = "Low false-positive mobile ad & tracker list",
        url = "https://small.oisd.nl/hosts"
    ),
    HostsPreset(
        id = "adaway",
        name = "AdAway Default Hosts",
        subtitle = "Lightweight classic mobile ad-blocking rules",
        url = "https://adaway.org/hosts.txt"
    )
)

@Composable
fun RootHostsBlockerScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()
    val httpClient = remember {
        OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    var isCheckingRoot by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var activeHostsPath by remember { mutableStateOf("/system/etc/hosts") }
    var systemlessAvailable by remember { mutableStateOf(false) }
    var blockedDomainCount by remember { mutableStateOf(0) }
    var hostsSizeKb by remember { mutableStateOf(0L) }
    var customDomainInput by rememberSaveable { mutableStateOf("") }
    val customBlacklisted = remember { mutableStateListOf<String>() }
    val customWhitelisted = remember { mutableStateListOf<String>() }
    var pendingPreset by remember { mutableStateOf<HostsPreset?>(null) }
    var confirmRestoreDefault by remember { mutableStateOf(false) }

    fun inspectHosts() {
        scope.launch {
            isBusy = true
            if (!rootEnv.isGranted) RootManager.refreshRootStatus(context)
            if (!RootManager.envState.value.isGranted) {
                isBusy = false
                return@launch
            }
            val probeCmd = """
                if [ -d /data/adb/modules/hosts/system/etc ]; then
                  TARGET=/data/adb/modules/hosts/system/etc/hosts
                  SYS=1
                elif [ -d /data/adb/modules/zygisk_hosts/system/etc ]; then
                  TARGET=/data/adb/modules/zygisk_hosts/system/etc/hosts
                  SYS=1
                else
                  TARGET=/system/etc/hosts
                  SYS=0
                fi
                [ -f "${'$'}TARGET" ] || TARGET=/system/etc/hosts
                CNT=${'$'}(grep -cE '^(0\.0\.0\.0|127\.0\.0\.1)[[:space:]]+' "${'$'}TARGET" 2>/dev/null || echo 0)
                SZ=${'$'}(wc -c < "${'$'}TARGET" 2>/dev/null || echo 0)
                echo "PATH=${'$'}TARGET"
                echo "SYS=${'$'}SYS"
                echo "CNT=${'$'}CNT"
                echo "SZ=${'$'}SZ"
            """.trimIndent()
            val res = RootManager.execRoot(probeCmd)
            res.stdout.lineSequence().forEach { line ->
                when {
                    line.startsWith("PATH=") -> activeHostsPath = line.removePrefix("PATH=").trim()
                    line.startsWith("SYS=") -> systemlessAvailable = line.removePrefix("SYS=").trim() == "1"
                    line.startsWith("CNT=") -> {
                        val raw = line.removePrefix("CNT=").trim().toIntOrNull() ?: 0
                        blockedDomainCount = (raw - 1).coerceAtLeast(0)
                    }
                    line.startsWith("SZ=") -> hostsSizeKb = (line.removePrefix("SZ=").trim().toLongOrNull() ?: 0L) / 1024L
                }
            }
            isBusy = false
        }
    }

    LaunchedEffect(Unit) { inspectHosts() }

    suspend fun writeHostsContent(rawHosts: String): RootCmdResult = withContext(Dispatchers.IO) {
        val whitelistSet = customWhitelisted.map { it.lowercase() }.toSet()
        val lines = rawHosts.lineSequence()
            .filter { line ->
                val t = line.trim()
                if (t.isEmpty() || t.startsWith("#")) return@filter true
                val parts = t.split(Regex("\\s+"))
                val host = parts.getOrNull(1)?.lowercase() ?: return@filter true
                host !in whitelistSet
            }
            .toMutableList()
        if (lines.none { it.contains("localhost") }) {
            lines.add(0, "::1 localhost")
            lines.add(0, "127.0.0.1 localhost")
        }
        customBlacklisted.forEach { domain ->
            lines += "0.0.0.0 $domain"
        }

        val tempFile = File(context.cacheDir, "droidhub_hosts.tmp")
        tempFile.writeText(lines.joinToString("\n") + "\n")

        val destPath = if (systemlessAvailable) activeHostsPath else "/data/adb/modules/hosts/system/etc/hosts"
        val installScript = if (systemlessAvailable) {
            "cp '${tempFile.absolutePath}' '$activeHostsPath' && chmod 644 '$activeHostsPath'"
        } else {
            // Try creating Magisk/KSU systemless hosts skeleton if /data/adb/modules exists, or remount fallback
            """
                if [ -d /data/adb/modules ]; then
                  mkdir -p /data/adb/modules/hosts/system/etc
                  if [ ! -f /data/adb/modules/hosts/module.prop ]; then
                    printf "id=hosts\nname=A2Z Systemless Hosts\nversion=1.0\nversionCode=1\nauthor=A2Z DroidHub\ndescription=Systemless hosts ad blocker\n" > /data/adb/modules/hosts/module.prop
                  fi
                  cp '${tempFile.absolutePath}' '$destPath' && chmod 644 '$destPath'
                else
                  mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null || true
                  cp '${tempFile.absolutePath}' /system/etc/hosts && chmod 644 /system/etc/hosts
                fi
            """.trimIndent()
        }
        val result = RootManager.execRoot(installScript)
        runCatching { tempFile.delete() }
        result
    }

    pendingPreset?.let { preset ->
        RootDangerConfirmDialog(
            title = "Apply ${preset.name}?",
            message = "Downloads latest blocklist from ${preset.url} and writes to ${if (systemlessAvailable) activeHostsPath else "systemless hosts module"}.",
            confirmLabel = "Download & Apply",
            onConfirm = {
                pendingPreset = null
                scope.launch {
                    isBusy = true
                    val downloaded = withContext(Dispatchers.IO) {
                        runCatching {
                            val req = Request.Builder().url(preset.url).build()
                            httpClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                                resp.body?.string().orEmpty()
                            }
                        }
                    }
                    downloaded.onSuccess { body ->
                        val res = writeHostsContent(body)
                        if (res.isSuccess) {
                            onNotify("${preset.name} applied successfully")
                            inspectHosts()
                        } else {
                            onNotify(res.combinedOutput.ifBlank { "Failed to write hosts file" })
                        }
                    }.onFailure {
                        onNotify("Download failed: ${it.localizedMessage}")
                    }
                    isBusy = false
                }
            },
            onDismiss = { pendingPreset = null }
        )
    }

    if (confirmRestoreDefault) {
        RootDangerConfirmDialog(
            title = "Restore Default Hosts?",
            message = "Resets hosts back to clean '127.0.0.1 localhost' and '::1 localhost' entries.",
            confirmLabel = "Restore Default",
            accentColor = ObsidianPalette.CatStorage,
            onConfirm = {
                confirmRestoreDefault = false
                scope.launch {
                    isBusy = true
                    val res = writeHostsContent("127.0.0.1 localhost\n::1 localhost\n")
                    if (res.isSuccess) {
                        onNotify("Default hosts restored")
                        inspectHosts()
                    } else {
                        onNotify(res.combinedOutput.ifBlank { "Failed to restore hosts" })
                    }
                    isBusy = false
                }
            },
            onDismiss = { confirmRestoreDefault = false }
        )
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
                    inspectHosts()
                }
            },
            onOpenManager = { RootManager.openRootManagerOrLsposed(context) }
        )

        RootSectionCard(
            title = "Hosts Status",
            subtitle = "Target: $activeHostsPath",
            accent = ObsidianPalette.CatBattery
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RootMiniBadge("$blockedDomainCount blocked rules", ObsidianPalette.CatBattery)
                RootMiniBadge("${hostsSizeKb} KB", ObsidianPalette.CatTransfer)
                RootMiniBadge(
                    if (systemlessAvailable) "Systemless Active" else "Will Auto-Create Module",
                    if (systemlessAvailable) ObsidianPalette.CatBattery else ObsidianPalette.CatStorage
                )
            }
            if (!systemlessAvailable) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = ObsidianPalette.CatStorage, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Tip: Enable Systemless Hosts in Magisk Settings (or install a hosts module on KernelSU/APatch) so updates persist seamlessly across reboots.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianPalette.CatStorage
                    )
                }
            }
        }

        RootSectionCard(
            title = "Ad-Block Presets",
            subtitle = "Choose a hosts list to block ads & telemetry system-wide",
            accent = ObsidianPalette.CatRoot
        ) {
            hostsPresets.forEach { preset ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianPalette.SubCard,
                    border = BorderStroke(1.dp, ObsidianPalette.BorderStrong)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = ObsidianPalette.CatRoot)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.name, style = MaterialTheme.typography.titleSmall, color = ObsidianPalette.TextPrimary)
                            Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = ObsidianPalette.TextSecondary)
                        }
                        FilledTonalButton(
                            onClick = {
                                if (!rootEnv.isGranted) onNotify("Grant root access first") else pendingPreset = preset
                            },
                            enabled = !isBusy,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ObsidianPalette.CatRoot.copy(alpha = 0.18f),
                                contentColor = ObsidianPalette.CatRoot
                            ),
                            modifier = Modifier.testTag("root_hosts_preset_${preset.id}")
                        ) {
                            Text("Apply", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    if (!rootEnv.isGranted) onNotify("Grant root access first") else confirmRestoreDefault = true
                },
                enabled = !isBusy,
                border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                modifier = Modifier.fillMaxWidth().testTag("root_hosts_restore_btn")
            ) {
                Icon(Icons.Rounded.Restore, contentDescription = null, tint = ObsidianPalette.TextPrimary, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restore Default Hosts", color = ObsidianPalette.TextPrimary)
            }
        }

        RootSectionCard(
            title = "Custom Block / Allow Rules",
            subtitle = "Domains added here are merged next time you apply a list (or tap Apply Custom)",
            accent = ObsidianPalette.CatTransfer
        ) {
            OutlinedTextField(
                value = customDomainInput,
                onValueChange = { customDomainInput = it },
                placeholder = { Text("ads.example.com") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ObsidianPalette.CatTransfer,
                    unfocusedBorderColor = ObsidianPalette.BorderStrong,
                    focusedContainerColor = ObsidianPalette.SubCard,
                    unfocusedContainerColor = ObsidianPalette.SubCard
                ),
                modifier = Modifier.fillMaxWidth().testTag("root_hosts_custom_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val d = customDomainInput.trim().lowercase()
                        if (d.contains('.')) {
                            if (d !in customBlacklisted) customBlacklisted += d
                            customWhitelisted.remove(d)
                            customDomainInput = ""
                            onNotify("Added $d to custom blocklist")
                        } else {
                            onNotify("Enter a valid domain")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianPalette.CatRoot, contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF0E1220) else Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Blacklist", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = {
                        val d = customDomainInput.trim().lowercase()
                        if (d.contains('.')) {
                            if (d !in customWhitelisted) customWhitelisted += d
                            customBlacklisted.remove(d)
                            customDomainInput = ""
                            onNotify("Added $d to whitelist")
                        } else {
                            onNotify("Enter a valid domain")
                        }
                    },
                    border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Whitelist", color = ObsidianPalette.TextPrimary)
                }
            }

            if (customBlacklisted.isNotEmpty() || customWhitelisted.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    customBlacklisted.forEach { d -> RootMiniBadge("Block: $d", ObsidianPalette.CatRoot) }
                    customWhitelisted.forEach { d -> RootMiniBadge("Allow: $d", ObsidianPalette.CatBattery) }
                }
            }
        }

        if (isBusy) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = ObsidianPalette.CatRoot)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
