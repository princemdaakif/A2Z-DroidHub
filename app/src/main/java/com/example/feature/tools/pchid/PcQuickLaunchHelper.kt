package com.example.feature.tools.pchid

/**
 * Smart Quick Launch resolver for Windows PCs.
 *
 * For apps that commonly exist as either a native Windows app / PWA or a website
 * (YouTube, WhatsApp, Instagram, Telegram, Spotify, Netflix, Discord, Gmail, etc.),
 * checks Windows Start Apps first and launches the native app if installed;
 * otherwise opens the web URL in Google Chrome (falling back to the default browser).
 */
object PcQuickLaunchHelper {

    const val MAX_WIN_R_COMMAND_LENGTH = 250

    data class HybridAppSpec(
        val iconKey: String,
        val startAppPattern: String,
        val webUrl: String,
        val excludeKeyword: String? = null,
        val matchTokens: Set<String>
    )

    data class QuickLaunchPlan(
        val command: String,
        val usesNativeFallback: Boolean,
        val resolvedIconKey: String,
        val statusLabel: String
    )

    private val SAFE_URL_REGEX = Regex("""^https?://[A-Za-z0-9._~:/?#\[\]@!&()*+,=%-]+$""")
    private val UNSAFE_PS_CHARS = Regex("""['"`$;\r\n]""")

    private val HYBRID_SPECS = listOf(
        HybridAppSpec(
            iconKey = "youtube",
            startAppPattern = "YouTube*",
            webUrl = "https://www.youtube.com",
            excludeKeyword = "Music",
            matchTokens = setOf("youtube", "yt", "youtube.com", "www.youtube.com")
        ),
        HybridAppSpec(
            iconKey = "whatsapp",
            startAppPattern = "*WhatsApp*",
            webUrl = "https://web.whatsapp.com",
            matchTokens = setOf("whatsapp", "whatsapp:", "wa", "web.whatsapp.com")
        ),
        HybridAppSpec(
            iconKey = "instagram",
            startAppPattern = "*Instagram*",
            webUrl = "https://www.instagram.com",
            matchTokens = setOf("instagram", "insta", "instagram.com", "www.instagram.com")
        ),
        HybridAppSpec(
            iconKey = "telegram",
            startAppPattern = "*Telegram*",
            webUrl = "https://web.telegram.org",
            matchTokens = setOf("telegram", "tg", "telegram:", "web.telegram.org")
        ),
        HybridAppSpec(
            iconKey = "spotify",
            startAppPattern = "*Spotify*",
            webUrl = "https://open.spotify.com",
            matchTokens = setOf("spotify", "spotify:", "open.spotify.com")
        ),
        HybridAppSpec(
            iconKey = "netflix",
            startAppPattern = "*Netflix*",
            webUrl = "https://www.netflix.com",
            matchTokens = setOf("netflix", "netflix:", "netflix.com", "www.netflix.com")
        ),
        HybridAppSpec(
            iconKey = "discord",
            startAppPattern = "*Discord*",
            webUrl = "https://discord.com/app",
            matchTokens = setOf("discord", "discord:", "discord.com")
        ),
        HybridAppSpec(
            iconKey = "gmail",
            startAppPattern = "*Gmail*",
            webUrl = "https://mail.google.com",
            matchTokens = setOf("gmail", "mail.google.com")
        ),
        HybridAppSpec(
            iconKey = "twitter",
            startAppPattern = "*Twitter*",
            webUrl = "https://x.com",
            matchTokens = setOf("twitter", "x.com", "twitter.com")
        ),
        HybridAppSpec(
            iconKey = "facebook",
            startAppPattern = "*Facebook*",
            webUrl = "https://www.facebook.com",
            matchTokens = setOf("facebook", "fb", "facebook.com", "www.facebook.com")
        )
    )

    private val DESKTOP_ICON_HINTS = listOf(
        "chrome" to setOf("chrome", "google chrome", "chrome.exe"),
        "edge" to setOf("edge", "msedge", "microsoft edge"),
        "vscode" to setOf("vscode", "vs code", "code", "visual studio code"),
        "explorer" to setOf("explorer", "file explorer", "files"),
        "terminal" to setOf("terminal", "wt", "cmd", "powershell", "command prompt"),
        "notepad" to setOf("notepad", "notepad.exe"),
        "calc" to setOf("calc", "calculator", "calc.exe"),
        "settings" to setOf("settings", "ms-settings:"),
        "taskmgr" to setOf("taskmgr", "task mgr", "task manager"),
        "paint" to setOf("paint", "mspaint", "mspaint.exe")
    )

    /**
     * Infers a crisp icon key even for older saved custom apps where iconKey was "app".
     */
    fun inferIconKey(name: String, command: String, explicitIconKey: String = "app"): String {
        val explicit = explicitIconKey.trim().lowercase()
        if (explicit.isNotBlank() && explicit != "app") {
            return explicit
        }
        val normName = name.trim().lowercase()
        val normCmd = command.trim().lowercase()
        findHybridSpec(normName, normCmd, "")?.let { return it.iconKey }
        for ((key, hints) in DESKTOP_ICON_HINTS) {
            if (hints.any { normName == it || normCmd == it || normName.contains(it) }) {
                return key
            }
        }
        return "app"
    }

    /**
     * Resolves a FavoriteApp into a safe Windows Win+R command with native-app-or-Chrome fallback.
     */
    fun resolveLaunchPlan(app: FavoriteApp): QuickLaunchPlan {
        val rawName = app.name.trim()
        val rawCmd = app.command.trim()
        val resolvedIcon = inferIconKey(rawName, rawCmd, app.iconKey)
        val hybrid = findHybridSpec(rawName.lowercase(), rawCmd.lowercase(), resolvedIcon)

        if (hybrid != null) {
            val psCmd = buildNativeOrChromeCommand(
                startAppPattern = hybrid.startAppPattern,
                webUrl = hybrid.webUrl,
                excludeKeyword = hybrid.excludeKeyword
            )
            return QuickLaunchPlan(
                command = psCmd.take(MAX_WIN_R_COMMAND_LENGTH),
                usesNativeFallback = true,
                resolvedIconKey = hybrid.iconKey,
                statusLabel = "Opening $rawName (app or Chrome)..."
            )
        }

        val normalizedUrl = normalizeWebUrl(rawCmd)
        if (normalizedUrl != null) {
            val psCmd = buildChromeOrDefaultBrowserCommand(normalizedUrl)
            return QuickLaunchPlan(
                command = psCmd.take(MAX_WIN_R_COMMAND_LENGTH),
                usesNativeFallback = true,
                resolvedIconKey = resolvedIcon,
                statusLabel = "Opening $rawName in Chrome..."
            )
        }

        val safeDirect = rawCmd
            .replace("\r", "")
            .replace("\n", "")
            .take(MAX_WIN_R_COMMAND_LENGTH)
        return QuickLaunchPlan(
            command = safeDirect,
            usesNativeFallback = false,
            resolvedIconKey = resolvedIcon,
            statusLabel = "Launching $rawName..."
        )
    }

    fun buildNativeOrChromeCommand(
        startAppPattern: String,
        webUrl: String,
        excludeKeyword: String? = null
    ): String {
        val safePattern = startAppPattern.replace(UNSAFE_PS_CHARS, "").trim()
        val safeUrl = webUrl.replace(UNSAFE_PS_CHARS, "").trim()
        val excludeFilter = excludeKeyword
            ?.replace(UNSAFE_PS_CHARS, "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { "|? Name -notmatch $it" }
            .orEmpty()
        return """powershell -w h -c "${'$'}a=(Get-StartApps '$safePattern'$excludeFilter|select -f 1).AppID;if(${'$'}a){saps ('shell:AppsFolder\'+${'$'}a)}else{try{saps chrome '$safeUrl'}catch{saps '$safeUrl'}}""""
    }

    fun buildChromeOrDefaultBrowserCommand(url: String): String {
        val safeUrl = url.replace(UNSAFE_PS_CHARS, "").trim()
        return """powershell -w h -c "try{saps chrome '$safeUrl'}catch{saps '$safeUrl'}""""
    }

    private fun findHybridSpec(normName: String, normCmd: String, iconKey: String): HybridAppSpec? {
        if (iconKey.isNotBlank() && iconKey != "app") {
            HYBRID_SPECS.firstOrNull { it.iconKey == iconKey }?.let { return it }
        }
        val strippedCmd = normCmd
            .removePrefix("https://")
            .removePrefix("http://")
            .removeSuffix("/")
        return HYBRID_SPECS.firstOrNull { spec ->
            spec.matchTokens.any { token ->
                normName == token ||
                    normCmd == token ||
                    strippedCmd == token ||
                    (token.length >= 5 && (normName.contains(token) || strippedCmd.contains(token)))
            }
        }
    }

    private fun normalizeWebUrl(raw: String): String? {
        if (raw.contains(' ')) return null
        val candidate = when {
            raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true) -> raw
            raw.startsWith("www.", ignoreCase = true) -> "https://$raw"
            else -> return null
        }
        return if (SAFE_URL_REGEX.matches(candidate) && candidate.length <= 160) candidate else null
    }
}
