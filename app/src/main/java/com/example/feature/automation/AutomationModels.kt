package com.example.feature.automation

import androidx.compose.runtime.Immutable
import com.example.data.local.AutomationEntity
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

const val AUTOMATION_SCHEMA_VERSION = 1

enum class AutomationRunStatus(val label: String) {
    DONE("Done"),
    NEEDS_PERMISSION("Needs permission"),
    NEEDS_USER_TAP("Needs your tap"),
    FAILED("Failed")
}

interface AutomationTriggerSpec {
    val id: String
    val title: String
    val shortHint: String
    val defaultParams: Map<String, String>
    val requiredPermissions: List<String> get() = emptyList()
    val requiresLiveMonitorService: Boolean get() = false
    fun describe(params: Map<String, String>): String
}

interface AutomationConditionSpec {
    val id: String
    val title: String
    val defaultParams: Map<String, String>
    fun describe(params: Map<String, String>): String
}

interface AutomationActionSpec {
    val id: String
    val title: String
    val shortHint: String
    val defaultParams: Map<String, String>
    val needsUserTap: Boolean get() = false
    val requiredPermissions: List<String> get() = emptyList()
    fun describe(params: Map<String, String>): String
}

@Immutable
data class TriggerInstance(
    val typeId: String,
    val params: Map<String, String> = emptyMap()
)

@Immutable
data class ConditionInstance(
    val typeId: String,
    val params: Map<String, String> = emptyMap()
)

@Immutable
data class ActionInstance(
    val typeId: String,
    val params: Map<String, String> = emptyMap()
)

@Immutable
data class AutomationRule(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val templateId: String = "",
    val enabled: Boolean = true,
    val triggers: List<TriggerInstance>,
    val conditions: List<ConditionInstance> = emptyList(),
    val actions: List<ActionInstance>,
    val schemaVersion: Int = AUTOMATION_SCHEMA_VERSION,
    val lastRunAtMs: Long = 0L,
    val lastRunStatus: String = "",
    val lastRunReason: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class ReadyMadeTemplate(
    val id: String,
    val title: String,
    val summary: String,
    val categoryTag: String,
    val triggers: List<TriggerInstance>,
    val conditions: List<ConditionInstance> = emptyList(),
    val actions: List<ActionInstance>,
    val companionRuleName: String? = null,
    val companionTriggers: List<TriggerInstance> = emptyList(),
    val companionActions: List<ActionInstance> = emptyList()
)

@Immutable
data class AutomationPermissionItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val granted: Boolean
)

@Immutable
data class AutomationRunResult(
    val status: AutomationRunStatus,
    val message: String
)

private data class AutomationBackupRuleDto(
    val name: String = "Imported automation",
    val templateId: String = "",
    val enabled: Boolean = true,
    val triggers: List<TriggerInstance> = emptyList(),
    val conditions: List<ConditionInstance> = emptyList(),
    val actions: List<ActionInstance> = emptyList()
)

private data class AutomationBackupBundleDto(
    val schemaVersion: Int = AUTOMATION_SCHEMA_VERSION,
    val rules: List<AutomationBackupRuleDto> = emptyList()
)

object AutomationSerializer {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val triggerListAdapter: JsonAdapter<List<TriggerInstance>> =
        moshi.adapter(Types.newParameterizedType(List::class.java, TriggerInstance::class.java))

    private val conditionListAdapter: JsonAdapter<List<ConditionInstance>> =
        moshi.adapter(Types.newParameterizedType(List::class.java, ConditionInstance::class.java))

    private val actionListAdapter: JsonAdapter<List<ActionInstance>> =
        moshi.adapter(Types.newParameterizedType(List::class.java, ActionInstance::class.java))

    private val bundleAdapter: JsonAdapter<AutomationBackupBundleDto> =
        moshi.adapter(AutomationBackupBundleDto::class.java).indent("  ")

    fun toEntity(rule: AutomationRule): AutomationEntity = AutomationEntity(
        id = rule.id.ifBlank { java.util.UUID.randomUUID().toString() },
        name = rule.name,
        enabled = rule.enabled,
        templateId = rule.templateId.ifBlank { null },
        schemaVersion = rule.schemaVersion,
        triggersJson = triggersToJson(rule.triggers),
        conditionsJson = conditionsToJson(rule.conditions),
        actionsJson = actionsToJson(rule.actions),
        createdAtMs = rule.createdAtMs,
        updatedAtMs = System.currentTimeMillis(),
        lastRunAtMs = rule.lastRunAtMs,
        lastRunStatus = rule.lastRunStatus.ifBlank { null },
        lastRunReason = rule.lastRunReason.ifBlank { null }
    )

    fun fromEntity(e: AutomationEntity): AutomationRule = AutomationRule(
        id = e.id,
        name = e.name,
        templateId = e.templateId.orEmpty(),
        enabled = e.enabled,
        triggers = parseTriggers(e.triggersJson),
        conditions = parseConditions(e.conditionsJson),
        actions = parseActions(e.actionsJson),
        schemaVersion = e.schemaVersion,
        lastRunAtMs = e.lastRunAtMs,
        lastRunStatus = e.lastRunStatus.orEmpty(),
        lastRunReason = e.lastRunReason.orEmpty(),
        createdAtMs = e.createdAtMs
    )

    fun triggersToJson(list: List<TriggerInstance>): String =
        triggerListAdapter.toJson(list)

    fun parseTriggers(raw: String): List<TriggerInstance> = runCatching {
        triggerListAdapter.fromJson(raw).orEmpty()
    }.getOrDefault(emptyList())

    fun conditionsToJson(list: List<ConditionInstance>): String =
        conditionListAdapter.toJson(list)

    fun parseConditions(raw: String): List<ConditionInstance> = runCatching {
        conditionListAdapter.fromJson(raw).orEmpty()
    }.getOrDefault(emptyList())

    fun actionsToJson(list: List<ActionInstance>): String =
        actionListAdapter.toJson(list)

    fun parseActions(raw: String): List<ActionInstance> = runCatching {
        actionListAdapter.fromJson(raw).orEmpty()
    }.getOrDefault(emptyList())

    fun exportRulesJson(rules: List<AutomationRule>): String {
        val bundle = AutomationBackupBundleDto(
            schemaVersion = AUTOMATION_SCHEMA_VERSION,
            rules = rules.map { r ->
                AutomationBackupRuleDto(
                    name = r.name,
                    templateId = r.templateId,
                    enabled = r.enabled,
                    triggers = r.triggers,
                    conditions = r.conditions,
                    actions = r.actions
                )
            }
        )
        return bundleAdapter.toJson(bundle)
    }

    fun importRulesJson(raw: String): Result<List<AutomationRule>> = runCatching {
        val bundle = bundleAdapter.fromJson(raw)
            ?: throw IllegalArgumentException("Empty automation JSON")
        bundle.rules.map { dto ->
            AutomationRule(
                id = java.util.UUID.randomUUID().toString(),
                name = dto.name.ifBlank { "Imported automation" },
                templateId = dto.templateId,
                enabled = dto.enabled,
                triggers = dto.triggers,
                conditions = dto.conditions,
                actions = dto.actions,
                schemaVersion = bundle.schemaVersion
            )
        }
    }

    fun buildPlainSentence(
        triggers: List<TriggerInstance>,
        conditions: List<ConditionInstance>,
        actions: List<ActionInstance>
    ): String {
        val whenPart = triggers.mapNotNull { t ->
            AutomationRegistry.triggerById(t.typeId)?.describe(t.params)
        }.joinToString(" or ").ifBlank { "a trigger happens" }

        val condPart = conditions.mapNotNull { c ->
            AutomationRegistry.conditionById(c.typeId)?.describe(c.params)
        }.joinToString(" and ")

        val thenPart = actions.mapNotNull { a ->
            AutomationRegistry.actionById(a.typeId)?.describe(a.params)
        }.joinToString(", ").ifBlank { "run an action" }

        return if (condPart.isBlank()) {
            "When $whenPart → $thenPart"
        } else {
            "When $whenPart (only if $condPart) → $thenPart"
        }
    }

    fun buildPlainSentence(rule: AutomationRule): String =
        buildPlainSentence(rule.triggers, rule.conditions, rule.actions)
}
