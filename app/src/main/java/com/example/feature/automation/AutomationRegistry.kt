package com.example.feature.automation

/**
 * Central extensible registry of all 15 Triggers, 6 Conditions, 16 Actions, and 12 Ready-Made templates.
 * Adding a new trigger, condition, or action in the future requires only one spec entry here.
 */
object AutomationRegistry {

    private class SimpleTriggerSpec(
        override val id: String,
        override val title: String,
        override val shortHint: String,
        override val defaultParams: Map<String, String> = emptyMap(),
        override val requiredPermissions: List<String> = emptyList(),
        override val requiresLiveMonitorService: Boolean = false,
        private val formatter: (Map<String, String>) -> String
    ) : AutomationTriggerSpec {
        override fun describe(params: Map<String, String>): String = formatter(defaultParams + params)
    }

    private class SimpleConditionSpec(
        override val id: String,
        override val title: String,
        override val defaultParams: Map<String, String> = emptyMap(),
        private val formatter: (Map<String, String>) -> String
    ) : AutomationConditionSpec {
        override fun describe(params: Map<String, String>): String = formatter(defaultParams + params)
    }

    private class SimpleActionSpec(
        override val id: String,
        override val title: String,
        override val shortHint: String,
        override val defaultParams: Map<String, String> = emptyMap(),
        override val needsUserTap: Boolean = false,
        override val requiredPermissions: List<String> = emptyList(),
        private val formatter: (Map<String, String>) -> String
    ) : AutomationActionSpec {
        override fun describe(params: Map<String, String>): String = formatter(defaultParams + params)
    }

    // =========================================================================
    // 15 TRIGGERS
    // =========================================================================
    val triggers: List<AutomationTriggerSpec> = listOf(
        SimpleTriggerSpec(
            id = "time_of_day",
            title = "Time of day",
            shortHint = "Run at one or more times (e.g. 22:00)",
            defaultParams = mapOf("times" to "22:00", "days" to "1,2,3,4,5,6,7"),
            requiredPermissions = listOf("EXACT_ALARM")
        ) { p -> "it is ${formatTimesHuman(p["times"].orEmpty())}" },

        SimpleTriggerSpec(
            id = "days_of_week",
            title = "Days of week",
            shortHint = "Run on selected days at a set time",
            defaultParams = mapOf("days" to "1", "time" to "10:00"),
            requiredPermissions = listOf("EXACT_ALARM")
        ) { p -> "it is ${formatDaysHuman(p["days"].orEmpty())} at ${formatSingleTime(p["time"] ?: "10:00")}" },

        SimpleTriggerSpec(
            id = "battery_level",
            title = "Battery level",
            shortHint = "When battery goes below or above a %",
            defaultParams = mapOf("op" to "BELOW", "level" to "20")
        ) { p ->
            val word = if (p["op"] == "ABOVE") "above" else "below"
            "battery is $word ${p["level"]}%"
        },

        SimpleTriggerSpec(
            id = "charging_state",
            title = "Charging started or stopped",
            shortHint = "When charger is plugged in or unplugged",
            defaultParams = mapOf("state" to "STARTED")
        ) { p -> if (p["state"] == "STOPPED") "charging stops" else "charging starts" },

        SimpleTriggerSpec(
            id = "battery_full",
            title = "Battery full",
            shortHint = "Reaches 100% or chosen level while charging",
            defaultParams = mapOf("level" to "100")
        ) { p -> "battery reaches ${p["level"]}% while charging" },

        SimpleTriggerSpec(
            id = "battery_temp",
            title = "Battery temperature above",
            shortHint = "Alert when phone gets too warm",
            defaultParams = mapOf("tempC" to "42"),
            requiresLiveMonitorService = true
        ) { p -> "battery temp goes above ${p["tempC"]}°C" },

        SimpleTriggerSpec(
            id = "wifi_state",
            title = "Wi-Fi connected or disconnected",
            shortHint = "Any Wi-Fi or a chosen network name",
            defaultParams = mapOf("state" to "CONNECTED", "ssid" to "")
        ) { p ->
            val ssid = p["ssid"].orEmpty().trim()
            val net = if (ssid.isBlank()) "Wi-Fi" else "Wi-Fi \"$ssid\""
            if (p["state"] == "DISCONNECTED") "$net disconnects" else "connected to $net"
        },

        SimpleTriggerSpec(
            id = "bluetooth_state",
            title = "Bluetooth connected or disconnected",
            shortHint = "When a Bluetooth device connects or disconnects",
            defaultParams = mapOf("state" to "CONNECTED")
        ) { p -> if (p["state"] == "DISCONNECTED") "Bluetooth disconnects" else "Bluetooth connects" },

        SimpleTriggerSpec(
            id = "headphones_state",
            title = "Headphones plugged or unplugged",
            shortHint = "Wired or Bluetooth headphones",
            defaultParams = mapOf("state" to "PLUGGED")
        ) { p -> if (p["state"] == "UNPLUGGED") "headphones disconnect" else "headphones connect" },

        SimpleTriggerSpec(
            id = "screen_state",
            title = "Screen on, off, or unlocked",
            shortHint = "React when display turns on, off, or unlocks",
            defaultParams = mapOf("state" to "UNLOCKED")
        ) { p ->
            when (p["state"]) {
                "ON" -> "screen turns on"
                "OFF" -> "screen turns off"
                else -> "phone is unlocked"
            }
        },

        SimpleTriggerSpec(
            id = "storage_low",
            title = "Storage low",
            shortHint = "When free storage drops below a %",
            defaultParams = mapOf("freePct" to "10")
        ) { p -> "free storage is below ${p["freePct"]}%" },

        SimpleTriggerSpec(
            id = "app_event",
            title = "App opened or closed",
            shortHint = "React when a chosen app opens or closes",
            defaultParams = mapOf("event" to "OPENED", "packageName" to "", "appLabel" to "chosen app"),
            requiredPermissions = listOf("USAGE_STATS"),
            requiresLiveMonitorService = true
        ) { p ->
            val app = p["appLabel"].orEmpty().ifBlank { p["packageName"].orEmpty().ifBlank { "chosen app" } }
            if (p["event"] == "CLOSED") "$app closes" else "$app opens"
        },

        SimpleTriggerSpec(
            id = "calendar_event",
            title = "Calendar event starts or ends",
            shortHint = "Switch sound mode automatically during meetings",
            defaultParams = mapOf("event" to "STARTS"),
            requiredPermissions = listOf("CALENDAR")
        ) { p -> if (p["event"] == "ENDS") "a calendar event ends" else "a calendar event starts" },

        SimpleTriggerSpec(
            id = "airplane_mode",
            title = "Airplane mode changed",
            shortHint = "When Airplane mode turns on or off",
            defaultParams = mapOf("state" to "ON")
        ) { p -> if (p["state"] == "OFF") "Airplane mode turns off" else "Airplane mode turns on" },

        SimpleTriggerSpec(
            id = "device_boot",
            title = "Device boot",
            shortHint = "Right after the phone restarts",
            defaultParams = emptyMap()
        ) { "the phone restarts" }
    )

    // =========================================================================
    // 6 CONDITIONS
    // =========================================================================
    val conditions: List<AutomationConditionSpec> = listOf(
        SimpleConditionSpec(
            id = "cond_time_window",
            title = "Time window",
            defaultParams = mapOf("start" to "22:00", "end" to "07:00")
        ) { p -> "between ${formatSingleTime(p["start"] ?: "22:00")} and ${formatSingleTime(p["end"] ?: "07:00")}" },

        SimpleConditionSpec(
            id = "cond_days",
            title = "Days of week",
            defaultParams = mapOf("days" to "2,3,4,5,6,7")
        ) { p -> "on ${formatDaysHuman(p["days"].orEmpty())}" },

        SimpleConditionSpec(
            id = "cond_charging",
            title = "Charging state",
            defaultParams = mapOf("charging" to "false")
        ) { p -> if (p["charging"] == "true") "charging" else "not charging" },

        SimpleConditionSpec(
            id = "cond_battery",
            title = "Battery level",
            defaultParams = mapOf("op" to "BELOW", "level" to "50")
        ) { p ->
            val word = if (p["op"] == "ABOVE") "above" else "below"
            "battery is $word ${p["level"]}%"
        },

        SimpleConditionSpec(
            id = "cond_wifi",
            title = "Wi-Fi connected",
            defaultParams = mapOf("connected" to "true")
        ) { p -> if (p["connected"] == "false") "Wi-Fi is disconnected" else "Wi-Fi is connected" },

        SimpleConditionSpec(
            id = "cond_headphones",
            title = "Headphones connected",
            defaultParams = mapOf("connected" to "true")
        ) { p -> if (p["connected"] == "false") "headphones are unplugged" else "headphones are connected" }
    )

    // =========================================================================
    // 16 ACTIONS
    // =========================================================================
    val actions: List<AutomationActionSpec> = listOf(
        SimpleActionSpec(
            id = "sound_mode",
            title = "Sound mode",
            shortHint = "Switch between Normal, Vibrate, or Silent",
            defaultParams = mapOf("mode" to "VIBRATE"),
            requiredPermissions = listOf("DND_ACCESS")
        ) { p ->
            when (p["mode"]) {
                "SILENT" -> "switch to Silent"
                "NORMAL" -> "switch back to Normal sound"
                else -> "switch to Vibrate"
            }
        },

        SimpleActionSpec(
            id = "dnd_mode",
            title = "Do Not Disturb",
            shortHint = "Turn Do Not Disturb on or off",
            defaultParams = mapOf("enabled" to "true"),
            requiredPermissions = listOf("DND_ACCESS")
        ) { p -> if (p["enabled"] == "false") "turn off Do Not Disturb" else "turn on Do Not Disturb" },

        SimpleActionSpec(
            id = "set_volume",
            title = "Set volume",
            shortHint = "Set Ring, Media, Alarm, or Notification volume",
            defaultParams = mapOf("stream" to "MEDIA", "percent" to "50")
        ) { p ->
            val stream = when (p["stream"]) {
                "RING" -> "ring"
                "ALARM" -> "alarm"
                "NOTIFICATION" -> "notification"
                else -> "media"
            }
            "set $stream volume to ${p["percent"]}%"
        },

        SimpleActionSpec(
            id = "brightness",
            title = "Brightness",
            shortHint = "Set screen brightness % or Auto-brightness",
            defaultParams = mapOf("auto" to "false", "percent" to "20"),
            requiredPermissions = listOf("WRITE_SETTINGS")
        ) { p ->
            if (p["auto"] == "true") "turn on Auto-brightness"
            else "set brightness to ${p["percent"]}%"
        },

        SimpleActionSpec(
            id = "battery_saver",
            title = "Battery saver",
            shortHint = "Automatic in Advanced mode, or 1-tap notification",
            defaultParams = mapOf("enabled" to "true"),
            needsUserTap = true
        ) { p -> if (p["enabled"] == "false") "turn off Battery saver" else "turn on Battery saver" },

        SimpleActionSpec(
            id = "junk_cleaner",
            title = "Junk & cache cleaner",
            shortHint = "Cleans temp files, leftover APKs, empty folders & cache",
            defaultParams = mapOf("notify" to "true")
        ) { "run Junk & cache cleaner" },

        SimpleActionSpec(
            id = "clear_droidhub_cache",
            title = "Clear DroidHub cache",
            shortHint = "Clears DroidHub's own temporary cache files",
            defaultParams = emptyMap()
        ) { "clear DroidHub cache" },

        SimpleActionSpec(
            id = "send_notification",
            title = "Send notification",
            shortHint = "Show a notification with custom text & sound",
            defaultParams = mapOf("title" to "DroidHub alert", "text" to "Automation ran", "sound" to "true"),
            requiredPermissions = listOf("NOTIFICATIONS")
        ) { p -> "notify \"${p["text"].orEmpty().ifBlank { p["title"].orEmpty() }}\"" },

        SimpleActionSpec(
            id = "show_reminder",
            title = "Show reminder",
            shortHint = "Post a persistent reminder in the shade",
            defaultParams = mapOf("text" to "Time for your reminder"),
            requiredPermissions = listOf("NOTIFICATIONS")
        ) { p -> "show reminder \"${p["text"]}\"" },

        SimpleActionSpec(
            id = "flashlight",
            title = "Flashlight",
            shortHint = "Turn the camera torch on or off",
            defaultParams = mapOf("state" to "ON")
        ) { p ->
            when (p["state"]) {
                "OFF" -> "turn off Flashlight"
                "TOGGLE" -> "toggle Flashlight"
                else -> "turn on Flashlight"
            }
        },

        SimpleActionSpec(
            id = "open_app",
            title = "Open app",
            shortHint = "Launch a chosen app",
            defaultParams = mapOf("packageName" to "", "appLabel" to "chosen app")
        ) { p -> "open ${p["appLabel"].orEmpty().ifBlank { p["packageName"].orEmpty().ifBlank { "app" } }}" },

        SimpleActionSpec(
            id = "live_overlay",
            title = "Live overlay",
            shortHint = "Start or stop DroidHub's FPS / CPU overlay",
            defaultParams = mapOf("enabled" to "true"),
            requiredPermissions = listOf("OVERLAY")
        ) { p -> if (p["enabled"] == "false") "stop Live overlay" else "start Live overlay" },

        SimpleActionSpec(
            id = "local_ad_blocker",
            title = "Local ad blocker",
            shortHint = "Start or stop DroidHub's local DNS blocker",
            defaultParams = mapOf("enabled" to "true")
        ) { p -> if (p["enabled"] == "false") "stop Local ad blocker" else "start Local ad blocker" },

        SimpleActionSpec(
            id = "play_or_speak",
            title = "Play sound or speak text",
            shortHint = "Play an alert chime or speak a message aloud",
            defaultParams = mapOf("mode" to "SOUND", "text" to "Battery is charged")
        ) { p ->
            if (p["mode"] == "SPEAK") "speak \"${p["text"]}\"" else "play an alert sound"
        },

        SimpleActionSpec(
            id = "open_settings_panel",
            title = "Open Wi-Fi / Bluetooth / Location panel",
            shortHint = "Needs one tap from you (Android security rule)",
            defaultParams = mapOf("panel" to "WIFI"),
            needsUserTap = true
        ) { p ->
            val target = when (p["panel"]) {
                "BLUETOOTH" -> "Bluetooth"
                "LOCATION" -> "Location"
                "AIRPLANE" -> "Airplane mode"
                else -> "Wi-Fi"
            }
            "open $target settings (Needs one tap from you)"
        },

        SimpleActionSpec(
            id = "standby_doze",
            title = "Apply Doze & Standby preset (Pro)",
            shortHint = "Requires Shizuku — restricts background apps cleanly",
            defaultParams = mapOf("preset" to "AGGRESSIVE")
        ) { p ->
            val label = when (p["preset"]) {
                "BALANCED" -> "Balanced"
                "RELAXED" -> "Relaxed"
                else -> "Aggressive"
            }
            "apply Doze preset: $label"
        },

        SimpleActionSpec(
            id = "app_freezer",
            title = "Freeze or unfreeze apps (Pro)",
            shortHint = "Requires Shizuku — Freeze, Hide, or Suspend an app or group",
            defaultParams = mapOf("operation" to "FREEZE", "mode" to "FREEZE", "target" to "ALL_GROUPS", "packageName" to "")
        ) { p ->
            val verb = if (p["operation"] == "UNFREEZE") "unfreeze" else p["mode"].orEmpty().lowercase().ifBlank { "freeze" }
            val pkg = p["packageName"].orEmpty().trim()
            val targetLabel = if (pkg.isNotBlank()) pkg else "Freeze groups"
            "$verb $targetLabel"
        },

        SimpleActionSpec(
            id = "run_automation",
            title = "Run another automation",
            shortHint = "Chain another saved automation",
            defaultParams = mapOf("targetName" to "")
        ) { p -> "run automation \"${p["targetName"].orEmpty().ifBlank { "other rule" }}\"" }
    )

    // =========================================================================
    // 12 READY-MADE AUTOMATION TEMPLATES
    // =========================================================================
    val readyMadeTemplates: List<ReadyMadeTemplate> = listOf(
        ReadyMadeTemplate(
            id = "tpl_night_silent",
            title = "Night silent",
            summary = "Daily 10:00 PM → Silent, back to Normal at 7:00 AM",
            categoryTag = "Sound",
            triggers = listOf(TriggerInstance("time_of_day", mapOf("times" to "22:00", "days" to "1,2,3,4,5,6,7"))),
            actions = listOf(ActionInstance("sound_mode", mapOf("mode" to "SILENT"))),
            companionRuleName = "Night silent (Morning restore)",
            companionTriggers = listOf(TriggerInstance("time_of_day", mapOf("times" to "07:00", "days" to "1,2,3,4,5,6,7"))),
            companionActions = listOf(ActionInstance("sound_mode", mapOf("mode" to "NORMAL")))
        ),
        ReadyMadeTemplate(
            id = "tpl_work_vibrate",
            title = "Vibrate at work",
            summary = "Mon–Sat 9:00 AM → Vibrate, back to Normal at 6:00 PM",
            categoryTag = "Sound",
            triggers = listOf(TriggerInstance("time_of_day", mapOf("times" to "09:00", "days" to "2,3,4,5,6,7"))),
            actions = listOf(ActionInstance("sound_mode", mapOf("mode" to "VIBRATE"))),
            companionRuleName = "Vibrate at work (Evening restore)",
            companionTriggers = listOf(TriggerInstance("time_of_day", mapOf("times" to "18:00", "days" to "2,3,4,5,6,7"))),
            companionActions = listOf(ActionInstance("sound_mode", mapOf("mode" to "NORMAL")))
        ),
        ReadyMadeTemplate(
            id = "tpl_battery_saver_20",
            title = "Battery saver at 20%",
            summary = "Below 20% & not charging → Battery saver on; >40% or charging → off",
            categoryTag = "Battery",
            triggers = listOf(TriggerInstance("battery_level", mapOf("op" to "BELOW", "level" to "20"))),
            conditions = listOf(ConditionInstance("cond_charging", mapOf("charging" to "false"))),
            actions = listOf(ActionInstance("battery_saver", mapOf("enabled" to "true"))),
            companionRuleName = "Battery saver off (Charging / >40%)",
            companionTriggers = listOf(
                TriggerInstance("charging_state", mapOf("state" to "STARTED")),
                TriggerInstance("battery_level", mapOf("op" to "ABOVE", "level" to "40"))
            ),
            companionActions = listOf(ActionInstance("battery_saver", mapOf("enabled" to "false")))
        ),
        ReadyMadeTemplate(
            id = "tpl_charging_done",
            title = "Charging done alert",
            summary = "Battery reaches 100% while charging → notification with sound",
            categoryTag = "Battery",
            triggers = listOf(TriggerInstance("battery_full", mapOf("level" to "100"))),
            actions = listOf(
                ActionInstance("send_notification", mapOf("title" to "Battery charged", "text" to "Your phone reached 100%. You can unplug the charger.", "sound" to "true")),
                ActionInstance("play_or_speak", mapOf("mode" to "SOUND", "text" to "Battery fully charged"))
            )
        ),
        ReadyMadeTemplate(
            id = "tpl_weekly_clean",
            title = "Weekly cache clean",
            summary = "Every Sunday at 10:00 AM → run Junk & cache cleaner",
            categoryTag = "Storage",
            triggers = listOf(TriggerInstance("days_of_week", mapOf("days" to "1", "time" to "10:00"))),
            actions = listOf(ActionInstance("junk_cleaner", mapOf("notify" to "true")))
        ),
        ReadyMadeTemplate(
            id = "tpl_storage_low_clean",
            title = "Clean when storage is low",
            summary = "Free storage drops below 10% → run Junk cleaner & notify",
            categoryTag = "Storage",
            triggers = listOf(TriggerInstance("storage_low", mapOf("freePct" to "10"))),
            actions = listOf(
                ActionInstance("junk_cleaner", mapOf("notify" to "true")),
                ActionInstance("send_notification", mapOf("title" to "Storage is getting low", "text" to "DroidHub cleaned temp files. Open storage settings to clear other apps' cache.", "sound" to "true"))
            )
        ),
        ReadyMadeTemplate(
            id = "tpl_cool_down",
            title = "Cool down alert",
            summary = "Battery temp goes above 42°C → notify \"Phone is hot, close apps\"",
            categoryTag = "Battery",
            triggers = listOf(TriggerInstance("battery_temp", mapOf("tempC" to "42"))),
            actions = listOf(
                ActionInstance("send_notification", mapOf("title" to "Cool down alert", "text" to "Phone is hot, close apps", "sound" to "true"))
            )
        ),
        ReadyMadeTemplate(
            id = "tpl_meeting_mode",
            title = "Meeting mode",
            summary = "Calendar event starts → Vibrate; ends → Normal",
            categoryTag = "Calendar",
            triggers = listOf(TriggerInstance("calendar_event", mapOf("event" to "STARTS"))),
            actions = listOf(ActionInstance("sound_mode", mapOf("mode" to "VIBRATE"))),
            companionRuleName = "Meeting mode (End restore)",
            companionTriggers = listOf(TriggerInstance("calendar_event", mapOf("event" to "ENDS"))),
            companionActions = listOf(ActionInstance("sound_mode", mapOf("mode" to "NORMAL")))
        ),
        ReadyMadeTemplate(
            id = "tpl_home_wifi",
            title = "Home Wi-Fi",
            summary = "Connected to Home Wi-Fi → set media volume to 60%",
            categoryTag = "Connectivity",
            triggers = listOf(TriggerInstance("wifi_state", mapOf("state" to "CONNECTED", "ssid" to ""))),
            actions = listOf(ActionInstance("set_volume", mapOf("stream" to "MEDIA", "percent" to "60")))
        ),
        ReadyMadeTemplate(
            id = "tpl_headphones",
            title = "Headphones",
            summary = "Headphones connect → set media volume to 50%",
            categoryTag = "Media",
            triggers = listOf(TriggerInstance("headphones_state", mapOf("state" to "PLUGGED"))),
            actions = listOf(ActionInstance("set_volume", mapOf("stream" to "MEDIA", "percent" to "50")))
        ),
        ReadyMadeTemplate(
            id = "tpl_bedtime",
            title = "Bedtime",
            summary = "At 10:30 PM → lower brightness to 15% & enable Do Not Disturb",
            categoryTag = "Night",
            triggers = listOf(TriggerInstance("time_of_day", mapOf("times" to "22:30", "days" to "1,2,3,4,5,6,7"))),
            actions = listOf(
                ActionInstance("brightness", mapOf("auto" to "false", "percent" to "15")),
                ActionInstance("dnd_mode", mapOf("enabled" to "true"))
            )
        ),
        ReadyMadeTemplate(
            id = "tpl_auto_overlay",
            title = "Auto-start overlay",
            summary = "When a chosen app opens → show live FPS & CPU overlay",
            categoryTag = "Tools",
            triggers = listOf(TriggerInstance("app_event", mapOf("event" to "OPENED", "packageName" to "", "appLabel" to "chosen game"))),
            actions = listOf(ActionInstance("live_overlay", mapOf("enabled" to "true")))
        )
    )

    private val triggerMap = triggers.associateBy { it.id }
    private val conditionMap = conditions.associateBy { it.id }
    private val actionMap = actions.associateBy { it.id }

    fun triggerById(id: String): AutomationTriggerSpec? = triggerMap[id]
    fun conditionById(id: String): AutomationConditionSpec? = conditionMap[id]
    fun actionById(id: String): AutomationActionSpec? = actionMap[id]

    fun formatSingleTime(hhmm: String): String {
        val parts = hhmm.trim().split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return hhmm
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val amPm = if (h >= 12) "PM" else "AM"
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return "%d:%02d %s".format(h12, m, amPm)
    }

    fun formatTimesHuman(csv: String): String =
        csv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            .joinToString(" & ") { formatSingleTime(it) }
            .ifBlank { "10:00 PM" }

    fun formatDaysHuman(csv: String): String {
        val days = csv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        if (days.size == 7) return "every day"
        if (days == setOf(2, 3, 4, 5, 6, 7)) return "Mon–Sat"
        if (days == setOf(2, 3, 4, 5, 6)) return "weekdays"
        val names = mapOf(1 to "Sun", 2 to "Mon", 3 to "Tue", 4 to "Wed", 5 to "Thu", 6 to "Fri", 7 to "Sat")
        return days.sorted().mapNotNull { names[it] }.joinToString(", ").ifBlank { "selected days" }
    }
}
