package com.example.feature.shizuku

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FirewallAppEntry(
    val packageName: String,
    val label: String,
    val uid: Int,
    val isSystem: Boolean,
    val bgDataBlocked: Boolean,
    val protectionReason: String?
)

object ShizukuFirewallEngine {
    private const val TOOL_NAME = "App Firewall (Pro)"
    private const val SNAPSHOT_KEY = "firewall_rules"

    suspend fun loadAppsAndRules(context: Context): List<FirewallAppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val protected = ProtectedAppsGuard.getProtectedPackages(context)
        val blockedUids = if (ShizukuManager.refreshStatus(context) == ShizukuStatus.READY) {
            val res = ShizukuManager.runShellCommand("cmd netpolicy list restrict-background-blacklist")
            if (res.isSuccess) {
                Regex("\\b\\d{4,6}\\b").findAll(res.stdout).mapNotNull { it.value.toIntOrNull() }.toSet()
            } else emptySet()
        } else emptySet()

        pm.getInstalledPackages(PackageManager.GET_PERMISSIONS).mapNotNull { pkg ->
            val info = pkg.applicationInfo ?: return@mapNotNull null
            val hasInternet = pkg.requestedPermissions?.contains(android.Manifest.permission.INTERNET) == true
            if (!hasInternet) return@mapNotNull null
            val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            FirewallAppEntry(
                packageName = pkg.packageName,
                label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg.packageName),
                uid = info.uid,
                isSystem = isSys,
                bgDataBlocked = info.uid in blockedUids,
                protectionReason = protected[pkg.packageName]
            )
        }.sortedWith(
            compareByDescending<FirewallAppEntry> { it.bgDataBlocked }
                .thenBy { it.isSystem }
                .thenBy { it.label.lowercase() }
        )
    }

    suspend fun setBackgroundNetworkBlockedVerified(
        context: Context,
        entry: FirewallAppEntry,
        block: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (block) {
            val reason = ProtectedAppsGuard.protectionReason(context, entry.packageName)
            if (reason != null) return@withContext false to "Protected app ($reason) cannot be firewalled."
        }
        UndoSnapshotStore.saveSnapshot(
            context = context,
            key = SNAPSHOT_KEY,
            toolName = TOOL_NAME,
            title = "Firewall netpolicy blacklist",
            items = mapOf(entry.uid.toString() to if (entry.bgDataBlocked) "BLOCKED" else "ALLOWED"),
            preserveExisting = true
        )

        val op = if (block) "add" else "remove"
        val res = ShizukuManager.runLoggedShellCommand(
            context = context,
            toolName = TOOL_NAME,
            command = "cmd netpolicy $op restrict-background-blacklist ${entry.uid}"
        )
        if (!res.isSuccess) {
            return@withContext false to formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
        }

        val verify = ShizukuManager.runShellCommand("cmd netpolicy list restrict-background-blacklist")
        val uids = Regex("\\b\\d{4,6}\\b").findAll(verify.stdout).mapNotNull { it.value.toIntOrNull() }.toSet()
        val nowBlocked = entry.uid in uids
        val verified = verify.isSuccess && (nowBlocked == block)
        ProActionsLogStore.append(
            context,
            ProActionLogEntry(
                toolName = TOOL_NAME,
                command = "cmd netpolicy list restrict-background-blacklist",
                exitCode = verify.exitCode,
                stdout = verify.stdout,
                stderr = verify.stderr,
                verified = verified,
                supported = verified,
                note = if (verified) "Verified ${entry.label} bgDataBlocked=$nowBlocked" else "Netpolicy state mismatch"
            )
        )
        verified to if (verified) {
            "${if (block) "Blocked" else "Allowed"} background network & verified: ${entry.label}"
        } else {
            formatNotSupportedReason("Phone did not retain netpolicy rule for ${entry.label}.")
        }
    }

    suspend fun restoreAllFromSnapshot(context: Context): String = withContext(Dispatchers.IO) {
        val snap = UndoSnapshotStore.getSnapshot(context, SNAPSHOT_KEY)
            ?: return@withContext "No Firewall undo snapshot saved yet."
        var restored = 0
        snap.items.forEach { (uidStr, prev) ->
            val uid = uidStr.toIntOrNull() ?: return@forEach
            val op = if (prev == "BLOCKED") "add" else "remove"
            val res = ShizukuManager.runLoggedShellCommand(
                context,
                TOOL_NAME,
                "cmd netpolicy $op restrict-background-blacklist $uid",
                verified = true
            )
            if (res.isSuccess) restored++
        }
        UndoSnapshotStore.removeSnapshot(context, SNAPSHOT_KEY)
        "Restored $restored firewall rule(s) from undo snapshot."
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirewallToolScreen(
    onOpenVpnBlocker: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()
    val snapshots by UndoSnapshotStore.snapshots.collectAsStateWithLifecycle()

    var apps by remember { mutableStateOf<List<FirewallAppEntry>>(emptyList()) }
    var filterMode by remember { mutableStateOf("USER") } // USER, BLOCKED, ALL
    var query by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("Block background network data per app via Android netpolicy (no VPN slot used).") }

    LaunchedEffect(shizukuStatus) {
        ShizukuManager.initialize(context)
        apps = ShizukuFirewallEngine.loadAppsAndRules(context)
    }

    val filtered = remember(apps, filterMode, query) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            val matchesMode = when (filterMode) {
                "BLOCKED" -> app.bgDataBlocked
                "USER" -> !app.isSystem
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            matchesMode && matchesQuery
        }.take(60)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("shizuku_firewall_screen"),
        contentPadding = PaddingValues(DesignTokens.Spacing),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceMd)
    ) {
        item {
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = DesignTokens.accent())
                        Text(
                            "App Firewall",
                            style = DsType.sectionTitle,
                            fontWeight = DesignTokens.WeightStrong,
                            modifier = Modifier.weight(1f)
                        )
                        SubtleStatusChip("PRO")
                    }
                    Text(
                        "Stop selected apps from using Wi-Fi or mobile data in the background using Android system network policy. Core system apps stay protected.",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (shizukuStatus != ShizukuStatus.READY) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = DsColors.Warning, modifier = Modifier.size(18.dp))
                            Text(
                                if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Authorize Shizuku to manage background firewall rules."
                                else "Start Shizuku first to apply system firewall rules.",
                                style = DsType.label,
                                color = DsColors.Warning,
                                modifier = Modifier.weight(1f)
                            )
                            if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                                Button(onClick = { ShizukuManager.requestPermission() }) { Text("Authorize") }
                            }
                        }
                    }
                    Text(statusText, style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                        if ("firewall_rules" in snapshots) {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    statusText = ShizukuFirewallEngine.restoreAllFromSnapshot(context)
                                    apps = ShizukuFirewallEngine.loadAppsAndRules(context)
                                }
                            }) {
                                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(DesignTokens.SpaceXs))
                                Text("Undo rules")
                            }
                        }
                        if (onOpenVpnBlocker != null) {
                            OutlinedButton(onClick = onOpenVpnBlocker) {
                                Text("Open Local VPN")
                            }
                        }
                    }
                }
            }
        }

        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                FilterChip(selected = filterMode == "USER", onClick = { filterMode = "USER" }, label = { Text("User apps") })
                FilterChip(selected = filterMode == "BLOCKED", onClick = { filterMode = "BLOCKED" }, label = { Text("Blocked (${apps.count { it.bgDataBlocked }})") })
                FilterChip(selected = filterMode == "ALL", onClick = { filterMode = "ALL" }, label = { Text("All (${apps.size})") })
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search apps with internet access") },
                singleLine = true,
                shape = DesignTokens.BoxShape,
                modifier = Modifier.fillMaxWidth().testTag("firewall_search_input")
            )
        }

        item { DsSectionHeader("Background Network Rules (${filtered.size})") }

        items(filtered, key = { it.packageName }) { app ->
            val isProt = app.protectionReason != null
            DsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(app.label, style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                        Text(
                            "${app.packageName} • UID ${app.uid}",
                            style = DsType.label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isProt) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = DsColors.Warning, modifier = Modifier.size(14.dp))
                                Text("Protected (${app.protectionReason})", style = DsType.labelSmall, color = DsColors.Warning)
                            }
                        } else {
                            Text(
                                if (app.bgDataBlocked) "Background data BLOCKED" else "Background data allowed",
                                style = DsType.labelSmall,
                                color = if (app.bgDataBlocked) DsColors.Warning else DsColors.Success
                            )
                        }
                    }
                    Switch(
                        checked = app.bgDataBlocked,
                        enabled = !isProt,
                        onCheckedChange = { wantBlock ->
                            scope.launch {
                                val (_, msg) = ShizukuFirewallEngine.setBackgroundNetworkBlockedVerified(context, app, wantBlock)
                                statusText = msg
                                apps = ShizukuFirewallEngine.loadAppsAndRules(context)
                            }
                        }
                    )
                }
            }
        }
    }
}
