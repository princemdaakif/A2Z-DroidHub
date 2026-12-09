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

    suspend fun exportShareImage(
        snap: DeviceDashboardSnapshot,
        cameraSummary: String? = null
    ): File = withContext(Dispatchers.IO) {
        val width = 1080
        val height = 1380
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Deep Obsidian canvas (#0B0C10)
        canvas.drawColor(Color.parseColor("#0B0C10"))

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#14161D") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222634")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1A1D26") }

        val cardRect = RectF(48f, 52f, width - 48f, height - 52f)
        canvas.drawRoundRect(cardRect, 40f, 40f, cardPaint)
        canvas.drawRoundRect(cardRect, 40f, 40f, borderPaint)

        // Subtle cyan-indigo top accent strip inside card
        val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                96f, 96f, width - 96f, 96f,
                intArrayOf(
                    Color.parseColor("#818CF8"),
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#2DD4BF")
                ),
                null,
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(96f, 92f, width - 96f, 100f), 4f, 4f, accentBarPaint)

        // A2Z DroidHub brand pill
        val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E2433") }
        val badgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            alpha = 110
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val badgeRect = RectF(96f, 134f, 468f, 194f)
        canvas.drawRoundRect(badgeRect, 30f, 30f, badgeFill)
        canvas.drawRoundRect(badgeRect, 30f, 30f, badgeStroke)

        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("A2Z DroidHub · Device Spec", 122f, 173f, badgeTextPaint)

        // Refresh rate pill on top right
        val hzLabel = "${snap.device.refreshInfo.maxHz} Hz"
        val hzRect = RectF(width - 252f, 134f, width - 96f, 194f)
        canvas.drawRoundRect(hzRect, 30f, 30f, badgeFill)
        canvas.drawRoundRect(hzRect, 30f, 30f, badgeStroke)
        val hzTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2DD4BF")
            textSize = 25f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(hzLabel, hzRect.centerX(), 173f, hzTextPaint)

        // Device Marketing Name + Subtitle
        val titleText = snap.device.marketingName.ifBlank { "${snap.device.brand} ${snap.device.model}" }
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F3F4F6")
            textSize = 54f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9CA3AF")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(titleText.take(26), 96f, 276f, headPaint)
        canvas.drawText(
            "${snap.device.model} · ${snap.device.androidVersion} (API ${snap.device.apiLevel}) · Patch ${snap.device.securityPatch}",
            96f,
            322f,
            subPaint
        )

        val advRam = com.example.feature.home.advertisedRamGb(snap.ram.totalBytes)
        val usableRam = com.example.feature.home.formatUnifiedStorage(snap.ram.totalBytes, 2)
        val freeStorage = com.example.feature.home.formatUnifiedStorage(snap.storage.internalFreeBytes)
        val totalStorage = com.example.feature.home.formatUnifiedStorage(snap.storage.internalTotalBytes)

        val specRows = listOf(
            Triple("PROCESSOR & GPU", "#FB923C", "${snap.cpu.socName} · ${snap.cpu.gpuRenderer}"),
            Triple("MEMORY & STORAGE", "#FBBF24", "$advRam GB RAM ($usableRam usable) · $freeStorage free / $totalStorage"),
            Triple("DISPLAY", "#38BDF8", "${snap.device.resolution} · ${snap.device.densityDpi} DPI · ${snap.device.refreshInfo.currentHz}/${snap.device.refreshInfo.maxHz} Hz"),
            Triple("CAMERA", "#FB7185", cameraSummary?.ifBlank { null } ?: "Camera2 Hardware Ready"),
            Triple("BATTERY", "#34D399", "${snap.battery.percentage}% · ${String.format(Locale.US, "%.1f°C", snap.battery.temperatureC)} · ${snap.battery.healthText}${snap.battery.designCapacityMah?.let { " · $it mAh" } ?: ""}"),
            Triple("SYSTEM & NETWORK", "#818CF8", "${snap.device.androidVersion} · ${snap.network.transportType} · Up ${snap.uptimeFormatted}")
        )

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 21f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F3F4F6")
            textSize = 31f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        var y = 374f
        specRows.forEach { (label, hex, value) ->
            val tileRect = RectF(96f, y, width - 96f, y + 126f)
            canvas.drawRoundRect(tileRect, 24f, 24f, tilePaint)
            canvas.drawRoundRect(tileRect, 24f, 24f, borderPaint)

            // Small left accent bar
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(hex) }
            canvas.drawRoundRect(RectF(116f, y + 26f, 124f, y + 100f), 4f, 4f, dotPaint)

            labelPaint.color = Color.parseColor(hex)
            canvas.drawText(label, 146f, y + 52f, labelPaint)
            canvas.drawText(value.take(48), 146f, y + 96f, valuePaint)
            y += 144f
        }

        // Clean footer timestamp
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6B7280")
            textSize = 22f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val genDate = SimpleDateFormat("yyyy-MM-dd · HH:mm", Locale.US).format(Date())
        canvas.drawText("Verified hardware report · Generated $genDate", width / 2f, height - 88f, footerPaint)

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
