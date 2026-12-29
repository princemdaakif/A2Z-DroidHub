package com.example.features.widgetstudio.render

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import com.example.features.widgetstudio.data.WidgetDataCollector
import com.example.features.widgetstudio.model.WsDesignStyle
import com.example.features.widgetstudio.model.WsField
import com.example.features.widgetstudio.model.WsFontChoice
import com.example.features.widgetstudio.model.WsIconStyle
import com.example.features.widgetstudio.model.WsLiveSnapshot
import com.example.features.widgetstudio.model.WsThemeMode
import com.example.features.widgetstudio.model.WsWidgetConfig
import com.example.features.widgetstudio.model.WsWidgetKind
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure Android Canvas renderer used identically for both in-app live previews
 * and actual home-screen RemoteViews bitmaps across Android 9–16.
 * Renders all 12 original design styles, custom gradients, alpha, corner radius,
 * analog clock dials, charging indicators, progress rings, and honest sensor values.
 */
object WidgetCanvasRenderer {

    data class ResolvedPalette(
        val bgTop: Int,
        val bgBottom: Int,
        val surface: Int,
        val accent: Int,
        val accentSecondary: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val border: Int
    )

    fun resolvePalette(context: Context?, config: WsWidgetConfig): ResolvedPalette {
        val s = config.style
        val isSystemDark = context?.resources?.configuration?.uiMode
            ?.let { (it and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES }
            ?: true
        val effectiveMode = if (config.themeMode == WsThemeMode.SYSTEM) {
            if (isSystemDark) WsThemeMode.DARK else WsThemeMode.LIGHT
        } else {
            config.themeMode
        }

        // Dynamic Material You colors on Android 12+ for Pixel UI style
        val isDynamicPixel = s == WsDesignStyle.PIXEL_UI &&
            !config.useCustomColors &&
            context != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        var bgTop = if (config.useCustomColors) config.customBgTopHex.toInt() else s.bgTopHex.toInt()
        var bgBottom = if (config.useCustomColors) config.customBgBottomHex.toInt() else s.bgBottomHex.toInt()
        var surface = s.surfaceHex.toInt()
        var accent = if (config.useCustomColors) config.customAccentHex.toInt() else s.accentHex.toInt()
        val accent2 = s.accentSecondaryHex.toInt()
        var textPrimary = s.textPrimaryHex.toInt()
        var textSecondary = s.textSecondaryHex.toInt()
        var border = s.borderHex.toInt()

        if (isDynamicPixel && context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                if (effectiveMode == WsThemeMode.LIGHT) {
                    bgTop = context.getColor(android.R.color.system_accent1_50)
                    bgBottom = context.getColor(android.R.color.system_accent2_50)
                    surface = context.getColor(android.R.color.system_neutral1_0)
                    accent = context.getColor(android.R.color.system_accent1_600)
                    textPrimary = context.getColor(android.R.color.system_neutral1_900)
                    textSecondary = context.getColor(android.R.color.system_neutral2_600)
                    border = context.getColor(android.R.color.system_accent1_200)
                } else {
                    bgTop = context.getColor(android.R.color.system_neutral1_900)
                    bgBottom = context.getColor(android.R.color.system_neutral2_900)
                    surface = context.getColor(android.R.color.system_neutral1_800)
                    accent = context.getColor(android.R.color.system_accent1_200)
                    textPrimary = context.getColor(android.R.color.system_neutral1_50)
                    textSecondary = context.getColor(android.R.color.system_neutral2_200)
                    border = context.getColor(android.R.color.system_accent1_700)
                }
            }
        } else {
            when (effectiveMode) {
                WsThemeMode.LIGHT -> if (!config.useCustomColors) {
                    bgTop = Color.parseColor("#F8FAFC")
                    bgBottom = Color.parseColor("#E2E8F0")
                    surface = Color.parseColor("#FFFFFF")
                    textPrimary = Color.parseColor("#0F172A")
                    textSecondary = Color.parseColor("#475569")
                    border = Color.parseColor("#CBD5E1")
                }
                WsThemeMode.AMOLED -> {
                    bgTop = Color.BLACK
                    bgBottom = Color.BLACK
                    surface = Color.parseColor("#0D0F14")
                    border = Color.parseColor("#202530")
                    textPrimary = Color.WHITE
                }
                else -> {}
            }
        }

        val alphaFactor = config.alphaPercent.coerceIn(25, 100) / 100f
        bgTop = applyAlpha(bgTop, alphaFactor)
        bgBottom = applyAlpha(bgBottom, alphaFactor)
        surface = applyAlpha(surface, (alphaFactor * 0.92f).coerceIn(0.18f, 1f))

        return ResolvedPalette(bgTop, bgBottom, surface, accent, accent2, textPrimary, textSecondary, border)
    }

    fun render(
        context: Context?,
        config: WsWidgetConfig,
        snapshot: WsLiveSnapshot,
        widthPx: Int,
        heightPx: Int,
        omitLiveClockText: Boolean = false
    ): Bitmap {
        val w = widthPx.coerceIn(160, 1280)
        val h = heightPx.coerceIn(120, 1280)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pal = resolvePalette(context, config)
        val density = context?.resources?.displayMetrics?.density ?: 2.5f
        val dp = { v: Float -> (v * density).coerceAtLeast(1f) }
        val minSide = min(w, h).toFloat()
        val pad = dp(config.spacingDp.toFloat()).coerceAtMost(minSide * 0.14f)
        val cornerPx = dp(config.cornerRadiusDp.toFloat()).coerceAtMost(minSide * 0.32f)
        val typeface = resolveTypeface(config.font)
        val fs = config.fontSizeScale.coerceIn(0.75f, 1.35f)
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())

        // Background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(rect, cornerPx, cornerPx, bgPaint)

        // Clip decorative overlays to widget bounds
        canvas.save()
        val clipPath = Path().apply { addRoundRect(rect, cornerPx, cornerPx, Path.Direction.CW) }
        canvas.clipPath(clipPath)

        // Style-specific signature textures
        when (config.style) {
            WsDesignStyle.NOTHING_OS -> drawDotMatrixOverlay(canvas, w, h, pal.textSecondary)
            WsDesignStyle.CYBERPUNK -> drawCyberGridOverlay(canvas, w, h, pal.accent, pal.accentSecondary)
            WsDesignStyle.COLOR_OS -> drawColorOsAuroraGlass(canvas, w, h, pal.accent, pal.accentSecondary)
            WsDesignStyle.OXYGEN_OS -> drawOxygenCrystalGlass(canvas, w, h, pal.accent, pal.accentSecondary)
            WsDesignStyle.GLASSMORPHISM -> drawGlassSheen(canvas, w, h)
            else -> {}
        }

        // Render widget body based on kind
        val content = RectF(pad, pad, w - pad, h - pad)
        when (config.kind) {
            WsWidgetKind.CLOCK -> drawClockBody(canvas, content, config, snapshot, pal, typeface, fs, omitLiveClockText)
            WsWidgetKind.BATTERY -> drawBatteryBody(canvas, content, config, snapshot, pal, typeface, fs)
            WsWidgetKind.TEMPERATURE -> drawTemperatureBody(canvas, content, config, snapshot, pal, typeface, fs)
            WsWidgetKind.RAM -> drawMeterBody(
                canvas, content, "RAM", snapshot.ramUsedBytes, snapshot.ramTotalBytes,
                if (config.enabledFields.contains(WsField.CPU_USAGE)) "CPU: ${snapshot.cpuUsagePercent?.let { "$it%" } ?: "N/A"}" else null,
                pal, typeface, fs, config.iconStyle
            )
            WsWidgetKind.STORAGE -> drawMeterBody(
                canvas, content, "STORAGE", snapshot.storageUsedBytes, snapshot.storageTotalBytes,
                snapshot.storageUsedBytes?.let { used ->
                    snapshot.storageTotalBytes?.let { tot -> "Free: ${WidgetDataCollector.formatBytesCompact((tot - used).coerceAtLeast(0L))}" }
                },
                pal, typeface, fs, config.iconStyle
            )
            WsWidgetKind.NETWORK -> drawNetworkBody(canvas, content, config, snapshot, pal, typeface, fs)
            WsWidgetKind.DEVICE_INFO -> drawDeviceInfoBody(canvas, content, config, snapshot, pal, typeface, fs)
            WsWidgetKind.DASHBOARD -> drawDashboardBody(canvas, content, config, snapshot, pal, typeface, fs)
        }
        canvas.restore()

        // Crisp border stroke with specular gradient on glass styles
        val isGlass = config.style in setOf(WsDesignStyle.COLOR_OS, WsDesignStyle.OXYGEN_OS, WsDesignStyle.GLASSMORPHISM)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = when (config.style) {
                WsDesignStyle.CYBERPUNK -> 3.5f
                WsDesignStyle.COLOR_OS, WsDesignStyle.OXYGEN_OS, WsDesignStyle.GLASSMORPHISM -> 2.4f
                else -> 2f
            }
            if (isGlass) {
                shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    Color.argb(145, 255, 255, 255),
                    applyAlpha(pal.border, 0.55f),
                    Shader.TileMode.CLAMP
                )
            } else {
                color = if (config.style == WsDesignStyle.CYBERPUNK) applyAlpha(pal.accent, 0.85f) else applyAlpha(pal.border, 0.72f)
            }
        }
        val inset = borderPaint.strokeWidth / 2f
        canvas.drawRoundRect(RectF(inset, inset, w - inset, h - inset), cornerPx, cornerPx, borderPaint)

        return bitmap
    }

    private fun drawClockBody(
        canvas: Canvas,
        r: RectF,
        config: WsWidgetConfig,
        snap: WsLiveSnapshot,
        pal: ResolvedPalette,
        tf: Typeface,
        fs: Float,
        omitLiveClockText: Boolean
    ) {
        val showAnalog = config.useAnalogClock || config.enabledFields.contains(WsField.ANALOG_CLOCK)
        val isWide = r.width() > r.height() * 1.4f
        if (showAnalog) {
            val dialSize = min(r.height(), if (isWide) r.width() * 0.48f else r.width()) * 0.92f
            val cx = if (isWide) r.left + dialSize / 2f else r.centerX()
            val cy = r.centerY()
            drawAnalogClock(canvas, cx, cy, dialSize / 2f, snap, pal)
            if (isWide) {
                val tx = r.left + dialSize + r.width() * 0.06f
                val subLines = buildList {
                    if (WsField.DATE in config.enabledFields) add(snap.dateText)
                    if (WsField.BATTERY_PERCENT in config.enabledFields) add("BAT ${snap.batteryPercent?.let { "$it%" } ?: "N/A"}")
                    if (WsField.WEATHER in config.enabledFields && config.enableWeatherLookup) {
                        add(snap.weatherTempC?.let { "${it.toInt()}°C ${snap.weatherSummary.orEmpty()}" } ?: "Weather off")
                    }
                    if (WsField.CALENDAR_NEXT in config.enabledFields) {
                        add(snap.nextCalendarEvent ?: if (snap.calendarPermissionMissing) "Calendar perm" else "No event")
                    }
                }
                drawStackedText(canvas, tx, r.centerY(), r.right - tx, snap.timeText, subLines, pal, tf, fs, omitTitle = omitLiveClockText)
            }
        } else {
            val subLines = buildList {
                if (WsField.DATE in config.enabledFields) add(snap.dateText)
                val extras = mutableListOf<String>()
                if (WsField.BATTERY_PERCENT in config.enabledFields) extras.add("BAT ${snap.batteryPercent?.let { "$it%" } ?: "N/A"}")
                if (WsField.BATTERY_TEMP in config.enabledFields) extras.add(snap.batteryTempC?.let { "${"%.1f".format(it)}°C" } ?: "Temp N/A")
                if (WsField.NETWORK_TYPE in config.enabledFields) extras.add(snap.networkType)
                if (extras.isNotEmpty()) add(extras.joinToString("  •  "))
                if (WsField.WEATHER in config.enabledFields && config.enableWeatherLookup) {
                    add(snap.weatherTempC?.let { "${it.toInt()}°C ${snap.weatherSummary.orEmpty()}" } ?: "Weather N/A")
                }
                if (WsField.CALENDAR_NEXT in config.enabledFields) {
                    add(snap.nextCalendarEvent ?: if (snap.calendarPermissionMissing) "Allow Calendar" else "No upcoming")
                }
            }
            val titleSize = (min(r.height() * 0.44f, r.width() * 0.24f) * fs).coerceAtLeast(22f)
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.textPrimary
                textSize = titleSize
                typeface = Typeface.create(tf, Typeface.BOLD)
                textAlign = Paint.Align.LEFT
            }
            if (!omitLiveClockText) {
                canvas.drawText(snap.timeText, r.left + 4f, r.top + titleSize * 1.05f, titlePaint)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.textSecondary
                textSize = (min(r.height() * 0.14f, 34f) * fs).coerceAtLeast(15f)
                typeface = tf
            }
            var y = if (omitLiveClockText) r.bottom - (subLines.size - 1) * subPaint.textSize * 1.32f else r.top + titleSize * 1.38f + subPaint.textSize
            subLines.take(3).forEach { line ->
                canvas.drawText(ellipsize(line, r.width() - 8f, subPaint), r.left + 4f, y, subPaint)
                y += subPaint.textSize * 1.32f
            }
        }
    }

    private fun drawBatteryBody(
        canvas: Canvas,
        r: RectF,
        config: WsWidgetConfig,
        snap: WsLiveSnapshot,
        pal: ResolvedPalette,
        tf: Typeface,
        fs: Float
    ) {
        val pct = snap.batteryPercent
        val ringColor = when {
            snap.isCharging -> Color.parseColor("#22C55E")
            (pct ?: 50) <= 20 -> Color.parseColor("#EF4444")
            else -> pal.accent
        }
        val isWide = r.width() > r.height() * 1.55f
        val ringRadius = (min(r.height(), if (isWide) r.height() else r.width()) * 0.36f)
        val cx = if (isWide) r.left + ringRadius + 14f else r.centerX()
        val cy = if (isWide) r.centerY() else r.top + ringRadius + 10f
        val stroke = (ringRadius * 0.18f).coerceAtLeast(8f)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = applyAlpha(pal.border, 0.45f)
        }
        val arcRect = RectF(cx - ringRadius, cy - ringRadius, cx + ringRadius, cy + ringRadius)
        canvas.drawOval(arcRect, trackPaint)

        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            color = ringColor
        }
        val sweep = ((pct ?: 0) / 100f) * 360f
        canvas.drawArc(arcRect, -90f, sweep, false, valPaint)

        val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textPrimary
            textSize = (ringRadius * 0.54f * fs).coerceAtLeast(18f)
            typeface = Typeface.create(tf, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(pct?.let { "$it%" } ?: "N/A", cx, cy + pctPaint.textSize * 0.35f, pctPaint)

        if (snap.isCharging && config.iconStyle != WsIconStyle.NONE) {
            val bolt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ringColor
                textSize = ringRadius * 0.36f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("⚡", cx, cy - ringRadius * 0.38f, bolt)
        }

        val infoLines = buildList {
            if (WsField.CHARGING_STATUS in config.enabledFields) add(snap.chargingSource)
            if (WsField.BATTERY_TEMP in config.enabledFields) add(snap.batteryTempC?.let { "Temp ${"%.1f".format(it)}°C" } ?: "Temp N/A")
        }
        if (isWide) {
            val tx = cx + ringRadius + 24f
            drawStackedText(canvas, tx, r.centerY(), r.right - tx, "BATTERY", infoLines, pal, tf, fs)
        } else {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.textSecondary
                textSize = (min(r.height() * 0.11f, 24f) * fs).coerceAtLeast(14f)
                typeface = tf
                textAlign = Paint.Align.CENTER
            }
            var y = cy + ringRadius + p.textSize * 1.4f
            infoLines.take(2).forEach { line ->
                canvas.drawText(ellipsize(line, r.width(), p), r.centerX(), y, p)
                y += p.textSize * 1.28f
            }
        }
    }

    private fun drawTemperatureBody(
        canvas: Canvas,
        r: RectF,
        config: WsWidgetConfig,
        snap: WsLiveSnapshot,
        pal: ResolvedPalette,
        tf: Typeface,
        fs: Float
    ) {
        val batTemp = snap.batteryTempC
        val devTemp = snap.deviceTempC
        val tempColor = when {
            (batTemp ?: 30f) >= 42f -> Color.parseColor("#EF4444")
            (batTemp ?: 30f) >= 37f -> Color.parseColor("#F59E0B")
            else -> pal.accent
        }
        drawHeaderChip(canvas, r.left, r.top, "THERMAL", tempColor, pal, tf)
        val bigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tempColor
            textSize = (min(r.height() * 0.36f, r.width() * 0.2f) * fs).coerceAtLeast(22f)
            typeface = Typeface.create(tf, Typeface.BOLD)
        }
        val mainStr = batTemp?.let { "${"%.1f".format(it)}°C" } ?: "N/A"
        canvas.drawText(mainStr, r.left, r.centerY() + bigPaint.textSize * 0.25f, bigPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textSecondary
            textSize = (min(r.height() * 0.14f, 24f) * fs).coerceAtLeast(14f)
            typeface = tf
        }
        val devStr = devTemp?.let { "SoC ${"%.1f".format(it)}°C" } ?: (snap.thermalLabel?.let { "State: $it" } ?: "CPU sensor restricted")
        canvas.drawText(ellipsize(devStr, r.width(), subPaint), r.left, r.bottom - 6f, subPaint)
    }

    private fun drawMeterBody(
        canvas: Canvas,
        r: RectF,
        label: String,
        used: Long?,
        total: Long?,
        subLine: String?,
        pal: ResolvedPalette,
        tf: Typeface,
        fs: Float,
        iconStyle: WsIconStyle
    ) {
        val ratio = if (used != null && total != null && total > 0L) (used.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
        val pct = ratio?.let { (it * 100).toInt() }
        if (iconStyle != WsIconStyle.NONE) {
            drawHeaderChip(canvas, r.left, r.top, label, pal.accent, pal, tf)
        }
        val bigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textPrimary
            textSize = (min(r.height() * 0.34f, r.width() * 0.22f) * fs).coerceAtLeast(22f)
            typeface = Typeface.create(tf, Typeface.BOLD)
        }
        canvas.drawText(pct?.let { "$it%" } ?: "N/A", r.left, r.centerY() + 8f, bigPaint)

        val barTop = r.centerY() + bigPaint.textSize * 0.55f
        val barHeight = (r.height() * 0.11f).coerceIn(10f, 22f)
        val track = RectF(r.left, barTop, r.right, barTop + barHeight)
        canvas.drawRoundRect(track, barHeight / 2f, barHeight / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = applyAlpha(pal.border, 0.55f) })
        if (ratio != null) {
            val fill = RectF(r.left, barTop, r.left + r.width() * ratio, barTop + barHeight)
            canvas.drawRoundRect(fill, barHeight / 2f, barHeight / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent })
        }

        val infoText = buildString {
            if (used != null && total != null) {
                append("${WidgetDataCollector.formatBytesCompact(used)} / ${WidgetDataCollector.formatBytesCompact(total)}")
            } else {
                append("Unavailable")
            }
            if (!subLine.isNullOrBlank()) append(" • $subLine")
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textSecondary
            textSize = (min(r.height() * 0.12f, 22f) * fs).coerceAtLeast(13f)
            typeface = tf
        }
        canvas.drawText(ellipsize(infoText, r.width(), subPaint), r.left, r.bottom - 4f, subPaint)
    }

    private fun drawNetworkBody(
        canvas: Canvas,
        r: RectF,
        config: WsWidgetConfig,
        snap: WsLiveSnapshot,
        pal: ResolvedPalette,
        tf: Typeface,
        fs: Float
    ) {
        val statusColor = if (snap.internetConnected) Color.parseColor("#22C55E") else Color.parseColor("#EF4444")
        drawHeaderChip(canvas, r.left, r.top, if (snap.internetConnected) "ONLINE" else "OFFLINE", statusColor, pal, tf)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textPrimary
            textSize = (min(r.height() * 0.28f, r.width() * 0.16f) * fs).coerceAtLeast(20f)
            typeface = Typeface.create(tf, Typeface.BOLD)
        }
        canvas.drawText(snap.networkType, r.left, r.centerY() + 10f, titlePaint)

        // Real Wi-Fi signal bars on right if Wi-Fi is active
        val bars = snap.wifiSignalLevel
        if (bars != null && config.iconStyle != WsIconStyle.NONE) {
            val barW = 10f
            val gap = 6f
            val baseX = r.right - (4 * (barW + gap))
            val baseY = r.centerY() + 12f
            for (i in 0 until 4) {
                val bh = 14f + i * 10f
                val active = i <= bars
                canvas.drawRoundRect(
                    RectF(baseX + i * (barW + gap), baseY - bh, baseX + i * (barW + gap) + barW, baseY),
                    4f, 4f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (active) pal.accent else applyAlpha(pal.border, 0.5f) }
                )
            }
        }

        val details = buildList {
            if (WsField.WIFI_SIGNAL in config.enabledFields && snap.wifiSignalDbm != null) add("${snap.wifiSignalDbm} dBm")
            if (WsField.MOBILE_INFO in config.enabledFields && !snap.mobileCarrier.isNullOrBlank()) add(snap.mobileCarrier)
            if (WsField.DATA_USAGE in config.enabledFields && snap.dataUsageBytes != null) add("Data ${WidgetDataCollector.formatBytesCompact(snap.dataUsageBytes)}")
        }.joinToString("  •  ").ifBlank { if (snap.internetConnected) "Validated Internet" else "No active internet" }

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textSecondary
            textSize = (min(r.height() * 0.13f, 22f) * fs).coerceAtLeast(13f)
            typeface = tf
        }
        canvas.drawText(ellipsize(details, r.width(), subPaint), r.left, r.bottom - 4f, subPaint)
    }

    private fun drawDeviceInfoBody(
        canvas: Canvas,
        r: RectF,
        config: WsWidgetConfig,
        snap: WsLiveSnapshot,
        pal: ResolvedPalette,
        tf: Typeface,
        fs: Float
    ) {
        drawHeaderChip(canvas, r.left, r.top, "DEVICE", pal.accent, pal, tf)
        val lines = buildList {
            add("${snap.manufacturer} ${snap.deviceModel}".trim().ifBlank { "Android Device" })
            add("Android ${snap.androidVersion} (API ${snap.sdkInt})")
            if (WsField.BATTERY_PERCENT in config.enabledFields) add("Battery ${snap.batteryPercent?.let { "$it%" } ?: "N/A"}")
            if (WsField.RAM_USAGE in config.enabledFields && snap.ramTotalBytes != null) add("RAM ${WidgetDataCollector.formatBytesCompact(snap.ramTotalBytes)}")
            if (WsField.STORAGE_USAGE in config.enabledFields && snap.storageTotalBytes != null) add("Storage ${WidgetDataCollector.formatBytesCompact(snap.storageTotalBytes)}")
        }
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textPrimary
            textSize = (min(r.height() * 0.18f, 30f) * fs).coerceAtLeast(18f)
            typeface = Typeface.create(tf, Typeface.BOLD)
        }
        val bodyP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textSecondary
            textSize = (min(r.height() * 0.115f, 22f) * fs).coerceAtLeast(13f)
            typeface = tf
        }
        var y = r.top + titleP.textSize * 2.15f
        lines.forEachIndexed { idx, line ->
            val p = if (idx == 0) titleP else bodyP
            if (y < r.bottom) {
                canvas.drawText(ellipsize(line, r.width(), p), r.left, y, p)
                y += p.textSize * 1.4f
            }
        }
    }

    private fun drawDashboardBody(
        canvas: Canvas,
        r: RectF,
        config: WsWidgetConfig,
        snap: WsLiveSnapshot,
        pal: ResolvedPalette,
        tf: Typeface,
        fs: Float
    ) {
        // Header row: clock + date + device tag
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textPrimary
            textSize = (min(r.height() * 0.17f, 52f) * fs).coerceAtLeast(22f)
            typeface = Typeface.create(tf, Typeface.BOLD)
        }
        canvas.drawText(snap.timeText, r.left, r.top + timePaint.textSize * 0.9f, timePaint)
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textSecondary
            textSize = (min(r.height() * 0.065f, 24f) * fs).coerceAtLeast(14f)
            typeface = tf
        }
        canvas.drawText("${snap.dateText} • ${snap.deviceModel}", r.left, r.top + timePaint.textSize * 1.38f, datePaint)

        // Responsive Metric Tiles
        val tiles = buildList {
            if (WsField.BATTERY_PERCENT in config.enabledFields) {
                add(MetricTile("BAT", snap.batteryPercent?.let { "$it%" } ?: "N/A", snap.chargingSource, (snap.batteryPercent ?: 0) / 100f))
            }
            if (WsField.BATTERY_TEMP in config.enabledFields) {
                add(MetricTile("TEMP", snap.batteryTempC?.let { "${"%.1f".format(it)}°C" } ?: "N/A", snap.thermalLabel ?: "Thermal", ((snap.batteryTempC ?: 25f) / 60f).coerceIn(0f, 1f)))
            }
            if (WsField.RAM_USAGE in config.enabledFields) {
                val ratio = if (snap.ramUsedBytes != null && snap.ramTotalBytes != null && snap.ramTotalBytes > 0) snap.ramUsedBytes.toFloat() / snap.ramTotalBytes else 0f
                add(MetricTile("RAM", "${(ratio * 100).toInt()}%", snap.ramUsedBytes?.let { WidgetDataCollector.formatBytesCompact(it) } ?: "N/A", ratio))
            }
            if (WsField.STORAGE_USAGE in config.enabledFields) {
                val ratio = if (snap.storageUsedBytes != null && snap.storageTotalBytes != null && snap.storageTotalBytes > 0) snap.storageUsedBytes.toFloat() / snap.storageTotalBytes else 0f
                add(MetricTile("DISK", "${(ratio * 100).toInt()}%", snap.storageUsedBytes?.let { WidgetDataCollector.formatBytesCompact(it) } ?: "N/A", ratio))
            }
            if (WsField.NETWORK_TYPE in config.enabledFields) {
                add(MetricTile("NET", snap.networkType, snap.wifiSignalDbm?.let { "$it dBm" } ?: (if (snap.internetConnected) "Online" else "Offline"), if (snap.internetConnected) 1f else 0f))
            }
            if (WsField.CPU_USAGE in config.enabledFields) {
                add(MetricTile("CPU", snap.cpuUsagePercent?.let { "$it%" } ?: "N/A", if (snap.cpuUsagePercent == null) "Restricted" else "Active", (snap.cpuUsagePercent ?: 0) / 100f))
            }
            if (WsField.SCREEN_TIME in config.enabledFields) {
                add(MetricTile("SCREEN", snap.screenTimeMinutes?.let { WidgetDataCollector.formatMinutes(it) } ?: "Perm", "Today", 0.5f))
            }
            if (WsField.STEP_COUNTER in config.enabledFields) {
                add(MetricTile("STEPS", snap.stepsToday?.toString() ?: "N/A", snap.stepsUnavailableReason ?: "Sensor", 0.4f))
            }
        }.take(6)

        val gridTop = r.top + timePaint.textSize * 1.68f
        val availH = (r.bottom - gridTop).coerceAtLeast(40f)
        val cols = if (r.width() > 260f) 2 else 1
        val rows = ((tiles.size + cols - 1) / cols).coerceAtLeast(1)
        val gap = 12f
        val tileW = (r.width() - gap * (cols - 1)) / cols
        val tileH = (availH - gap * (rows - 1)) / rows

        val isGlass = config.style in setOf(WsDesignStyle.COLOR_OS, WsDesignStyle.OXYGEN_OS, WsDesignStyle.GLASSMORPHISM)
        tiles.forEachIndexed { idx, tile ->
            val col = idx % cols
            val row = idx / cols
            val left = r.left + col * (tileW + gap)
            val top = gridTop + row * (tileH + gap)
            val tileRect = RectF(left, top, left + tileW, top + tileH)
            canvas.drawRoundRect(tileRect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.surface })
            if (isGlass) {
                canvas.drawRoundRect(
                    tileRect, 18f, 18f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.4f
                        color = Color.argb(66, 255, 255, 255)
                    }
                )
            }

            // Subtle progress accent bar along tile bottom edge
            val barY = top + tileH - 6f
            val barTrack = RectF(left + 12f, barY, left + tileW - 12f, barY + 3.5f)
            canvas.drawRoundRect(barTrack, 2f, 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(42, 255, 255, 255) })
            val fillW = (barTrack.width() * tile.progress.coerceIn(0f, 1f)).coerceAtLeast(if (tile.progress > 0f) 6f else 0f)
            if (fillW > 0f) {
                val fillRect = RectF(barTrack.left, barY, barTrack.left + fillW, barY + 3.5f)
                canvas.drawRoundRect(
                    fillRect, 2f, 2f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            fillRect.left, barY, fillRect.right, barY,
                            pal.accent, pal.accentSecondary, Shader.TileMode.CLAMP
                        )
                    }
                )
            }

            val lPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.accent
                textSize = (tileH * 0.22f * fs).coerceIn(11f, 18f)
                typeface = Typeface.create(tf, Typeface.BOLD)
            }
            val vPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.textPrimary
                textSize = (tileH * 0.34f * fs).coerceIn(15f, 30f)
                typeface = Typeface.create(tf, Typeface.BOLD)
            }
            val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.textSecondary
                textSize = (tileH * 0.18f * fs).coerceIn(11f, 16f)
                typeface = tf
            }
            canvas.drawText(tile.label, left + 12f, top + lPaint.textSize + 8f, lPaint)
            canvas.drawText(ellipsize(tile.value, tileW - 24f, vPaint), left + 12f, top + tileH * 0.61f, vPaint)
            canvas.drawText(ellipsize(tile.sub, tileW - 24f, sPaint), left + 12f, top + tileH - 13f, sPaint)
        }
    }

    private fun drawAnalogClock(canvas: Canvas, cx: Float, cy: Float, radius: Float, snap: WsLiveSnapshot, pal: ResolvedPalette) {
        canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.surface })
        canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = pal.border
        })
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textSecondary
            strokeWidth = 3f
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val rIn = if (i % 3 == 0) radius * 0.72f else radius * 0.82f
            canvas.drawLine(
                cx + (cos(angle) * rIn).toFloat(),
                cy + (sin(angle) * rIn).toFloat(),
                cx + (cos(angle) * radius * 0.9f).toFloat(),
                cy + (sin(angle) * radius * 0.9f).toFloat(),
                tickPaint
            )
        }
        val hourAngle = Math.toRadians((((snap.hour % 12) + snap.minute / 60f) * 30f - 90f).toDouble())
        val minAngle = Math.toRadians((snap.minute * 6f - 90f).toDouble())
        canvas.drawLine(
            cx, cy,
            cx + (cos(hourAngle) * radius * 0.50f).toFloat(),
            cy + (sin(hourAngle) * radius * 0.50f).toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.textPrimary; strokeWidth = 6f; strokeCap = Paint.Cap.ROUND }
        )
        canvas.drawLine(
            cx, cy,
            cx + (cos(minAngle) * radius * 0.72f).toFloat(),
            cy + (sin(minAngle) * radius * 0.72f).toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
        )
        canvas.drawCircle(cx, cy, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent })
    }

    private fun drawStackedText(
        canvas: Canvas,
        x: Float,
        centerY: Float,
        maxW: Float,
        title: String,
        subLines: List<String>,
        pal: ResolvedPalette,
        tf: Typeface,
        fs: Float,
        omitTitle: Boolean = false
    ) {
        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textPrimary
            textSize = (34f * fs).coerceAtLeast(18f)
            typeface = Typeface.create(tf, Typeface.BOLD)
        }
        val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textSecondary
            textSize = (18f * fs).coerceAtLeast(13f)
            typeface = tf
        }
        val blockH = tPaint.textSize + subLines.size * sPaint.textSize * 1.35f
        var y = centerY - blockH / 2f + tPaint.textSize * 0.85f
        if (!omitTitle) {
            canvas.drawText(ellipsize(title, maxW, tPaint), x, y, tPaint)
        }
        y += sPaint.textSize * 1.3f
        subLines.forEach { line ->
            canvas.drawText(ellipsize(line, maxW, sPaint), x, y, sPaint)
            y += sPaint.textSize * 1.32f
        }
    }

    private fun drawHeaderChip(canvas: Canvas, x: Float, y: Float, text: String, dotColor: Int, pal: ResolvedPalette, tf: Typeface) {
        canvas.drawCircle(x + 7f, y + 10f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor })
        canvas.drawText(
            text,
            x + 20f,
            y + 16f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.textSecondary
                textSize = 16f
                letterSpacing = 0.08f
                typeface = Typeface.create(tf, Typeface.BOLD)
            }
        )
    }

    private fun drawDotMatrixOverlay(canvas: Canvas, w: Int, h: Int, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = applyAlpha(color, 0.14f) }
        val step = 18f
        var y = step / 2f
        while (y < h) {
            var x = step / 2f
            while (x < w) {
                canvas.drawCircle(x, y, 1.8f, p)
                x += step
            }
            y += step
        }
    }

    private fun drawCyberGridOverlay(canvas: Canvas, w: Int, h: Int, accent1: Int, accent2: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(accent1, 0.10f)
            strokeWidth = 1.5f
        }
        var x = 0f
        while (x < w) {
            canvas.drawLine(x, 0f, x, h.toFloat(), p)
            x += 34f
        }
        canvas.drawLine(0f, h - 8f, w.toFloat(), h - 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(accent2, 0.7f)
            strokeWidth = 4f
        })
    }

    private fun drawGlassSheen(canvas: Canvas, w: Int, h: Int) {
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w * 0.85f, h * 0.72f,
                intArrayOf(Color.argb(62, 255, 255, 255), Color.argb(18, 255, 255, 255), Color.argb(0, 255, 255, 255)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h * 0.62f, sheen)
        // Top specular edge highlight
        canvas.drawLine(0f, 2f, w.toFloat(), 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 255, 255, 255)
            strokeWidth = 2.5f
        })
    }

    private fun drawColorOsAuroraGlass(canvas: Canvas, w: Int, h: Int, accent1: Int, accent2: Int) {
        val r1 = min(w, h).coerceAtLeast(120) * 0.95f
        val orb1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.14f, h * 0.12f, r1,
                applyAlpha(accent2, 0.48f), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(w * 0.14f, h * 0.12f, r1, orb1)

        val orb2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.88f, h * 0.88f, r1 * 0.9f,
                applyAlpha(accent1, 0.42f), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(w * 0.88f, h * 0.88f, r1 * 0.9f, orb2)
        drawGlassSheen(canvas, w, h)
    }

    private fun drawOxygenCrystalGlass(canvas: Canvas, w: Int, h: Int, accent1: Int, accent2: Int) {
        val r1 = min(w, h).coerceAtLeast(120) * 0.9f
        val crimsonGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.92f, h * 0.16f, r1,
                applyAlpha(accent1, 0.36f), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(w * 0.92f, h * 0.16f, r1, crimsonGlow)

        val coolGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.10f, h * 0.90f, r1 * 0.85f,
                applyAlpha(accent2, 0.28f), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(w * 0.10f, h * 0.90f, r1 * 0.85f, coolGlow)
        drawGlassSheen(canvas, w, h)
    }

    private fun resolveTypeface(font: WsFontChoice): Typeface = when (font) {
        WsFontChoice.DEFAULT -> Typeface.SANS_SERIF
        WsFontChoice.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        WsFontChoice.MONOSPACE, WsFontChoice.DOT_MATRIX -> Typeface.MONOSPACE
        WsFontChoice.SERIF -> Typeface.SERIF
    }

    private fun applyAlpha(color: Int, factor: Float): Int {
        val a = (Color.alpha(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun ellipsize(text: String, maxW: Float, paint: Paint): String {
        if (paint.measureText(text) <= maxW) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxW) end--
        return text.substring(0, end.coerceAtLeast(1)) + "…"
    }

    private data class MetricTile(val label: String, val value: String, val sub: String, val progress: Float)
}
