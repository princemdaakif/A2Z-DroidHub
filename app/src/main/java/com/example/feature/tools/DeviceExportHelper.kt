package com.example.feature.tools

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.feature.home.DeviceDashboardSnapshot
import com.example.feature.home.DeviceInfoCategoryReport
import com.example.feature.home.NOT_SUPPORTED
import com.example.feature.home.advertisedRamGb
import com.example.feature.home.formatBytes
import com.example.feature.home.formatUnifiedStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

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

    fun buildJsonReport(
        snap: DeviceDashboardSnapshot,
        reports: List<DeviceInfoCategoryReport> = emptyList()
    ): String {
        val generatedIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date())
        val root = JSONObject().apply {
            put("app", "A2Z DroidHub")
            put("schemaVersion", 1)
            put("generatedAt", generatedIso)
            put("uptime", snap.uptimeFormatted)
            put("uptimeMs", snap.uptimeMs)

            put("device", JSONObject().apply {
                put("marketingName", snap.device.marketingName.ifBlank { "${snap.device.brand} ${snap.device.model}" })
                put("brand", snap.device.brand)
                put("model", snap.device.model)
                put("androidVersion", snap.device.androidVersion)
                put("apiLevel", snap.device.apiLevel)
                put("securityPatch", snap.device.securityPatch)
                put("buildNumber", snap.device.buildNumber)
                put("kernelVersion", snap.device.kernelVersion)
                put("resolution", snap.device.resolution)
                put("densityDpi", snap.device.densityDpi)
                put("refreshRateCurrentHz", snap.device.refreshInfo.currentHz)
                put("refreshRateMaxHz", snap.device.refreshInfo.maxHz)
                put("rootStatus", snap.device.rootStatus)
            })

            put("battery", JSONObject().apply {
                put("percentage", snap.battery.percentage)
                put("status", snap.battery.statusText)
                put("plugType", snap.battery.plugTypeText)
                put("temperatureC", snap.battery.temperatureC.toDouble())
                put("voltageMv", snap.battery.voltageMv)
                put("currentMa", snap.battery.currentMa)
                put("powerWatts", snap.battery.powerWatts.toDouble())
                put("health", snap.battery.healthText)
                put("technology", snap.battery.technology)
                put("healthPercentEstimate", snap.battery.healthPercentEstimate ?: JSONObject.NULL)
                put("designCapacityMah", snap.battery.designCapacityMah ?: JSONObject.NULL)
                put("estimatedFullCapacityMah", snap.battery.estimatedFullCapacityMah ?: JSONObject.NULL)
                put("cycleCount", snap.battery.cycleCount ?: JSONObject.NULL)
            })

            put("memory", JSONObject().apply {
                put("ramUsedBytes", snap.ram.usedBytes)
                put("ramTotalBytes", snap.ram.totalBytes)
                put("ramUsedFraction", snap.ram.usedFraction.toDouble())
                put("ramAdvertisedGb", advertisedRamGb(snap.ram.totalBytes))
                put("storageInternalUsedBytes", snap.storage.internalUsedBytes)
                put("storageInternalFreeBytes", snap.storage.internalFreeBytes)
                put("storageInternalTotalBytes", snap.storage.internalTotalBytes)
                put("hasSdCard", snap.storage.hasSdCard)
                if (snap.storage.hasSdCard) {
                    put("sdUsedBytes", snap.storage.sdUsedBytes)
                    put("sdTotalBytes", snap.storage.sdTotalBytes)
                }
            })

            put("cpuGpu", JSONObject().apply {
                put("socName", snap.cpu.socName)
                put("cores", snap.cpu.cores)
                put("architecture", snap.cpu.architecture)
                put("gpuRenderer", snap.cpu.gpuRenderer)
                put("gpuVendor", snap.cpu.gpuVendor)
                val freqs = JSONArray()
                snap.cpu.coreFrequenciesMhz.forEach { freqs.put(it) }
                put("coreFrequenciesMhz", freqs)
            })

            put("network", JSONObject().apply {
                put("transportType", snap.network.transportType)
                put("signalStrength", snap.network.signalStrengthText)
                put("localIpAddress", snap.network.localIpAddress)
                put("privateDnsMode", snap.network.privateDnsMode)
                put("privateDnsHost", snap.network.privateDnsHost)
            })

            put("sensorsCount", snap.sensors.size)
            val sensorsArray = JSONArray()
            snap.sensors.forEach { sensor ->
                sensorsArray.put(JSONObject().apply {
                    put("name", sensor.name)
                    put("vendor", sensor.vendor)
                    put("type", sensor.typeName)
                })
            }
            put("sensors", sensorsArray)

            if (reports.isNotEmpty()) {
                val categoriesArray = JSONArray()
                reports.forEach { report ->
                    val rowsArray = JSONArray()
                    report.rows.forEach { row ->
                        rowsArray.put(JSONObject().apply {
                            put("label", row.label)
                            put("value", row.value)
                            put("source", row.source.name)
                        })
                    }
                    categoriesArray.put(JSONObject().apply {
                        put("id", report.category.id)
                        put("title", report.category.title)
                        put("summary", report.summary)
                        put("rows", rowsArray)
                    })
                }
                put("categories", categoriesArray)
            }
        }
        return root.toString(2)
    }

    suspend fun exportJsonFile(
        snap: DeviceDashboardSnapshot,
        reports: List<DeviceInfoCategoryReport> = emptyList()
    ): File = withContext(Dispatchers.IO) {
        val file = File(getExportsDir(), "A2Z_Device_Report_${timestamp()}.json")
        file.writeText(buildJsonReport(snap, reports))
        file
    }

    internal fun buildReportSections(
        snap: DeviceDashboardSnapshot,
        reports: List<DeviceInfoCategoryReport> = emptyList()
    ): List<Pair<String, List<Pair<String, String>>>> = if (reports.isNotEmpty()) {
        reports.map { report ->
            report.category.title to report.rows.map { it.label to it.value }
        }
    } else {
        listOf(
            "Device & Display" to listOf(
                "Model" to "${snap.device.brand} ${snap.device.model}",
                "OS / API" to "${snap.device.androidVersion} (API ${snap.device.apiLevel})",
                "Security Patch" to snap.device.securityPatch,
                "Build Number" to snap.device.buildNumber,
                "Kernel" to snap.device.kernelVersion,
                "Display" to "${snap.device.resolution} · ${snap.device.densityDpi} DPI",
                "Refresh Rate" to "${snap.device.refreshInfo.currentHz} Hz (Max ${snap.device.refreshInfo.maxHz} Hz)",
                "Root Status" to snap.device.rootStatus
            ),
            "Battery" to listOf(
                "Level / State" to "${snap.battery.percentage}% (${snap.battery.statusText}, ${snap.battery.plugTypeText})",
                "Temperature" to String.format(Locale.US, "%.1f °C", snap.battery.temperatureC),
                "Voltage / Current" to "${snap.battery.voltageMv} mV · ${snap.battery.currentMa} mA",
                "Power" to String.format(Locale.US, "%.2f W", snap.battery.powerWatts),
                "Health / Tech" to "${snap.battery.healthText} · ${snap.battery.technology}",
                "Design Capacity" to (snap.battery.designCapacityMah?.let { "$it mAh" } ?: NOT_SUPPORTED),
                "Cycle Count" to (snap.battery.cycleCount?.toString() ?: NOT_SUPPORTED)
            ),
            "CPU & GPU" to listOf(
                "SoC" to "${snap.cpu.socName} (${snap.cpu.cores} cores · ${snap.cpu.architecture})",
                "GPU" to "${snap.cpu.gpuRenderer} (${snap.cpu.gpuVendor})",
                "Core Clocks" to snap.cpu.coreFrequenciesMhz.mapIndexed { i, f -> "C$i=${f}MHz" }.joinToString(", ")
            ),
            "Network & DNS" to listOf(
                "Connection" to "${snap.network.transportType} (${snap.network.signalStrengthText})",
                "Local IP" to snap.network.localIpAddress,
                "Private DNS" to "${snap.network.privateDnsMode} (${snap.network.privateDnsHost})"
            ),
            "Sensors (${snap.sensors.size})" to snap.sensors.take(30).map { s ->
                s.name to "${s.vendor} · ${s.typeName}"
            }
        )
    }

    suspend fun exportPdfFile(
        snap: DeviceDashboardSnapshot,
        reports: List<DeviceInfoCategoryReport> = emptyList()
    ): File = withContext(Dispatchers.IO) {
        val pageWidth = 595
        val pageHeight = 842
        val marginX = 32f
        val contentWidth = pageWidth - marginX * 2f
        val headerBottom = 112f
        val footerTop = pageHeight - 40f

        val pdf = PdfDocument()
        try {
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = pdf.startPage(pageInfo)
            var canvas = page.canvas

        val bgHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") }
        val accentLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8") }
        val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val altRowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F1F5F9") }
        val barBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E2E8F0") }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 0.6f
        }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        val generatedAt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val deviceTitle = snap.device.marketingName.ifBlank { "${snap.device.brand} ${snap.device.model}" }

        fun drawFooter(c: Canvas, pNum: Int) {
            c.drawLine(marginX, footerTop - 6f, pageWidth - marginX, footerTop - 6f, dividerPaint)
            c.drawText("A2Z DroidHub · Offline Hardware Report · $generatedAt", marginX, footerTop + 8f, footerPaint)
            val numText = "Page $pNum"
            c.drawText(numText, pageWidth - marginX - footerPaint.measureText(numText), footerTop + 8f, footerPaint)
        }

        fun drawPageHeader(c: Canvas, fullBanner: Boolean) {
            if (fullBanner) {
                c.drawRect(0f, 0f, pageWidth.toFloat(), headerBottom, bgHeaderPaint)
                c.drawRect(0f, headerBottom - 3.5f, pageWidth.toFloat(), headerBottom, accentLinePaint)
                c.drawText("A2Z DROIDHUB · HARDWARE SPECIFICATION REPORT", marginX, 34f, badgePaint)
                c.drawText(deviceTitle.take(42), marginX, 62f, titlePaint)
                c.drawText(
                    "${snap.device.brand} ${snap.device.model} · ${snap.device.androidVersion} (API ${snap.device.apiLevel}) · Patch ${snap.device.securityPatch}",
                    marginX,
                    82f,
                    subtitlePaint
                )
                c.drawText(
                    "Display ${snap.device.resolution} · ${snap.device.refreshInfo.currentHz}/${snap.device.refreshInfo.maxHz} Hz · Uptime ${snap.uptimeFormatted}",
                    marginX,
                    97f,
                    subtitlePaint
                )
            } else {
                c.drawRect(0f, 0f, pageWidth.toFloat(), 44f, bgHeaderPaint)
                c.drawRect(0f, 41.5f, pageWidth.toFloat(), 44f, accentLinePaint)
                c.drawText("A2Z DroidHub — $deviceTitle", marginX, 27f, badgePaint)
                val dateRight = generatedAt
                c.drawText(dateRight, pageWidth - marginX - subtitlePaint.measureText(dateRight), 27f, subtitlePaint)
            }
        }

        drawPageHeader(canvas, fullBanner = true)
        var y = headerBottom + 18f

        fun startNewPage() {
            drawFooter(canvas, pageNumber)
            pdf.finishPage(page)
            pageNumber += 1
            pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            page = pdf.startPage(pageInfo)
            canvas = page.canvas
            drawPageHeader(canvas, fullBanner = false)
            y = 62f
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > footerTop - 16f) {
                startNewPage()
            }
        }

        // Summary utilization card
        val summaryHeight = 82f
        val summaryRect = RectF(marginX, y, pageWidth - marginX, y + summaryHeight)
        canvas.drawRoundRect(summaryRect, 8f, 8f, cardFillPaint)
        canvas.drawRoundRect(summaryRect, 8f, 8f, cardBorderPaint)

        val storageFraction = if (snap.storage.internalTotalBytes > 0L) {
            (snap.storage.internalUsedBytes.toFloat() / snap.storage.internalTotalBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f
        val metrics = listOf(
            Triple("Battery", "${snap.battery.percentage}% · ${String.format(Locale.US, "%.1f°C", snap.battery.temperatureC)}", (snap.battery.percentage / 100f).coerceIn(0f, 1f)),
            Triple("RAM", "${formatBytes(snap.ram.usedBytes)} / ${formatBytes(snap.ram.totalBytes)}", snap.ram.usedFraction.coerceIn(0f, 1f)),
            Triple("Storage", "${formatUnifiedStorage(snap.storage.internalFreeBytes)} free / ${formatUnifiedStorage(snap.storage.internalTotalBytes)}", storageFraction)
        )
        val colGap = 14f
        val colWidth = (contentWidth - 28f - colGap * 2f) / 3f
        val barColors = listOf("#10B981", "#6366F1", "#0EA5E9")
        metrics.forEachIndexed { idx, (label, detail, fraction) ->
            val x = marginX + 14f + idx * (colWidth + colGap)
            canvas.drawText(label.uppercase(Locale.US), x, y + 22f, labelPaint)
            canvas.drawText(detail.take(26), x, y + 38f, valuePaint)
            val barTrack = RectF(x, y + 48f, x + colWidth, y + 57f)
            canvas.drawRoundRect(barTrack, 4f, 4f, barBgPaint)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(barColors[idx]) }
            val fillWidth = max(6f, colWidth * fraction)
            canvas.drawRoundRect(RectF(x, y + 48f, x + fillWidth, y + 57f), 4f, 4f, fillPaint)
            val pctText = "${(fraction * 100).toInt()}% used"
            canvas.drawText(if (idx == 0) "${snap.battery.statusText}" else pctText, x, y + 71f, footerPaint)
        }
        y += summaryHeight + 18f

        fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
            val clean = text.replace("\r", "").replace("\n", " ").trim()
            if (clean.isEmpty()) return listOf("—")
            if (paint.measureText(clean) <= maxWidth) return listOf(clean)
            val lines = mutableListOf<String>()
            val words = clean.split(" ")
            var current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = StringBuilder(candidate)
                } else {
                    if (current.isNotEmpty()) {
                        lines += current.toString()
                        current = StringBuilder()
                    }
                    if (paint.measureText(word) <= maxWidth) {
                        current.append(word)
                    } else {
                        var chunk = StringBuilder()
                        for (ch in word) {
                            if (paint.measureText(chunk.toString() + ch) > maxWidth && chunk.isNotEmpty()) {
                                lines += chunk.toString()
                                chunk = StringBuilder()
                            }
                            chunk.append(ch)
                        }
                        if (chunk.isNotEmpty()) current = chunk
                    }
                }
                if (lines.size >= 4) break
            }
            if (current.isNotEmpty() && lines.size < 4) lines += current.toString()
            return if (lines.isEmpty()) listOf("—") else lines
        }

        val sections = buildReportSections(snap, reports)

        val labelColWidth = contentWidth * 0.36f
        val valueColWidth = contentWidth - labelColWidth - 20f

        sections.forEach { (sectionTitle, rows) ->
            ensureSpace(44f)
            canvas.drawRect(marginX, y, marginX + 4f, y + 14f, accentLinePaint)
            canvas.drawText(sectionTitle, marginX + 10f, y + 11f, sectionTitlePaint)
            y += 20f

            rows.forEachIndexed { rowIndex, (key, value) ->
                val wrappedVal = wrapText(value, valuePaint, valueColWidth)
                val rowHeight = max(17f, wrappedVal.size * 11.5f + 6f)
                if (y + rowHeight > footerTop - 14f) {
                    startNewPage()
                    canvas.drawRect(marginX, y, marginX + 4f, y + 14f, accentLinePaint)
                    canvas.drawText("$sectionTitle (cont.)", marginX + 10f, y + 11f, sectionTitlePaint)
                    y += 20f
                }
                if (rowIndex % 2 == 0) {
                    canvas.drawRect(marginX, y, pageWidth - marginX, y + rowHeight, altRowPaint)
                }
                canvas.drawText(key.take(34), marginX + 6f, y + 12f, labelPaint)
                wrappedVal.forEachIndexed { lineIdx, line ->
                    canvas.drawText(line, marginX + labelColWidth + 10f, y + 12f + lineIdx * 11.5f, valuePaint)
                }
                y += rowHeight
                canvas.drawLine(marginX, y, pageWidth - marginX, y, dividerPaint)
            }
            y += 14f
        }

            drawFooter(canvas, pageNumber)
            pdf.finishPage(page)

            val file = File(getExportsDir(), "A2Z_Device_Report_${timestamp()}.pdf")
            FileOutputStream(file).use { out -> pdf.writeTo(out) }
            file
        } finally {
            runCatching { pdf.close() }
        }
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
