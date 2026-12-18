package com.example.feature.automation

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import kotlin.math.roundToInt

/**
 * 3-Step plain-language Automation Builder:
 * 1) WHEN (triggers)
 * 2) ONLY IF (optional conditions)
 * 3) THEN (actions)
 * With live plain-sentence preview at the bottom, Test, and Save.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutomationBuilderScreen(
    draft: AutomationBuilderDraft,
    installedApps: List<InstalledAppChoice>,
    onSelectStep: (Int) -> Unit,
    onNameChange: (String) -> Unit,
    onAddTrigger: (AutomationTriggerSpec) -> Unit,
    onUpdateTriggerParam: (Int, String, String) -> Unit,
    onRemoveTrigger: (Int) -> Unit,
    onAddCondition: (AutomationConditionSpec) -> Unit,
    onUpdateConditionParam: (Int, String, String) -> Unit,
    onRemoveCondition: (Int) -> Unit,
    onAddAction: (AutomationActionSpec) -> Unit,
    onUpdateActionParam: (Int, String, String) -> Unit,
    onRemoveAction: (Int) -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val previewSentence = remember(draft.triggers, draft.conditions, draft.actions) {
        AutomationSerializer.buildPlainSentence(draft.triggers, draft.conditions, draft.actions)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Step selector chips: WHEN -> ONLY IF -> THEN
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DsSpace.lg, vertical = DsSpace.sm),
            horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
        ) {
            val steps = listOf(
                "1. ${stringResource(R.string.automation_step_when)} (${draft.triggers.size})",
                "2. ${stringResource(R.string.automation_step_only_if)} (${draft.conditions.size})",
                "3. ${stringResource(R.string.automation_step_then)} (${draft.actions.size})"
            )
            steps.forEachIndexed { idx, label ->
                FilterChip(
                    selected = draft.stepIndex == idx,
                    onClick = { onSelectStep(idx) },
                    label = { Text(label) },
                    modifier = Modifier.weight(1f).testTag("builder_step_$idx")
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(DsSpace.lg),
            verticalArrangement = Arrangement.spacedBy(DsSpace.md)
        ) {
            // Rule Name field
            item {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = onNameChange,
                    label = { Text("Automation name") },
                    placeholder = { Text("e.g. Night silent or Low battery saver") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("builder_name_input")
                )
            }

            when (draft.stepIndex) {
                0 -> {
                    // Active triggers with quick inline editors
                    if (draft.triggers.isNotEmpty()) {
                        item { Text("Selected triggers", style = DsType.sectionTitle) }
                        itemsIndexed(
                            items = draft.triggers,
                            key = { idx, trig -> "trig_${idx}_${trig.typeId}" }
                        ) { idx, trig ->
                            val spec = AutomationRegistry.triggerById(trig.typeId)
                            DsSurfaceCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(spec?.title ?: trig.typeId, style = DsType.body.copy(fontWeight = FontWeight.SemiBold))
                                        Text(
                                            spec?.describe(trig.params).orEmpty(),
                                            style = DsType.label,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { onRemoveTrigger(idx) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove trigger")
                                    }
                                }
                                TriggerParamEditor(
                                    trig = trig,
                                    installedApps = installedApps,
                                    onParamChange = { k, v -> onUpdateTriggerParam(idx, k, v) }
                                )
                            }
                        }
                    }

                    item { Text("Add a trigger (WHEN)", style = DsType.sectionTitle) }
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
                            verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
                        ) {
                            AutomationRegistry.triggers.forEach { spec ->
                                FilledTonalButton(
                                    onClick = { onAddTrigger(spec) },
                                    shape = DsRadius.shapeSm,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(spec.title, style = DsType.label)
                                }
                            }
                        }
                    }
                }

                1 -> {
                    if (draft.conditions.isNotEmpty()) {
                        item { Text("Active conditions", style = DsType.sectionTitle) }
                        itemsIndexed(
                            items = draft.conditions,
                            key = { idx, cond -> "cond_${idx}_${cond.typeId}" }
                        ) { idx, cond ->
                            val spec = AutomationRegistry.conditionById(cond.typeId)
                            DsSurfaceCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(spec?.title ?: cond.typeId, style = DsType.body.copy(fontWeight = FontWeight.SemiBold))
                                        Text(
                                            spec?.describe(cond.params).orEmpty(),
                                            style = DsType.label,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { onRemoveCondition(idx) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove condition")
                                    }
                                }
                                ConditionParamEditor(
                                    cond = cond,
                                    onParamChange = { k, v -> onUpdateConditionParam(idx, k, v) }
                                )
                            }
                        }
                    }

                    item {
                        Text("Optional conditions (ONLY IF)", style = DsType.sectionTitle)
                        Spacer(Modifier.height(DsSpace.xs))
                        Text(
                            "Leave empty if you want the rule to run every time.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
                            verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
                        ) {
                            AutomationRegistry.conditions.forEach { spec ->
                                FilledTonalButton(
                                    onClick = { onAddCondition(spec) },
                                    shape = DsRadius.shapeSm,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(spec.title, style = DsType.label)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    if (draft.actions.isNotEmpty()) {
                        item { Text("Selected actions", style = DsType.sectionTitle) }
                        itemsIndexed(
                            items = draft.actions,
                            key = { idx, action -> "act_${idx}_${action.typeId}" }
                        ) { idx, action ->
                            val spec = AutomationRegistry.actionById(action.typeId)
                            DsSurfaceCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(spec?.title ?: action.typeId, style = DsType.body.copy(fontWeight = FontWeight.SemiBold))
                                        Text(
                                            spec?.describe(action.params).orEmpty(),
                                            style = DsType.label,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (spec?.needsUserTap == true) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                                                Text(
                                                    text = stringResource(R.string.automation_needs_one_tap),
                                                    style = DsType.label,
                                                    color = MaterialTheme.colorScheme.tertiary
                                                )
                                            }
                                        }
                                    }
                                    IconButton(onClick = { onRemoveAction(idx) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove action")
                                    }
                                }
                                ActionParamEditor(
                                    action = action,
                                    installedApps = installedApps,
                                    onParamChange = { k, v -> onUpdateActionParam(idx, k, v) }
                                )
                            }
                        }
                    }

                    item { Text("Add an action (THEN)", style = DsType.sectionTitle) }
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
                            verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
                        ) {
                            AutomationRegistry.actions.forEach { spec ->
                                FilledTonalButton(
                                    onClick = { onAddAction(spec) },
                                    shape = DsRadius.shapeSm,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(spec.title, style = DsType.label)
                                }
                            }
                        }
                    }
                }
            }

            if (onDelete != null) {
                item {
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null)
                        Spacer(Modifier.width(DsSpace.sm))
                        Text("Delete automation")
                    }
                }
            }
        }

        // Live plain-sentence preview + Test & Save bar
        HorizontalDivider()
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier.padding(DsSpace.lg),
                verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
            ) {
                Text(
                    text = previewSentence,
                    style = DsType.body.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                ) {
                    OutlinedButton(
                        onClick = onTest,
                        modifier = Modifier.weight(1f).testTag("builder_test_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.automation_test))
                    }
                    Button(
                        onClick = onSave,
                        modifier = Modifier.weight(1.4f).testTag("builder_save_btn")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TriggerParamEditor(
    trig: TriggerInstance,
    installedApps: List<InstalledAppChoice>,
    onParamChange: (String, String) -> Unit
) {
    Spacer(Modifier.height(DsSpace.sm))
    when (trig.typeId) {
        "time_of_day" -> {
            OutlinedTextField(
                value = trig.params["times"] ?: "22:00",
                onValueChange = { onParamChange("times", it) },
                label = { Text("Time(s) 24h (comma-separated, e.g. 22:00)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        "days_of_week" -> {
            OutlinedTextField(
                value = trig.params["time"] ?: "10:00",
                onValueChange = { onParamChange("time", it) },
                label = { Text("Time (24h, e.g. 10:00)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            DayPickerChips(
                csv = trig.params["days"] ?: "1",
                onChange = { onParamChange("days", it) }
            )
        }
        "battery_level" -> {
            val op = trig.params["op"] ?: "BELOW"
            val level = (trig.params["level"]?.toIntOrNull() ?: 20).toFloat()
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = op == "BELOW", onClick = { onParamChange("op", "BELOW") }, label = { Text("Below") })
                FilterChip(selected = op == "ABOVE", onClick = { onParamChange("op", "ABOVE") }, label = { Text("Above") })
            }
            Text("Battery: ${level.roundToInt()}%", style = DsType.label)
            Slider(value = level, onValueChange = { onParamChange("level", it.roundToInt().toString()) }, valueRange = 5f..95f)
        }
        "battery_full" -> {
            val level = (trig.params["level"]?.toIntOrNull() ?: 100).toFloat()
            Text("Target charge: ${level.roundToInt()}%", style = DsType.label)
            Slider(value = level, onValueChange = { onParamChange("level", it.roundToInt().toString()) }, valueRange = 70f..100f)
        }
        "battery_temp" -> {
            val temp = (trig.params["tempC"]?.toIntOrNull() ?: 42).toFloat()
            Text("Alert above: ${temp.roundToInt()}°C", style = DsType.label)
            Slider(value = temp, onValueChange = { onParamChange("tempC", it.roundToInt().toString()) }, valueRange = 36f..50f)
        }
        "charging_state" -> {
            val s = trig.params["state"] ?: "STARTED"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = s == "STARTED", onClick = { onParamChange("state", "STARTED") }, label = { Text("Charging starts") })
                FilterChip(selected = s == "STOPPED", onClick = { onParamChange("state", "STOPPED") }, label = { Text("Charging stops") })
            }
        }
        "wifi_state" -> {
            val s = trig.params["state"] ?: "CONNECTED"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = s == "CONNECTED", onClick = { onParamChange("state", "CONNECTED") }, label = { Text("Connected") })
                FilterChip(selected = s == "DISCONNECTED", onClick = { onParamChange("state", "DISCONNECTED") }, label = { Text("Disconnected") })
            }
            OutlinedTextField(
                value = trig.params["ssid"].orEmpty(),
                onValueChange = { onParamChange("ssid", it) },
                label = { Text("Wi-Fi name (leave blank for any)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        "bluetooth_state", "headphones_state" -> {
            val onKey = if (trig.typeId == "bluetooth_state") "CONNECTED" else "PLUGGED"
            val offKey = if (trig.typeId == "bluetooth_state") "DISCONNECTED" else "UNPLUGGED"
            val cur = trig.params["state"] ?: onKey
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = cur == onKey, onClick = { onParamChange("state", onKey) }, label = { Text("Connected") })
                FilterChip(selected = cur == offKey, onClick = { onParamChange("state", offKey) }, label = { Text("Disconnected") })
            }
        }
        "screen_state" -> {
            val cur = trig.params["state"] ?: "UNLOCKED"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = cur == "ON", onClick = { onParamChange("state", "ON") }, label = { Text("On") })
                FilterChip(selected = cur == "OFF", onClick = { onParamChange("state", "OFF") }, label = { Text("Off") })
                FilterChip(selected = cur == "UNLOCKED", onClick = { onParamChange("state", "UNLOCKED") }, label = { Text("Unlocked") })
            }
        }
        "storage_low" -> {
            val pct = (trig.params["freePct"]?.toIntOrNull() ?: 10).toFloat()
            Text("Free storage below: ${pct.roundToInt()}%", style = DsType.label)
            Slider(value = pct, onValueChange = { onParamChange("freePct", it.roundToInt().toString()) }, valueRange = 5f..30f)
        }
        "app_event" -> {
            val ev = trig.params["event"] ?: "OPENED"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = ev == "OPENED", onClick = { onParamChange("event", "OPENED") }, label = { Text("Opens") })
                FilterChip(selected = ev == "CLOSED", onClick = { onParamChange("event", "CLOSED") }, label = { Text("Closes") })
            }
            AppQuickPicker(
                installedApps = installedApps,
                selectedPkg = trig.params["packageName"].orEmpty(),
                onPick = { pkg, label ->
                    onParamChange("packageName", pkg)
                    onParamChange("appLabel", label)
                }
            )
        }
        "calendar_event" -> {
            val ev = trig.params["event"] ?: "STARTS"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = ev == "STARTS", onClick = { onParamChange("event", "STARTS") }, label = { Text("Starts") })
                FilterChip(selected = ev == "ENDS", onClick = { onParamChange("event", "ENDS") }, label = { Text("Ends") })
            }
        }
        "airplane_mode" -> {
            val s = trig.params["state"] ?: "ON"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = s == "ON", onClick = { onParamChange("state", "ON") }, label = { Text("Turned on") })
                FilterChip(selected = s == "OFF", onClick = { onParamChange("state", "OFF") }, label = { Text("Turned off") })
            }
        }
    }
}

@Composable
private fun ConditionParamEditor(
    cond: ConditionInstance,
    onParamChange: (String, String) -> Unit
) {
    Spacer(Modifier.height(DsSpace.sm))
    when (cond.typeId) {
        "cond_time_window" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                OutlinedTextField(
                    value = cond.params["start"] ?: "22:00",
                    onValueChange = { onParamChange("start", it) },
                    label = { Text("Start (24h)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = cond.params["end"] ?: "07:00",
                    onValueChange = { onParamChange("end", it) },
                    label = { Text("End (24h)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        "cond_days" -> DayPickerChips(csv = cond.params["days"] ?: "2,3,4,5,6,7", onChange = { onParamChange("days", it) })
        "cond_charging" -> {
            val chg = cond.params["charging"] == "true"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = chg, onClick = { onParamChange("charging", "true") }, label = { Text("Charging") })
                FilterChip(selected = !chg, onClick = { onParamChange("charging", "false") }, label = { Text("Not charging") })
            }
        }
        "cond_battery" -> {
            val op = cond.params["op"] ?: "BELOW"
            val lvl = (cond.params["level"]?.toIntOrNull() ?: 50).toFloat()
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = op == "BELOW", onClick = { onParamChange("op", "BELOW") }, label = { Text("Below") })
                FilterChip(selected = op == "ABOVE", onClick = { onParamChange("op", "ABOVE") }, label = { Text("Above") })
            }
            Text("Battery ${lvl.roundToInt()}%", style = DsType.label)
            Slider(value = lvl, onValueChange = { onParamChange("level", it.roundToInt().toString()) }, valueRange = 5f..95f)
        }
        "cond_wifi", "cond_headphones" -> {
            val conn = cond.params["connected"] != "false"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = conn, onClick = { onParamChange("connected", "true") }, label = { Text("Connected") })
                FilterChip(selected = !conn, onClick = { onParamChange("connected", "false") }, label = { Text("Not connected") })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionParamEditor(
    action: ActionInstance,
    installedApps: List<InstalledAppChoice>,
    onParamChange: (String, String) -> Unit
) {
    Spacer(Modifier.height(DsSpace.sm))
    when (action.typeId) {
        "sound_mode" -> {
            val mode = action.params["mode"] ?: "VIBRATE"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = mode == "NORMAL", onClick = { onParamChange("mode", "NORMAL") }, label = { Text("Normal") })
                FilterChip(selected = mode == "VIBRATE", onClick = { onParamChange("mode", "VIBRATE") }, label = { Text("Vibrate") })
                FilterChip(selected = mode == "SILENT", onClick = { onParamChange("mode", "SILENT") }, label = { Text("Silent") })
            }
        }
        "dnd_mode", "battery_saver", "live_overlay", "local_ad_blocker" -> {
            val on = action.params["enabled"] != "false"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = on, onClick = { onParamChange("enabled", "true") }, label = { Text("Turn on") })
                FilterChip(selected = !on, onClick = { onParamChange("enabled", "false") }, label = { Text("Turn off") })
            }
        }
        "set_volume" -> {
            val stream = action.params["stream"] ?: "MEDIA"
            val pct = (action.params["percent"]?.toIntOrNull() ?: 50).toFloat()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                listOf("MEDIA" to "Media", "RING" to "Ring", "ALARM" to "Alarm", "NOTIFICATION" to "Notif").forEach { (k, l) ->
                    FilterChip(selected = stream == k, onClick = { onParamChange("stream", k) }, label = { Text(l) })
                }
            }
            Text("Level: ${pct.roundToInt()}%", style = DsType.label)
            Slider(value = pct, onValueChange = { onParamChange("percent", it.roundToInt().toString()) }, valueRange = 0f..100f)
        }
        "brightness" -> {
            val auto = action.params["auto"] == "true"
            val pct = (action.params["percent"]?.toIntOrNull() ?: 20).toFloat()
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = !auto, onClick = { onParamChange("auto", "false") }, label = { Text("Manual %") })
                FilterChip(selected = auto, onClick = { onParamChange("auto", "true") }, label = { Text("Auto-brightness") })
            }
            if (!auto) {
                Text("Brightness: ${pct.roundToInt()}%", style = DsType.label)
                Slider(value = pct, onValueChange = { onParamChange("percent", it.roundToInt().toString()) }, valueRange = 5f..100f)
            }
        }
        "send_notification", "show_reminder" -> {
            OutlinedTextField(
                value = action.params["text"].orEmpty(),
                onValueChange = { onParamChange("text", it) },
                label = { Text("Message text") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        "flashlight" -> {
            val st = action.params["state"] ?: "ON"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = st == "ON", onClick = { onParamChange("state", "ON") }, label = { Text("On") })
                FilterChip(selected = st == "OFF", onClick = { onParamChange("state", "OFF") }, label = { Text("Off") })
                FilterChip(selected = st == "TOGGLE", onClick = { onParamChange("state", "TOGGLE") }, label = { Text("Toggle") })
            }
        }
        "open_app" -> {
            AppQuickPicker(
                installedApps = installedApps,
                selectedPkg = action.params["packageName"].orEmpty(),
                onPick = { pkg, label ->
                    onParamChange("packageName", pkg)
                    onParamChange("appLabel", label)
                }
            )
        }
        "play_or_speak" -> {
            val mode = action.params["mode"] ?: "SOUND"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = mode == "SOUND", onClick = { onParamChange("mode", "SOUND") }, label = { Text("Play sound") })
                FilterChip(selected = mode == "SPEAK", onClick = { onParamChange("mode", "SPEAK") }, label = { Text("Speak text") })
            }
            if (mode == "SPEAK") {
                OutlinedTextField(
                    value = action.params["text"].orEmpty(),
                    onValueChange = { onParamChange("text", it) },
                    label = { Text("Words to speak") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        "open_settings_panel" -> {
            val p = action.params["panel"] ?: "WIFI"
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                listOf("WIFI" to "Wi-Fi", "BLUETOOTH" to "Bluetooth", "LOCATION" to "Location", "AIRPLANE" to "Airplane").forEach { (k, l) ->
                    FilterChip(selected = p == k, onClick = { onParamChange("panel", k) }, label = { Text(l) })
                }
            }
        }
        "standby_doze" -> {
            val preset = action.params["preset"] ?: "AGGRESSIVE"
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                listOf("AGGRESSIVE" to "Aggressive", "BALANCED" to "Balanced", "RELAXED" to "Relaxed").forEach { (k, l) ->
                    FilterChip(selected = preset == k, onClick = { onParamChange("preset", k) }, label = { Text(l) })
                }
            }
        }
        "app_freezer" -> {
            val op = action.params["operation"] ?: "FREEZE"
            val mode = action.params["mode"] ?: "FREEZE"
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                FilterChip(selected = op == "FREEZE", onClick = { onParamChange("operation", "FREEZE") }, label = { Text("Freeze / Restrict") })
                FilterChip(selected = op == "UNFREEZE", onClick = { onParamChange("operation", "UNFREEZE") }, label = { Text("Unfreeze / Wake") })
            }
            if (op == "FREEZE") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                    listOf("FREEZE" to "Freeze", "HIDE" to "Hide", "SUSPEND" to "Suspend").forEach { (k, l) ->
                        FilterChip(selected = mode == k, onClick = { onParamChange("mode", k) }, label = { Text(l) })
                    }
                }
            }
            AppQuickPicker(
                installedApps = installedApps,
                selectedPkg = action.params["packageName"].orEmpty(),
                onPick = { pkg, _ -> onParamChange("packageName", pkg) }
            )
        }
        "run_automation" -> {
            OutlinedTextField(
                value = action.params["targetName"].orEmpty(),
                onValueChange = { onParamChange("targetName", it) },
                label = { Text("Name of automation to run") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPickerChips(csv: String, onChange: (String) -> Unit) {
    val selected = csv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    val labels = listOf(1 to "Sun", 2 to "Mon", 3 to "Tue", 4 to "Wed", 5 to "Thu", 6 to "Fri", 7 to "Sat")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
        labels.forEach { (d, name) ->
            val on = d in selected
            FilterChip(
                selected = on,
                onClick = {
                    val next = if (on) selected - d else selected + d
                    onChange(next.sorted().joinToString(","))
                },
                label = { Text(name) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppQuickPicker(
    installedApps: List<InstalledAppChoice>,
    selectedPkg: String,
    onPick: (String, String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(installedApps, query) {
        if (query.isBlank()) installedApps.take(8)
        else installedApps.filter { it.label.contains(query, true) || it.packageName.contains(query, true) }.take(8)
    }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text("Search installed app") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
        filtered.forEach { app ->
            FilterChip(
                selected = app.packageName == selectedPkg,
                onClick = { onPick(app.packageName, app.label) },
                label = { Text(app.label) }
            )
        }
    }
}
