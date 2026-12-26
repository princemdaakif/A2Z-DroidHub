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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubErrorState
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubProgressCard
import com.example.core.ui.DroidHubSearchBar
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubSetupBanner
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubToolHeaderCard
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()

    var activeTab by remember { mutableIntStateOf(0) } // 0 = System Apps, 1 = Removed
    var apps by remember { mutableStateOf<List<DebloatAppEntry>>(emptyList()) }
    var removedRecords by remember { mutableStateOf<List<RemovedAppRecord>>(emptyList()) }
    var uadUpdatedAtMs by remember { mutableStateOf(0L) }
    var isLoadingApps by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var isUpdatingUad by remember { mutableStateOf(false) }

    var selectedGroup by remember { mutableStateOf<DebloatGroup?>(null) }
    var selectedRecFilter by remember { mutableStateOf<DebloatRecommendation?>(null) }
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }

    var isBusy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Pick apps or use a Recommended preset. Protected core apps stay locked.") }
    var batchResults by remember { mutableStateOf<List<DebloatBatchItemResult>>(emptyList()) }

    var showExpertUnsafeWarning by remember { mutableStateOf(false) }
    var showConfirmRemovalDialog by remember { mutableStateOf(false) }

    fun reloadAll() {
        scope.launch {
            isLoadingApps = true
            loadError = null
            runCatching {
                val (loaded, updatedAt) = DebloaterEngine.loadSystemApps(context)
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
                Triple(loaded, updatedAt, (savedRemoved + missingSystem).distinctBy { it.packageName })
            }.onSuccess { (loaded, updatedAt, mergedRemoved) ->
                apps = loaded
                uadUpdatedAtMs = updatedAt
                removedRecords = mergedRemoved
            }.onFailure { err ->
                loadError = err.localizedMessage ?: "Could not read system apps."
            }
            isLoadingApps = false
        }
    }

    LaunchedEffect(Unit) {
        ShizukuManager.initialize(context)
        reloadAll()
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(400L)
            debouncedQuery = q
        }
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
    val filtered = remember(activeSystemApps, selectedGroup, selectedRecFilter, debouncedQuery) {
        val q = debouncedQuery.lowercase()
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "deb_header") {
                val uadLabel = if (uadUpdatedAtMs > 0L) {
                    val fmt = SimpleDateFormat("MMM d", Locale.US)
                    "UAD list updated ${fmt.format(Date(uadUpdatedAtMs))}"
                } else "Bundled UAD-ng list"

                DroidHubToolHeaderCard(
                    icon = Icons.Rounded.DeleteSweep,
                    title = "Debloater",
                    description = "Safely remove unwanted ${Build.MANUFACTURER} bloatware for your user profile with 1-tap restore.",
                    primaryButtonLabel = if (isUpdatingUad) "Updating UAD list…" else "Update UAD list",
                    primaryButtonIcon = Icons.Rounded.CloudDownload,
                    primaryButtonLoading = isUpdatingUad,
                    onPrimaryClick = {
                        scope.launch {
                            isUpdatingUad = true
                            val (_, msg) = DebloaterEngine.updateUadCatalogFromGitHub(context)
                            statusText = msg
                            reloadAll()
                            isUpdatingUad = false
                        }
                    },
                    extraContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = statusText,
                                style = DroidHubType.caption,
                                color = t.textSecondary
                            )
                            Text(
                                text = "$uadLabel · Core system apps stay locked",
                                style = DroidHubType.caption,
                                color = t.textMuted
                            )
                        }
                    }
                )
            }

            if (shizukuStatus != ShizukuStatus.READY) {
                item(key = "deb_shizuku") {
                    DroidHubSetupBanner(
                        title = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Shizuku permission needed" else "Shizuku setup required",
                        description = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                            "Grant Shizuku permission so Debloater can remove or restore apps for User 0."
                        } else {
                            "Install and start the Shizuku app using Wireless Debugging, then return here to run Debloater commands."
                        },
                        actionLabel = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Authorize Shizuku" else "Check Shizuku status",
                        icon = Icons.Rounded.Security,
                        accent = t.warning,
                        onAction = {
                            if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                                ShizukuManager.requestPermission()
                            } else {
                                ShizukuManager.refreshStatus(context)
                            }
                        }
                    )
                }
            }

            if (batchResults.isNotEmpty()) {
                item(key = "deb_results") {
                    DroidHubCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Results (${batchResults.count { it.verified }}/${batchResults.size} removed)",
                                style = DroidHubType.itemTitle,
                                color = t.textPrimary
                            )
                            TextButton(onClick = { batchResults = emptyList() }) {
                                Text("Dismiss", color = t.accent)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        batchResults.forEach { r ->
                            Row(
                                modifier = Modifier.padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (r.verified) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (r.verified) t.success else t.warning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(Modifier.weight(1f)) {
                                    Text("${r.label} (${r.packageName})", style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold), color = t.textPrimary)
                                    Text(r.message, style = DroidHubType.caption, color = t.textSecondary)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "deb_tabs") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DroidHubChip(
                        label = "System apps (${activeSystemApps.size})",
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        modifier = Modifier.testTag("debloater_tab_apps")
                    )
                    DroidHubChip(
                        label = "Removed (${removedRecords.size})",
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        modifier = Modifier.testTag("debloater_tab_removed")
                    )
                }
            }

            if (activeTab == 0) {
                item(key = "deb_presets") {
                    DroidHubCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = t.accent, modifier = Modifier.size(18.dp))
                            Text("Brand presets (Recommended only)", style = DroidHubType.itemTitle, color = t.textPrimary)
                        }
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DebloatPreset.entries.forEach { preset ->
                                DroidHubSecondaryButton(
                                    label = preset.label,
                                    onClick = {
                                        val picks = DebloaterCatalogHelper.selectPresetPackages(apps, preset)
                                        selectedPackages = picks
                                        statusText = "${preset.label}: selected ${picks.size} Recommended apps."
                                    },
                                    modifier = Modifier.testTag("debloater_preset_${preset.id}")
                                )
                            }
                            if (selectedPackages.isNotEmpty()) {
                                TextButton(onClick = { selectedPackages = emptySet() }) {
                                    Text("Clear (${selectedPackages.size})", color = t.accent)
                                }
                            }
                        }
                    }
                }

                item(key = "deb_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DroidHubChip(label = "All groups", selected = selectedGroup == null, onClick = { selectedGroup = null })
                            DebloatGroup.entries.forEach { grp ->
                                DroidHubChip(
                                    label = grp.label,
                                    selected = selectedGroup == grp,
                                    onClick = { selectedGroup = if (selectedGroup == grp) null else grp }
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DroidHubChip(label = "All safety", selected = selectedRecFilter == null, onClick = { selectedRecFilter = null })
                            DebloatRecommendation.entries.forEach { rec ->
                                DroidHubChip(
                                    label = rec.label,
                                    selected = selectedRecFilter == rec,
                                    onClick = { selectedRecFilter = if (selectedRecFilter == rec) null else rec }
                                )
                            }
                        }
                    }
                }

                item(key = "deb_search") {
                    DroidHubSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "Search name or package",
                        testTag = "debloater_search_input"
                    )
                }

                when {
                    loadError != null -> {
                        item(key = "deb_err") {
                            DroidHubErrorState(
                                message = loadError ?: "Could not load system apps.",
                                onRetry = ::reloadAll
                            )
                        }
                    }
                    isLoadingApps && apps.isEmpty() -> {
                        item(key = "deb_loading") {
                            DroidHubProgressCard(
                                title = "Loading system apps…",
                                subtitle = "Matching installed packages with the UAD safety list."
                            )
                        }
                    }
                    filtered.isEmpty() -> {
                        item(key = "deb_empty") {
                            DroidHubEmptyState(
                                icon = Icons.Rounded.DeleteSweep,
                                title = "No matching apps",
                                description = "Try clearing filters or searching with another word.",
                                actionLabel = "Reset filters",
                                onAction = {
                                    selectedGroup = null
                                    selectedRecFilter = null
                                    query = ""
                                }
                            )
                        }
                    }
                    else -> {
                        item(key = "deb_count") {
                            Text(
                                text = "${filtered.size} system apps shown",
                                style = DroidHubType.sectionLabel,
                                color = t.textSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        items(filtered, key = { it.packageName }) { app ->
                            val isProtected = app.protectionReason != null
                            val checked = app.packageName in selectedPackages
                            val badgeColor = when {
                                isProtected -> t.warning
                                app.recommendation == DebloatRecommendation.RECOMMENDED -> t.success
                                app.recommendation == DebloatRecommendation.ADVANCED -> t.accent
                                else -> t.error
                            }
                            DroidHubCard(
                                onClick = if (!isProtected) ({
                                    selectedPackages = if (checked) selectedPackages - app.packageName else selectedPackages + app.packageName
                                }) else null,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = checked,
                                        enabled = !isProtected,
                                        onCheckedChange = { isChecked ->
                                            selectedPackages = if (isChecked) selectedPackages + app.packageName else selectedPackages - app.packageName
                                        }
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(app.label, style = DroidHubType.itemTitle, color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${app.packageName} · ${DebloaterCatalogHelper.formatApkSize(app.sizeBytes)}",
                                            style = DroidHubType.caption,
                                            color = t.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Surface(
                                            shape = DroidHubShapes.Pill,
                                            color = badgeColor.copy(alpha = t.iconBoxAlpha)
                                        ) {
                                            Text(
                                                text = if (isProtected) "Protected" else app.recommendation.label,
                                                style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                                color = badgeColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        Text(app.group.label, style = DroidHubType.caption, color = t.textMuted)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(app.description, style = DroidHubType.caption, color = t.textSecondary)
                                if (isProtected) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = t.warning, modifier = Modifier.size(16.dp))
                                        Text("Locked: ${app.protectionReason}", style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium), color = t.warning)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item(key = "deb_removed_info") {
                    DroidHubCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = t.accent, modifier = Modifier.size(18.dp))
                            Text("Safe User 0 removal", style = DroidHubType.itemTitle, color = t.textPrimary)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Removed system apps stay on the read-only system partition. You can restore them anytime, and a factory reset restores them automatically.",
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (removedRecords.isNotEmpty()) {
                                DroidHubPrimaryButton(
                                    label = "Restore all",
                                    icon = Icons.Rounded.Restore,
                                    loading = isBusy,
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
                                )
                            }
                            DroidHubSecondaryButton(
                                label = "Export JSON",
                                icon = Icons.Rounded.Download,
                                onClick = { exportJsonLauncher.launch("droidhub_debloater_list.json") }
                            )
                            DroidHubSecondaryButton(
                                label = "Import JSON",
                                icon = Icons.Rounded.UploadFile,
                                onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/plain")) }
                            )
                        }
                    }
                }

                if (removedRecords.isEmpty()) {
                    item(key = "deb_removed_empty") {
                        DroidHubEmptyState(
                            icon = Icons.Rounded.Restore,
                            title = "No removed apps yet",
                            description = "Any system app you remove for User 0 will appear here for 1-tap restore."
                        )
                    }
                } else {
                    items(removedRecords, key = { it.packageName }) { rec ->
                        DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(rec.label, style = DroidHubType.itemTitle, color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(rec.packageName, style = DroidHubType.caption, color = t.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${rec.groupName} · ${rec.recommendationName}", style = DroidHubType.caption, color = t.textMuted)
                                }
                                DroidHubSecondaryButton(
                                    label = "Restore",
                                    enabled = !isBusy,
                                    contentColor = t.accent,
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            val (_, msg) = DebloaterEngine.restorePackageVerified(context, rec.packageName)
                                            statusText = msg
                                            reloadAll()
                                            isBusy = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (activeTab == 0 && selectedEntries.isNotEmpty()) {
            Surface(
                color = t.card,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${selectedEntries.size} selected", style = DroidHubType.itemTitle, color = t.textPrimary)
                        val risky = selectedEntries.count {
                            it.recommendation == DebloatRecommendation.EXPERT || it.recommendation == DebloatRecommendation.UNSAFE
                        }
                        if (risky > 0) {
                            Text("$risky Expert/Unsafe selected", style = DroidHubType.caption, color = t.warning)
                        }
                    }
                    DroidHubPrimaryButton(
                        label = if (isBusy) "Removing…" else "Remove selected",
                        loading = isBusy,
                        containerColor = t.error,
                        onClick = {
                            val hasRisky = selectedEntries.any {
                                it.recommendation == DebloatRecommendation.EXPERT || it.recommendation == DebloatRecommendation.UNSAFE
                            }
                            if (hasRisky) showExpertUnsafeWarning = true else showConfirmRemovalDialog = true
                        },
                        modifier = Modifier.testTag("debloater_remove_selected_btn")
                    )
                }
            }
        }
    }

    if (showExpertUnsafeWarning) {
        val riskyList = selectedEntries.filter {
            it.recommendation == DebloatRecommendation.EXPERT || it.recommendation == DebloatRecommendation.UNSAFE
        }
        DroidHubDialog(
            title = "Expert / Unsafe packages",
            icon = Icons.Rounded.Warning,
            iconTint = t.error,
            onDismissRequest = { showExpertUnsafeWarning = false },
            confirmLabel = "Review list",
            onConfirm = {
                showExpertUnsafeWarning = false
                showConfirmRemovalDialog = true
            },
            dismissLabel = "Cancel"
        ) {
            Text(
                text = "Your selection includes ${riskyList.size} Expert or Unsafe system component(s). Removing them can break companion features or cause errors.",
                style = DroidHubType.body,
                color = t.textSecondary
            )
            riskyList.take(8).forEach {
                Text("• ${it.label} (${it.recommendation.label})", style = DroidHubType.caption, color = t.textPrimary)
            }
            if (riskyList.size > 8) {
                Text("+${riskyList.size - 8} more", style = DroidHubType.caption, color = t.textMuted)
            }
        }
    }

    if (showConfirmRemovalDialog) {
        DroidHubDialog(
            title = "Confirm remove for User 0",
            icon = Icons.Rounded.DeleteSweep,
            iconTint = t.error,
            onDismissRequest = { showConfirmRemovalDialog = false },
            confirmLabel = "Remove ${selectedEntries.size} apps",
            onConfirm = {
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
            },
            dismissLabel = "Cancel"
        ) {
            Text(
                text = "DroidHub backs up this list before running pm uninstall -k --user 0 for:",
                style = DroidHubType.body,
                color = t.textSecondary
            )
            HorizontalDivider(color = t.divider)
            selectedEntries.take(10).forEach {
                Text("• ${it.label} (${it.packageName})", style = DroidHubType.caption, color = t.textPrimary)
            }
            if (selectedEntries.size > 10) {
                Text("…and ${selectedEntries.size - 10} more apps", style = DroidHubType.caption, color = t.textMuted)
            }
            Text(
                text = "Note: A factory reset always restores removed system apps.",
                style = DroidHubType.caption,
                color = t.textMuted
            )
        }
    }
}

