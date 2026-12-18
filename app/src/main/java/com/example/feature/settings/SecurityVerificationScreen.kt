package com.example.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.feature.selfupdate.SelfUpdateVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Immutable
data class LocalAppIntegrityInfo(
    val appName: String = "A2Z DroidHub",
    val packageName: String = "com.deviceinfo.yfrxwb",
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val buildTypeLabel: String = if (BuildConfig.DEBUG) "Debug" else "Release",
    val signingCertSha256: String = "",
    val apkFileSha256: String = "",
    val apkSizeBytes: Long = 0L,
    val sourceRepoUrl: String = AppSecurityVerificationHelper.REPO_URL,
    val latestReleaseUrl: String = SelfUpdateVerifier.LATEST_RELEASE_WEB_URL
)

@Immutable
data class ReleaseChecksumComparison(
    val isSuccess: Boolean = false,
    val latestTag: String = "",
    val releaseUrl: String = SelfUpdateVerifier.LATEST_RELEASE_WEB_URL,
    val checksumsUrl: String = AppSecurityVerificationHelper.LATEST_CHECKSUMS_URL,
    val entries: List<Pair<String, String>> = emptyList(),
    val matchedAssetName: String? = null,
    val errorMessage: String? = null
)

object AppSecurityVerificationHelper {
    const val REPO_URL = "https://github.com/princemdaakif/A2Z-DroidHub"
    const val LATEST_CHECKSUMS_URL =
        "https://github.com/princemdaakif/A2Z-DroidHub/releases/latest/download/SHA256SUMS.txt"
    const val VIRUSTOTAL_SEARCH_URL = "https://www.virustotal.com/gui/home/search"

    private val SHA_LINE_REGEX = Regex("""(?i)^\s*([a-f0-9]{64})\s+\*?([^\s]+)\s*$""")

    fun readLocalIntegrityInfo(context: Context): LocalAppIntegrityInfo {
        val certSha = SelfUpdateVerifier.getInstalledCertSha256(context)
        val apkPath = runCatching { context.applicationInfo?.sourceDir.orEmpty() }.getOrDefault("")
        val apkFile = if (apkPath.isNotBlank()) File(apkPath) else null
        val apkSha = if (apkFile != null && apkFile.exists()) {
            SelfUpdateVerifier.computeFileSha256(apkFile)
        } else {
            ""
        }
        val sizeBytes = if (apkFile != null && apkFile.exists()) apkFile.length() else 0L
        return LocalAppIntegrityInfo(
            appName = runCatching { context.getString(R.string.app_name) }.getOrDefault("A2Z DroidHub"),
            packageName = context.packageName,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            buildTypeLabel = if (BuildConfig.DEBUG) "Debug" else "Release",
            signingCertSha256 = certSha,
            apkFileSha256 = apkSha,
            apkSizeBytes = sizeBytes,
            sourceRepoUrl = REPO_URL,
            latestReleaseUrl = SelfUpdateVerifier.LATEST_RELEASE_WEB_URL
        )
    }

    fun parseChecksumsText(raw: String): List<Pair<String, String>> {
        if (raw.isBlank()) return emptyList()
        val list = mutableListOf<Pair<String, String>>()
        raw.lineSequence().forEach { line ->
            val match = SHA_LINE_REGEX.find(line.trim()) ?: return@forEach
            val hash = match.groupValues[1].lowercase()
            val fileName = match.groupValues[2].substringAfterLast('/').trim()
            if (fileName.isNotBlank()) {
                list += fileName to hash
            }
        }
        return list.distinctBy { it.first to it.second }
    }

    fun compareWithGitHubRelease(installedApkSha256: String): ReleaseChecksumComparison {
        var latestTag = ""
        var releaseUrl = SelfUpdateVerifier.LATEST_RELEASE_WEB_URL
        var checksumsUrl = LATEST_CHECKSUMS_URL

        // 1. Try reading latest release metadata (non-fatal if GitHub API is rate-limited)
        runCatching {
            val apiJson = fetchUrlText(SelfUpdateVerifier.LATEST_RELEASE_API_URL, accept = "application/vnd.github+json")
            if (!apiJson.isNullOrBlank()) {
                val obj = JSONObject(apiJson)
                latestTag = obj.optString("tag_name").trim()
                val htmlUrl = obj.optString("html_url").trim()
                if (htmlUrl.isNotBlank()) releaseUrl = htmlUrl
                val assets = obj.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val item = assets.optJSONObject(i) ?: continue
                        val name = item.optString("name")
                        if (name.equals("SHA256SUMS.txt", ignoreCase = true)) {
                            val dl = item.optString("browser_download_url").trim()
                            if (dl.isNotBlank()) checksumsUrl = dl
                            break
                        }
                    }
                }
            }
        }

        // 2. Fetch SHA256SUMS.txt directly (works without API rate limit)
        val rawChecksums = fetchUrlText(checksumsUrl, accept = "text/plain")
            ?: return ReleaseChecksumComparison(
                isSuccess = false,
                latestTag = latestTag,
                releaseUrl = releaseUrl,
                checksumsUrl = checksumsUrl,
                errorMessage = "Could not download SHA256SUMS.txt from GitHub. Check your internet connection and try again."
            )

        val parsedEntries = parseChecksumsText(rawChecksums)
        if (parsedEntries.isEmpty()) {
            return ReleaseChecksumComparison(
                isSuccess = false,
                latestTag = latestTag,
                releaseUrl = releaseUrl,
                checksumsUrl = checksumsUrl,
                errorMessage = "GitHub release checksum file had no SHA-256 entries yet."
            )
        }

        val normalizedLocal = installedApkSha256.trim().lowercase()
        val matched = if (normalizedLocal.length == 64) {
            parsedEntries.firstOrNull { (_, hash) -> hash.equals(normalizedLocal, ignoreCase = true) }?.first
        } else {
            null
        }

        return ReleaseChecksumComparison(
            isSuccess = true,
            latestTag = latestTag.ifBlank { "latest" },
            releaseUrl = releaseUrl,
            checksumsUrl = checksumsUrl,
            entries = parsedEntries,
            matchedAssetName = matched
        )
    }

    fun buildFalsePositiveReport(info: LocalAppIntegrityInfo): String = buildString {
        appendLine("False Positive Verification Report — ${info.appName}")
        appendLine("Package Name: ${info.packageName}")
        appendLine("Version: ${info.versionName} (${info.versionCode}) [${info.buildTypeLabel}]")
        appendLine("APK SHA-256: ${info.apkFileSha256.ifBlank { "Unavailable" }}")
        appendLine("Signing Cert SHA-256: ${info.signingCertSha256.ifBlank { "Unavailable" }}")
        appendLine("Source Code (Open Source): ${info.sourceRepoUrl}")
        appendLine("Official Release Page: ${info.latestReleaseUrl}")
        appendLine()
        appendLine("Summary: ${info.appName} is an open-source Android utility and hardware diagnostics app. Optional tools include offline Wi-Fi file sharing, local-only DNS filtering, APK signature inspection, and Shizuku/Root tools triggered only when enabled by the user.")
    }.trim()

    private fun fetchUrlText(urlStr: String, accept: String): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "A2Z-DroidHub/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerifyAppScreen(
    onBack: () -> Unit,
    onOpenSecurityHelp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<LocalAppIntegrityInfo?>(null) }
    var isComparing by remember { mutableStateOf(false) }
    var comparison by remember { mutableStateOf<ReleaseChecksumComparison?>(null) }

    LaunchedEffect(Unit) {
        info = withContext(Dispatchers.IO) {
            AppSecurityVerificationHelper.readLocalIntegrityInfo(context)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize().testTag("verify_app_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_verify_app), style = DsType.screenTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("verify_app_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("verify_app_list"),
            contentPadding = PaddingValues(DsSpace.lg),
            verticalArrangement = Arrangement.spacedBy(DsSpace.md)
        ) {
            item(key = "verify_identity") {
                val localInfo = info
                DsSectionHeader("App identity & build")
                Spacer(Modifier.height(DsSpace.sm))
                DsSurfaceCard {
                    if (localInfo == null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Computing local APK fingerprint…", style = DsType.bodySecondary)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(localInfo.appName, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Version ${localInfo.versionName} (${localInfo.versionCode}) · ${localInfo.buildTypeLabel}",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Package: ${localInfo.packageName}",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SubtleStatusChip(localInfo.buildTypeLabel)
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        OutlinedButton(
                            onClick = { openExternalUrl(context, localInfo.sourceRepoUrl) },
                            modifier = Modifier.fillMaxWidth().testTag("verify_app_open_repo_btn")
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(DsSpace.sm))
                            Text("Open source code on GitHub")
                        }
                    }
                }
            }

            item(key = "verify_hashes") {
                val localInfo = info
                DsSectionHeader("Cryptographic fingerprints")
                Spacer(Modifier.height(DsSpace.sm))
                DsSurfaceCard {
                    FingerprintRow(
                        label = "Signing certificate SHA-256",
                        value = localInfo?.signingCertSha256?.ifBlank { "Unavailable" } ?: "Reading…",
                        copyTag = "verify_app_copy_cert_btn",
                        onCopy = {
                            localInfo?.signingCertSha256?.takeIf { it.isNotBlank() }?.let {
                                copyText(context, "Signing Cert SHA-256", it)
                            }
                        }
                    )
                    Spacer(Modifier.height(DsSpace.md))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(Modifier.height(DsSpace.md))
                    FingerprintRow(
                        label = "Installed APK SHA-256",
                        value = localInfo?.apkFileSha256?.ifBlank { "Unavailable" } ?: "Computing…",
                        copyTag = "verify_app_copy_apk_sha_btn",
                        onCopy = {
                            localInfo?.apkFileSha256?.takeIf { it.isNotBlank() }?.let {
                                copyText(context, "APK SHA-256", it)
                            }
                        }
                    )
                }
            }

            item(key = "verify_github_compare") {
                val localInfo = info
                DsSectionHeader("Official GitHub release check")
                Spacer(Modifier.height(DsSpace.sm))
                DsSurfaceCard {
                    Text(
                        "Compare this installed APK's SHA-256 hash against the official SHA256SUMS.txt published on GitHub Releases.",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(DsSpace.md))
                    Button(
                        enabled = localInfo != null && !isComparing,
                        onClick = {
                            val sha = localInfo?.apkFileSha256.orEmpty()
                            isComparing = true
                            scope.launch {
                                comparison = withContext(Dispatchers.IO) {
                                    AppSecurityVerificationHelper.compareWithGitHubRelease(sha)
                                }
                                isComparing = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("verify_app_compare_github_btn")
                    ) {
                        if (isComparing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(DsSpace.sm))
                            Text("Fetching GitHub checksums…")
                        } else {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(DsSpace.sm))
                            Text("Compare with GitHub release")
                        }
                    }

                    comparison?.let { res ->
                        Spacer(Modifier.height(DsSpace.md))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = DsRadius.shapeLg,
                            border = BorderStroke(
                                1.dp,
                                when {
                                    !res.isSuccess -> DsColors.Warning
                                    res.matchedAssetName != null -> DsColors.Success
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(DsSpace.md),
                                verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
                            ) {
                                when {
                                    !res.isSuccess -> {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = DsColors.Warning, modifier = Modifier.size(18.dp))
                                            Text("Could not verify online", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                        }
                                        Text(
                                            res.errorMessage ?: "Network check failed.",
                                            style = DsType.bodySecondary,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    res.matchedAssetName != null -> {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DsColors.Success, modifier = Modifier.size(18.dp))
                                            Text("Verified official GitHub build", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold, color = DsColors.Success)
                                        }
                                        Text(
                                            "Exact SHA-256 match with ${res.matchedAssetName} (${res.latestTag}).",
                                            style = DsType.bodySecondary
                                        )
                                    }
                                    else -> {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Rounded.Security, contentDescription = null, tint = DsColors.Warning, modifier = Modifier.size(18.dp))
                                            Text("No exact match in latest release (${res.latestTag})", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                        }
                                        Text(
                                            "This happens if you are running a local Debug/test-key build or an older/newer version than ${res.latestTag}. Official SHA-256 entries:",
                                            style = DsType.bodySecondary,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        res.entries.take(4).forEach { (asset, hash) ->
                                            Text(
                                                "$asset\n$hash",
                                                style = DsType.label.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(DsSpace.xs))
                                OutlinedButton(
                                    onClick = { openExternalUrl(context, res.releaseUrl) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(DsSpace.xs))
                                    Text("View release on GitHub")
                                }
                            }
                        }
                    }
                }
            }

            item(key = "verify_behavior_summary") {
                DsSectionHeader("What this app does & does NOT do")
                Spacer(Modifier.height(DsSpace.sm))
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = DsColors.Success, modifier = Modifier.size(DsIcon.size))
                            Text("What A2Z DroidHub DOES", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "• Reads hardware, battery, sensor, and network diagnostics locally on your device.\n" +
                                "• Lets you browse and verify open-source APKs (GitHub & F-Droid) with SHA-256 and certificate checks.\n" +
                                "• Runs optional tools (Wi-Fi Transfer, Local DNS Filter, Edge Panel, Shizuku/Root tools, Screen Translate) only when you explicitly turn them on.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(DsIcon.size))
                            Text("What A2Z DroidHub does NOT do", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "• Zero ads, zero analytics trackers, and zero user profiling.\n" +
                                "• Never collects or uploads your personal files, contacts, messages, or location in the background.\n" +
                                "• Never keeps polling loops or foreground services running when their toggles are turned off.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "verify_help_link") {
                FilledTonalButton(
                    onClick = onOpenSecurityHelp,
                    modifier = Modifier.fillMaxWidth().testTag("verify_app_open_security_help_btn")
                ) {
                    Icon(Icons.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(DsSpace.sm))
                    Text("Security warning help (VirusTotal & false positives)")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityHelpScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<LocalAppIntegrityInfo?>(null) }

    LaunchedEffect(Unit) {
        info = withContext(Dispatchers.IO) {
            AppSecurityVerificationHelper.readLocalIntegrityInfo(context)
        }
    }

    val reportText = remember(info) {
        info?.let { AppSecurityVerificationHelper.buildFalsePositiveReport(it) }.orEmpty()
    }

    Scaffold(
        modifier = modifier.fillMaxSize().testTag("security_help_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_security_help), style = DsType.screenTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("security_help_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("security_help_list"),
            contentPadding = PaddingValues(DsSpace.lg),
            verticalArrangement = Arrangement.spacedBy(DsSpace.md)
        ) {
            item(key = "sec_why") {
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                        Text("Why sideloaded utility apps sometimes get flagged", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "System utility apps that inspect installed packages, start a local on-device VPN for DNS filtering, or support Shizuku/Root tools are occasionally flagged by generic antivirus heuristics when distributed outside Google Play.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "sec_step1_vt") {
                val apkSha = info?.apkFileSha256.orEmpty()
                DsSectionHeader("1. Check the APK hash on VirusTotal")
                Spacer(Modifier.height(DsSpace.sm))
                DsSurfaceCard {
                    Text(
                        "You don't need to re-upload the file — search VirusTotal directly using this APK's SHA-256 fingerprint:",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(DsSpace.sm))
                    Text(
                        text = apkSha.ifBlank { "Computing SHA-256…" },
                        style = DsType.label.copy(fontFamily = FontFamily.Monospace)
                    )
                    Spacer(Modifier.height(DsSpace.md))
                    Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                        OutlinedButton(
                            enabled = apkSha.isNotBlank(),
                            onClick = { copyText(context, "APK SHA-256", apkSha) },
                            modifier = Modifier.weight(1f).testTag("security_help_copy_sha_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(DsSpace.xs))
                            Text("Copy SHA-256")
                        }
                        Button(
                            onClick = { openExternalUrl(context, AppSecurityVerificationHelper.VIRUSTOTAL_SEARCH_URL) },
                            modifier = Modifier.weight(1f).testTag("security_help_open_virustotal_btn")
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(DsSpace.xs))
                            Text("VirusTotal")
                        }
                    }
                }
            }

            item(key = "sec_step2_github") {
                DsSectionHeader("2. Confirm against official GitHub Releases")
                Spacer(Modifier.height(DsSpace.sm))
                DsSurfaceCard {
                    Text(
                        "Make sure you downloaded the APK from the official repository (${AppSecurityVerificationHelper.REPO_URL}) and that its hash matches SHA256SUMS.txt.",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(DsSpace.md))
                    OutlinedButton(
                        onClick = { openExternalUrl(context, SelfUpdateVerifier.LATEST_RELEASE_WEB_URL) },
                        modifier = Modifier.fillMaxWidth().testTag("security_help_open_releases_btn")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(DsSpace.sm))
                        Text("Open official GitHub Releases")
                    }
                }
            }

            item(key = "sec_step3_report") {
                DsSectionHeader("3. Report a false positive to AV vendors")
                Spacer(Modifier.height(DsSpace.sm))
                DsSurfaceCard {
                    Text(
                        "If an antivirus or phone cleaner still warns on the verified GitHub APK, copy this pre-filled report and submit it along with the GitHub release URL:",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(DsSpace.sm))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = DsRadius.shapeLg
                    ) {
                        Text(
                            text = reportText.ifBlank { "Preparing details…" },
                            style = DsType.label.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth().padding(DsSpace.md)
                        )
                    }
                    Spacer(Modifier.height(DsSpace.md))
                    Button(
                        enabled = reportText.isNotBlank(),
                        onClick = { copyText(context, "False Positive Report", reportText) },
                        modifier = Modifier.fillMaxWidth().testTag("security_help_copy_report_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(DsSpace.sm))
                        Text("Copy false-positive report")
                    }
                    Spacer(Modifier.height(DsSpace.sm))
                    listOf(
                        "Microsoft Defender False Positive Portal" to "https://www.microsoft.com/en-us/wdsi/filesubmission",
                        "Kaspersky OpenTIP File Check" to "https://opentip.kaspersky.com/",
                        "Bitdefender False Positive Form" to "https://www.bitdefender.com/consumer/support/answer/29358/",
                        "Avast / AVG False Positive Report" to "https://www.avast.com/false-positive-file-form.php"
                    ).forEach { (title, url) ->
                        OutlinedButton(
                            onClick = { openExternalUrl(context, url) },
                            modifier = Modifier.fillMaxWidth().padding(top = DsSpace.xs)
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(DsSpace.sm))
                            Text(title)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FingerprintRow(
    label: String,
    value: String,
    copyTag: String,
    onCopy: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = DsType.body.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
            IconButton(onClick = onCopy, modifier = Modifier.testTag(copyTag)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
            }
        }
        Text(
            text = value,
            style = DsType.label.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
