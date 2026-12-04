package com.example.feature.tools

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.example.feature.home.DeviceDashboardSnapshot
import com.example.feature.home.NOT_SUPPORTED
import com.example.feature.home.formatBytes
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceExportHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun getExportsDir(): File {
        val dir = File(context.getExternalFilesDir("exports") ?: context.cacheDir, "reports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun buildTextReport(snap: DeviceDashboardSnapshot): String = buildString {
        appendLine("A2Z DroidHub — Device Report")
        appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        appendLine("Uptime: ${snap.uptimeFormatted}")
        appendLine()
        appendLine("[Device & Display]")
        appendLine("Model: ${snap.device.brand} ${snap.device.model}")
        appendLine("OS / API: ${snap.device.androidVersion} (API ${snap.device.apiLevel})")
        appendLine("Security Patch: ${snap.device.securityPatch}")
        appendLine("Build Number: ${snap.device.buildNumber}")
        appendLine("Kernel: ${snap.device.kernelVersion}")
        appendLine("Display: ${snap.device.resolution} · ${snap.device.densityDpi} DPI")
        appendLine("Refresh Rate: ${snap.device.refreshInfo.currentHz} Hz (Max ${snap.device.refreshInfo.maxHz} Hz)")
        appendLine("Root Status: ${snap.device.rootStatus}")
        appendLine()
        appendLine("[Battery]")
        appendLine("Level / State: ${snap.battery.percentage}% (${snap.battery.statusText}, ${snap.battery.plugTypeText})")
        appendLine("Temperature: ${String.format(Locale.US, "%.1f °C", snap.battery.temperatureC)}")
        appendLine("Voltage / Current / Power: ${snap.battery.voltageMv} mV · ${snap.battery.currentMa} mA · ${String.format(Locale.US, "%.2f W", snap.battery.powerWatts)}")
        appendLine("Health / Tech: ${snap.battery.healthText} · ${snap.battery.technology}")
        appendLine("Health Estimate: ${snap.battery.healthPercentEstimate?.let { "$it%" } ?: NOT_SUPPORTED}")
        appendLine("Design Capacity: ${snap.battery.designCapacityMah?.let { "$it mAh" } ?: NOT_SUPPORTED}")
        appendLine("Estimated Full Capacity: ${snap.battery.estimatedFullCapacityMah?.let { "$it mAh" } ?: NOT_SUPPORTED}")
        appendLine("Cycle Count: ${snap.battery.cycleCount?.toString() ?: NOT_SUPPORTED}")
        appendLine()
        appendLine("[Memory & Storage]")
        appendLine("RAM: ${formatBytes(snap.ram.usedBytes)} / ${formatBytes(snap.ram.totalBytes)} (${(snap.ram.usedFraction * 100).toInt()}%)")
        appendLine("Internal Storage: ${formatBytes(snap.storage.internalUsedBytes)} / ${formatBytes(snap.storage.internalTotalBytes)} (${formatBytes(snap.storage.internalFreeBytes)} free)")
        if (snap.storage.hasSdCard) {
            appendLine("SD Card: ${formatBytes(snap.storage.sdUsedBytes)} / ${formatBytes(snap.storage.sdTotalBytes)}")
        }
        appendLine()
        appendLine("[CPU & GPU]")
        appendLine("SoC: ${snap.cpu.socName} (${snap.cpu.cores} cores · ${snap.cpu.architecture})")
        appendLine("GPU: ${snap.cpu.gpuRenderer} (${snap.cpu.gpuVendor})")
        appendLine("Core Clocks: ${snap.cpu.coreFrequenciesMhz.mapIndexed { i, f -> "C$i=${f}MHz" }.joinToString(", ")}")
        appendLine()
        appendLine("[Network & DNS]")
        appendLine("Connection: ${snap.network.transportType} (${snap.network.signalStrengthText})")
        appendLine("Local IP: ${snap.network.localIpAddress}")
        appendLine("Private DNS: ${snap.network.privateDnsMode} (${snap.network.privateDnsHost})")
        appendLine()
        appendLine("[Sensors (${snap.sensors.size})]")
        snap.sensors.take(25).forEach { s ->
            appendLine("- ${s.name} (${s.vendor}) · ${s.typeName}")
        }
    }

    suspend fun exportTextFile(snap: DeviceDashboardSnapshot): File = withContext(Dispatchers.IO) {
        val file = File(getExportsDir(), "A2Z_Device_Report_${timestamp()}.txt")
        file.writeText(buildTextReport(snap))
        file
    }

    suspend fun exportShareImage(snap: DeviceDashboardSnapshot): File = withContext(Dispatchers.IO) {
        val width = 1080
        val height = 1350
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Clean dark Material 3 Blue-Teal spec card
        canvas.drawColor(Color.parseColor("#0F1417"))
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1B2023") }
        val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#004E60") }

        val cardRect = RectF(56f, 64f, width - 56f, height - 64f)
        canvas.drawRoundRect(cardRect, 40f, 40f, cardPaint)

        val badgeRect = RectF(100f, 112f, 480f, 174f)
        canvas.drawRoundRect(badgeRect, 20f, 20f, chipPaint)

        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B7EAFF")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("A2Z DroidHub · Specs", 132f, 153f, badgeTextPaint)

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DFE3E6")
            textSize = 52f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C0C8CC")
            textSize = 27f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val rowLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5ED4F7")
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val rowValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DFE3E6")
            textSize = 33f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        canvas.drawText("${snap.device.brand} ${snap.device.model}", 100f, 254f, headPaint)
        canvas.drawText(
            "${snap.device.androidVersion} · API ${snap.device.apiLevel} · Patch ${snap.device.securityPatch}",
            100f,
            302f,
            subPaint
        )

        val rows = listOf(
            "Processor & GPU" to "${snap.cpu.socName} · ${snap.cpu.gpuRenderer}",
            "Memory" to "${formatBytes(snap.ram.usedBytes)} / ${formatBytes(snap.ram.totalBytes)} (${(snap.ram.usedFraction * 100).toInt()}%)",
            "Storage" to "${formatBytes(snap.storage.internalUsedBytes)} / ${formatBytes(snap.storage.internalTotalBytes)}",
            "Battery" to "${snap.battery.percentage}% · ${String.format(Locale.US, "%.1f°C", snap.battery.temperatureC)} · ${snap.battery.healthText}",
            "Display" to "${snap.device.resolution} · ${snap.device.refreshInfo.currentHz} / ${snap.device.refreshInfo.maxHz} Hz",
            "Private DNS" to "${snap.network.privateDnsMode} · ${snap.network.privateDnsHost}",
            "Uptime" to snap.uptimeFormatted
        )

        var y = 398f
        rows.forEach { (k, v) ->
            canvas.drawText(k, 100f, y, rowLabelPaint)
            canvas.drawText(v.take(46), 100f, y + 42f, rowValuePaint)
            y += 116f
        }

        val file = File(getExportsDir(), "A2Z_Device_Card_${timestamp()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 96, it) }
        bitmap.recycle()
        file
    }

    fun shareFile(file: File, mimeType: String, title: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    suspend fun extractApk(sourceApkPath: String, appLabel: String, versionName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(sourceApkPath)
                require(src.exists() && src.canRead()) { "Source APK cannot be read." }
                val dir = File(context.getExternalFilesDir("extracted_apks") ?: context.cacheDir, "apks")
                if (!dir.exists()) dir.mkdirs()
                val safeName = "${appLabel}_${versionName}".replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val dest = File(dir, "$safeName.apk")
                src.copyTo(dest, overwrite = true)
                dest
            }
        }
}
