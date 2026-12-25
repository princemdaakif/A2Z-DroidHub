package com.example.feature.root

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.feature.dashboard.ObsidianPalette
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class CpuClusterInfo(
    val id: String,
    val relatedCpus: String,
    val curKhz: Long,
    val minKhz: Long,
    val maxKhz: Long,
    val hwMinKhz: Long,
    val hwMaxKhz: Long,
    val currentGovernor: String,
    val availableGovernors: List<String>,
    val availableFreqsKhz: List<Long>,
    val sysfsDir: String
)

private data class ThermalZoneReading(
    val name: String,
    val tempC: Float
)

@Composable
fun RootCpuThermalScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()

    var isCheckingRoot by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var clusters by remember { mutableStateOf<List<CpuClusterInfo>>(emptyList()) }
    var gpuClockMhz by remember { mutableStateOf<String?>(null) }
    var gpuGovernor by remember { mutableStateOf<String?>(null) }
    var thermals by remember { mutableStateOf<List<ThermalZoneReading>>(emptyList()) }
    var pendingProfile by remember { mutableStateOf<String?>(null) }

    fun loadCpuThermal() {
        scope.launch {
            isLoading = true
            if (!rootEnv.isGranted) RootManager.refreshRootStatus(context)
            val script = """
                for p in /sys/devices/system/cpu/cpufreq/policy*; do
                  [ -d "${'$'}p" ] || continue
                  echo "===CLUSTER===${'$'}p"
                  echo "REL=${'$'}(cat "${'$'}p/related_cpus" 2>/dev/null || basename "${'$'}p")"
                  echo "CUR=${'$'}(cat "${'$'}p/scaling_cur_freq" 2>/dev/null || echo 0)"
                  echo "MIN=${'$'}(cat "${'$'}p/scaling_min_freq" 2>/dev/null || echo 0)"
                  echo "MAX=${'$'}(cat "${'$'}p/scaling_max_freq" 2>/dev/null || echo 0)"
                  echo "HMIN=${'$'}(cat "${'$'}p/cpuinfo_min_freq" 2>/dev/null || echo 0)"
                  echo "HMAX=${'$'}(cat "${'$'}p/cpuinfo_max_freq" 2>/dev/null || echo 0)"
                  echo "GOV=${'$'}(cat "${'$'}p/scaling_governor" 2>/dev/null || echo unknown)"
                  echo "GOVS=${'$'}(cat "${'$'}p/scaling_available_governors" 2>/dev/null || true)"
                  echo "FREQS=${'$'}(cat "${'$'}p/scaling_available_frequencies" 2>/dev/null || true)"
                done
                if [ -r /sys/class/kgsl/kgsl-3d0/gpuclk ]; then
                  echo "GPU_CLK=${'$'}(cat /sys/class/kgsl/kgsl-3d0/gpuclk 2>/dev/null || true)"
                  echo "GPU_GOV=${'$'}(cat /sys/class/kgsl/kgsl-3d0/devfreq/governor 2>/dev/null || true)"
                fi
                for tz in /sys/class/thermal/thermal_zone*; do
                  [ -d "${'$'}tz" ] || continue
                  t=${'$'}(cat "${'$'}tz/type" 2>/dev/null || true)
                  v=${'$'}(cat "${'$'}tz/temp" 2>/dev/null || true)
                  [ -n "${'$'}t" ] && [ -n "${'$'}v" ] && echo "TZ=${'$'}t|${'$'}v"
                done
            """.trimIndent()
            val out = if (RootManager.envState.value.isGranted) {
                RootManager.execRoot(script).stdout
            } else {
                ""
            }

            val parsedClusters = mutableListOf<CpuClusterInfo>()
            val parsedThermals = mutableListOf<ThermalZoneReading>()
            var gClk: String? = null
            var gGov: String? = null

            var curDir = ""
            var rel = ""
            var curK = 0L; var minK = 0L; var maxK = 0L; var hMin = 0L; var hMax = 0L
            var gov = ""; var govs = emptyList<String>(); var freqs = emptyList<Long>()

            fun flushCluster() {
                if (curDir.isNotBlank()) {
                    parsedClusters += CpuClusterInfo(
                        id = curDir.substringAfterLast('/'),
                        relatedCpus = rel.ifBlank { curDir.substringAfterLast('/') },
                        curKhz = curK, minKhz = minK, maxKhz = maxK, hwMinKhz = hMin, hwMaxKhz = hMax,
                        currentGovernor = gov.ifBlank { "unknown" },
                        availableGovernors = govs,
                        availableFreqsKhz = freqs,
                        sysfsDir = curDir
                    )
                }
            }

            out.lineSequence().forEach { line ->
                when {
                    line.startsWith("===CLUSTER===") -> {
                        flushCluster()
                        curDir = line.removePrefix("===CLUSTER===").trim()
                        rel = ""; curK = 0; minK = 0; maxK = 0; hMin = 0; hMax = 0
                        gov = ""; govs = emptyList(); freqs = emptyList()
                    }
                    line.startsWith("REL=") -> rel = line.removePrefix("REL=").trim()
                    line.startsWith("CUR=") -> curK = line.removePrefix("CUR=").trim().toLongOrNull() ?: 0L
                    line.startsWith("MIN=") -> minK = line.removePrefix("MIN=").trim().toLongOrNull() ?: 0L
                    line.startsWith("MAX=") -> maxK = line.removePrefix("MAX=").trim().toLongOrNull() ?: 0L
                    line.startsWith("HMIN=") -> hMin = line.removePrefix("HMIN=").trim().toLongOrNull() ?: 0L
                    line.startsWith("HMAX=") -> hMax = line.removePrefix("HMAX=").trim().toLongOrNull() ?: 0L
                    line.startsWith("GOV=") -> gov = line.removePrefix("GOV=").trim()
                    line.startsWith("GOVS=") -> govs = line.removePrefix("GOVS=").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                    line.startsWith("FREQS=") -> freqs = line.removePrefix("FREQS=").trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.sorted()
                    line.startsWith("GPU_CLK=") -> {
                        val hz = line.removePrefix("GPU_CLK=").trim().toLongOrNull()
                        if (hz != null && hz > 0) gClk = "${hz / 1_000_000L} MHz"
                    }
                    line.startsWith("GPU_GOV=") -> gGov = line.removePrefix("GPU_GOV=").trim().takeIf { it.isNotBlank() }
                    line.startsWith("TZ=") -> {
                        val parts = line.removePrefix("TZ=").split("|")
                        val rawVal = parts.getOrNull(1)?.trim()?.toFloatOrNull()
                        if (parts.size >= 2 && rawVal != null) {
                            val tempC = if (rawVal > 200f) rawVal / 1000f else rawVal
                            if (tempC in 5f..125f) {
                                parsedThermals += ThermalZoneReading(parts[0].trim(), tempC)
                            }
                        }
                    }
                }
            }
            flushCluster()
            clusters = parsedClusters
            gpuClockMhz = gClk
            gpuGovernor = gGov
            thermals = parsedThermals.sortedByDescending { it.tempC }.take(12)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { loadCpuThermal() }

    pendingProfile?.let { profile ->
        RootDangerConfirmDialog(
            title = "Apply $profile Profile?",
            message = "Updates CPU cluster governors/bounds in kernel sysfs. Changes persist until device reboot.",
            confirmLabel = "Apply $profile",
            onConfirm = {
                pendingProfile = null
                scope.launch {
                    val cmds = clusters.map { c ->
                        val targetGov = when (profile) {
                            "Performance" -> c.availableGovernors.firstOrNull { it == "performance" }
                                ?: c.availableGovernors.firstOrNull { it == "schedutil" } ?: c.currentGovernor
                            "Powersave" -> c.availableGovernors.firstOrNull { it == "powersave" }
                                ?: c.availableGovernors.firstOrNull { it == "schedutil" } ?: c.currentGovernor
                            else -> c.availableGovernors.firstOrNull { it == "schedutil" || it == "interactive" }
                                ?: c.currentGovernor
                        }
                        val targetMin = c.hwMinKhz.takeIf { it > 0 } ?: c.minKhz
                        val targetMax = when (profile) {
                            "Powersave" -> c.availableFreqsKhz.getOrNull((c.availableFreqsKhz.size * 2) / 3)
                                ?: c.hwMaxKhz.takeIf { it > 0 } ?: c.maxKhz
                            else -> c.hwMaxKhz.takeIf { it > 0 } ?: c.maxKhz
                        }
                        "echo '$targetGov' > '${c.sysfsDir}/scaling_governor' 2>/dev/null || true; " +
                            "echo '$targetMin' > '${c.sysfsDir}/scaling_min_freq' 2>/dev/null || true; " +
                            "echo '$targetMax' > '${c.sysfsDir}/scaling_max_freq' 2>/dev/null || true"
                    }
                    val res = RootManager.execRootScript(cmds)
                    if (res.isSuccess) {
                        onNotify("$profile profile applied (until reboot)")
                        loadCpuThermal()
                    } else {
                        onNotify("Failed to apply profile")
                    }
                }
            },
            onDismiss = { pendingProfile = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RootAccessGuardBanner(
            rootEnv = rootEnv,
            isChecking = isCheckingRoot,
            onRecheckRoot = {
                scope.launch {
                    isCheckingRoot = true
                    RootManager.refreshRootStatus(context, forceNewShell = true)
                    isCheckingRoot = false
                    loadCpuThermal()
                }
            },
            onOpenManager = { RootManager.openRootManagerOrLsposed(context) }
        )

        RootSectionCard(
            title = "Quick Kernel Profiles",
            subtitle = "Changes apply dynamically in sysfs until reboot",
            accent = ObsidianPalette.CatRootWarm
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Performance" to ObsidianPalette.CatRoot, "Balanced" to ObsidianPalette.CatTransfer, "Powersave" to ObsidianPalette.CatBattery).forEach { (label, color) ->
                    FilledTonalButton(
                        onClick = {
                            if (!rootEnv.isGranted) onNotify("Grant root access first")
                            else if (clusters.isEmpty()) onNotify("No cpufreq policy nodes found")
                            else pendingProfile = label
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = color.copy(alpha = 0.16f),
                            contentColor = color
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).testTag("root_cpu_profile_$label")
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                    }
                }
                IconButton(onClick = { loadCpuThermal() }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh sensors", tint = ObsidianPalette.TextPrimary)
                }
            }
        }

        if (isLoading) {
            Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = ObsidianPalette.CatRoot)
            }
        }

        clusters.forEach { cluster ->
            var govExpanded by remember { mutableStateOf(false) }
            RootSectionCard(
                title = "CPU Cluster (${cluster.id}) • Cores ${cluster.relatedCpus}",
                subtitle = "Current: ${cluster.curKhz / 1000} MHz (Min ${cluster.minKhz / 1000} / Max ${cluster.maxKhz / 1000} MHz)",
                accent = ObsidianPalette.CatTransfer
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Governor: ${cluster.currentGovernor}", style = MaterialTheme.typography.bodyMedium, color = ObsidianPalette.TextPrimary)
                    if (cluster.availableGovernors.isNotEmpty()) {
                        androidx.compose.foundation.layout.Box {
                            OutlinedButton(
                                onClick = { govExpanded = true },
                                border = BorderStroke(1.dp, ObsidianPalette.BorderStrong)
                            ) {
                                Text("Change", color = ObsidianPalette.CatTransfer)
                            }
                            DropdownMenu(expanded = govExpanded, onDismissRequest = { govExpanded = false }) {
                                cluster.availableGovernors.forEach { g ->
                                    DropdownMenuItem(
                                        text = { Text(g) },
                                        onClick = {
                                            govExpanded = false
                                            scope.launch {
                                                val res = RootManager.execRoot("echo '$g' > '${cluster.sysfsDir}/scaling_governor'")
                                                if (res.isSuccess) {
                                                    onNotify("${cluster.id} governor -> $g")
                                                    loadCpuThermal()
                                                } else {
                                                    onNotify(res.combinedOutput.ifBlank { "Governor change rejected by kernel" })
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (gpuClockMhz != null || gpuGovernor != null) {
            RootSectionCard(
                title = "GPU Status",
                accent = ObsidianPalette.CatPro
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    gpuClockMhz?.let { RootMiniBadge("Clock: $it", ObsidianPalette.CatPro) }
                    gpuGovernor?.let { RootMiniBadge("Governor: $it", ObsidianPalette.CatTransfer) }
                }
            }
        }

        if (thermals.isNotEmpty()) {
            RootSectionCard(
                title = "Top Thermal Zones",
                accent = ObsidianPalette.CatStorage
            ) {
                thermals.forEach { tz ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Thermostat, contentDescription = null, tint = ObsidianPalette.CatStorage, modifier = Modifier.size(16.dp))
                            Text(tz.name, style = MaterialTheme.typography.bodySmall, color = ObsidianPalette.TextSecondary)
                        }
                        Text(
                            text = String.format(Locale.US, "%.1f °C", tz.tempC),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (tz.tempC >= 55f) ObsidianPalette.CatRoot else ObsidianPalette.TextPrimary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

private data class SavedWifiEntry(
    val ssid: String,
    val password: String,
    val securityType: String,
    val hidden: Boolean = false
)

@Composable
fun RootWifiPasswordsScreen(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()

    var isCheckingRoot by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var networks by remember { mutableStateOf<List<SavedWifiEntry>>(emptyList()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val revealedMap = remember { mutableStateMapOf<String, Boolean>() }
    var qrNetwork by remember { mutableStateOf<SavedWifiEntry?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    fun loadWifiConfigs() {
        scope.launch {
            isLoading = true
            if (!rootEnv.isGranted) RootManager.refreshRootStatus(context)
            if (!RootManager.envState.value.isGranted) {
                networks = emptyList()
                isLoading = false
                return@launch
            }
            val cmd = """
                if [ -f /data/misc/apexdata/com.android.wifi/WifiConfigStore.xml ]; then
                  cat /data/misc/apexdata/com.android.wifi/WifiConfigStore.xml
                elif [ -f /data/misc/wifi/WifiConfigStore.xml ]; then
                  cat /data/misc/wifi/WifiConfigStore.xml
                elif [ -f /data/misc/wifi/wpa_supplicant.conf ]; then
                  cat /data/misc/wifi/wpa_supplicant.conf
                fi
            """.trimIndent()
            val res = RootManager.execRoot(cmd)
            networks = parseSavedWifiConfig(res.stdout)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { loadWifiConfigs() }

    LaunchedEffect(qrNetwork) {
        val net = qrNetwork ?: run { qrBitmap = null; return@LaunchedEffect }
        qrBitmap = withContext(Dispatchers.Default) {
            runCatching {
                val t = when {
                    net.securityType.contains("WEP", true) -> "WEP"
                    net.password.isBlank() || net.securityType.equals("Open", true) -> "nopass"
                    else -> "WPA"
                }
                val payload = "WIFI:T:$t;S:${net.ssid};P:${net.password};H:${net.hidden};;"
                val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 512, 512)
                Bitmap.createBitmap(512, 512, Bitmap.Config.RGB_565).apply {
                    for (x in 0 until 512) {
                        for (y in 0 until 512) {
                            setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
                        }
                    }
                }
            }.getOrNull()
        }
    }

    qrNetwork?.let { net ->
        AlertDialog(
            onDismissRequest = { qrNetwork = null },
            containerColor = ObsidianPalette.Surface,
            titleContentColor = ObsidianPalette.TextPrimary,
            title = { Text("Share Wi-Fi: ${net.ssid}", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    qrBitmap?.let { bmp ->
                        Surface(shape = RoundedCornerShape(12.dp), color = Color.White) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Wi-Fi QR code for ${net.ssid}",
                                modifier = Modifier.size(210.dp).padding(10.dp)
                            )
                        }
                    }
                    Text(
                        text = "Security: ${net.securityType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianPalette.TextSecondary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { qrNetwork = null }) {
                    Text("Close", color = ObsidianPalette.CatRoot)
                }
            }
        )
    }

    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQuery = q
        }
    }

    val filtered = remember(networks, debouncedQuery) {
        val q = debouncedQuery
        if (q.isBlank()) networks else networks.filter { it.ssid.lowercase().contains(q) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RootAccessGuardBanner(
            rootEnv = rootEnv,
            isChecking = isCheckingRoot,
            onRecheckRoot = {
                scope.launch {
                    isCheckingRoot = true
                    RootManager.refreshRootStatus(context, forceNewShell = true)
                    isCheckingRoot = false
                    loadWifiConfigs()
                }
            },
            onOpenManager = { RootManager.openRootManagerOrLsposed(context) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search ${networks.size} saved Wi-Fi SSIDs...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ObsidianPalette.CatRoot,
                    unfocusedBorderColor = ObsidianPalette.BorderStrong,
                    focusedContainerColor = ObsidianPalette.Surface,
                    unfocusedContainerColor = ObsidianPalette.Surface
                ),
                modifier = Modifier.weight(1f).testTag("root_wifi_search")
            )
            IconButton(onClick = { loadWifiConfigs() }, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh saved Wi-Fi", tint = ObsidianPalette.TextPrimary)
            }
        }

        when {
            isLoading -> Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = ObsidianPalette.CatRoot)
            }
            filtered.isEmpty() -> CleanEmptyState(
                icon = Icons.Rounded.Wifi,
                title = if (rootEnv.isGranted) "No Saved Wi-Fi Passwords Found" else "Root Required",
                subtitle = if (rootEnv.isGranted) {
                    "Could not find WifiConfigStore.xml entries on this device."
                } else {
                    "Grant superuser access to read saved Wi-Fi passwords."
                },
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp)
            )
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { "${it.ssid}_${it.securityType}" }) { net ->
                    val revealed = revealedMap[net.ssid] == true
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.Border)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(net.ssid, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = ObsidianPalette.TextPrimary)
                                    RootMiniBadge(net.securityType, ObsidianPalette.CatTransfer)
                                }
                                Text(
                                    text = when {
                                        net.password.isBlank() -> "(Open / No password)"
                                        revealed -> net.password
                                        else -> "••••••••••••"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = if (revealed) ObsidianPalette.CatBattery else ObsidianPalette.TextSecondary
                                )
                            }
                            if (net.password.isNotBlank()) {
                                IconButton(
                                    onClick = { revealedMap[net.ssid] = !revealed },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (revealed) "Hide password" else "Reveal password",
                                        tint = ObsidianPalette.TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        copyRootTextToClipboard(context, "${net.ssid} password", net.password)
                                        onNotify("Copied password for ${net.ssid}")
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy password", tint = ObsidianPalette.TextSecondary)
                                }
                            }
                            IconButton(
                                onClick = { qrNetwork = net },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = "Share Wi-Fi QR", tint = ObsidianPalette.CatRoot)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseSavedWifiConfig(raw: String): List<SavedWifiEntry> {
    if (raw.isBlank()) return emptyList()
    val results = linkedMapOf<String, SavedWifiEntry>()

    // Xml format (<Network> ... <WifiConfiguration> ... </WifiConfiguration> ... </Network>)
    val networkBlockRegex = Regex("<WifiConfiguration>(.*?)</WifiConfiguration>", setOf(RegexOption.DOT_MATCHES_ALL))
    val ssidRegex = Regex("""<string name="SSID">&quot;(.*?)&quot;</string>|<string name="SSID">"(.*?)"</string>""")
    val pskRegex = Regex("""<string name="PreSharedKey">&quot;(.*?)&quot;</string>|<string name="PreSharedKey">"(.*?)"</string>""")
    val hiddenRegex = Regex("""<boolean name="HiddenSSID" value="(true|false)"\s*/>""")
    val wepRegex = Regex("""<string-array name="WEPKeys"[^>]*>(.*?)</string-array>""", setOf(RegexOption.DOT_MATCHES_ALL))
    val saeIndicator = Regex("SAE|WPA3", RegexOption.IGNORE_CASE)

    for (m in networkBlockRegex.findAll(raw)) {
        val block = m.groupValues[1]
        val ssidMatch = ssidRegex.find(block)
        val ssid = (ssidMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: ssidMatch?.groupValues?.getOrNull(2)).orEmpty().trim()
        if (ssid.isBlank()) continue

        val pskMatch = pskRegex.find(block)
        val psk = (pskMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: pskMatch?.groupValues?.getOrNull(2)).orEmpty()

        val wep = wepRegex.find(block)?.groupValues?.getOrNull(1)
            ?.let { Regex("""<item>(.*?)</item>""").find(it)?.groupValues?.getOrNull(1) }
            .orEmpty()
            .removeSurrounding("\"")
            .removeSurrounding("&quot;")

        val password = psk.ifBlank { wep }
        val hidden = hiddenRegex.find(block)?.groupValues?.getOrNull(1) == "true"
        val secType = when {
            wep.isNotBlank() -> "WEP"
            saeIndicator.containsMatchIn(block) && password.isNotBlank() -> "WPA3 / SAE"
            password.isNotBlank() -> "WPA / WPA2"
            else -> "Open"
        }
        results[ssid] = SavedWifiEntry(ssid = ssid, password = password, securityType = secType, hidden = hidden)
    }

    if (results.isEmpty() && raw.contains("network={")) {
        val confRegex = Regex("""network=\{([^}]*)\}""", setOf(RegexOption.DOT_MATCHES_ALL))
        for (m in confRegex.findAll(raw)) {
            val block = m.groupValues[1]
            val ssid = Regex("""ssid="([^"]+)"""").find(block)?.groupValues?.getOrNull(1).orEmpty()
            val psk = Regex("""psk="([^"]+)"""").find(block)?.groupValues?.getOrNull(1).orEmpty()
            if (ssid.isNotBlank()) {
                results[ssid] = SavedWifiEntry(ssid, psk, if (psk.isBlank()) "Open" else "WPA / WPA2")
            }
        }
    }

    return results.values.sortedBy { it.ssid.lowercase() }
}
