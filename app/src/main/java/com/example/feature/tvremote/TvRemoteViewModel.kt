package com.example.feature.tvremote

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.tvremote.adb.WifiAdbClient
import com.example.feature.tvremote.companion.LocalApkChoice
import com.example.feature.tvremote.companion.TvDebloatCatalog
import com.example.feature.tvremote.companion.TvInstalledPackage
import com.example.feature.tvremote.companion.TvMediaCastServer
import com.example.feature.tvremote.companion.TvPackageFilter
import com.example.feature.tvremote.companion.TvPlatformType
import com.example.feature.tvremote.companion.TvToolsSubTab
import com.example.feature.tvremote.ir.IrCodeLibrary
import com.example.feature.tvremote.ir.IrRemoteEngine
import com.example.feature.tvremote.wifi.TvDiscoveryEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject

@HiltViewModel
class TvRemoteViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val irEngine: IrRemoteEngine,
    private val discoveryEngine: TvDiscoveryEngine,
    private val coordinator: TvRemoteCoordinator,
    private val vault: TvRemoteVault,
    private val wifiAdbClient: WifiAdbClient,
    private val castServer: TvMediaCastServer
) : ViewModel() {

    private val _uiState = MutableStateFlow(TvRemoteUiState())
    val uiState: StateFlow<TvRemoteUiState> = _uiState.asStateFlow()

    private var irCycleJob: Job? = null

    init {
        refreshHardwareStatus()
        observeSavedProfiles()
        refreshLocalApkChoices()
    }

    private fun observeSavedProfiles() {
        viewModelScope.launch {
            val savedId = vault.loadActiveProfileId()
            val initialList = runCatching { vault.profilesFlow.first() }.getOrDefault(emptyList())
            val initialActive = initialList.firstOrNull { it.id == savedId } ?: initialList.firstOrNull()
            _uiState.update { state ->
                state.copy(
                    savedProfiles = initialList,
                    activeProfile = initialActive,
                    capabilities = coordinator.capabilitiesFor(initialActive),
                    activeTab = if (initialActive != null) TvRemoteTab.REMOTE else TvRemoteTab.SCAN
                )
            }
            if (initialActive != null) {
                connectProfileInternal(initialActive, switchToRemote = false)
            } else if (discoveryEngine.isWifiConnected()) {
                scanAll()
            }
            vault.profilesFlow.collect { list ->
                _uiState.update { st ->
                    val current = st.activeProfile?.let { cur -> list.firstOrNull { it.id == cur.id } }
                    st.copy(
                        savedProfiles = list,
                        activeProfile = current ?: st.activeProfile
                    )
                }
            }
        }
    }

    fun refreshHardwareStatus() {
        val ir = irEngine.inspectHardware()
        val wifiOk = discoveryEngine.isWifiConnected()
        _uiState.update {
            it.copy(
                irHardware = ir,
                isWifiConnected = wifiOk,
                isBluetoothAvailable = false,
                isBluetoothPermissionMissing = false
            )
        }
    }

    fun selectTab(tab: TvRemoteTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == TvRemoteTab.SCAN && _uiState.value.discoveredDevices.isEmpty() && !_uiState.value.isScanning) {
            scanAll()
        }
        if (tab == TvRemoteTab.TOOLS) {
            refreshLocalApkChoices()
            if (wifiAdbClient.isConnected && _uiState.value.tvPackages.isEmpty() && !_uiState.value.isLoadingTvPackages) {
                refreshTvPackages()
            }
        }
    }

    fun scanAll() {
        refreshHardwareStatus()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanning = true,
                    statusMessage = "Looking for more TVs on your Wi-Fi..."
                )
            }
            val found = mutableListOf<TvDeviceCandidate>()

            // Wi-Fi Discovery (mDNS/NSD incl. ADB Wireless Debugging + SSDP + TCP Probes — no Bluetooth needed)
            val wifiTvs = runCatching { discoveryEngine.scanWifiNetwork() }.getOrDefault(emptyList())
            found.addAll(wifiTvs)

            // Optional Built-in IR Blaster profile if present
            val hw = irEngine.inspectHardware()
            if (hw.hasBuiltInIr) {
                val brand = _uiState.value.selectedIrBrand
                found.add(
                    TvDeviceCandidate(
                        id = "ir_${brand.name}_0",
                        name = "${brand.displayName} (Built-in IR)",
                        brand = brand,
                        transport = TvTransport.IR,
                        protocol = brand.irProtocol,
                        codeSetIndex = 0,
                        modelHint = IrCodeLibrary.codeSetsFor(brand).firstOrNull()?.name.orEmpty(),
                        isVerifiedInteractive = true,
                        note = "Point top of phone at TV."
                    )
                )
            }

            val sorted = found.sortedWith(
                compareByDescending<TvDeviceCandidate> { it.protocol == TvProtocol.WIFI_ADB || it.protocol == TvProtocol.WIFI_FIRE_TV }
                    .thenBy { it.transport.priority }
                    .thenByDescending { it.isVerifiedInteractive }
                    .thenBy { it.name }
            )

            val msg = when {
                sorted.isNotEmpty() -> "Found ${sorted.size} TV${if (sorted.size == 1) "" else "s"} on Wi-Fi."
                !_uiState.value.isWifiConnected -> "Connect your phone to the same Wi-Fi network as your TV."
                else -> "Keep your phone and TV on the same Wi-Fi."
            }

            _uiState.update {
                it.copy(
                    isScanning = false,
                    discoveredDevices = sorted,
                    statusMessage = msg
                )
            }
        }
    }

    // =========================================================================
    // Guided "Add your TV" Onboarding Actions
    // =========================================================================

    fun selectPlatformType(platform: TvPlatformType) {
        _uiState.update { it.copy(selectedTvPlatform = platform) }
    }

    fun toggleStep1DevUnlocked() {
        _uiState.update { st ->
            val next = !st.step1DevUnlocked
            st.copy(
                step1DevUnlocked = next,
                expandedGuideStep = if (next && !st.step2DebuggingOn) 2 else 0
            )
        }
    }

    fun toggleStep2DebuggingOn() {
        _uiState.update { st ->
            val next = !st.step2DebuggingOn
            st.copy(
                step2DebuggingOn = next,
                expandedGuideStep = if (next) 0 else 2
            )
        }
        if (_uiState.value.step2DebuggingOn && !_uiState.value.isScanning) {
            scanAll()
        }
    }

    fun toggleGuideStepExpand(step: Int) {
        _uiState.update {
            it.copy(expandedGuideStep = if (it.expandedGuideStep == step) 0 else step)
        }
    }

    fun setShowAddByIpDialog(show: Boolean) {
        _uiState.update { it.copy(showAddByIpDialog = show) }
    }

    fun setShowCantFindHelpDialog(show: Boolean) {
        _uiState.update { it.copy(showCantFindHelpDialog = show) }
    }

    fun openAdbPairDialog(host: String = "", pairingPort: Int = 0) {
        _uiState.update {
            it.copy(
                showAdbPairDialog = true,
                adbPairHost = host.ifBlank { it.activeProfile?.hostIp ?: it.manualIpInput.substringBefore(":") },
                adbPairPortInput = if (pairingPort > 0) pairingPort.toString() else it.adbPairPortInput,
                adbPairCodeInput = ""
            )
        }
    }

    fun dismissAdbPairDialog() {
        _uiState.update { it.copy(showAdbPairDialog = false) }
    }

    fun updateAdbPairHost(host: String) {
        _uiState.update { it.copy(adbPairHost = host.trim()) }
    }

    fun updateAdbPairPort(port: String) {
        _uiState.update { it.copy(adbPairPortInput = port.filter { c -> c.isDigit() }.take(5)) }
    }

    fun updateAdbPairCode(code: String) {
        _uiState.update { it.copy(adbPairCodeInput = code.filter { c -> c.isDigit() }.take(6)) }
    }

    fun submitAdbPairingCode() {
        val host = _uiState.value.adbPairHost.trim()
        val port = _uiState.value.adbPairPortInput.toIntOrNull() ?: 0
        val code = _uiState.value.adbPairCodeInput.trim()
        if (!TvDiscoveryEngine.isPrivateLanIp(host)) {
            _uiState.update { it.copy(lastCommandFeedback = "Enter a valid TV Wi-Fi IP address.", lastCommandOk = false) }
            return
        }
        if (port !in 1..65535) {
            _uiState.update { it.copy(lastCommandFeedback = "Enter the 5-digit pairing port shown on TV.", lastCommandOk = false) }
            return
        }
        if (code.length != 6) {
            _uiState.update { it.copy(lastCommandFeedback = "Enter the 6-digit pairing code shown on TV.", lastCommandOk = false) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isAdbPairing = true, lastCommandFeedback = "Pairing with $host:$port...") }
            val net = discoveryEngine.getActiveWifiNetwork()
            val pairRes = wifiAdbClient.pairWithCode(host, port, code, net)
            if (pairRes.success) {
                _uiState.update {
                    it.copy(
                        isAdbPairing = false,
                        showAdbPairDialog = false,
                        step1DevUnlocked = true,
                        step2DebuggingOn = true,
                        lastCommandFeedback = pairRes.message,
                        lastCommandOk = true
                    )
                }
                // Re-scan to pick up _adb-tls-connect._tcp port and connect immediately
                val probed = runCatching { discoveryEngine.scanWifiNetwork(timeoutMs = 2200L) }.getOrDefault(emptyList())
                val match = probed.firstOrNull { it.hostIp == host && (it.protocol == TvProtocol.WIFI_ADB || it.protocol == TvProtocol.WIFI_FIRE_TV) }
                if (match != null) {
                    connectCandidateDirectly(match)
                } else {
                    scanAll()
                }
            } else {
                _uiState.update {
                    it.copy(
                        isAdbPairing = false,
                        lastCommandFeedback = pairRes.message,
                        lastCommandOk = false
                    )
                }
            }
        }
    }

    /**
     * Direct 1-tap Connect from the "Add your TV" list card (no extra intermediate screens for Wi-Fi ADB).
     */
    fun connectCandidateDirectly(candidate: TvDeviceCandidate) {
        if (candidate.protocol == TvProtocol.WIFI_ADB || candidate.protocol == TvProtocol.WIFI_FIRE_TV) {
            val profile = candidateToProfile(candidate)
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        activeProfile = profile,
                        capabilities = coordinator.capabilitiesFor(profile),
                        adbConnecting = true,
                        connectionState = TvConnectionState.CONNECTING,
                        lastCommandFeedback = "Connecting to ${candidate.name}...",
                        lastCommandOk = true
                    )
                }
                val wifiNet = discoveryEngine.getActiveWifiNetwork()
                val targetPort = if (profile.useAdbTls && profile.adbTlsPort > 0) profile.adbTlsPort else profile.adbPort
                val adbRes = wifiAdbClient.connect(
                    host = profile.hostIp,
                    port = targetPort,
                    useTls = profile.useAdbTls && profile.adbTlsPort > 0,
                    wifiNetwork = wifiNet
                )
                if (adbRes.success) {
                    val saved = profile.copy(lastConnectedMs = System.currentTimeMillis(), hasPairingToken = true)
                    vault.upsertProfile(saved)
                    connectProfileInternal(saved, switchToRemote = true)
                    _uiState.update {
                        it.copy(
                            adbConnecting = false,
                            isAdbConnected = true,
                            adbAwaitingTvApproval = false,
                            adbTargetLabel = candidate.name,
                            step1DevUnlocked = true,
                            step2DebuggingOn = true,
                            activeTab = TvRemoteTab.REMOTE,
                            lastCommandFeedback = adbRes.message,
                            lastCommandOk = true
                        )
                    }
                    refreshTvPackages()
                } else if (adbRes.needsTlsPairing) {
                    _uiState.update {
                        it.copy(
                            adbConnecting = false,
                            isAdbConnected = false,
                            connectionState = TvConnectionState.PAIRING,
                            showAdbPairDialog = true,
                            adbPairHost = candidate.hostIp,
                            adbPairPortInput = if (candidate.adbPairingPort > 0) candidate.adbPairingPort.toString() else "",
                            lastCommandFeedback = adbRes.message,
                            lastCommandOk = false
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            adbConnecting = false,
                            isAdbConnected = false,
                            adbAwaitingTvApproval = adbRes.awaitingTvPrompt,
                            connectionState = if (adbRes.awaitingTvPrompt) TvConnectionState.PAIRING else TvConnectionState.ERROR,
                            lastCommandFeedback = adbRes.message,
                            lastCommandOk = false
                        )
                    }
                }
            }
        } else {
            selectCandidateAndConnectForTest(candidate)
        }
    }

    fun updateManualIp(ip: String) {
        _uiState.update { it.copy(manualIpInput = ip) }
    }

    fun updateSonyPsk(psk: String) {
        _uiState.update { it.copy(sonyPskInput = psk) }
    }

    fun probeManualIp() {
        val raw = _uiState.value.manualIpInput.trim()
        val ipPart = raw.substringBefore(":").trim()
        if (!TvDiscoveryEngine.isPrivateLanIp(ipPart)) {
            _uiState.update {
                it.copy(
                    lastCommandFeedback = "Enter a valid local Wi-Fi IP (e.g. 192.168.1.37 or 192.168.1.37:5555).",
                    lastCommandOk = false
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, statusMessage = "Checking TV at $raw...") }
            val candidates = discoveryEngine.probeHost(raw)
            if (candidates.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        statusMessage = "No TV port responded at $raw. Make sure Wireless debugging / ADB debugging is enabled on your TV.",
                        lastCommandFeedback = "Could not reach TV at $raw",
                        lastCommandOk = false
                    )
                }
            } else {
                val merged = (candidates + _uiState.value.discoveredDevices)
                    .distinctBy { it.id }
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        showAddByIpDialog = false,
                        discoveredDevices = merged,
                        statusMessage = "Found ${candidates.first().name} on $ipPart.",
                        lastCommandFeedback = "Found ${candidates.first().name} — tap Connect.",
                        lastCommandOk = true
                    )
                }
                val adbCandidate = candidates.firstOrNull {
                    it.protocol == TvProtocol.WIFI_ADB || it.protocol == TvProtocol.WIFI_FIRE_TV
                }
                if (adbCandidate != null) {
                    connectCandidateDirectly(adbCandidate)
                }
            }
        }
    }

    // =========================================================================
    // TV Cleaner / Debloater, Sideload APK & Cast
    // =========================================================================

    fun selectToolsSubTab(subTab: TvToolsSubTab) {
        _uiState.update { it.copy(activeToolsSubTab = subTab) }
        if (subTab == TvToolsSubTab.CLEAN && wifiAdbClient.isConnected && _uiState.value.tvPackages.isEmpty()) {
            refreshTvPackages()
        } else if (subTab == TvToolsSubTab.SIDELOAD) {
            refreshLocalApkChoices()
        }
    }

    fun updateTvPackageSearch(query: String) {
        _uiState.update { it.copy(tvPackageSearch = query) }
    }

    fun selectTvPackageFilter(filter: TvPackageFilter) {
        _uiState.update { it.copy(tvPackageFilter = filter) }
    }

    fun connectAdbForActiveTv() {
        val profile = _uiState.value.activeProfile
        if (profile == null || !TvDiscoveryEngine.isPrivateLanIp(profile.hostIp)) {
            _uiState.update { it.copy(activeTab = TvRemoteTab.SCAN, lastCommandFeedback = "Add your TV over Wi-Fi first.", lastCommandOk = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(adbConnecting = true, lastCommandFeedback = "Connecting Wi-Fi ADB to ${profile.hostIp}...") }
            val net = discoveryEngine.getActiveWifiNetwork()
            val port = if (profile.useAdbTls && profile.adbTlsPort > 0) profile.adbTlsPort else profile.adbPort
            val res = wifiAdbClient.connect(profile.hostIp, port, profile.useAdbTls && profile.adbTlsPort > 0, net)
            _uiState.update {
                it.copy(
                    adbConnecting = false,
                    isAdbConnected = res.success,
                    adbAwaitingTvApproval = res.awaitingTvPrompt,
                    adbTargetLabel = profile.name,
                    lastCommandFeedback = res.message,
                    lastCommandOk = res.success,
                    showAdbPairDialog = res.needsTlsPairing,
                    adbPairHost = profile.hostIp
                )
            }
            if (res.success) {
                refreshTvPackages()
            }
        }
    }

    fun refreshTvPackages() {
        if (!wifiAdbClient.isConnected) {
            _uiState.update { it.copy(isAdbConnected = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTvPackages = true, isAdbConnected = true) }
            val allRes = wifiAdbClient.runShell("pm list packages -f", timeoutMs = 25_000L)
            val disRes = wifiAdbClient.runShell("pm list packages -d", timeoutMs = 15_000L)
            val thirdRes = wifiAdbClient.runShell("pm list packages -3", timeoutMs = 15_000L)

            if (allRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isLoadingTvPackages = false,
                        isAdbConnected = wifiAdbClient.isConnected,
                        lastCommandFeedback = "Failed to read TV apps: ${allRes.exceptionOrNull()?.message}",
                        lastCommandOk = false
                    )
                }
                return@launch
            }

            val parsed = TvDebloatCatalog.parsePmPackagesOutput(
                allWithPathsRaw = allRes.getOrDefault(""),
                disabledRaw = disRes.getOrDefault(""),
                thirdPartyRaw = thirdRes.getOrDefault("")
            )
            _uiState.update {
                it.copy(
                    isLoadingTvPackages = false,
                    tvPackages = parsed,
                    isAdbConnected = true
                )
            }
        }
    }

    fun cleanAllJunkAndAds() {
        if (!wifiAdbClient.isConnected) return
        val targets = _uiState.value.tvPackages.filter { it.isJunkOrAd && it.isSafeToDisable && !it.isDisabled }
        if (targets.isEmpty()) {
            _uiState.update { it.copy(lastCommandFeedback = "No active ads or junk packages found on your TV!", lastCommandOk = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busyPackageName = "__BULK__", lastCommandFeedback = "Cleaning ${targets.size} ad & junk packages...") }
            var disabledCount = 0
            val succeeded = mutableSetOf<String>()
            for (pkg in targets) {
                val res = wifiAdbClient.runShell("pm disable-user --user 0 ${pkg.packageName}", timeoutMs = 8_000L)
                val out = res.getOrNull().orEmpty()
                if (res.isSuccess && (out.contains("disabled", ignoreCase = true) || out.contains("new state", ignoreCase = true) || !out.contains("Exception", ignoreCase = true))) {
                    disabledCount++
                    succeeded.add(pkg.packageName)
                }
            }
            _uiState.update { st ->
                st.copy(
                    busyPackageName = null,
                    tvPackages = st.tvPackages.map { if (it.packageName in succeeded) it.copy(isDisabled = true) else it },
                    lastCommandFeedback = "Cleaned $disabledCount/${targets.size} junk & ad packages on your TV.",
                    lastCommandOk = disabledCount > 0
                )
            }
        }
    }

    fun togglePackageDisabled(pkg: TvInstalledPackage) {
        if (!wifiAdbClient.isConnected || !pkg.isSafeToDisable) return
        viewModelScope.launch {
            _uiState.update { it.copy(busyPackageName = pkg.packageName) }
            val cmd = if (pkg.isDisabled) {
                "pm enable ${pkg.packageName}"
            } else {
                "pm disable-user --user 0 ${pkg.packageName}"
            }
            val res = wifiAdbClient.runShell(cmd, timeoutMs = 10_000L)
            val out = res.getOrNull().orEmpty()
            val ok = res.isSuccess && !out.contains("Exception", ignoreCase = true) && !out.contains("Error", ignoreCase = true)
            _uiState.update { st ->
                st.copy(
                    busyPackageName = null,
                    tvPackages = if (ok) {
                        st.tvPackages.map {
                            if (it.packageName == pkg.packageName) it.copy(isDisabled = !pkg.isDisabled) else it
                        }
                    } else st.tvPackages,
                    lastCommandFeedback = if (ok) {
                        if (pkg.isDisabled) "Enabled ${pkg.label}" else "Disabled ${pkg.label}"
                    } else {
                        out.ifBlank { res.exceptionOrNull()?.message ?: "Action refused by TV" }
                    },
                    lastCommandOk = ok
                )
            }
        }
    }

    fun forceStopPackage(pkg: TvInstalledPackage) {
        if (!wifiAdbClient.isConnected) return
        viewModelScope.launch {
            _uiState.update { it.copy(busyPackageName = pkg.packageName) }
            val res = wifiAdbClient.runShell("am force-stop ${pkg.packageName}", timeoutMs = 8_000L)
            _uiState.update {
                it.copy(
                    busyPackageName = null,
                    lastCommandFeedback = if (res.isSuccess) "Force stopped ${pkg.label}" else "Could not force stop ${pkg.label}",
                    lastCommandOk = res.isSuccess
                )
            }
        }
    }

    fun uninstallUserPackage(pkg: TvInstalledPackage) {
        if (!wifiAdbClient.isConnected || !pkg.isSafeToDisable) return
        viewModelScope.launch {
            _uiState.update { it.copy(busyPackageName = pkg.packageName) }
            val cmd = if (pkg.isSystemApp) {
                "pm uninstall -k --user 0 ${pkg.packageName}"
            } else {
                "pm uninstall ${pkg.packageName}"
            }
            val res = wifiAdbClient.runShell(cmd, timeoutMs = 15_000L)
            val out = res.getOrNull().orEmpty()
            val ok = res.isSuccess && out.contains("Success", ignoreCase = true)
            _uiState.update { st ->
                st.copy(
                    busyPackageName = null,
                    tvPackages = if (ok) st.tvPackages.filterNot { it.packageName == pkg.packageName } else st.tvPackages,
                    lastCommandFeedback = if (ok) "Uninstalled ${pkg.label} from TV" else out.ifBlank { "Uninstall failed" },
                    lastCommandOk = ok
                )
            }
        }
    }

    fun refreshLocalApkChoices() {
        viewModelScope.launch {
            val dirs = listOf(
                File(context.filesDir, "store_downloads"),
                context.getExternalFilesDir(null)
            ).filterNotNull()
            val apks = dirs.flatMap { dir ->
                dir.listFiles()?.filter { it.isFile && it.name.endsWith(".apk", ignoreCase = true) }.orEmpty()
            }.distinctBy { it.absolutePath }
                .sortedByDescending { it.lastModified() }
                .map { LocalApkChoice(it.name, it.absolutePath, it.length()) }
            _uiState.update { it.copy(localApkChoices = apks) }
        }
    }

    fun sideloadApkFromUri(uri: Uri) {
        if (!wifiAdbClient.isConnected) {
            _uiState.update { it.copy(lastCommandFeedback = "Connect to your TV over Wi-Fi ADB first.", lastCommandOk = false) }
            return
        }
        viewModelScope.launch {
            var name = "app.apk"
            var size = -1L
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { c ->
                        if (c.moveToFirst()) {
                            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val si = c.getColumnIndex(OpenableColumns.SIZE)
                            if (ni >= 0) name = c.getString(ni) ?: name
                            if (si >= 0) size = c.getLong(si)
                        }
                    }
            }
            val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            if (stream == null) {
                _uiState.update { it.copy(lastCommandFeedback = "Could not open selected APK file.", lastCommandOk = false) }
                return@launch
            }
            _uiState.update { it.copy(isSideloading = true, sideloadProgress = 0.05f, sideloadStatus = "Preparing $name...") }
            val res = stream.use { input ->
                wifiAdbClient.pushAndInstallApk(input, size, name) { frac, status ->
                    _uiState.update { it.copy(sideloadProgress = frac, sideloadStatus = status) }
                }
            }
            _uiState.update {
                it.copy(
                    isSideloading = false,
                    sideloadProgress = if (res.isSuccess) 1f else 0f,
                    sideloadStatus = if (res.isSuccess) "Installed $name on TV!" else (res.exceptionOrNull()?.message ?: "Sideload failed"),
                    lastCommandFeedback = if (res.isSuccess) "Sideloaded $name to TV!" else (res.exceptionOrNull()?.message ?: "Sideload failed"),
                    lastCommandOk = res.isSuccess
                )
            }
            if (res.isSuccess) refreshTvPackages()
        }
    }

    fun sideloadLocalFileApk(choice: LocalApkChoice) {
        if (!wifiAdbClient.isConnected) {
            _uiState.update { it.copy(lastCommandFeedback = "Connect to your TV over Wi-Fi ADB first.", lastCommandOk = false) }
            return
        }
        val file = File(choice.absolutePath)
        if (!file.exists()) {
            _uiState.update { it.copy(lastCommandFeedback = "APK file no longer exists.", lastCommandOk = false) }
            refreshLocalApkChoices()
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSideloading = true, sideloadProgress = 0.05f, sideloadStatus = "Preparing ${choice.fileName}...") }
            val res = FileInputStream(file).use { input ->
                wifiAdbClient.pushAndInstallApk(input, file.length(), choice.fileName) { frac, status ->
                    _uiState.update { it.copy(sideloadProgress = frac, sideloadStatus = status) }
                }
            }
            _uiState.update {
                it.copy(
                    isSideloading = false,
                    sideloadProgress = if (res.isSuccess) 1f else 0f,
                    sideloadStatus = if (res.isSuccess) "Installed ${choice.fileName} on TV!" else (res.exceptionOrNull()?.message ?: "Sideload failed"),
                    lastCommandFeedback = if (res.isSuccess) "Sideloaded ${choice.fileName} to TV!" else (res.exceptionOrNull()?.message ?: "Sideload failed"),
                    lastCommandOk = res.isSuccess
                )
            }
            if (res.isSuccess) refreshTvPackages()
        }
    }

    fun updateCastUrlInput(url: String) {
        _uiState.update { it.copy(castUrlInput = url) }
    }

    fun castLocalMediaUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(castStatus = "Starting Wi-Fi cast...") }
            val res = castServer.castLocalMediaUri(uri, _uiState.value.activeProfile?.hostIp)
            _uiState.update {
                it.copy(
                    castStatus = res.message,
                    isCastingActive = castServer.isHosting,
                    castHostedLabel = castServer.currentHostedLabel,
                    lastCommandFeedback = res.message,
                    lastCommandOk = res.success
                )
            }
        }
    }

    fun castWebOrStreamUrl() {
        val raw = _uiState.value.castUrlInput.trim()
        if (raw.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(castStatus = "Sending link to TV...") }
            val res = castServer.castWebOrStreamUrl(raw, _uiState.value.activeProfile?.hostIp)
            _uiState.update {
                it.copy(
                    castStatus = res.message,
                    castUrlInput = if (res.success) "" else it.castUrlInput,
                    lastCommandFeedback = res.message,
                    lastCommandOk = res.success
                )
            }
        }
    }

    fun stopCasting() {
        castServer.stop()
        _uiState.update {
            it.copy(
                isCastingActive = false,
                castHostedLabel = null,
                castStatus = "Local Wi-Fi cast server stopped."
            )
        }
    }

    // =========================================================================
    // Classic IR / Smart TV Profile Management & Remote Dispatch
    // =========================================================================

    fun selectIrBrand(brand: TvBrand, codeSetIndex: Int = 0) {
        _uiState.update {
            it.copy(selectedIrBrand = brand, selectedIrCodeSet = codeSetIndex)
        }
    }

    fun prepareIrBrandForTest(brand: TvBrand, codeSetIndex: Int) {
        val codeSetName = IrCodeLibrary.codeSetsFor(brand).getOrNull(codeSetIndex)?.name ?: "IR Set ${codeSetIndex + 1}"
        val candidate = TvDeviceCandidate(
            id = "ir_${brand.name}_$codeSetIndex",
            name = "${brand.displayName} TV ($codeSetName)",
            brand = brand,
            transport = TvTransport.IR,
            protocol = brand.irProtocol,
            codeSetIndex = codeSetIndex,
            modelHint = codeSetName,
            isVerifiedInteractive = _uiState.value.irHardware.hasBuiltInIr,
            note = if (_uiState.value.irHardware.hasBuiltInIr) {
                "Point top of phone at your TV and tap Test buttons below."
            } else {
                "No built-in IR blaster on this phone."
            }
        )
        selectCandidateAndConnectForTest(candidate)
    }

    private fun candidateToProfile(candidate: TvDeviceCandidate): SavedTvProfile = SavedTvProfile(
        id = candidate.id,
        name = candidate.name,
        brand = candidate.brand,
        transport = candidate.transport,
        protocol = candidate.protocol,
        hostIp = candidate.hostIp,
        port = candidate.port,
        btAddress = candidate.btAddress,
        codeSetIndex = candidate.codeSetIndex,
        supportsText = candidate.protocol.supportsText,
        supportsTouchpad = candidate.protocol.supportsTouchpad,
        modelHint = candidate.modelHint,
        adbPort = candidate.adbPort,
        adbTlsPort = candidate.adbTlsPort,
        adbPairingPort = candidate.adbPairingPort,
        useAdbTls = candidate.useAdbTls
    )

    fun selectCandidateAndConnectForTest(candidate: TvDeviceCandidate) {
        val profile = candidateToProfile(candidate)
        _uiState.update {
            it.copy(
                pendingTestCandidate = candidate,
                activeProfile = profile,
                capabilities = coordinator.capabilitiesFor(profile),
                testResults = emptyMap(),
                activeTab = TvRemoteTab.TEST,
                lastCommandFeedback = null
            )
        }
        viewModelScope.launch {
            if (profile.protocol == TvProtocol.WIFI_SONY_BRAVIA && _uiState.value.sonyPskInput.isNotBlank()) {
                vault.savePairingToken(profile.id, _uiState.value.sonyPskInput.trim())
            }
            connectProfileInternal(profile, switchToRemote = false)
        }
    }

    fun runTestCommand(command: TvCommand) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingCommand = true) }
            val result = coordinator.sendCommand(profile, command)
            _uiState.update { st ->
                st.copy(
                    isSendingCommand = false,
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { it > 0L },
                    testResults = st.testResults + (command to result.success)
                )
            }
        }
    }

    fun markTestPassedAndSave() {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val saved = profile.copy(
                lastConnectedMs = System.currentTimeMillis(),
                hasPairingToken = vault.getPairingToken(profile.id) != null
            )
            vault.upsertProfile(saved)
            _uiState.update {
                it.copy(
                    activeProfile = saved,
                    pendingTestCandidate = null,
                    activeTab = TvRemoteTab.REMOTE,
                    lastCommandFeedback = "Saved ${saved.name}",
                    lastCommandOk = true
                )
            }
        }
    }

    fun switchToProfile(profile: SavedTvProfile) {
        _uiState.update {
            it.copy(
                activeProfile = profile,
                capabilities = coordinator.capabilitiesFor(profile),
                activeTab = TvRemoteTab.REMOTE,
                lastCommandFeedback = null
            )
        }
        viewModelScope.launch {
            vault.saveActiveProfileId(profile.id)
            connectProfileInternal(profile, switchToRemote = true)
        }
    }

    fun reconnectActive() {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            connectProfileInternal(profile, switchToRemote = false)
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            if (_uiState.value.activeProfile?.id == profileId) {
                coordinator.disconnectAll()
                wifiAdbClient.disconnect()
            }
            vault.deleteProfile(profileId)
            val remaining = _uiState.value.savedProfiles.filterNot { it.id == profileId }
            val next = if (_uiState.value.activeProfile?.id == profileId) remaining.firstOrNull() else _uiState.value.activeProfile
            _uiState.update {
                it.copy(
                    savedProfiles = remaining,
                    activeProfile = next,
                    capabilities = coordinator.capabilitiesFor(next),
                    isAdbConnected = wifiAdbClient.isConnected,
                    connectionState = if (next == null) TvConnectionState.DISCONNECTED else it.connectionState
                )
            }
        }
    }

    fun sendCommand(command: TvCommand) {
        val profile = _uiState.value.activeProfile
        if (profile == null) {
            _uiState.update {
                it.copy(
                    activeTab = TvRemoteTab.SCAN,
                    lastCommandFeedback = "Add or connect to a TV over Wi-Fi first.",
                    lastCommandOk = false
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingCommand = true) }
            val result = coordinator.sendCommand(profile, command)
            _uiState.update {
                it.copy(
                    isSendingCommand = false,
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { ms -> ms > 0L },
                    connectionState = when {
                        result.isUnsupported -> TvConnectionState.UNSUPPORTED
                        result.requiresPairing -> TvConnectionState.PAIRING
                        else -> it.connectionState
                    }
                )
            }
        }
    }

    fun updateTextInput(text: String) {
        _uiState.update { it.copy(textInputBuffer = text) }
    }

    fun sendTextBuffer() {
        val text = _uiState.value.textInputBuffer.trim()
        if (text.isEmpty()) return
        sendTextDirect(text)
        _uiState.update { it.copy(textInputBuffer = "") }
    }

    fun onVoiceTextRecognized(text: String) {
        if (text.isBlank()) return
        sendTextDirect(text.trim())
    }

    private fun sendTextDirect(text: String) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val result = coordinator.sendText(profile, text)
            _uiState.update {
                it.copy(
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { ms -> ms > 0L }
                )
            }
        }
    }

    fun sendPointerDelta(dx: Float, dy: Float) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            coordinator.sendPointerMove(profile, dx, dy)
        }
    }

    fun sendPointerClick() {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val res = coordinator.sendPointerClick(profile)
            _uiState.update {
                it.copy(lastCommandFeedback = res.message, lastCommandOk = res.success)
            }
        }
    }

    fun toggleKeypad(show: Boolean) {
        _uiState.update { it.copy(showKeypadSheet = show, showTouchpadSheet = false, showKeyboardSheet = false) }
    }

    fun toggleTouchpad(show: Boolean) {
        _uiState.update { it.copy(showTouchpadSheet = show, showKeypadSheet = false, showKeyboardSheet = false) }
    }

    fun toggleKeyboard(show: Boolean) {
        _uiState.update { it.copy(showKeyboardSheet = show, showKeypadSheet = false, showTouchpadSheet = false) }
    }

    fun toggleDeepLinkPanel(show: Boolean) {
        _uiState.update { it.copy(showDeepLinkPanel = show) }
    }

    fun selectDeepLinkApp(app: TvQuickApp) {
        _uiState.update { it.copy(deepLinkApp = app) }
    }

    fun updateDeepLinkInput(text: String) {
        _uiState.update { it.copy(deepLinkInput = text) }
    }

    fun launchDeepLink() {
        val profile = _uiState.value.activeProfile
        if (profile == null) {
            _uiState.update {
                it.copy(
                    activeTab = TvRemoteTab.SCAN,
                    lastCommandFeedback = "Connect to a Smart TV first to open deep links.",
                    lastCommandOk = false
                )
            }
            return
        }
        val req = TvDeepLinkRequest(
            app = _uiState.value.deepLinkApp,
            contentTarget = _uiState.value.deepLinkInput.trim()
        )
        viewModelScope.launch {
            val result = coordinator.launchDeepLink(profile, req)
            _uiState.update {
                it.copy(
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { ms -> ms > 0L },
                    deepLinkInput = if (result.success) "" else it.deepLinkInput
                )
            }
        }
    }

    fun launchQuickApp(app: TvQuickApp) {
        val profile = _uiState.value.activeProfile
        if (profile == null) {
            _uiState.update {
                it.copy(
                    activeTab = TvRemoteTab.SCAN,
                    lastCommandFeedback = "Connect to a Smart TV first to launch ${app.displayName}.",
                    lastCommandOk = false
                )
            }
            return
        }
        viewModelScope.launch {
            val result = coordinator.launchApp(profile, app)
            _uiState.update {
                it.copy(
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { ms -> ms > 0L }
                )
            }
        }
    }

    fun updatePairingPin(pin: String) {
        val sanitized = pin.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
        _uiState.update { it.copy(pairingPinInput = sanitized) }
    }

    fun submitPairingPin() {
        val pin = _uiState.value.pairingPinInput.trim()
        if (pin.length != 6) {
            _uiState.update {
                it.copy(lastCommandFeedback = "Enter all 6 characters shown on your TV.", lastCommandOk = false)
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingCommand = true) }
            val result = coordinator.submitPairingPin(pin)
            val fullFp = coordinator.getVerifiedCertFingerprint()
            val shortFp = fullFp?.let { com.example.feature.tvremote.wifi.AndroidTvProtoCrypto.shortFingerprint(it) }
            _uiState.update { st ->
                st.copy(
                    isSendingCommand = false,
                    needsPairingPin = if (result.success) false else result.requiresPairing,
                    pairingPinInput = if (result.success) "" else st.pairingPinInput,
                    connectionState = if (result.success) TvConnectionState.CONNECTED else st.connectionState,
                    certFingerprintShort = shortFp ?: st.certFingerprintShort,
                    isCertVerified = if (result.success) !fullFp.isNullOrBlank() else st.isCertVerified,
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { ms -> ms > 0L }
                )
            }
        }
    }

    // =========================================================================
    // IR Auto-Cycle Wizard
    // =========================================================================

    fun setIrCycleBrandFilter(brand: TvBrand?) {
        _uiState.update { it.copy(irCycleBrandFilter = brand) }
    }

    fun setIrCyclePace(pace: IrCyclePace) {
        _uiState.update { it.copy(irCyclePace = pace) }
    }

    fun setIrCycleCommand(command: TvCommand) {
        if (command == TvCommand.POWER || command == TvCommand.VOLUME_UP || command == TvCommand.MUTE) {
            _uiState.update { it.copy(irCycleCommand = command) }
        }
    }

    fun startIrAutoCycle(startIndex: Int = 0) {
        irCycleJob?.cancel()
        irCycleJob = null
        val hw = irEngine.inspectHardware()
        if (!hw.hasBuiltInIr) {
            _uiState.update {
                it.copy(
                    irHardware = hw,
                    lastCommandFeedback = "No built-in IR blaster on this phone. Auto-cycle requires IR hardware.",
                    lastCommandOk = false
                )
            }
            return
        }
        val profiles = IrCodeLibrary.profilesForBrand(_uiState.value.irCycleBrandFilter)
        if (profiles.isEmpty()) return
        val safeStart = startIndex.coerceIn(0, profiles.lastIndex)
        _uiState.update {
            it.copy(
                irWizardStep = IrWizardStep.CYCLING,
                isIrCycling = true,
                irCyclePaused = false,
                irCycleTotal = profiles.size,
                irCycleIndex = safeStart + 1,
                irWizardVerifyResults = emptyMap()
            )
        }
        launchIrCycleLoop(profiles, safeStart)
    }

    private fun launchIrCycleLoop(profiles: List<IrCodeLibrary.IrProfileChoice>, startIndex: Int) {
        irCycleJob?.cancel()
        irCycleJob = viewModelScope.launch {
            var idx = startIndex.coerceIn(0, profiles.lastIndex)
            while (idx < profiles.size) {
                if (_uiState.value.irCyclePaused) {
                    delay(180L)
                    continue
                }
                val choice = profiles[idx]
                val testCmd = _uiState.value.irCycleCommand
                _uiState.update {
                    it.copy(
                        irCycleIndex = idx + 1,
                        irCycleLabel = choice.label,
                        selectedIrBrand = choice.brand,
                        selectedIrCodeSet = choice.codeSetIndex,
                        statusMessage = "Testing ${choice.label} (${idx + 1}/${profiles.size})..."
                    )
                }
                val res = irEngine.transmit(choice.brand, testCmd, choice.codeSetIndex)
                _uiState.update {
                    it.copy(lastCommandFeedback = "${choice.label}: ${res.message}", lastCommandOk = res.success)
                }
                val waitMs = _uiState.value.irCyclePace.intervalMs
                var waited = 0L
                while (waited < waitMs) {
                    if (_uiState.value.irCyclePaused) break
                    delay(120L)
                    waited += 120L
                }
                if (!_uiState.value.irCyclePaused) {
                    idx++
                }
            }
            if (!_uiState.value.irCyclePaused) {
                _uiState.update {
                    it.copy(
                        isIrCycling = false,
                        irCyclePaused = false,
                        irWizardStep = IrWizardStep.CONFIGURE,
                        statusMessage = "Finished cycling ${profiles.size} IR code sets."
                    )
                }
            }
        }
    }

    fun toggleIrCyclePause() {
        val pausedNow = !_uiState.value.irCyclePaused
        _uiState.update {
            it.copy(
                irCyclePaused = pausedNow,
                statusMessage = if (pausedNow) "Paused on ${it.irCycleLabel}. Use arrows or Re-send." else "Resuming IR auto-cycle..."
            )
        }
    }

    fun stepIrAutoCycle(delta: Int) {
        val profiles = IrCodeLibrary.profilesForBrand(_uiState.value.irCycleBrandFilter)
        if (profiles.isEmpty()) return
        val currentZero = (_uiState.value.irCycleIndex - 1).coerceIn(0, profiles.lastIndex)
        val nextZero = (currentZero + delta).coerceIn(0, profiles.lastIndex)
        val choice = profiles[nextZero]
        irCycleJob?.cancel()
        _uiState.update {
            it.copy(
                irCyclePaused = true,
                irCycleIndex = nextZero + 1,
                irCycleLabel = choice.label,
                selectedIrBrand = choice.brand,
                selectedIrCodeSet = choice.codeSetIndex,
                statusMessage = "Paused on ${choice.label} (${nextZero + 1}/${profiles.size})."
            )
        }
        viewModelScope.launch {
            val res = irEngine.transmit(choice.brand, _uiState.value.irCycleCommand, choice.codeSetIndex)
            _uiState.update {
                it.copy(lastCommandFeedback = "${choice.label}: ${res.message}", lastCommandOk = res.success)
            }
        }
    }

    fun resendCurrentIrCode() {
        val brand = _uiState.value.selectedIrBrand
        val codeSet = _uiState.value.selectedIrCodeSet
        val cmd = _uiState.value.irCycleCommand
        viewModelScope.launch {
            val res = irEngine.transmit(brand, cmd, codeSet)
            _uiState.update {
                it.copy(lastCommandFeedback = "Re-sent ${cmd.label}: ${res.message}", lastCommandOk = res.success)
            }
        }
    }

    fun stopIrAutoCycle() {
        irCycleJob?.cancel()
        irCycleJob = null
        _uiState.update {
            it.copy(
                isIrCycling = false,
                irCyclePaused = false,
                irWizardStep = IrWizardStep.CONFIGURE
            )
        }
    }

    fun confirmIrAutoCycleMatch() {
        irCycleJob?.cancel()
        irCycleJob = null
        val brand = _uiState.value.selectedIrBrand
        val label = _uiState.value.irCycleLabel.ifBlank { "${brand.displayName} TV" }
        _uiState.update {
            it.copy(
                isIrCycling = false,
                irCyclePaused = false,
                irWizardStep = IrWizardStep.VERIFY,
                irWizardVerifyResults = mapOf(it.irCycleCommand to true),
                irWizardCustomName = "${brand.displayName} TV",
                statusMessage = "Confirm $label keys below, then save your remote."
            )
        }
    }

    fun verifyIrWizardCommand(command: TvCommand) {
        val brand = _uiState.value.selectedIrBrand
        val codeSet = _uiState.value.selectedIrCodeSet
        viewModelScope.launch {
            val res = irEngine.transmit(brand, command, codeSet)
            _uiState.update { st ->
                st.copy(
                    irWizardVerifyResults = st.irWizardVerifyResults + (command to res.success),
                    lastCommandFeedback = "${command.label}: ${res.message}",
                    lastCommandOk = res.success
                )
            }
        }
    }

    fun updateIrWizardCustomName(name: String) {
        _uiState.update { it.copy(irWizardCustomName = name.take(40)) }
    }

    fun resumeIrWizardFromNext() {
        val profiles = IrCodeLibrary.profilesForBrand(_uiState.value.irCycleBrandFilter)
        if (profiles.isEmpty()) {
            stopIrAutoCycle()
            return
        }
        val nextStart = _uiState.value.irCycleIndex.coerceIn(0, profiles.lastIndex)
        startIrAutoCycle(startIndex = if (nextStart >= profiles.size) 0 else nextStart)
    }

    fun saveIrWizardMatch() {
        val brand = _uiState.value.selectedIrBrand
        val codeSet = _uiState.value.selectedIrCodeSet
        val codeSetName = IrCodeLibrary.codeSetsFor(brand).getOrNull(codeSet)?.name ?: "IR Set ${codeSet + 1}"
        val customName = _uiState.value.irWizardCustomName.trim().ifBlank { "${brand.displayName} TV" }
        val profile = SavedTvProfile(
            id = "ir_${brand.name}_$codeSet",
            name = customName,
            brand = brand,
            transport = TvTransport.IR,
            protocol = brand.irProtocol,
            codeSetIndex = codeSet,
            lastConnectedMs = System.currentTimeMillis(),
            supportsText = false,
            supportsTouchpad = false,
            modelHint = codeSetName
        )
        viewModelScope.launch {
            vault.upsertProfile(profile)
            _uiState.update {
                it.copy(
                    activeProfile = profile,
                    capabilities = coordinator.capabilitiesFor(profile),
                    connectionState = if (it.irHardware.hasBuiltInIr) TvConnectionState.READY_IR else TvConnectionState.UNSUPPORTED,
                    irWizardStep = IrWizardStep.CONFIGURE,
                    irWizardVerifyResults = emptyMap(),
                    activeTab = TvRemoteTab.REMOTE,
                    lastCommandFeedback = "Saved $customName ($codeSetName)",
                    lastCommandOk = true
                )
            }
        }
    }

    private suspend fun connectProfileInternal(profile: SavedTvProfile, switchToRemote: Boolean) {
        val token = vault.getPairingToken(profile.id)
        val result = coordinator.connect(
            profile = profile,
            savedToken = token,
            onStateChanged = { state, message ->
                val showPin = state == TvConnectionState.PAIRING && profile.protocol == TvProtocol.WIFI_ANDROID_TV
                val fullFp = coordinator.getVerifiedCertFingerprint()
                val shortFp = fullFp?.let { com.example.feature.tvremote.wifi.AndroidTvProtoCrypto.shortFingerprint(it) }
                val reconnecting = if (state == TvConnectionState.CONNECTING && message.contains("Reconnecting", ignoreCase = true)) {
                    message
                } else {
                    null
                }
                _uiState.update {
                    it.copy(
                        connectionState = state,
                        statusMessage = message,
                        needsPairingPin = showPin,
                        certFingerprintShort = shortFp,
                        isCertVerified = state == TvConnectionState.CONNECTED && !fullFp.isNullOrBlank(),
                        autoReconnectStatus = reconnecting
                    )
                }
            },
            onTokenIssued = { newToken ->
                viewModelScope.launch {
                    vault.savePairingToken(profile.id, newToken)
                    vault.upsertProfile(profile.copy(hasPairingToken = true, lastConnectedMs = System.currentTimeMillis()))
                }
            }
        )

        val adbReady = wifiAdbClient.isConnected
        val fullFp = coordinator.getVerifiedCertFingerprint()
        val shortFp = fullFp?.let { com.example.feature.tvremote.wifi.AndroidTvProtoCrypto.shortFingerprint(it) }
        _uiState.update { st ->
            st.copy(
                lastCommandFeedback = result.message,
                lastCommandOk = result.success,
                isAdbConnected = adbReady,
                adbTargetLabel = if (adbReady) profile.name else st.adbTargetLabel,
                needsPairingPin = if (result.success) false else (result.requiresPairing && profile.protocol == TvProtocol.WIFI_ANDROID_TV),
                certFingerprintShort = shortFp ?: st.certFingerprintShort,
                isCertVerified = result.success && !fullFp.isNullOrBlank(),
                autoReconnectStatus = if (result.success) null else st.autoReconnectStatus,
                lastLatencyMs = result.latencyMs.takeIf { it > 0L },
                activeTab = if (switchToRemote) TvRemoteTab.REMOTE else st.activeTab
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopIrAutoCycle()
        castServer.stop()
        wifiAdbClient.disconnect()
        coordinator.disconnectAll()
    }
}
