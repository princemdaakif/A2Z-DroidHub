package com.example.feature.tvremote.companion

import androidx.compose.runtime.Immutable

enum class TvPlatformType(
    val displayName: String,
    val devOptionsSteps: List<String>,
    val wirelessDebuggingSteps: List<String>
) {
    GOOGLE_TV(
        displayName = "Google TV",
        devOptionsSteps = listOf(
            "Open Settings (gear icon) on your Google TV.",
            "Go to System -> About.",
            "Scroll to Android TV OS build and press OK 7 times until 'You are now a developer' appears."
        ),
        wirelessDebuggingSteps = listOf(
            "Go back to Settings -> System -> Developer options.",
            "Turn on USB debugging or Wireless debugging.",
            "Note the pairing code if prompted, or leave Network ADB on."
        )
    ),
    ANDROID_TV(
        displayName = "Android TV",
        devOptionsSteps = listOf(
            "Open Settings on your Android TV.",
            "Go to Device Preferences -> About.",
            "Click Build 7 times to unlock Developer options."
        ),
        wirelessDebuggingSteps = listOf(
            "Return to Device Preferences -> Developer options.",
            "Enable Wireless debugging (Android 11+) or Network debugging (port 5555)."
        )
    ),
    FIRE_TV(
        displayName = "Fire TV",
        devOptionsSteps = listOf(
            "Open Settings -> My Fire TV on your Fire TV.",
            "Select About, highlight your Fire TV model name, and press Select 7 times.",
            "You'll see 'No need, you are already a developer'."
        ),
        wirelessDebuggingSteps = listOf(
            "Press Back to My Fire TV -> Developer Options.",
            "Turn ADB Debugging ON (uses Wi-Fi port 5555, no Bluetooth needed)."
        )
    ),
    XIAOMI(
        displayName = "Xiaomi",
        devOptionsSteps = listOf(
            "Open Settings -> Device Preferences -> About on your Xiaomi TV / Mi Box.",
            "Press OK on Build 7 times to unlock Developer options."
        ),
        wirelessDebuggingSteps = listOf(
            "Open Device Preferences -> Developer options.",
            "Turn on USB / Network debugging (port 5555) or Wireless debugging."
        )
    ),
    XGIMI(
        displayName = "XGIMI",
        devOptionsSteps = listOf(
            "Open Settings -> Device Preferences -> About on your XGIMI projector.",
            "Tap Android TV OS build 7 times to unlock Developer options."
        ),
        wirelessDebuggingSteps = listOf(
            "Open Device Preferences -> Developer options.",
            "Turn on Wireless debugging or USB debugging over Wi-Fi."
        )
    ),
    OTHER(
        displayName = "Other",
        devOptionsSteps = listOf(
            "Open TV Settings -> System / Device Preferences -> About.",
            "Click Build number 7 times to enable Developer options."
        ),
        wirelessDebuggingSteps = listOf(
            "Open Developer options and turn on Wireless debugging or ADB debugging.",
            "If your TV isn't Android-based (Roku / Samsung / LG), just keep it on the same Wi-Fi and tap Connect below."
        )
    )
}

enum class TvPackageCategory(val label: String) {
    ADS_RECOMMENDATIONS("Ads & Promos"),
    BLOATWARE("Junk & Bloat"),
    TELEMETRY("Telemetry"),
    USER_APP("Installed App"),
    SYSTEM_APP("System"),
    PROTECTED("Core System")
}

enum class TvPackageFilter(val label: String) {
    ADS_AND_JUNK("Ads & Junk"),
    USER_APPS("Apps"),
    DISABLED("Disabled"),
    ALL("All")
}

enum class TvToolsSubTab(val label: String) {
    CLEAN("Clean TV"),
    SIDELOAD("Sideload APK"),
    CAST("Cast")
}

@Immutable
data class TvInstalledPackage(
    val packageName: String,
    val label: String,
    val apkPath: String,
    val isSystemApp: Boolean,
    val isDisabled: Boolean,
    val category: TvPackageCategory,
    val reason: String
) {
    val isSafeToDisable: Boolean
        get() = category != TvPackageCategory.PROTECTED

    val isJunkOrAd: Boolean
        get() = category == TvPackageCategory.ADS_RECOMMENDATIONS ||
            category == TvPackageCategory.BLOATWARE ||
            category == TvPackageCategory.TELEMETRY
}

@Immutable
data class LocalApkChoice(
    val fileName: String,
    val absolutePath: String,
    val sizeBytes: Long
)

object TvDebloatCatalog {

    private data class DebloatRule(
        val category: TvPackageCategory,
        val friendlyName: String,
        val reason: String
    )

    private val protectedCorePackages: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.tv.settings",
        "com.android.providers.settings",
        "com.android.vending",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.google.android.tvlauncher",
        "com.google.android.apps.tv.launcherx",
        "com.amazon.tv.launcher",
        "com.amazon.tv.settings.v2",
        "com.amazon.imp",
        "com.android.networkstack",
        "com.android.wifi.resources",
        "com.android.bluetooth",
        "com.android.shell",
        "com.android.packageinstaller"
    )

    private val knownRules: Map<String, DebloatRule> = mapOf(
        // Google TV / Android TV Ads, Recommendations & Telemetry
        "com.google.android.tvrecommendations" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "Android TV Recommendations",
            "Sponsored home-screen recommendation channels and promo rows."
        ),
        "com.google.android.feedback" to DebloatRule(
            TvPackageCategory.TELEMETRY,
            "Market Feedback Agent",
            "Background crash and diagnostic reporting service."
        ),
        "com.android.tv.feedback" to DebloatRule(
            TvPackageCategory.TELEMETRY,
            "TV Feedback",
            "Diagnostic feedback uploader on Android TV."
        ),
        "com.google.android.partnersetup" to DebloatRule(
            TvPackageCategory.TELEMETRY,
            "Google Partner Setup",
            "Carrier/OEM promo preload partner helper."
        ),
        "com.google.android.videos" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Google TV Shop / Movies",
            "Legacy rental promo client (optional)."
        ),

        // Amazon Fire TV Ads, Shopping, Screensaver & Metrics
        "com.amazon.device.sale.service" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "Fire TV Sponsored Offers",
            "Displays promotional banner ads on Fire TV."
        ),
        "com.amazon.ftvads.deeplinking" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "Fire TV Ad Deeplinking",
            "Handles ad banner click actions."
        ),
        "com.amazon.shoptv.client" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "Amazon Shop TV",
            "Shopping promo app on Fire TV."
        ),
        "com.amazon.hedwig" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "Fire TV Notifications / Promos",
            "Pushes promo alerts and marketing overlays."
        ),
        "com.amazon.recess" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Amazon Screen Saver Promos",
            "Downloads promotional screensaver images."
        ),
        "com.amazon.tv.releasenotes" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Fire TV Release Notes",
            "Occasional update promo splash."
        ),
        "com.amazon.ods.kindleconnect" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Kindle Connect",
            "Background Amazon companion sync."
        ),
        "com.amazon.bueller.music" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Amazon Music TV Preload",
            "Pre-installed music promo package."
        ),
        "com.amazon.bueller.photos" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Amazon Photos TV Preload",
            "Pre-installed photos promo package."
        ),
        "com.amazon.ftv.glorialive" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Fire TV Live Promos",
            "Preloaded live channel promo wrapper."
        ),
        "com.amazon.device.logmanager" to DebloatRule(
            TvPackageCategory.TELEMETRY,
            "Amazon Log Manager",
            "Collects and uploads TV telemetry logs."
        ),
        "com.amazon.client.metrics" to DebloatRule(
            TvPackageCategory.TELEMETRY,
            "Amazon Client Metrics",
            "Usage & ad impression telemetry service."
        ),
        "com.amazon.precog" to DebloatRule(
            TvPackageCategory.TELEMETRY,
            "Amazon Precog Analytics",
            "Behavioral app-prediction analytics."
        ),

        // Xiaomi / PatchWall / OEM TV Ads & Telemetry
        "com.miui.systemAdSolution" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "MIUI TV Ad Solution",
            "Xiaomi TV home & splash advertisement engine."
        ),
        "com.xiaomi.analytics" to DebloatRule(
            TvPackageCategory.TELEMETRY,
            "Xiaomi TV Analytics",
            "Background ad & usage tracker."
        ),
        "com.xiaomi.mitv.shop" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "Xiaomi TV Shop",
            "Preloaded shopping storefront tab."
        ),
        "com.xiaomi.mibox.gamecenter" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Mi Box Game Center",
            "Preloaded OEM game store bloat."
        ),
        "com.xgimi.ad" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "XGIMI Ad Service",
            "Promotional launcher ads on XGIMI projectors."
        ),
        "com.xgimi.recommend" to DebloatRule(
            TvPackageCategory.ADS_RECOMMENDATIONS,
            "XGIMI Recommendations",
            "Sponsored content recommendation feed."
        ),
        "com.sony.dtv.demomode" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Sony Retail Demo Mode",
            "Store showroom demo overlay."
        ),
        "com.sony.dtv.shopsettings" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "Sony Shop Settings",
            "Store display lock utility."
        ),
        "com.tcl.partner.custom" to DebloatRule(
            TvPackageCategory.BLOATWARE,
            "TCL Partner Promo",
            "OEM partner preloaded service."
        ),
        "com.tcl.usercenter" to DebloatRule(
            TvPackageCategory.TELEMETRY,
            "TCL User Center",
            "OEM account & telemetry helper."
        )
    )

    fun isCoreProtectedPackage(packageName: String): Boolean {
        val pkg = packageName.trim()
        return pkg in protectedCorePackages ||
            pkg.startsWith("com.android.providers.") ||
            pkg.startsWith("com.android.inputmethod")
    }

    fun classifyPackage(
        packageName: String,
        apkPath: String,
        isThirdParty: Boolean,
        isDisabled: Boolean
    ): TvInstalledPackage {
        val pkg = packageName.trim()
        val isSystem = !isThirdParty || apkPath.startsWith("/system") ||
            apkPath.startsWith("/product") || apkPath.startsWith("/vendor")

        val exact = knownRules[pkg]
        if (isCoreProtectedPackage(pkg)) {
            return TvInstalledPackage(
                packageName = pkg,
                label = exact?.friendlyName ?: friendlyNameFromPackage(pkg),
                apkPath = apkPath,
                isSystemApp = true,
                isDisabled = isDisabled,
                category = TvPackageCategory.PROTECTED,
                reason = "Core TV system component (protected from accidental removal)."
            )
        }

        if (exact != null) {
            return TvInstalledPackage(
                packageName = pkg,
                label = exact.friendlyName,
                apkPath = apkPath,
                isSystemApp = isSystem,
                isDisabled = isDisabled,
                category = exact.category,
                reason = exact.reason
            )
        }

        val lower = pkg.lowercase()
        val inferred = when {
            lower.contains(".adservice") || lower.contains("adserver") || lower.contains("ftvads") -> {
                TvPackageCategory.ADS_RECOMMENDATIONS to "Ad delivery or sponsored promo package."
            }
            lower.contains("analytics") || lower.contains("metrics") || lower.contains("telemetry") -> {
                TvPackageCategory.TELEMETRY to "Background telemetry or metrics collector."
            }
            isThirdParty -> {
                TvPackageCategory.USER_APP to "Installed user / sideloaded TV app."
            }
            else -> {
                TvPackageCategory.SYSTEM_APP to "Pre-installed TV system package."
            }
        }

        return TvInstalledPackage(
            packageName = pkg,
            label = friendlyNameFromPackage(pkg),
            apkPath = apkPath,
            isSystemApp = isSystem,
            isDisabled = isDisabled,
            category = inferred.first,
            reason = inferred.second
        )
    }

    /**
     * Parses combined output of:
     *   pm list packages -f
     *   pm list packages -d
     *   pm list packages -3
     */
    fun parsePmPackagesOutput(
        allWithPathsRaw: String,
        disabledRaw: String,
        thirdPartyRaw: String
    ): List<TvInstalledPackage> {
        val disabledSet = parseSimplePackageList(disabledRaw)
        val thirdPartySet = parseSimplePackageList(thirdPartyRaw)

        val entries = LinkedHashMap<String, TvInstalledPackage>()
        allWithPathsRaw.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (!line.startsWith("package:")) return@forEach
            val body = line.removePrefix("package:")
            val eqIdx = body.lastIndexOf('=')
            val (apkPath, pkgName) = if (eqIdx > 0) {
                body.substring(0, eqIdx).trim() to body.substring(eqIdx + 1).trim()
            } else {
                "" to body.trim()
            }
            if (pkgName.isBlank()) return@forEach
            entries[pkgName] = classifyPackage(
                packageName = pkgName,
                apkPath = apkPath,
                isThirdParty = pkgName in thirdPartySet,
                isDisabled = pkgName in disabledSet
            )
        }

        return entries.values.sortedWith(
            compareBy<TvInstalledPackage> {
                when (it.category) {
                    TvPackageCategory.ADS_RECOMMENDATIONS -> 0
                    TvPackageCategory.BLOATWARE -> 1
                    TvPackageCategory.TELEMETRY -> 2
                    TvPackageCategory.USER_APP -> 3
                    TvPackageCategory.SYSTEM_APP -> 4
                    TvPackageCategory.PROTECTED -> 5
                }
            }.thenBy { it.label.lowercase() }
        )
    }

    private fun parseSimplePackageList(raw: String): Set<String> = buildSet {
        raw.lineSequence().forEach { line ->
            val t = line.trim()
            if (t.startsWith("package:")) {
                val pkg = t.removePrefix("package:").trim()
                if (pkg.isNotBlank()) add(pkg)
            }
        }
    }

    fun friendlyNameFromPackage(pkg: String): String {
        knownLaunchableApps[pkg]?.first?.let { return it }
        val parts = pkg.split('.')
        val filtered = parts.filterNot {
            it in setOf("com", "org", "net", "android", "google", "amazon", "apps", "tv")
        }
        val base = (filtered.takeLast(2).ifEmpty { parts.takeLast(2) })
            .joinToString(" ") { seg ->
                seg.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase() else c.toString() }
            }
        return base.ifBlank { pkg }
    }

    private val knownLaunchableApps: Map<String, Pair<String, Long>> = mapOf(
        "com.google.android.youtube.tv" to ("YouTube" to 0xFFFF0033L),
        "com.google.android.youtube.tvmusic" to ("YouTube Music" to 0xFFFF0033L),
        "com.teamsmart.videomanager.tv" to ("SmartTube" to 0xFFFF3D57L),
        "com.liskovsoft.smarttubetv.beta" to ("SmartTube Beta" to 0xFFFF3D57L),
        "com.netflix.ninja" to ("Netflix" to 0xFFE50914L),
        "com.amazon.amazonvideo.livingroom" to ("Prime Video" to 0xFF00A8E1L),
        "com.amazon.avod" to ("Prime Video" to 0xFF00A8E1L),
        "com.disney.disneyplus" to ("Disney+" to 0xFF1E40AFL),
        "in.startv.hotstar" to ("JioHotstar" to 0xFF2563EBL),
        "com.jio.media.stb.ondemand" to ("JioCinema" to 0xFFD946EFL),
        "com.sonyliv" to ("SonyLIV" to 0xFFF59E0BL),
        "com.graymatrix.did" to ("ZEE5" to 0xFF8B5CF6L),
        "com.spotify.tv.android" to ("Spotify" to 0xFF1DB954L),
        "com.apple.atve.androidtv.appletv" to ("Apple TV" to 0xFF9CA3AFL),
        "com.plexapp.android" to ("Plex" to 0xFFE5A00DL),
        "org.videolan.vlc" to ("VLC" to 0xFFFF6D00L),
        "org.xbmc.kodi" to ("Kodi" to 0xFF38BDF8L),
        "com.stremio.one" to ("Stremio" to 0xFF8B5CF6L),
        "com.mxtech.videoplayer.ad" to ("MX Player" to 0xFF2563EBL),
        "com.mxtech.videoplayer.pro" to ("MX Player Pro" to 0xFF2563EBL),
        "com.esaba.downloader" to ("Downloader" to 0xFFF97316L),
        "tv.twitch.android.app" to ("Twitch" to 0xFF9146FFL),
        "com.wbd.stream" to ("Max" to 0xFF2563EBL),
        "com.hulu.livingroomplus" to ("Hulu" to 0xFF1CE783L),
        "com.android.vending" to ("Play Store" to 0xFF22C55EL),
        "com.android.tv.settings" to ("TV Settings" to 0xFF64748BL),
        "com.android.settings" to ("Settings" to 0xFF64748BL)
    )

    private val shortcutPalette = listOf(
        0xFF38BDF8L,
        0xFF8B5CF6L,
        0xFF22C55EL,
        0xFFF59E0BL,
        0xFFEC4899L,
        0xFF06B6D4L
    )

    /**
     * Parses `cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER`
     * (or similar) and combines with installed TV packages into clean launchable app shortcuts.
     */
    fun buildLaunchableTvApps(
        packages: List<TvInstalledPackage>,
        leanbackQueryRaw: String
    ): List<com.example.feature.tvremote.TvAppShortcut> {
        val leanbackSet = parseLeanbackPackages(leanbackQueryRaw)
        val enabled = packages.filter { !it.isDisabled }

        val candidates = enabled.filter { pkg ->
            val knownLaunchable = pkg.packageName in knownLaunchableApps
            val isLeanback = pkg.packageName in leanbackSet
            val isUser = pkg.category == TvPackageCategory.USER_APP
            !pkg.isJunkOrAd && (knownLaunchable || isLeanback || isUser)
        }

        val fallbackFromLeanback = leanbackSet
            .filter { pkgName -> candidates.none { it.packageName == pkgName } && !isCoreProtectedPackage(pkgName) }
            .map { pkgName ->
                TvInstalledPackage(
                    packageName = pkgName,
                    label = friendlyNameFromPackage(pkgName),
                    apkPath = "",
                    isSystemApp = true,
                    isDisabled = false,
                    category = TvPackageCategory.SYSTEM_APP,
                    reason = "TV launcher app"
                )
            }

        return (candidates + fallbackFromLeanback)
            .distinctBy { it.packageName }
            .map { pkg ->
                val meta = knownLaunchableApps[pkg.packageName]
                val label = meta?.first ?: pkg.label.ifBlank { friendlyNameFromPackage(pkg.packageName) }
                val accent = meta?.second ?: shortcutPalette[kotlin.math.abs(pkg.packageName.hashCode()) % shortcutPalette.size]
                com.example.feature.tvremote.TvAppShortcut(
                    packageName = pkg.packageName,
                    label = label,
                    accentHex = accent
                )
            }
            .sortedWith(
                compareByDescending<com.example.feature.tvremote.TvAppShortcut> { it.packageName in knownLaunchableApps }
                    .thenBy { it.label.lowercase() }
            )
    }

    fun parseLeanbackPackages(raw: String): Set<String> = buildSet {
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.contains('/')) {
                val pkg = trimmed.substringBefore('/').trim()
                if (pkg.contains('.') && !pkg.contains(' ')) add(pkg)
            } else if (trimmed.startsWith("package:")) {
                val pkg = trimmed.removePrefix("package:").trim()
                if (pkg.isNotBlank()) add(pkg)
            }
        }
    }

    fun isGenericTvName(name: String?): Boolean {
        val clean = name.orEmpty().trim()
        if (clean.isBlank()) return true
        val lower = clean.lowercase()
        return lower.startsWith("adb-") ||
            lower == "android device" ||
            lower == "smart tv" ||
            lower == "unknown" ||
            lower == "unidentified"
    }

    fun resolveTvDisplayName(
        manufacturer: String,
        model: String,
        deviceName: String,
        bannerModel: String = ""
    ): String? {
        val cleanDev = deviceName.trim().takeIf {
            it.isNotBlank() && !it.equals("null", true) && !isGenericTvName(it)
        }
        val cleanMfg = manufacturer.trim().takeIf {
            it.isNotBlank() && !it.equals("unknown", true) && !it.equals("android", true)
        }
        val cleanModel = model.trim().takeIf {
            it.isNotBlank() && !it.equals("unknown", true) && !isGenericTvName(it)
        } ?: bannerModel.trim().takeIf { it.isNotBlank() && !isGenericTvName(it) }

        if (cleanDev != null && !cleanDev.equals(cleanModel, ignoreCase = true)) {
            return cleanDev
        }
        if (cleanMfg != null && cleanModel != null) {
            return if (cleanModel.startsWith(cleanMfg, ignoreCase = true)) {
                cleanModel
            } else {
                "$cleanMfg $cleanModel"
            }
        }
        return cleanModel ?: cleanDev ?: cleanMfg
    }
}
