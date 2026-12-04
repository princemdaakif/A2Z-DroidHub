package com.example.feature.automation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AutomationDao
import com.example.data.local.AutomationHistoryDao
import com.example.data.local.AutomationHistoryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

enum class AutomationSubScreen {
    HOME,
    BUILDER,
    HISTORY,
    SETTINGS
}

@Immutable
data class InstalledAppChoice(
    val packageName: String,
    val label: String
)

@Immutable
data class AutomationBuilderDraft(
    val editingRuleId: String = "",
    val name: String = "",
    val stepIndex: Int = 0, // 0 = WHEN, 1 = ONLY IF, 2 = THEN
    val triggers: List<TriggerInstance> = emptyList(),
    val conditions: List<ConditionInstance> = emptyList(),
    val actions: List<ActionInstance> = emptyList()
)

@Immutable
data class AutomationUiState(
    val subScreen: AutomationSubScreen = AutomationSubScreen.HOME,
    val builder: AutomationBuilderDraft = AutomationBuilderDraft(),
    val permissions: List<AutomationPermissionItem> = emptyList(),
    val hasWriteSecureSettings: Boolean = false,
    val installedApps: List<InstalledAppChoice> = emptyList(),
    val exportedJsonPreview: String? = null,
    val showImportDialog: Boolean = false,
    val statusSnackbar: String? = null
)

@HiltViewModel
class AutomationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val automationDao: AutomationDao,
    private val historyDao: AutomationHistoryDao,
    private val engine: AutomationEngine,
    private val scheduler: AutomationScheduler,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AutomationUiState())
    val uiState: StateFlow<AutomationUiState> = _uiState.asStateFlow()

    val rules: StateFlow<List<AutomationRule>> = automationDao.observeAll()
        .map { entities -> entities.map { AutomationSerializer.fromEntity(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<AutomationHistoryEntity>> = historyDao.observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    init {
        refreshPermissions()
        loadInstalledAppChoices()
    }

    fun openSubScreen(screen: AutomationSubScreen) {
        if (screen == AutomationSubScreen.SETTINGS || screen == AutomationSubScreen.HOME) {
            refreshPermissions()
        }
        _uiState.update { it.copy(subScreen = screen) }
    }

    fun refreshPermissions() {
        _uiState.update {
            it.copy(
                permissions = engine.auditAllPermissions(),
                hasWriteSecureSettings = engine.isPermissionGranted("WRITE_SECURE_SETTINGS")
            )
        }
    }

    fun missingPermissionsFor(rule: AutomationRule): List<String> =
        engine.getMissingPermissionKeysForRule(rule)

    private fun loadInstalledAppChoices() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = context.packageManager
            val apps = runCatching {
                pm.getInstalledApplications(0)
                    .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != context.packageName }
                    .map { info ->
                        val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                        InstalledAppChoice(info.packageName, label)
                    }
                    .sortedBy { it.label.lowercase(Locale.US) }
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(installedApps = apps) }
        }
    }

    // ==================== Ready-Made Templates ====================

    fun toggleReadyMadeTemplate(template: ReadyMadeTemplate) {
        viewModelScope.launch {
            val existing = rules.value.filter { it.templateId == template.id }
            if (existing.isNotEmpty()) {
                val allEnabled = existing.all { it.enabled }
                existing.forEach { automationDao.setEnabled(it.id, !allEnabled) }
                scheduler.syncAllSchedules()
                postSnackbar(if (allEnabled) "Paused \"${template.title}\"" else "Enabled \"${template.title}\"")
            } else {
                val primary = AutomationRule(
                    name = template.title,
                    templateId = template.id,
                    enabled = true,
                    triggers = template.triggers,
                    conditions = template.conditions,
                    actions = template.actions
                )
                automationDao.upsert(AutomationSerializer.toEntity(primary))
                if (template.companionRuleName != null && template.companionTriggers.isNotEmpty() && template.companionActions.isNotEmpty()) {
                    val companion = AutomationRule(
                        name = template.companionRuleName,
                        templateId = template.id,
                        enabled = true,
                        triggers = template.companionTriggers,
                        actions = template.companionActions
                    )
                    automationDao.upsert(AutomationSerializer.toEntity(companion))
                }
                scheduler.syncAllSchedules()
                postSnackbar("Added \"${template.title}\"")
            }
        }
    }

    // ==================== User Rules CRUD & Run ====================

    fun setRuleEnabled(rule: AutomationRule, enabled: Boolean) {
        viewModelScope.launch {
            automationDao.setEnabled(rule.id, enabled)
            scheduler.syncAllSchedules()
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            automationDao.delete(ruleId)
            scheduler.syncAllSchedules()
            _uiState.update { it.copy(subScreen = AutomationSubScreen.HOME) }
            postSnackbar("Automation deleted")
        }
    }

    fun runRuleNow(rule: AutomationRule, isTest: Boolean) {
        viewModelScope.launch {
            val res = engine.executeRule(rule, isManualTest = isTest)
            postSnackbar("${res.status.label}: ${res.message}")
        }
    }

    // ==================== 3-Step Builder ====================

    fun openNewBuilder() {
        _uiState.update {
            it.copy(
                subScreen = AutomationSubScreen.BUILDER,
                builder = AutomationBuilderDraft()
            )
        }
    }

    fun openEditBuilder(rule: AutomationRule) {
        _uiState.update {
            it.copy(
                subScreen = AutomationSubScreen.BUILDER,
                builder = AutomationBuilderDraft(
                    editingRuleId = rule.id,
                    name = rule.name,
                    stepIndex = 0,
                    triggers = rule.triggers,
                    conditions = rule.conditions,
                    actions = rule.actions
                )
            )
        }
    }

    fun setBuilderStep(step: Int) {
        _uiState.update { it.copy(builder = it.builder.copy(stepIndex = step.coerceIn(0, 2))) }
    }

    fun setBuilderName(name: String) {
        _uiState.update { it.copy(builder = it.builder.copy(name = name)) }
    }

    fun addBuilderTrigger(spec: AutomationTriggerSpec) {
        _uiState.update { s ->
            s.copy(builder = s.builder.copy(triggers = s.builder.triggers + TriggerInstance(spec.id, spec.defaultParams)))
        }
    }

    fun updateBuilderTriggerParam(index: Int, key: String, value: String) {
        _uiState.update { s ->
            val updated = s.builder.triggers.mapIndexed { i, t ->
                if (i == index) t.copy(params = t.params + (key to value)) else t
            }
            s.copy(builder = s.builder.copy(triggers = updated))
        }
    }

    fun removeBuilderTrigger(index: Int) {
        _uiState.update { s ->
            s.copy(builder = s.builder.copy(triggers = s.builder.triggers.filterIndexed { i, _ -> i != index }))
        }
    }

    fun addBuilderCondition(spec: AutomationConditionSpec) {
        _uiState.update { s ->
            s.copy(builder = s.builder.copy(conditions = s.builder.conditions + ConditionInstance(spec.id, spec.defaultParams)))
        }
    }

    fun updateBuilderConditionParam(index: Int, key: String, value: String) {
        _uiState.update { s ->
            val updated = s.builder.conditions.mapIndexed { i, c ->
                if (i == index) c.copy(params = c.params + (key to value)) else c
            }
            s.copy(builder = s.builder.copy(conditions = updated))
        }
    }

    fun removeBuilderCondition(index: Int) {
        _uiState.update { s ->
            s.copy(builder = s.builder.copy(conditions = s.builder.conditions.filterIndexed { i, _ -> i != index }))
        }
    }

    fun addBuilderAction(spec: AutomationActionSpec) {
        _uiState.update { s ->
            s.copy(builder = s.builder.copy(actions = s.builder.actions + ActionInstance(spec.id, spec.defaultParams)))
        }
    }

    fun updateBuilderActionParam(index: Int, key: String, value: String) {
        _uiState.update { s ->
            val updated = s.builder.actions.mapIndexed { i, a ->
                if (i == index) a.copy(params = a.params + (key to value)) else a
            }
            s.copy(builder = s.builder.copy(actions = updated))
        }
    }

    fun removeBuilderAction(index: Int) {
        _uiState.update { s ->
            s.copy(builder = s.builder.copy(actions = s.builder.actions.filterIndexed { i, _ -> i != index }))
        }
    }

    fun testBuilderDraft() {
        val draft = _uiState.value.builder
        if (draft.actions.isEmpty()) {
            postSnackbar("Add at least one action in THEN to test.")
            return
        }
        val tempRule = AutomationRule(
            id = draft.editingRuleId,
            name = draft.name.ifBlank { "Test rule" },
            triggers = draft.triggers,
            conditions = draft.conditions,
            actions = draft.actions
        )
        runRuleNow(tempRule, isTest = true)
    }

    fun saveBuilderDraft() {
        val draft = _uiState.value.builder
        if (draft.triggers.isEmpty()) {
            postSnackbar("Add at least one trigger in WHEN.")
            return
        }
        if (draft.actions.isEmpty()) {
            postSnackbar("Add at least one action in THEN.")
            return
        }
        val autoName = draft.name.trim().ifBlank {
            AutomationRegistry.actionById(draft.actions.first().typeId)?.title ?: "My automation"
        }
        viewModelScope.launch {
            val rule = AutomationRule(
                id = draft.editingRuleId.ifBlank { java.util.UUID.randomUUID().toString() },
                name = autoName,
                enabled = true,
                triggers = draft.triggers,
                conditions = draft.conditions,
                actions = draft.actions
            )
            automationDao.upsert(AutomationSerializer.toEntity(rule))
            scheduler.syncAllSchedules()
            _uiState.update { it.copy(subScreen = AutomationSubScreen.HOME) }
            postSnackbar("Saved \"$autoName\"")
        }
    }

    // ==================== Settings, History & Backup ====================

    fun setMasterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutomationMasterEnabled(enabled)
            scheduler.syncAllSchedules()
        }
    }

    fun setQuietHours(enabled: Boolean, startHour: Int, endHour: Int) {
        viewModelScope.launch {
            preferencesRepository.setAutomationQuietHours(enabled, startHour, endHour)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyDao.clearAll()
            postSnackbar("History cleared")
        }
    }

    fun exportAllRulesToClipboard() {
        val json = AutomationSerializer.exportRulesJson(rules.value)
        copyToClipboard("DroidHub Automations JSON", json)
        _uiState.update { it.copy(exportedJsonPreview = json, statusSnackbar = "Copied ${rules.value.size} rules as JSON") }
    }

    fun dismissExportPreview() {
        _uiState.update { it.copy(exportedJsonPreview = null) }
    }

    fun toggleImportDialog(show: Boolean) {
        _uiState.update { it.copy(showImportDialog = show) }
    }

    fun importRulesFromJson(raw: String) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.Default) { AutomationSerializer.importRulesJson(raw) }
            parsed.onSuccess { imported ->
                imported.forEach { r -> automationDao.upsert(AutomationSerializer.toEntity(r)) }
                scheduler.syncAllSchedules()
                _uiState.update { it.copy(showImportDialog = false) }
                postSnackbar("Imported ${imported.size} automation${if (imported.size == 1) "" else "s"}")
            }.onFailure {
                postSnackbar("Could not read JSON: ${it.localizedMessage}")
            }
        }
    }

    fun copyAdbCommand() {
        copyToClipboard(
            "ADB Battery Saver Command",
            "adb shell pm grant com.deviceinfo.aakif android.permission.WRITE_SECURE_SETTINGS"
        )
        postSnackbar("Copied ADB command")
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun postSnackbar(msg: String) {
        _uiState.update { it.copy(statusSnackbar = msg) }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(statusSnackbar = null) }
    }
}
