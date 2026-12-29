package com.example.feature.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.BatteryHistoryDao
import com.example.data.local.BatteryHistoryEntity
import com.example.data.local.ChargeSessionDao
import com.example.data.local.ChargeSessionEntity
import com.example.data.local.PreferencesRepository
import com.example.feature.tools.DeviceExportHelper
import com.example.feature.tools.battery.ChargeGuardService
import com.example.feature.tools.system.ChargeGuardConfig
import com.example.feature.tools.system.SystemToolsPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

@Immutable
data class BatteryTrackingSummary(
    val totalTimeChargedMs: Long = 0L,
    val totalChargeSessions: Int = 0,
    val averageChargeSpeedMa: Int? = null,
    val screenOnSinceFullMs: Long = 0L,
    val minTempC: Float? = null,
    val maxTempC: Float? = null,
    val peakChargingCurrentMa: Int? = null,
    val todaySamples: List<BatteryHistoryEntity> = emptyList(),
    val sevenDaySamples: List<BatteryHistoryEntity> = emptyList(),
    val sessions: List<ChargeSessionEntity> = emptyList()
)

@Immutable
data class LiveSensorReading(
    val sensorName: String,
    val sensorType: Int,
    val valuesText: String,
    val accuracyText: String,
    val history: List<Float> = emptyList()
)

@Immutable
data class HomeUiState(
    val snapshot: DeviceDashboardSnapshot = DeviceDashboardSnapshot(),
    val reports: List<DeviceInfoCategoryReport> = emptyList(),
    val selectedCategory: DeviceInfoCategory? = null,
    val expandedCategoryIds: Set<String> = emptySet(),
    val searchQuery: String = "",
    val isLoaded: Boolean = false,
    val isLiveActive: Boolean = true,
    val showBatteryHistoryScreen: Boolean = false
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val collector: DeviceStatsCollector,
    private val detailedCollector: DetailedDeviceInfoCollector,
    private val batteryHistoryDao: BatteryHistoryDao,
    private val chargeSessionDao: ChargeSessionDao,
    private val preferencesRepository: PreferencesRepository,
    private val exportHelper: DeviceExportHelper,
    private val systemToolsPrefs: SystemToolsPrefs
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val chargeGuardConfig: StateFlow<ChargeGuardConfig> = systemToolsPrefs.chargeGuard

    private val _liveSensor = MutableStateFlow<LiveSensorReading?>(null)
    val liveSensor: StateFlow<LiveSensorReading?> = _liveSensor.asStateFlow()

    private val _ramHistory = MutableStateFlow<List<Float>>(emptyList())
    val ramHistory: StateFlow<List<Float>> = _ramHistory.asStateFlow()

    val rootEnv: StateFlow<com.example.feature.root.RootEnvironmentInfo> = com.example.feature.root.RootManager.envState
    private val _isCheckingRoot = MutableStateFlow(false)
    val isCheckingRoot: StateFlow<Boolean> = _isCheckingRoot.asStateFlow()

    private var activeSensorListener: SensorEventListener? = null
    private var lastSensorEmitMs: Long = 0L
    private val screenActiveFlow = MutableStateFlow(true)

    val liveMonitorEnabled: StateFlow<Boolean> = preferencesRepository.settingsFlow
        .map { it.liveMonitorEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val sevenDaysCutoff = System.currentTimeMillis() - 7L * 86400_000L

    val batteryTracking: StateFlow<BatteryTrackingSummary> = combine(
        batteryHistoryDao.observeSince(sevenDaysCutoff),
        chargeSessionDao.observeSessions(),
        combine(
            batteryHistoryDao.observeMinTemp(),
            batteryHistoryDao.observeMaxTemp(),
            batteryHistoryDao.observePeakChargeCurrentMa(),
            preferencesRepository.settingsFlow.map { it.screenOnSinceFullMs }
        ) { minT, maxT, peakMa, screenOnMs ->
            TrackingAgg(minT, maxT, peakMa, screenOnMs)
        }
    ) { samples, sessions, agg ->
        val dayAgo = System.currentTimeMillis() - 24L * 3600_000L
        val today = samples.filter { it.timestampMs >= dayAgo }
        val totalChargedMs = sessions.sumOf { it.durationMs }
        val validSpeeds = sessions.map { it.avgCurrentMa }.filter { it > 0 }
        val avgSpeed = if (validSpeeds.isNotEmpty()) validSpeeds.average().toInt() else null

        BatteryTrackingSummary(
            totalTimeChargedMs = totalChargedMs,
            totalChargeSessions = sessions.size,
            averageChargeSpeedMa = avgSpeed,
            screenOnSinceFullMs = agg.screenOnMs,
            minTempC = agg.minTemp,
            maxTempC = agg.maxTemp,
            peakChargingCurrentMa = agg.peakMa?.takeIf { it > 0 },
            todaySamples = today,
            sevenDaySamples = samples,
            sessions = sessions
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BatteryTrackingSummary())

    private data class TrackingAgg(
        val minTemp: Float?,
        val maxTemp: Float?,
        val peakMa: Int?,
        val screenOnMs: Long
    )

    private var lastSampleSavedMs: Long = 0L
    private var lastSummarySavedMs: Long = 0L
    private var hasLiveSnapshot: Boolean = false

    init {
        hydrateCachedSummaryThenPoll()
    }

    private fun hydrateCachedSummaryThenPoll() {
        viewModelScope.launch(Dispatchers.IO) {
            val cachedJson = runCatching { preferencesRepository.settingsFlow.first().cachedDeviceSummaryJson }.getOrNull()
            if (!cachedJson.isNullOrBlank()) {
                val cachedSnap = parseCachedDeviceSummary(cachedJson)
                if (cachedSnap != null && !hasLiveSnapshot && !_uiState.value.isLoaded) {
                    val summaryReports = detailedCollector.collectGridSummariesOnly(cachedSnap, batteryTracking.value)
                    _uiState.value = _uiState.value.copy(
                        snapshot = cachedSnap,
                        reports = summaryReports,
                        isLoaded = true
                    )
                }
            }
            startLivePollingLoop()
        }
    }

    fun requestOrRecheckRootAccess() {
        if (_isCheckingRoot.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isCheckingRoot.value = true
            try {
                com.example.feature.root.RootManager.refreshRootStatus(context, forceNewShell = true)
                val snap = collector.collectLiveSnapshot(_uiState.value.snapshot)
                val cur = _uiState.value
                val reports = if (cur.selectedCategory == DeviceInfoCategory.SECURITY) {
                    replaceCategoryReport(
                        cur.reports,
                        detailedCollector.collectCategory(DeviceInfoCategory.SECURITY, snap, batteryTracking.value)
                    )
                } else {
                    detailedCollector.collectGridSummariesOnly(snap, batteryTracking.value, cur.reports)
                }
                _uiState.value = cur.copy(
                    snapshot = snap,
                    reports = reports,
                    isLoaded = true
                )
            } finally {
                _isCheckingRoot.value = false
            }
        }
    }

    private suspend fun startLivePollingLoop() {
        withContext(Dispatchers.Default) {
            runCatching { com.example.feature.root.RootManager.refreshRootStatus(context, forceNewShell = false) }
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            while (isActive) {
                if (!screenActiveFlow.value && hasLiveSnapshot) {
                    screenActiveFlow.first { it }
                }
                val prevSnap = if (hasLiveSnapshot) _uiState.value.snapshot else null
                val snap = if (prevSnap == null) collector.collectSnapshot() else collector.collectLiveSnapshot(prevSnap)
                hasLiveSnapshot = true

                val curState = _uiState.value
                val trackingVal = batteryTracking.value
                val reports = computeActiveReports(curState, snap, trackingVal)
                val nextState = curState.copy(
                    snapshot = snap,
                    reports = reports,
                    isLoaded = true
                )
                if (nextState != curState) {
                    _uiState.value = nextState
                }
                val nextRamPct = (snap.ram.usedFraction * 100f).coerceIn(0f, 100f)
                val currentRamHistory = _ramHistory.value
                if (currentRamHistory.lastOrNull() != nextRamPct || currentRamHistory.isEmpty()) {
                    _ramHistory.value = (currentRamHistory + nextRamPct).takeLast(30)
                }

                val now = System.currentTimeMillis()
                if (now - lastSummarySavedMs >= 15_000L || lastSummarySavedMs == 0L) {
                    lastSummarySavedMs = now
                    val encoded = encodeCachedDeviceSummary(snap)
                    launch(Dispatchers.IO) {
                        runCatching { preferencesRepository.setCachedDeviceSummary(encoded) }
                    }
                }

                if (now - lastSampleSavedMs >= 60_000L) {
                    lastSampleSavedMs = now
                    runCatching {
                        batteryHistoryDao.insert(
                            BatteryHistoryEntity(
                                timestampMs = now,
                                percentage = snap.battery.percentage,
                                temperatureC = snap.battery.temperatureC,
                                voltageMv = snap.battery.voltageMv,
                                currentMa = snap.battery.currentMa,
                                isCharging = snap.battery.isCharging
                            )
                        )
                        if (snap.battery.isCharging && snap.battery.percentage >= 100) {
                            preferencesRepository.recordFullCharge(now)
                        } else if (!snap.battery.isCharging && pm?.isInteractive == true) {
                            preferencesRepository.addScreenOnTime(60_000L)
                        }
                        updateActiveChargeSession(snap.battery, now)
                    }
                }
                delay(1_500L)
            }
        }
    }

    private fun computeActiveReports(
        curState: HomeUiState,
        snap: DeviceDashboardSnapshot,
        trackingVal: BatteryTrackingSummary
    ): List<DeviceInfoCategoryReport> {
        return when {
            curState.searchQuery.isNotBlank() -> {
                detailedCollector.collectAll(snap, trackingVal)
            }
            curState.selectedCategory != null -> {
                val baseList = if (curState.reports.size == DeviceInfoCategory.entries.size) {
                    curState.reports
                } else {
                    detailedCollector.collectGridSummariesOnly(snap, trackingVal, curState.reports)
                }
                val updatedDetail = detailedCollector.collectCategory(curState.selectedCategory, snap, trackingVal)
                replaceCategoryReport(baseList, updatedDetail)
            }
            curState.expandedCategoryIds.isNotEmpty() -> {
                var list = detailedCollector.collectGridSummariesOnly(snap, trackingVal, curState.reports)
                DeviceInfoCategory.entries.filter { curState.expandedCategoryIds.contains(it.id) }.forEach { cat ->
                    list = replaceCategoryReport(list, detailedCollector.collectCategory(cat, snap, trackingVal))
                }
                list
            }
            else -> {
                detailedCollector.collectGridSummariesOnly(snap, trackingVal, curState.reports)
            }
        }
    }

    private fun replaceCategoryReport(
        reports: List<DeviceInfoCategoryReport>,
        updated: DeviceInfoCategoryReport
    ): List<DeviceInfoCategoryReport> {
        if (reports.isEmpty()) return listOf(updated)
        var replaced = false
        val mapped = reports.map { existing ->
            if (existing.category == updated.category) {
                replaced = true
                updated
            } else {
                existing
            }
        }
        return if (replaced) mapped else mapped + updated
    }

    private fun encodeCachedDeviceSummary(snap: DeviceDashboardSnapshot): String = runCatching {
        org.json.JSONObject().apply {
            put("brand", snap.device.brand)
            put("model", snap.device.model)
            put("mkt", snap.device.marketingName)
            put("ver", snap.device.androidVersion)
            put("api", snap.device.apiLevel)
            put("res", snap.device.resolution)
            put("dpi", snap.device.densityDpi)
            put("hz", snap.device.refreshInfo.currentHz)
            put("maxHz", snap.device.refreshInfo.maxHz)
            put("soc", snap.cpu.socName)
            put("cores", snap.cpu.cores)
            put("cpuPct", snap.cpu.cpuLoadPercent ?: -1)
            put("cpuTemp", snap.cpu.cpuTempC?.toDouble() ?: -1.0)
            put("batPct", snap.battery.percentage)
            put("batStatus", snap.battery.statusText)
            put("batTemp", snap.battery.temperatureC.toDouble())
            put("ramUsed", snap.ram.usedBytes)
            put("ramTotal", snap.ram.totalBytes)
            put("stgFree", snap.storage.internalFreeBytes)
            put("stgTotal", snap.storage.internalTotalBytes)
            put("netType", snap.network.transportType)
            put("gpu", snap.cpu.gpuRenderer)
        }.toString()
    }.getOrDefault("")

    private fun parseCachedDeviceSummary(raw: String): DeviceDashboardSnapshot? = runCatching {
        val obj = org.json.JSONObject(raw)
        val model = obj.optString("model", "")
        if (model.isBlank()) return@runCatching null
        val ramTotal = obj.optLong("ramTotal", 1L).coerceAtLeast(1L)
        val ramUsed = obj.optLong("ramUsed", 0L).coerceIn(0L, ramTotal)
        val stgTotal = obj.optLong("stgTotal", 1L).coerceAtLeast(1L)
        val stgFree = obj.optLong("stgFree", 0L).coerceIn(0L, stgTotal)
        val cpuPct = obj.optInt("cpuPct", -1).takeIf { it in 0..100 }
        val cpuTempRaw = obj.optDouble("cpuTemp", -1.0).toFloat()
        val cpuTempC = cpuTempRaw.takeIf { it in 10f..115f }
        val hz = obj.optInt("hz", 60)
        val maxHz = obj.optInt("maxHz", hz).coerceAtLeast(hz)
        DeviceDashboardSnapshot(
            battery = BatteryStats(
                percentage = obj.optInt("batPct", 0),
                statusText = obj.optString("batStatus", "Unknown").ifBlank { "Unknown" },
                temperatureC = obj.optDouble("batTemp", 0.0).toFloat()
            ),
            ram = RamStats(
                usedBytes = ramUsed,
                totalBytes = ramTotal,
                availableBytes = (ramTotal - ramUsed).coerceAtLeast(0L)
            ),
            storage = StorageStats(
                internalUsedBytes = (stgTotal - stgFree).coerceAtLeast(0L),
                internalTotalBytes = stgTotal,
                internalFreeBytes = stgFree
            ),
            cpu = CpuGpuStats(
                cores = obj.optInt("cores", 8).coerceAtLeast(1),
                socName = obj.optString("soc", ""),
                cpuLoadPercent = cpuPct,
                cpuTempC = cpuTempC,
                gpuRenderer = obj.optString("gpu", "Unavailable")
            ),
            device = DeviceSpecStats(
                model = model,
                marketingName = obj.optString("mkt", model),
                brand = obj.optString("brand", ""),
                androidVersion = obj.optString("ver", ""),
                apiLevel = obj.optInt("api", 0),
                resolution = obj.optString("res", ""),
                densityDpi = obj.optInt("dpi", 0),
                refreshInfo = com.example.core.display.DisplayRefreshInfo(
                    currentHz = hz,
                    maxHz = maxHz,
                    supportedRatesHz = listOf(hz, maxHz).distinct().sorted()
                )
            ),
            network = NetworkStats(
                transportType = obj.optString("netType", "Offline").ifBlank { "Offline" }
            )
        )
    }.getOrNull()

    fun setScreenActive(active: Boolean) {
        val wasActive = screenActiveFlow.value
        screenActiveFlow.value = active
        if (_uiState.value.isLiveActive != active) {
            _uiState.value = _uiState.value.copy(isLiveActive = active)
        }
        if (!active) {
            stopLiveSensor()
        } else if (!wasActive && hasLiveSnapshot) {
            viewModelScope.launch(Dispatchers.Default) {
                val cur = _uiState.value
                val snap = collector.collectLiveSnapshot(cur.snapshot)
                val reports = computeActiveReports(cur, snap, batteryTracking.value)
                val next = _uiState.value.copy(snapshot = snap, reports = reports, isLoaded = true)
                if (next != _uiState.value) {
                    _uiState.value = next
                }
            }
        }
    }

    private suspend fun updateActiveChargeSession(battery: BatteryStats, now: Long) {
        val active = chargeSessionDao.getActiveSession()
        val absMa = abs(battery.currentMa)
        if (battery.isCharging) {
            if (active == null) {
                chargeSessionDao.insert(
                    ChargeSessionEntity(
                        startTimeMs = now,
                        startLevelPct = battery.percentage,
                        endLevelPct = battery.percentage,
                        plugType = battery.plugTypeText,
                        avgCurrentMa = absMa,
                        peakCurrentMa = absMa,
                        minTempC = battery.temperatureC,
                        maxTempC = battery.temperatureC
                    )
                )
            } else {
                chargeSessionDao.update(
                    active.copy(
                        endLevelPct = maxOf(active.endLevelPct, battery.percentage),
                        avgCurrentMa = if (active.avgCurrentMa > 0 && absMa > 0) (active.avgCurrentMa + absMa) / 2 else maxOf(active.avgCurrentMa, absMa),
                        peakCurrentMa = maxOf(active.peakCurrentMa, absMa),
                        minTempC = if (active.minTempC > 0f) minOf(active.minTempC, battery.temperatureC) else battery.temperatureC,
                        maxTempC = maxOf(active.maxTempC, battery.temperatureC)
                    )
                )
            }
        } else if (active != null) {
            chargeSessionDao.update(active.copy(endTimeMs = now, endLevelPct = battery.percentage))
        }
    }

    fun selectCategory(category: DeviceInfoCategory?) {
        if (category == null) stopLiveSensor()
        val cur = _uiState.value
        _uiState.value = cur.copy(selectedCategory = category)
        if (category != null) {
            val existing = cur.reports.firstOrNull { it.category == category }
            if (existing == null || existing.rows.isEmpty()) {
                viewModelScope.launch(Dispatchers.Default) {
                    val latest = _uiState.value
                    val snap = if (latest.snapshot.device.model.isNotBlank()) latest.snapshot else collector.collectSnapshot()
                    val detail = detailedCollector.collectCategory(category, snap, batteryTracking.value)
                    _uiState.value = _uiState.value.copy(
                        reports = replaceCategoryReport(_uiState.value.reports, detail)
                    )
                }
            }
        }
    }

    fun toggleCategoryExpanded(category: DeviceInfoCategory) {
        val cur = _uiState.value.expandedCategoryIds
        val expanding = !cur.contains(category.id)
        val next = if (!expanding) {
            if (category == DeviceInfoCategory.SENSORS) stopLiveSensor()
            cur - category.id
        } else {
            cur + category.id
        }
        _uiState.value = _uiState.value.copy(expandedCategoryIds = next)
        if (expanding) {
            val existing = _uiState.value.reports.firstOrNull { it.category == category }
            if (existing == null || existing.rows.isEmpty()) {
                viewModelScope.launch(Dispatchers.Default) {
                    val latest = _uiState.value
                    val snap = if (latest.snapshot.device.model.isNotBlank()) latest.snapshot else collector.collectSnapshot()
                    val detail = detailedCollector.collectCategory(category, snap, batteryTracking.value)
                    _uiState.value = _uiState.value.copy(
                        reports = replaceCategoryReport(_uiState.value.reports, detail)
                    )
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        if (query.isNotBlank()) {
            val missingRows = _uiState.value.reports.size < DeviceInfoCategory.entries.size ||
                _uiState.value.reports.any { it.rows.isEmpty() }
            if (missingRows) {
                viewModelScope.launch(Dispatchers.Default) {
                    val snap = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
                    val allReports = detailedCollector.collectAll(snap, batteryTracking.value)
                    _uiState.value = _uiState.value.copy(reports = allReports)
                }
            }
        }
    }

    fun toggleChargeGuard(enabled: Boolean) {
        systemToolsPrefs.updateChargeGuard { it.copy(enabled = enabled) }
        if (enabled) ChargeGuardService.start(context) else ChargeGuardService.stop(context)
    }

    fun startLiveSensor(sensorType: Int, sensorName: String) {
        // Toggle off if tapping the already-active sensor
        val existing = _liveSensor.value
        if (existing != null && existing.sensorType == sensorType && existing.sensorName == sensorName) {
            stopLiveSensor()
            return
        }
        stopLiveSensor()
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getSensorList(sensorType).firstOrNull { it.name == sensorName }
            ?: sm.getDefaultSensor(sensorType)
            ?: return
        lastSensorEmitMs = 0L
        _liveSensor.value = LiveSensorReading(sensorName, sensorType, "Waiting for live reading…", "—", emptyList())
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastSensorEmitMs < 160L) return
                lastSensorEmitMs = now

                val formatted = event.values.take(4).mapIndexed { idx, v ->
                    val axis = when (idx) {
                        0 -> if (event.values.size == 1) "Val" else "X"
                        1 -> "Y"
                        2 -> "Z"
                        else -> "V$idx"
                    }
                    "$axis: ${String.format(Locale.US, "%.2f", v)}"
                }.joinToString("  ·  ")
                val acc = when (event.accuracy) {
                    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High"
                    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium"
                    SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low"
                    else -> "Calibrating"
                }
                val scalar = if (event.values.size >= 3) {
                    kotlin.math.sqrt(
                        event.values[0] * event.values[0] +
                            event.values[1] * event.values[1] +
                            event.values[2] * event.values[2]
                    )
                } else {
                    event.values.firstOrNull() ?: 0f
                }
                val prevHist = _liveSensor.value?.history.orEmpty()
                _liveSensor.value = LiveSensorReading(
                    sensorName = sensorName,
                    sensorType = sensorType,
                    valuesText = formatted,
                    accuracyText = acc,
                    history = (prevHist + scalar).takeLast(28)
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        activeSensorListener = listener
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    fun stopLiveSensor() {
        val listener = activeSensorListener ?: return
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sm?.unregisterListener(listener)
        activeSensorListener = null
        _liveSensor.value = null
    }

    override fun onCleared() {
        stopLiveSensor()
        super.onCleared()
    }

    fun openBatteryHistory(open: Boolean) {
        _uiState.value = _uiState.value.copy(showBatteryHistoryScreen = open)
    }

    fun setLiveMonitorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setLiveMonitorEnabled(enabled)
            runCatching {
                if (enabled) LiveMonitorService.start(context) else LiveMonitorService.stop(context)
            }
        }
    }

    val userSettings = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.data.local.UserSettings())

    fun setBatteryLevelAlert(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBatteryAlerts(levelEnabled = enabled) }
    }

    fun setBatteryFullAlert(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBatteryAlerts(fullEnabled = enabled) }
    }

    fun setBatteryTempAlert(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBatteryAlerts(highTempEnabled = enabled) }
    }

    private fun fullReports(snap: DeviceDashboardSnapshot): List<DeviceInfoCategoryReport> {
        val current = _uiState.value.reports
        return if (current.size == DeviceInfoCategory.entries.size && current.all { it.rows.isNotEmpty() }) {
            current
        } else {
            detailedCollector.collectAll(snap, batteryTracking.value)
        }
    }

    fun copyAllReport(): Boolean {
        val snap = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
        val reports = fullReports(snap)
        val text = detailedCollector.formatFullTextReport(reports)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newPlainText("Device Info Report", text))
        return true
    }

    fun copyAllReportAsync(onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.Default) {
                val snap = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
                detailedCollector.formatFullTextReport(fullReports(snap))
            }
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Device Info Report", text))
                onComplete(true)
            } else {
                onComplete(false)
            }
        }
    }

    fun copySingleValue(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, "$label: $value"))
    }

    fun shareFullTextReport() {
        viewModelScope.launch {
            val text = withContext(Dispatchers.Default) {
                val snap = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
                detailedCollector.formatFullTextReport(fullReports(snap))
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "A2Z DroidHub — Device Information Report")
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(Intent.createChooser(send, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun shareMarkdownReport() {
        viewModelScope.launch {
            val (snap, md) = withContext(Dispatchers.Default) {
                val s = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
                s to detailedCollector.formatMarkdownReport(s, fullReports(s))
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/markdown"
                putExtra(Intent.EXTRA_SUBJECT, "A2Z DroidHub — ${snap.device.marketingName} Specs")
                putExtra(Intent.EXTRA_TEXT, md)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(
                    Intent.createChooser(send, "Share Markdown Report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun exportAsText() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                exportHelper.exportTextFile(collector.collectSnapshot())
            }
            exportHelper.shareFile(file, "text/plain", "Share Device Info Report")
        }
    }

    fun exportAsPdf(onStatus: (String) -> Unit = {}) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val snap = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
                    val reports = fullReports(snap)
                    exportHelper.exportPdfFile(snap, reports)
                }
            }
            result.onSuccess { file ->
                onStatus("Saved PDF report (${file.name})")
                exportHelper.shareFile(file, "application/pdf", "Share Device PDF Report")
            }.onFailure { err ->
                onStatus("PDF export failed: ${err.message ?: "unknown error"}")
            }
        }
    }

    fun exportAsJson(onStatus: (String) -> Unit = {}) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val snap = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
                    val reports = fullReports(snap)
                    exportHelper.exportJsonFile(snap, reports)
                }
            }
            result.onSuccess { file ->
                onStatus("Saved JSON report (${file.name})")
                exportHelper.shareFile(file, "application/json", "Share Device JSON Report")
            }.onFailure { err ->
                onStatus("JSON export failed: ${err.message ?: "unknown error"}")
            }
        }
    }

    fun exportAsImage() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val snap = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
                val camSummary = detailedCollector.getPrimaryCameraSummary()
                exportHelper.exportShareImage(snap, cameraSummary = camSummary)
            }
            exportHelper.shareFile(file, "image/png", "Share A2Z DroidHub Spec Card")
        }
    }

    fun getAccuracyAudit(): List<AccuracyAuditItem> {
        val snap = _uiState.value.snapshot
        val tracking = batteryTracking.value
        return detailedCollector.evaluateAccuracyAudit(snap, tracking)
    }

    suspend fun getAccuracyAuditAsync(): List<AccuracyAuditItem> = withContext(Dispatchers.IO) {
        val snap = _uiState.value.snapshot.takeIf { it.device.model.isNotBlank() } ?: collector.collectSnapshot()
        val tracking = batteryTracking.value
        detailedCollector.evaluateAccuracyAudit(snap, tracking)
    }

    fun copyAccuracyReport(): String {
        val audit = getAccuracyAudit()
        val text = detailedCollector.formatAccuracyReport(audit)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Device Details Accuracy Report", text))
        return text
    }

    fun copyAccuracyReportAsync(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                val audit = getAccuracyAuditAsync()
                detailedCollector.formatAccuracyReport(audit)
            }
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Device Details Accuracy Report", text))
            onComplete()
        }
    }
}
