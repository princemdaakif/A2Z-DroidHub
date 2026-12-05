package com.example.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ui.DsCard
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.feature.store.PlayProtectBlockedSheet

data class TutorialEntry(
    val id: String,
    val title: String,
    val badge: String?,
    val summary: String,
    val steps: List<String>,
    val targetRoute: String? = null
)

@Composable
fun TutorialsScreen(
    onOpenToolRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var showPlayProtectSheet by remember { mutableStateOf(false) }

    val entries = remember {
        listOf(
            TutorialEntry(
                id = "storage_cleaner",
                title = "Storage Cleaner",
                badge = "Safe clean",
                summary = "Inspect used/free space with an animated ring, review WhatsApp media, large files, SHA-256 duplicates, APKs, and app sizes safely.",
                steps = listOf(
                    "1. Open Storage Cleaner from Storage and Cleaner (or tap the home-screen widget).",
                    "2. Tap Scan to inspect cache/temp, files over 50 MB, SHA-256 duplicates (one copy auto-locked as 'Keep one'), old Downloads APKs, screenshots, and WhatsApp folders.",
                    "3. Review every selected item in the confirmation dialog before tapping Delete. Nothing is ever auto-deleted without your confirmation.",
                    "4. Android 11+ moves MediaStore items to the 7-day Trash when supported; open the Apps tab to clear individual app caches safely."
                ),
                targetRoute = "tool/junk_cleaner"
            ),
            TutorialEntry(
                id = "scanner_pdf",
                title = "Scanner & PDF Tools (100% Offline)",
                badge = "Offline",
                summary = "Scan documents & ID cards, convert images to PDF, merge, split, compress, lock/unlock, sign, organize, watermark & OCR.",
                steps = listOf(
                    "1. Use Scan to capture pages with ML Kit Document Scanner (or the built-in CameraX + perspective crop fallback on non-GMS phones).",
                    "2. Use ID Card Mode to place Front & Back onto a single A4 page, or open Images to PDF to reorder photos and adjust margins/quality.",
                    "3. Open PDF Tools for Merge, Split ranges (e.g. 1-3, 5), Compress, Lock/Unlock password, Hand-drawn Signature, Page Organizer, PDF to Images, Watermark & Searchable OCR PDF.",
                    "4. All saved files appear in History and Documents/DroidHub — zero files leave your device."
                ),
                targetRoute = "tool/document_scanner"
            ),
            TutorialEntry(
                id = "price_tracker",
                title = "Price Tracker & Drop Alerts",
                badge = "Smart alerts",
                summary = "Track prices from Amazon, Flipkart, Meesho, Myntra & Ajio with history graphs and instant price-drop notifications.",
                steps = listOf(
                    "1. Share any product link from Amazon/Flipkart/Meesho/Myntra/Ajio directly to A2Z DroidHub, or paste a short/full URL and tap Track.",
                    "2. Tap a product card to view its Vico price history chart, lowest recorded price, and set an optional Target Price.",
                    "3. Choose 'Notify on any drop' or 'Notify at target only'. Checks run automatically in the background (configurable 15m to 6h).",
                    "4. Optionally pin the Price Tracker Glance widget or toggle Live Mode (1-min check, max 5 items) when watching flash sales."
                ),
                targetRoute = "tool/price_tracker"
            ),
            TutorialEntry(
                id = "play_protect",
                title = "Fix: Play Protect blocked this install",
                badge = "All phones",
                summary = "How to safely finish installing APKs when Google Play Protect blocks verification.",
                steps = listOf(
                    "1. If the Play Protect prompt shows 'More details', tap it and choose 'Install anyway' or 'Install without scanning'.",
                    "2. Otherwise open Play Store -> Profile icon -> Play Protect -> Gear icon -> temporarily turn off 'Scan apps with Play Protect'.",
                    "3. Return to DroidHub, tap Retry, and turn Play Protect scanning back on (a 10-minute reminder is scheduled automatically).",
                    "4. Pro mode: turn on 'Skip the install scan for this install (Pro)' in Advanced Installer or Apps Store — DroidHub automatically restores your exact previous scan setting in a finally block."
                )
            ),
            TutorialEntry(
                id = "debloater",
                title = "Debloater",
                badge = "PRO",
                summary = "Remove bloatware for User 0 with community UAD safety descriptions, brand presets & JSON restore.",
                steps = listOf(
                    "1. Open Debloater and filter by Google, Phone maker, Carrier, Games & social, or Other.",
                    "2. Tap Light clean / Deep clean / Phone maker bloat presets to select only Recommended apps.",
                    "3. Review any Expert or Unsafe warnings, confirm your list, and tap 'Remove for this user'.",
                    "4. Restore individual apps or 'Restore all' from the Removed tab anytime (or export/import JSON)."
                ),
                targetRoute = "tool/shizuku_debloater"
            ),
            TutorialEntry(
                id = "freezer",
                title = "App Freezer",
                badge = "PRO",
                summary = "Freeze, Hide, or Suspend apps with colored groups, home-screen Launch Shortcuts, Auto-freeze & QS Tile.",
                steps = listOf(
                    "1. Choose Freeze, Hide, or Suspend per app. Protected core apps stay locked.",
                    "2. Long-press any app card to assign it to a colored group or add it to 'Do not freeze'.",
                    "3. Pin a Launch Shortcut for any frozen app to wake, open, and re-freeze it automatically.",
                    "4. Add the 'Freeze now' Quick Settings tile, or enable Screen-off Auto-freeze in Auto & Tile."
                ),
                targetRoute = "tool/shizuku_freezer"
            ),
            TutorialEntry(
                id = "firewall",
                title = "App Firewall",
                badge = "PRO",
                summary = "Block background network traffic per app via system netpolicy without occupying the VPN slot.",
                steps = listOf(
                    "1. Open App Firewall and toggle background network restriction per app.",
                    "2. Every change is logged and verified via 'cmd netpolicy list restrict-background-blacklist'.",
                    "3. Tap 'Undo rules' to revert changes anytime."
                ),
                targetRoute = "tool/shizuku_firewall"
            ),
            TutorialEntry(
                id = "component_blocker",
                title = "Component Blocker",
                badge = "PRO",
                summary = "Turn off boot receivers, background services, or ad/tracker components per app.",
                steps = listOf(
                    "1. Open Component Blocker and choose a non-protected app.",
                    "2. Review the danger level (Low risk for ads/trackers, High risk for activities/providers).",
                    "3. Use 'Stop auto-start' or 'Block ads & trackers', or toggle items one by one. Every change saves an undo snapshot and verifies the result.",
                    "4. Use 'Restore all for this app' anytime if the app behaves unexpectedly."
                ),
                targetRoute = "tool/shizuku_component_blocker"
            ),
            TutorialEntry(
                id = "advanced_installer",
                title = "Advanced Installer",
                badge = "PRO",
                summary = "Install single APKs, split bundles (.apks/.xapk/.apkm), or cached DroidHub catalog builds in batches.",
                steps = listOf(
                    "1. Pick one or multiple APKs / split bundles from storage or queue cached DroidHub APKs.",
                    "2. Choose options: Grant all permissions (-g), Keep data (-r), Allow downgrade (-d), Bypass low target SDK on Android 14+, or Skip install scan (Pro).",
                    "3. Tap Install and review the per-item command log."
                ),
                targetRoute = "tool/shizuku_advanced_installer"
            ),
            TutorialEntry(
                id = "doze_standby",
                title = "Doze & Standby Manager",
                badge = "PRO",
                summary = "Limit background drain with Standby Buckets, deep-sleep whitelist, and Automation presets.",
                steps = listOf(
                    "1. Select apps or tap Aggressive / Balanced / Relaxed presets (essential Phone, Messages, Settings, Keyboard & Launcher apps remain protected).",
                    "2. Use 'Force deep sleep test' to verify idle behavior and tap Undo when finished.",
                    "3. Optionally enable the 6-hour schedule or trigger Doze presets inside Automation rules."
                ),
                targetRoute = "tool/shizuku_doze_standby"
            ),
            TutorialEntry(
                id = "wakeup_inspector",
                title = "Wakeup Inspector",
                badge = "PRO",
                summary = "Spot apps waking up the CPU while your screen is off.",
                steps = listOf(
                    "1. Open Wakeup Inspector to inspect recent dumpsys alarm and wakelock holders.",
                    "2. Switch between 'Last report' and 'Weekly report' to compare long-term drainers.",
                    "3. Tap Restrict BG, Set Rare, or Force Stop right on high-impact apps."
                ),
                targetRoute = "tool/shizuku_wakeup_inspector"
            ),
            TutorialEntry(
                id = "job_manager",
                title = "Background Job Manager",
                badge = "PRO",
                summary = "View, trigger, or cancel scheduled JobScheduler tasks.",
                steps = listOf(
                    "1. Search scheduled jobs by app name or service class.",
                    "2. Jobs marked 'may reschedule' (periodic/persisted/WorkManager) may restart unless you tap Restrict.",
                    "3. Tap 'Cancel job' or 'Run now' and verify the live result."
                ),
                targetRoute = "tool/shizuku_job_manager"
            ),
            TutorialEntry(
                id = "auto_charge",
                title = "Auto Charge Turn-off & Alert Mode",
                badge = "PRO",
                summary = "Hardware-verified charging stop at your chosen battery percentage.",
                steps = listOf(
                    "1. Plug in your charger and tap 'Stop Charging Now' to test for 10 seconds.",
                    "2. DroidHub checks actual battery status and charging mA current after 10 seconds.",
                    "3. If your phone kernel blocks hardware charge stop, DroidHub restores the node, switches the toggle off, and enables Alert Mode automatically."
                ),
                targetRoute = "tool/shizuku_pro_tools"
            )
        )
    }

    val filtered = remember(entries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) entries else entries.filter {
            it.title.lowercase().contains(q) || it.summary.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tutorials_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { DsSectionHeader("Guides & Pro Tutorials") }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search tutorials") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        items(filtered, key = { it.id }) { entry ->
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.title, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        entry.badge?.let { SubtleStatusChip(it) }
                    }
                    Text(entry.summary, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    entry.steps.forEach { step ->
                        Text(step, style = DsType.bodySmall)
                    }
                    if (entry.id == "play_protect") {
                        Button(onClick = { showPlayProtectSheet = true }) {
                            Text("Open Play Protect help sheet")
                        }
                    } else if (entry.targetRoute != null) {
                        Button(onClick = { onOpenToolRoute(entry.targetRoute) }) {
                            Text("Open tool")
                        }
                    }
                }
            }
        }
    }

    if (showPlayProtectSheet) {
        PlayProtectBlockedSheet(onDismiss = { showPlayProtectSheet = false })
    }
}
