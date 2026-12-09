package com.example.feature.shizuku

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebloaterToolScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()

    var activeTab by remember { mutableIntStateOf(0) } // 0 = System Apps, 1 = Removed
    var apps by remember { mutableStateOf<List<DebloatAppEntry>>(emptyList()) }
    var removedRecords by remember { mutableStateOf<List<RemovedAppRecord>>(emptyList()) }
    var uadUpdatedAtMs by remember { mutableStateOf(0L) }
    var isUpdatingUad by remember { mutableStateOf(false) }

    var selectedGroup by remember { mutableStateOf<DebloatGroup?>(null) }
    var selectedRecFilter by remember { mutableStateOf<DebloatRecommendation?>(null) }
    var query by remember { mutableStateOf("") }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }

    var isBusy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Pick apps or use a Recommended preset. Protected core apps stay locked.") }
    var batchResults by remember { mutableStateOf<List<DebloatBatchItemResult>>(emptyList()) }

    var showExpertUnsafeWarning by remember { mutableStateOf(false) }
    var showConfirmRemovalDialog by remember { mutableStateOf(false) }

    fun reloadAll() {
        scope.launch {
            val (loaded, updatedAt) = DebloaterEngine.loadSystemApps(context)
            apps = loaded
            uadUpdatedAtMs = updatedAt
            val savedRemoved = DebloaterEngine.getRemovedRecords(context)
            val missingSystem = loaded.filter { !it.isInstalledForUser }.map {
                RemovedAppRecord(
                    packageName = it.packageName,
                    label = it.label,
                    removedAtMs = 0L,
                    groupName = it.group.label,
                    recommendationName = it.recommendation.label
                )
            }
            removedRecords = (savedRemoved + missingSystem).distinctBy { it.packageName }
        }
    }

    LaunchedEffect(Unit) {
        ShizukuManager.initialize(context)
        reloadAll()
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = DebloaterCatalogHelper.exportRemovedListJson(removedRecords)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                    true
                }.getOrDefault(false)
            }
            statusText = if (ok) "Exported ${removedRecords.size} removed packages to JSON."
            else "Could not save JSON file."
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                DebloaterCatalogHelper.importRemovedListJson(raw)
            }
            res.onSuccess { imported ->
                val merged = (DebloaterEngine.getRemovedRecords(context) + imported).distinctBy { it.packageName }
                DebloaterEngine.saveRemovedRecords(context, merged)
                val pkgsToRemove = imported.mapNotNull { rec ->
                    apps.firstOrNull { it.packageName == rec.packageName && it.isInstalledForUser && it.protectionReason == null }
                }
                if (pkgsToRemove.isNotEmpty() && shizukuStatus == ShizukuStatus.READY) {
                    isBusy = true
                    batchResults = DebloaterEngine.removeSelectedForUserVerified(context, pkgsToRemove)
                    isBusy = false
                    reloadAll()
                } else {
                    removedRecords = (merged + removedRecords).distinctBy { it.packageName }
                }
                statusText = "Imported ${imported.size} packages into Removed list."
            }.onFailure {
                statusText = "Invalid Debloater JSON: ${it.localizedMessage}"
            }
        }
    }

    val activeSystemApps = remember(apps) { apps.filter { it.isInstalledForUser } }
    val filtered = remember(activeSystemApps, selectedGroup, selectedRecFilter, query) {
        val q = query.trim().lowercase()
        activeSystemApps.filter { app ->
            val groupOk = selectedGroup == null || app.group == selectedGroup
            val recOk = selectedRecFilter == null || app.recommendation == selectedRecFilter
            val queryOk = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            groupOk && recOk && queryOk
        }.take(120)
    }

    val selectedEntries = remember(apps, selectedPackages) {
        apps.filter { it.packageName in selectedPackages && it.protectionReason == null && it.isInstalledForUser }
    }

    Column(modifier = modifier.fillMaxSize().testTag("shizuku_debloater_screen")) {
        LazyColumn(
            modifier = Modifier.weight(1f),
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
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                tint = DesignTokens.accent(),
                                modifier = Modifier.size(DesignTokens.LargeIconSize)
                            )
                            Column(Modifier.weight(1f)) {
                                Text("Debloater", style = DsType.sectionTitle, fontWeight = DesignTokens.WeightStrong)
                                Text(
                                    "${Build.MANUFACTURER} • User 0 safe uninstall with UAD descriptions",
                                    style = DsType.label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SubtleStatusChip("PRO")
                        }
                        Text(
                            "Uses pm uninstall -k --user 0 with automatic backup and verification. Phone, Messages, Settings, Keyboard, Launcher, System UI, DroidHub, and critical services remain locked.",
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
                                    if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Authorize Shizuku to remove or restore system apps."
                                    else "Start Shizuku first to run Debloater commands.",
                                    style = DsType.label,
                                    color = DsColors.Warning,
                                    modifier = Modifier.weight(1f)
                                )
                                if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                                    Button(onClick = { ShizukuManager.requestPermission() }) { Text("Authorize") }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text(statusText, style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val uadLabel = if (uadUpdatedAtMs > 0L) {
                                val fmt = SimpleDateFormat("MMM d", Locale.US)
                                "UAD GitHub (${fmt.format(Date(uadUpdatedAtMs))})"
                            } else "Bundled UAD-ng list (GPL-3.0)"
                            Text(uadLabel, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(
                                enabled = !isUpdatingUad,
                                onClick = {
                                    scope.launch {
                                        isUpdatingUad = true
                                        val (_, msg) = DebloaterEngine.updateUadCatalogFromGitHub(context)
                                        statusText = msg
                                        reloadAll()
                                        isUpdatingUad = false
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(DesignTokens.SpaceXs))
                                Text(if (isUpdatingUad) "Updating..." else "Update UAD list")
                            }
                        }
                    }
                }
            }

            if (batchResults.isNotEmpty()) {
                item {
                    DsCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Verification results (${batchResults.count { it.verified }}/${batchResults.size} removed)", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                                TextButton(onClick = { batchResults = emptyList() }) { Text("Dismiss") }
                            }
                            batchResults.forEach { r ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                                    Icon(
                                        imageVector = if (r.verified) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (r.verified) DsColors.Success else DsColors.Warning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text("${r.label} (${r.packageName})", style = DsType.label, fontWeight = DesignTokens.WeightStrong)
                                        Text(r.message, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("System apps (${activeSystemApps.size})") },
                        modifier = Modifier.testTag("debloater_tab_apps")
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("Removed (${removedRecords.size})") },
                        modifier = Modifier.testTag("debloater_tab_removed")
                    )
                }
            }

            if (activeTab == 0) {
                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = DesignTokens.accent(), modifier = Modifier.size(18.dp))
                                Text("Brand Presets (Recommended only)", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                                DebloatPreset.entries.forEach { preset ->
                                    FilledTonalButton(
                                        onClick = {
                                            val picks = DebloaterCatalogHelper.selectPresetPackages(apps, preset)
                                            selectedPackages = picks
                                            statusText = "${preset.label}: selected ${picks.size} Recommended apps."
                                        },
                                        modifier = Modifier.testTag("debloater_preset_${preset.id}")
                                    ) {
                                        Text(preset.label)
                                    }
                                }
                                if (selectedPackages.isNotEmpty()) {
                                    TextButton(onClick = { selectedPackages = emptySet() }) {
                                        Text("Clear (${selectedPackages.size})")
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            FilterChip(selected = selectedGroup == null, onClick = { selectedGroup = null }, label = { Text("All groups") })
                            DebloatGroup.entries.forEach { grp ->
                                FilterChip(
                                    selected = selectedGroup == grp,
                                    onClick = { selectedGroup = if (selectedGroup == grp) null else grp },
                                    label = { Text(grp.label) }
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            FilterChip(selected = selectedRecFilter == null, onClick = { selectedRecFilter = null }, label = { Text("All safety") })
                            DebloatRecommendation.entries.forEach { rec ->
                                FilterChip(
                                    selected = selectedRecFilter == rec,
                                    onClick = { selectedRecFilter = if (selectedRecFilter == rec) null else rec },
                                    label = { Text(rec.label) }
                                )
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search name, package, or description") },
                        singleLine = true,
                        shape = DesignTokens.BoxShape,
                        modifier = Modifier.fillMaxWidth().testTag("debloater_search_input")
                    )
                }

                item { DsSectionHeader("${filtered.size} system apps shown") }

                if (filtered.isEmpty()) {
                    item {
                        DsCard {
                            Text("No system apps match your current filters.", style = DsType.bodySecondary)
                        }
                    }
                }

                items(filtered, key = { it.packageName }) { app ->
                    val isProtected = app.protectionReason != null
                    val checked = app.packageName in selectedPackages
                    DsCard(
                        modifier = Modifier.clickable(enabled = !isProtected) {
                            selectedPackages = if (checked) selectedPackages - app.packageName else selectedPackages + app.packageName
                        }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = checked,
                                    enabled = !isProtected,
                                    onCheckedChange = { isChecked ->
                                        selectedPackages = if (isChecked) selectedPackages + app.packageName else selectedPackages - app.packageName
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                                    Text(
                                        "${app.packageName} • ${DebloaterCatalogHelper.formatApkSize(app.sizeBytes)}",
                                        style = DsType.label,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SubtleStatusChip(if (isProtected) "Protected" else app.recommendation.label)
                                    Text(app.group.label, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(
                                app.description,
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isProtected) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                                    Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = DsColors.Warning, modifier = Modifier.size(16.dp))
                                    Text("Locked: ${app.protectionReason}", style = DsType.label, color = DsColors.Warning)
                                }
                            }
                        }
                    }
                }
            } else {
                // TAB 1: REMOVED LIST WITH RESTORE, RESTORE ALL, EXPORT/IMPORT JSON & FACTORY RESET NOTE
                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                                Icon(Icons.Rounded.Info, contentDescription = null, tint = DesignTokens.accent(), modifier = Modifier.size(18.dp))
                                Text("System apps live on the read-only system partition.", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                            }
                            Text(
                                "Removed packages are only uninstalled for your current user profile (User 0). A factory reset brings them back automatically.",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                                if (removedRecords.isNotEmpty()) {
                                    Button(
                                        enabled = !isBusy,
                                        onClick = {
                                            scope.launch {
                                                isBusy = true
                                                val (_, msg) = DebloaterEngine.restoreAllPackages(
                                                    context,
                                                    removedRecords.map { it.packageName }
                                                )
                                                statusText = msg
                                                reloadAll()
                                                isBusy = false
                                            }
                                        },
                                        modifier = Modifier.testTag("debloater_restore_all_btn")
                                    ) {
                                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(DesignTokens.SpaceXs))
                                        Text("Restore all")
                                    }
                                }
                                OutlinedButton(onClick = { exportJsonLauncher.launch("droidhub_debloater_list.json") }) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(DesignTokens.SpaceXs))
                                    Text("Export JSON")
                                }
                                OutlinedButton(onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/plain")) }) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(DesignTokens.SpaceXs))
                                    Text("Import JSON")
                                }
                            }
                        }
                    }
                }

                if (removedRecords.isEmpty()) {
                    item {
                        DsCard {
                            Text("No removed system apps recorded yet.", style = DsType.bodySecondary)
                        }
                    }
                }

                items(removedRecords, key = { it.packageName }) { rec ->
                    DsCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rec.label, style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                                Text(rec.packageName, style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${rec.groupName} • ${rec.recommendationName}", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(
                                enabled = !isBusy,
                                onClick = {
                                    scope.launch {
                                        isBusy = true
                                        val (_, msg) = DebloaterEngine.restorePackageVerified(context, rec.packageName)
                                        statusText = msg
                                        reloadAll()
                                        isBusy = false
                                    }
                                }
                            ) {
                                Text("Restore")
                            }
                        }
                    }
                }
            }
        }

        if (activeTab == 0 && selectedEntries.isNotEmpty()) {
            Surface(
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(DesignTokens.Spacing),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${selectedEntries.size} selected", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                        val risky = selectedEntries.count {
                            it.recommendation == DebloatRecommendation.EXPERT || it.recommendation == DebloatRecommendation.UNSAFE
                        }
                        if (risky > 0) {
                            Text("$risky Expert/Unsafe selected", style = DsType.labelSmall, color = DsColors.Warning)
                        }
                    }
                    Button(
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            val hasRisky = selectedEntries.any {
                                it.recommendation == DebloatRecommendation.EXPERT || it.recommendation == DebloatRecommendation.UNSAFE
                            }
                            if (hasRisky) showExpertUnsafeWarning = true else showConfirmRemovalDialog = true
                        },
                        modifier = Modifier.testTag("debloater_remove_selected_btn")
                    ) {
                        Text(if (isBusy) "Removing..." else "Remove for this user")
                    }
                }
            }
        }
    }

    if (showExpertUnsafeWarning) {
        val riskyList = selectedEntries.filter {
            it.recommendation == DebloatRecommendation.EXPERT || it.recommendation == DebloatRecommendation.UNSAFE
        }
        AlertDialog(
            onDismissRequest = { showExpertUnsafeWarning = false },
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Expert / Unsafe packages selected") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                    Text(
                        "Your selection includes ${riskyList.size} Expert or Unsafe system component(s). Removing them can break companion features or cause system errors.",
                        style = DsType.bodySecondary
                    )
                    riskyList.take(8).forEach {
                        Text("• ${it.label} (${it.recommendation.label})", style = DsType.label)
                    }
                    if (riskyList.size > 8) {
                        Text("+${riskyList.size - 8} more", style = DsType.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showExpertUnsafeWarning = false
                        showConfirmRemovalDialog = true
                    }
                ) { Text("I understand, review list") }
            },
            dismissButton = {
                TextButton(onClick = { showExpertUnsafeWarning = false }) { Text("Cancel") }
            }
        )
    }

    if (showConfirmRemovalDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmRemovalDialog = false },
            title = { Text("Confirm Remove for User 0") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                    Text(
                        "DroidHub will back up this list automatically before running pm uninstall -k --user 0 for:",
                        style = DsType.bodySecondary
                    )
                    HorizontalDivider()
                    selectedEntries.take(10).forEach {
                        Text("• ${it.label} (${it.packageName})", style = DsType.labelSmall)
                    }
                    if (selectedEntries.size > 10) {
                        Text("...and ${selectedEntries.size - 10} more apps", style = DsType.labelSmall)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Note: A factory reset always restores removed system apps.",
                        style = DsType.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmRemovalDialog = false
                        val targets = selectedEntries
                        scope.launch {
                            isBusy = true
                            val res = DebloaterEngine.removeSelectedForUserVerified(context, targets)
                            batchResults = res
                            val okCount = res.count { it.verified }
                            statusText = "Removed & verified $okCount/${res.size} packages for User 0."
                            selectedPackages = emptySet()
                            reloadAll()
                            isBusy = false
                        }
                    }
                ) { Text("Remove ${selectedEntries.size} apps") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmRemovalDialog = false }) { Text("Cancel") }
            }
        )
    }
}
