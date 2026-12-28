package com.example.features.widgetstudio.data

import android.Manifest
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.provider.CalendarContract
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.features.widgetstudio.model.WsLiveSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Collects ONLY real Android device telemetry and status.
 * Unavailable or permission-restricted metrics return null with honest status flags.
 * Never fabricates sensor values.
 */
class WidgetDataCollector(private val context: Context) {

    suspend fun collect(
        includeWeather: Boolean = false,
        store: WidgetStudioStore? = null
    ): WsLiveSnapshot = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())

        // Battery broadcast sticky intent (zero permissions required)
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val chargingSource = when {
            status == BatteryManager.BATTERY_STATUS_FULL -> "Full"
            plugged == BatteryManager.BATTERY_PLUGGED_AC -> "Fast / AC Charging"
            plugged == BatteryManager.BATTERY_PLUGGED_USB -> "USB Charging"
            plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless Charging"
            isCharging -> "Charging"
            else -> "Discharging"
        }
        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val batteryTempC = if (rawTemp != Int.MIN_VALUE && rawTemp > -200 && rawTemp < 1200) rawTemp / 10f else null

        // Device thermal status (API 29+) + readable thermal zone fallback without root
        val thermalLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                when (pm?.currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_NONE -> "Normal"
                    PowerManager.THERMAL_STATUS_LIGHT -> "Light Warm"
                    PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                    PowerManager.THERMAL_STATUS_SEVERE -> "Hot"
                    PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                    PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                    PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                    else -> null
                }
            }.getOrNull()
        } else {
            null
        }
        val deviceTempC = readReadableThermalZoneC()

        // CPU usage (honestly null if SELinux blocks /proc/stat)
        val cpuPct = readProcStatCpuPercent()

        // RAM usage
        val memInfo = ActivityManager.MemoryInfo()
        val ramOk = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.getMemoryInfo(memInfo)
            memInfo.totalMem > 0
        }.getOrDefault(false)
        val ramTotal = if (ramOk) memInfo.totalMem else null
        val ramUsed = if (ramOk) (memInfo.totalMem - memInfo.availMem).coerceAtLeast(0L) else null

        // Internal storage usage
        val (storageUsed, storageTotal) = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val free = stat.availableBytes
            (total - free).coerceAtLeast(0L) to total
        }.getOrElse { null to null }

        // Connectivity, Wi-Fi signal, Mobile carrier
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
        val internetOk = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val networkType = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }

        val wifiSignalDbm: Int? = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
            val capRssi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                caps.signalStrength.takeIf { it != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && it in -126..-1 }
            } else {
                null
            }
            capRssi ?: readWifiRssiFallback()
        } else {
            null
        }
        val wifiLevel = wifiSignalDbm?.let {
            @Suppress("DEPRECATION")
            WifiManager.calculateSignalLevel(it, 5).coerceIn(0, 4)
        }

        val mobileCarrier = runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkOperatorName?.takeIf { it.isNotBlank() }
        }.getOrNull()

        // Data usage since boot (real TrafficStats)
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val dataBytes = if (rx >= 0 && tx >= 0) rx + tx else null

        // Screen time today (UsageStats permission dependent)
        val hasUsageStats = hasUsageStatsPermission()
        val screenTimeMins = if (hasUsageStats) readTodayScreenTimeMinutes() else null

        // Step counter (hardware sensor + permission dependent)
        val pm = context.packageManager
        val hasStepSensor = pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_STEP_COUNTER)
        val hasActivityPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val cachedSteps = if (hasStepSensor && hasActivityPerm) store?.loadLastSteps() else null
        val stepsReason = when {
            !hasStepSensor -> "No step sensor"
            !hasActivityPerm -> "Perm needed"
            cachedSteps == null -> "No data yet"
            else -> null
        }

        // Next Calendar event (READ_CALENDAR permission dependent)
        val hasCalendarPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        val nextEvent = if (hasCalendarPerm) readNextCalendarEvent() else null

        // Optional Weather via keyless Open-Meteo API
        var weatherTemp: Float? = null
        var weatherSummary: String? = null
        if (includeWeather && internetOk) {
            val cached = store?.loadWeatherCache()
            if (cached != null) {
                weatherTemp = cached.first
                weatherSummary = cached.second
            } else {
                val fetched = fetchOpenMeteoWeather()
                if (fetched != null) {
                    weatherTemp = fetched.first
                    weatherSummary = fetched.second
                    store?.saveWeatherCache(fetched.first, fetched.second)
                }
            }
        }

        WsLiveSnapshot(
            timestampMs = now,
            timeText = timeFmt.format(Date(now)),
            dateText = dateFmt.format(Date(now)),
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            batteryPercent = batteryPct,
            isCharging = isCharging,
            chargingSource = chargingSource,
            batteryTempC = batteryTempC,
            deviceTempC = deviceTempC,
            thermalLabel = thermalLabel,
            cpuUsagePercent = cpuPct,
            ramUsedBytes = ramUsed,
            ramTotalBytes = ramTotal,
            storageUsedBytes = storageUsed,
            storageTotalBytes = storageTotal,
            deviceModel = Build.MODEL.orEmpty(),
            manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() },
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            networkType = networkType,
            wifiSignalDbm = wifiSignalDbm,
            wifiSignalLevel = wifiLevel,
            mobileCarrier = mobileCarrier,
            internetConnected = internetOk,
            dataUsageBytes = dataBytes,
            screenTimeMinutes = screenTimeMins,
            screenTimePermissionMissing = !hasUsageStats,
            stepsToday = cachedSteps,
            stepsUnavailableReason = stepsReason,
            weatherTempC = weatherTemp,
            weatherSummary = weatherSummary,
            nextCalendarEvent = nextEvent,
            calendarPermissionMissing = !hasCalendarPerm
        )
    }

    private fun readWifiRssiFallback(): Int? = runCatching {
        @Suppress("DEPRECATION")
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val info: WifiInfo? = wm?.connectionInfo
        info?.rssi?.takeIf { it in -126..-1 }
    }.getOrNull()

    private fun readReadableThermalZoneC(): Float? = runCatching {
        val dir = File("/sys/class/thermal")
        val zones = dir.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return@runCatching null
        for (zone in zones.take(6)) {
            val typeFile = File(zone, "type")
            val tempFile = File(zone, "temp")
            if (!tempFile.canRead()) continue
            val typeName = runCatching { typeFile.readText().trim().lowercase() }.getOrDefault("")
            if (typeName.contains("battery")) continue
            val raw = tempFile.readText().trim().toFloatOrNull() ?: continue
            val c = if (raw > 200f) raw / 1000f else raw
            if (c in 15f..110f) return@runCatching c
        }
        null
    }.getOrNull()

    private fun readProcStatCpuPercent(): Int? = runCatching {
        val statFile = File("/proc/stat")
        if (!statFile.canRead()) return@runCatching null
        val firstLine = statFile.bufferedReader().use { it.readLine() } ?: return@runCatching null
        val parts = firstLine.trim().split(Regex("\\s+"))
        if (parts.size < 5 || parts[0] != "cpu") return@runCatching null
        val values = parts.drop(1).mapNotNull { it.toLongOrNull() }
        val total = values.sum()
        val idle = values.getOrNull(3) ?: return@runCatching null
        if (total <= 0L) return@runCatching null
        val busy = (total - idle).coerceAtLeast(0L)
        ((busy * 100L) / total).toInt().coerceIn(0, 100)
    }.getOrNull()

    private fun hasUsageStatsPermission(): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return@runCatching false
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun readTodayScreenTimeMinutes(): Long? = runCatching {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return@runCatching null
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, System.currentTimeMillis())
        val totalMs = stats.orEmpty().sumOf { it.totalTimeInForeground }
        if (totalMs > 0L) totalMs / 60_000L else null
    }.getOrNull()

    private fun readNextCalendarEvent(): String? = runCatching {
        val now = System.currentTimeMillis()
        val end = now + 48 * 60 * 60 * 1000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(now.toString())
            .appendPath(end.toString())
            .build()
        val projection = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN)
        context.contentResolver.query(
            uri,
            projection,
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC"
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val title = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: "Event"
                val begin = cursor.getLong(1)
                val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                "${fmt.format(Date(begin))} $title"
            } else {
                null
            }
        }
    }.getOrNull()

    private fun fetchOpenMeteoWeather(): Pair<Float, String>? {
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) return null
        val loc = runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
        }.getOrNull() ?: return null
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${loc.latitude}&longitude=${loc.longitude}&current_weather=true"
        val client = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
        return runCatching {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string()?.take(4096) ?: return@use null
                val cw = JSONObject(body).optJSONObject("current_weather") ?: return@use null
                val temp = cw.optDouble("temperature").toFloat()
                val code = cw.optInt("weathercode", -1)
                temp to wmoSummary(code)
            }
        }.getOrNull()
    }

    companion object {
        fun formatBytesCompact(bytes: Long): String {
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            return if (gb >= 1.0) {
                String.format(Locale.US, "%.1f GB", gb)
            } else {
                val mb = bytes / (1024.0 * 1024.0)
                String.format(Locale.US, "%.0f MB", mb)
            }
        }

        fun formatMinutes(mins: Long): String {
            val h = mins / 60
            val m = mins % 60
            return if (h > 0) "${h}h ${m}m" else "${m}m"
        }

        fun wmoSummary(code: Int): String = when (code) {
            0 -> "Clear"
            1, 2 -> "Partly Cloudy"
            3 -> "Cloudy"
            45, 48 -> "Fog"
            in 51..67 -> "Rain"
            in 71..77 -> "Snow"
            in 80..82 -> "Showers"
            in 95..99 -> "Storm"
            else -> "Weather"
        }
    }
}
