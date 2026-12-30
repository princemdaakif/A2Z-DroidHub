package com.example.feature.tools.pricetracker

import android.annotation.SuppressLint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.local.PricePointEntity
import com.example.data.local.TrackedProductEntity
import com.example.core.ui.DsType
import com.example.ui.theme.SyncModalSystemBars
import org.json.JSONObject
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductDetailScreen(
    product: TrackedProductEntity,
    extraConfig: ProductExtraConfig,
    points: List<PricePointEntity>,
    selectedRange: PriceHistoryRange,
    isRefreshing: Boolean,
    onBack: () -> Unit,
    onSelectRange: (PriceHistoryRange) -> Unit,
    onRefreshNow: () -> Unit,
    onOpenBuyLink: () -> Unit,
    onCompareAcrossStores: (String) -> Unit,
    onOpenCalculatorWithProduct: (TrackedProductEntity) -> Unit,
    onApplyBrowserCapture: (
        title: String?,
        price: Double,
        mrp: Double?,
        inStock: Boolean,
        customCssSelector: String,
        observedText: String
    ) -> Unit,
    onToggleWatchlist: () -> Unit,
    onTogglePaused: () -> Unit,
    onToggleAlert: () -> Unit,
    onToggleBackInStockAlert: (Boolean) -> Unit,
    onTogglePriceIncreaseAlert: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onNotify: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val platform = ShoppingPlatform.fromStored(product.platform)
    val storeAccent = PtPalette.storeAccent(platform)
    val filteredPoints = remember(points, selectedRange) {
        PriceParsingAndAlertRules.filterHistoryByRange(points, selectedRange)
    }
    val offers = remember(product.offersJson) { PriceDiscountEngine.fromJson(product.offersJson) }
    var showVerifyBrowser by remember { mutableStateOf(false) }

    val low = filteredPoints.minOfOrNull { it.price } ?: product.lowestPrice
    val high = filteredPoints.maxOfOrNull { it.price } ?: product.highestPrice
    val avg = if (filteredPoints.isNotEmpty()) filteredPoints.map { it.price }.average() else product.currentPrice
    val buyScore = remember(product.currentPrice, low, avg, high, product.originalPrice) {
        PriceDiscountEngine.computeBuyScore(
            currentPrice = product.currentPrice,
            lowestPrice = low,
            averagePrice = avg,
            highestPrice = high,
            originalPrice = product.originalPrice
        )
    }

    val currentPrice = product.currentPrice
    val prevPrice = product.previousPrice
    val delta = if (currentPrice != null && prevPrice != null) currentPrice - prevPrice else 0.0
    val mrp = product.originalPrice
    val discountPct = if (currentPrice != null && mrp != null && mrp > currentPrice) {
        (((mrp - currentPrice) / mrp) * 100.0).roundToInt()
    } else 0

    if (showVerifyBrowser) {
        InAppBrowserVerifyDialog(
            url = product.resolvedUrl.ifBlank { product.url },
            productTitle = product.title,
            currencySymbol = product.currencySymbol,
            onDismiss = { showVerifyBrowser = false },
            onCaptured = { title, capturedPrice, capturedMrp, inStock ->
                showVerifyBrowser = false
                onApplyBrowserCapture(title, capturedPrice, capturedMrp, inStock, "", "")
            },
            onCapturedWithSelector = { title, capturedPrice, capturedMrp, inStock, selector, obsText ->
                showVerifyBrowser = false
                onApplyBrowserCapture(title, capturedPrice, capturedMrp, inStock, selector, obsText)
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PtPalette.Background)
            .testTag("pt_product_detail_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Detail Top Action Row
        item(key = "detail_top") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("pt_detail_back_btn")) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = PtPalette.TextPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = platform.displayName,
                        style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = storeAccent
                    )
                    Text(
                        text = formatRelativeTime(product.lastCheckedMs),
                        style = DsType.labelSmall,
                        color = PtPalette.TextSecondary
                    )
                }
                IconButton(onClick = onToggleWatchlist, modifier = Modifier.testTag("pt_detail_watchlist_btn")) {
                    Icon(
                        if (product.isWatchlisted) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "Toggle Watchlist",
                        tint = if (product.isWatchlisted) PtPalette.Amber else PtPalette.TextSecondary
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.testTag("pt_detail_edit_btn")) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit Rules", tint = PtPalette.TextPrimary)
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("pt_detail_delete_btn")) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Remove Product", tint = PtPalette.Rose)
                }
            }
        }

        // Hero Product Card
        item(key = "detail_hero") {
            PtGlassCard(borderColor = storeAccent.copy(alpha = 0.28f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    DetailProductThumb(
                        imageUrl = product.imageUrl,
                        title = product.title,
                        modifier = Modifier.size(84.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = product.title,
                            style = DsType.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = PtPalette.TextPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PtPillBadge(platform.displayName, storeAccent.copy(alpha = 0.16f), storeAccent)
                            PtPillBadge(
                                text = if (product.inStock) "In Stock" else "Out of Stock",
                                containerColor = if (product.inStock) PtPalette.EmeraldContainer else PtPalette.RoseContainer,
                                contentColor = if (product.inStock) PtPalette.Emerald else PtPalette.Rose
                            )
                            val isVerified = extraConfig.confidenceLabel.equals("Verified", ignoreCase = true)
                            val isPending = extraConfig.confidenceLabel.equals("Awaiting Check", ignoreCase = true)
                            PtPillBadge(
                                text = when {
                                    isPending -> "Awaiting Re-verify"
                                    isVerified -> "Verified"
                                    else -> "Estimated"
                                },
                                containerColor = if (isVerified) PtPalette.CyanContainer else PtPalette.AmberContainer,
                                contentColor = if (isVerified) PtPalette.Cyan else PtPalette.Amber
                            )
                            if (extraConfig.smartVerifyGuard) {
                                PtPillBadge("Smart Guard", PtPalette.EmeraldContainer, PtPalette.Emerald)
                            }
                            if (extraConfig.customCssSelector.isNotBlank()) {
                                PtPillBadge("Element Pinned", PtPalette.CyanContainer, PtPalette.Cyan)
                            }
                            if (extraConfig.watchTextEnabled) {
                                PtPillBadge("Text Watch", PtPalette.AmberContainer, PtPalette.Amber)
                            }
                            if (extraConfig.customCheckMinutes > 0) {
                                PtPillBadge(
                                    SmartPriceVerifier.formatCheckIntervalLabel(extraConfig.customCheckMinutes),
                                    PtPalette.SurfaceHigh,
                                    PtPalette.TextSecondary
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)

                // Price + MRP + Delta Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = currentPrice?.let { formatInr(it, product.currencySymbol) } ?: "Price Unavailable",
                                style = DsType.titleLarge.copy(
                                    fontFamily = DsType.mono.fontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = PtPalette.TextPrimary
                            )
                            if (mrp != null && currentPrice != null && mrp > currentPrice) {
                                Text(
                                    text = formatInr(mrp, product.currencySymbol),
                                    style = DsType.bodySecondary.copy(
                                        fontFamily = DsType.mono.fontFamily,
                                        textDecoration = TextDecoration.LineThrough
                                    ),
                                    color = PtPalette.TextSecondary
                                )
                            }
                        }
                        if (product.statusMessage.isNotBlank()) {
                            Text(
                                text = product.statusMessage,
                                style = DsType.labelSmall,
                                color = PtPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (discountPct > 0) {
                            PtPillBadge(
                                text = "-$discountPct% OFF",
                                containerColor = PtPalette.EmeraldContainer,
                                contentColor = PtPalette.Emerald
                            )
                        }
                        if (abs(delta) >= 1.0) {
                            val dropped = delta < 0
                            PtPillBadge(
                                text = "${if (dropped) "▼" else "▲"} ${formatInr(abs(delta), product.currencySymbol)}",
                                containerColor = if (dropped) PtPalette.EmeraldContainer else PtPalette.RoseContainer,
                                contentColor = if (dropped) PtPalette.Emerald else PtPalette.Rose
                            )
                        }
                    }
                }

                // Primary Action Buttons Row 1
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenBuyLink,
                        modifier = Modifier.weight(1f).testTag("pt_detail_open_store_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PtPalette.EmeraldDeep,
                            contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF04140E) else Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Store", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(
                        onClick = onRefreshNow,
                        enabled = !isRefreshing,
                        modifier = Modifier.weight(1f).testTag("pt_detail_refresh_btn")
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isRefreshing) "Checking…" else "Check Now", maxLines = 1, softWrap = false)
                    }
                }

                // Secondary Pro Actions Row 2: Verify in Browser + Compare Across Stores
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showVerifyBrowser = true },
                        modifier = Modifier.weight(1f).testTag("pt_detail_verify_browser_btn"),
                        border = BorderStroke(1.dp, PtPalette.Cyan.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.Language, contentDescription = null, tint = PtPalette.Cyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Verify Browser", color = PtPalette.Cyan, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { onCompareAcrossStores(product.title) },
                        modifier = Modifier.weight(1f).testTag("pt_detail_compare_btn"),
                        border = BorderStroke(1.dp, PtPalette.Indigo.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.CompareArrows, contentDescription = null, tint = PtPalette.Indigo, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Compare", color = PtPalette.Indigo, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Smart Buy Meter Card
        item(key = "detail_buy_meter") {
            val (meterColor, meterBg) = when (buyScore.rating) {
                BuyScoreRating.GREAT_BUY -> PtPalette.Emerald to PtPalette.EmeraldContainer
                BuyScoreRating.FAIR_PRICE -> PtPalette.Cyan to PtPalette.CyanContainer
                BuyScoreRating.OVERPRICED_WAIT -> PtPalette.Amber to PtPalette.AmberContainer
            }
            PtGlassCard(borderColor = meterColor.copy(alpha = 0.32f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Verified, contentDescription = null, tint = meterColor, modifier = Modifier.size(18.dp))
                        Text("Smart Buy Meter", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                    }
                    PtPillBadge(buyScore.rating.badgeText, meterBg, meterColor)
                }
                LinearProgressIndicator(
                    progress = { (buyScore.score / 100f).coerceIn(0.06f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = meterColor,
                    trackColor = PtPalette.SurfaceHigh
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buyScore.reason,
                        style = DsType.bodySecondary,
                        color = PtPalette.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${buyScore.score}/100",
                        style = DsType.monoLabel.copy(fontWeight = FontWeight.Bold),
                        color = meterColor
                    )
                }
            }
        }

        // Interactive Price History Line Chart Card
        item(key = "detail_chart") {
            PtGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.ShowChart, contentDescription = null, tint = PtPalette.Cyan, modifier = Modifier.size(18.dp))
                        Text("Price History", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    }
                    Text(
                        text = "${filteredPoints.size} pts",
                        style = DsType.monoLabel,
                        color = PtPalette.TextSecondary
                    )
                }

                // Timeframe chips: 7D, 30D, 90D, All
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PriceHistoryRange.chartRanges.forEach { range ->
                        FilterChip(
                            selected = selectedRange == range,
                            onClick = { onSelectRange(range) },
                            label = { Text(range.label, maxLines = 1, softWrap = false) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                InteractivePriceHistoryChart(
                    points = filteredPoints,
                    targetPrice = product.targetPrice,
                    currencySymbol = product.currencySymbol,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                )

                // Lowest / Average / Highest / Current 4-Column Stat Strip
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PtPalette.SurfaceAlt,
                    border = BorderStroke(1.dp, PtPalette.Border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ChartStatCell("Lowest", low, product.currencySymbol, PtPalette.Emerald, Modifier.weight(1f))
                        ChartStatCell("Average", avg, product.currencySymbol, PtPalette.Cyan, Modifier.weight(1f))
                        ChartStatCell("Highest", high, product.currencySymbol, PtPalette.Amber, Modifier.weight(1f))
                        ChartStatCell("Current", currentPrice, product.currencySymbol, PtPalette.TextPrimary, Modifier.weight(1f))
                    }
                }
            }
        }

        // Per-Product Alert Rules & Notes Card
        item(key = "detail_alerts") {
            val mode = PriceAlertMode.fromStored(product.alertMode)
            PtGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = PtPalette.Emerald, modifier = Modifier.size(18.dp))
                        Text("Alert Rules", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    }
                    TextButton(onClick = onEdit) {
                        Text("Customize", maxLines = 1, softWrap = false)
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PtPillBadge(mode.label, PtPalette.CyanContainer, PtPalette.Cyan)
                    product.targetPrice?.let {
                        PtPillBadge("Target ${formatInr(it, product.currencySymbol)}", PtPalette.EmeraldContainer, PtPalette.Emerald)
                    }
                    PtPillBadge("Drop ≥ ${product.significantDropPct}%", PtPalette.IndigoContainer, PtPalette.Indigo)
                }

                DetailToggleRow(
                    title = "Price Drop Alerts",
                    subtitle = "Notify when price drops or hits target",
                    checked = product.alertEnabled,
                    onCheckedChange = { onToggleAlert() }
                )
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                DetailToggleRow(
                    title = "Back-in-Stock Alert",
                    subtitle = "Notify immediately when out-of-stock item returns",
                    checked = extraConfig.backInStockAlert,
                    onCheckedChange = onToggleBackInStockAlert
                )
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                DetailToggleRow(
                    title = "Price Increase Alert",
                    subtitle = "Alert if price rises above current level",
                    checked = extraConfig.priceIncreaseAlert,
                    onCheckedChange = onTogglePriceIncreaseAlert
                )
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                DetailToggleRow(
                    title = "Pause Tracking",
                    subtitle = if (product.isPaused) "Background checks paused for this item" else "Included in automatic background checks",
                    checked = product.isPaused,
                    onCheckedChange = { onTogglePaused() }
                )

                if (product.notes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PtPalette.SurfaceAlt,
                        border = BorderStroke(1.dp, PtPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Personal Note", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                            Text(product.notes, style = DsType.bodySecondary, color = PtPalette.TextPrimary)
                        }
                    }
                }
            }
        }

        // Detected Store Offers + Jump to Effective Price Calculator
        item(key = "detail_offers") {
            PtGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = PtPalette.Amber, modifier = Modifier.size(18.dp))
                        Text("Offers & Payable Price", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    }
                    PtPillBadge("${offers.size} found", PtPalette.AmberContainer, PtPalette.Amber)
                }

                if (offers.isEmpty()) {
                    Text(
                        text = "No coupon or bank offer text was embedded in the HTML. Use the Effective Price Calculator to estimate card discounts, exchange & cashback.",
                        style = DsType.bodySecondary,
                        color = PtPalette.TextSecondary
                    )
                } else {
                    offers.take(4).forEach { offer ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PtPalette.SurfaceAlt,
                            border = BorderStroke(1.dp, PtPalette.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(offer.title, style = DsType.titleSmall, color = PtPalette.TextPrimary)
                                    if (offer.description.isNotBlank()) {
                                        Text(
                                            offer.description,
                                            style = DsType.labelSmall,
                                            color = PtPalette.TextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                offer.couponCode?.let { code ->
                                    IconButton(onClick = {
                                        clipboard.setText(AnnotatedString(code))
                                        onNotify("Copied code $code")
                                    }) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Code", tint = PtPalette.Cyan, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                FilledTonalButton(
                    onClick = { onOpenCalculatorWithProduct(product) },
                    modifier = Modifier.fillMaxWidth().testTag("pt_detail_calc_btn")
                ) {
                    Icon(Icons.Rounded.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Calculate Final Payable Price (Card + Coupon + Exchange)", maxLines = 1, softWrap = false)
                }
            }
        }

        // Recent Price Check Log for this product
        if (points.isNotEmpty()) {
            item(key = "detail_log_hdr") {
                Text(
                    text = "Recent Checkpoints (${points.size})",
                    style = DsType.sectionTitle,
                    color = PtPalette.TextPrimary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            val recent = points.asReversed().take(12)
            items(recent, key = { "pt_dp_${it.id}" }) { pt ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PtPalette.Surface,
                    border = BorderStroke(1.dp, PtPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = pt.note.ifBlank { pt.source.ifBlank { "Checked" } },
                                style = DsType.body.copy(fontWeight = FontWeight.Medium),
                                color = if (pt.isAlertTriggered) PtPalette.Emerald else PtPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(pt.timestampMs)),
                                style = DsType.monoLabel,
                                color = PtPalette.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatInr(pt.price, product.currencySymbol),
                            style = DsType.mono.copy(fontWeight = FontWeight.Bold),
                            color = if (pt.isAlertTriggered) PtPalette.Emerald else PtPalette.Cyan
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Canvas Price History Line Chart with touch/drag scrub tooltip.
 */
@Composable
fun InteractivePriceHistoryChart(
    points: List<PricePointEntity>,
    targetPrice: Double?,
    currencySymbol: String,
    modifier: Modifier = Modifier
) {
    var selectedIdx by remember(points) { mutableStateOf<Int?>(null) }
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    if (points.isEmpty()) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(14.dp))
                .background(PtPalette.SurfaceAlt)
                .border(1.dp, PtPalette.Border, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Check prices over time to build the history graph",
                style = DsType.bodySecondary,
                color = PtPalette.TextSecondary
            )
        }
        return
    }

    val chartPoints = remember(points) {
        if (points.size == 1) listOf(points.first(), points.first()) else points
    }
    val allPrices = remember(chartPoints, targetPrice) {
        chartPoints.map { it.price } + listOfNotNull(targetPrice)
    }
    val minPrice = allPrices.minOrNull() ?: 0.0
    val maxPrice = allPrices.maxOrNull() ?: 1.0
    val pad = ((maxPrice - minPrice) * 0.12).coerceAtLeast(10.0)
    val yMin = (minPrice - pad).coerceAtLeast(0.0)
    val yMax = maxPrice + pad
    val ySpan = (yMax - yMin).coerceAtLeast(1.0)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Active scrub tooltip bar
        val activePt = selectedIdx?.let { chartPoints.getOrNull(it) } ?: points.last()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(PtPalette.SurfaceAlt)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (selectedIdx != null) dateFmt.format(Date(activePt.timestampMs)) else "Drag chart to inspect date & price",
                style = DsType.labelSmall,
                color = PtPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatInr(activePt.price, currencySymbol),
                style = DsType.mono.copy(fontWeight = FontWeight.Bold),
                color = PtPalette.Emerald
            )
        }

        Box(
            modifier = modifier
                .clip(RoundedCornerShape(14.dp))
                .background(PtPalette.SurfaceAlt)
                .border(1.dp, PtPalette.Border, RoundedCornerShape(14.dp))
                .pointerInput(chartPoints) {
                    detectTapGestures { offset ->
                        val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        selectedIdx = (ratio * (chartPoints.size - 1)).roundToInt().coerceIn(0, chartPoints.lastIndex)
                    }
                }
                .pointerInput(chartPoints) {
                    detectHorizontalDragGestures(
                        onDragEnd = { },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val ratio = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            selectedIdx = (ratio * (chartPoints.size - 1)).roundToInt().coerceIn(0, chartPoints.lastIndex)
                        }
                    )
                }
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            val borderColor = PtPalette.Border
            val amberColor = PtPalette.Amber
            val emeraldColor = PtPalette.Emerald
            val cyanColor = PtPalette.Cyan
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val stepX = w / (chartPoints.size - 1).coerceAtLeast(1)

                // Horizontal subtle grid lines
                for (i in 0..3) {
                    val gy = h * (i / 3f)
                    drawLine(
                        color = borderColor.copy(alpha = 0.7f),
                        start = Offset(0f, gy),
                        end = Offset(w, gy),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Dashed target price line
                if (targetPrice != null && targetPrice in yMin..yMax) {
                    val ty = h - (((targetPrice - yMin) / ySpan).toFloat() * h)
                    drawLine(
                        color = amberColor.copy(alpha = 0.85f),
                        start = Offset(0f, ty),
                        end = Offset(w, ty),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    )
                }

                val linePath = Path()
                val fillPath = Path()
                val coords = ArrayList<Offset>(chartPoints.size)

                chartPoints.forEachIndexed { idx, pt ->
                    val x = idx * stepX
                    val y = h - (((pt.price - yMin) / ySpan).toFloat().coerceIn(0f, 1f) * h)
                    coords += Offset(x, y)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                    if (idx == chartPoints.lastIndex) {
                        fillPath.lineTo(x, h)
                        fillPath.close()
                    }
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(emeraldColor.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
                drawPath(
                    path = linePath,
                    color = emeraldColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Scrub vertical crosshair + active glowing node
                val highlightIndex = selectedIdx ?: coords.lastIndex
                val activeCoord = coords.getOrNull(highlightIndex)
                if (activeCoord != null) {
                    drawLine(
                        color = cyanColor.copy(alpha = 0.55f),
                        start = Offset(activeCoord.x, 0f),
                        end = Offset(activeCoord.x, h),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                    drawCircle(
                        color = emeraldColor.copy(alpha = 0.28f),
                        radius = 10.dp.toPx(),
                        center = activeCoord
                    )
                    drawCircle(
                        color = emeraldColor,
                        radius = 4.5.dp.toPx(),
                        center = activeCoord
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartStatCell(
    label: String,
    value: Double?,
    symbol: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, style = DsType.labelSmall, color = PtPalette.TextSecondary, maxLines = 1, softWrap = false)
        Text(
            text = value?.let { formatInr(it, symbol) } ?: "--",
            style = DsType.monoLabel.copy(fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DetailToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = DsType.body.copy(fontWeight = FontWeight.Medium), color = PtPalette.TextPrimary)
            Text(subtitle, style = DsType.labelSmall, color = PtPalette.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DetailProductThumb(imageUrl: String?, title: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(PtPalette.SurfaceHigh)
            .border(1.dp, PtPalette.Border, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = title.take(2).uppercase(),
                style = DsType.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = PtPalette.Cyan
            )
        }
    }
}

/**
 * 1-tap "Verify in In-App Browser" interactive modal WebView dialog.
 * Loads the live store page, lets the user sign in / dismiss captchas if needed,
 * and captures the verified buy-box price via JS DOM extraction or manual confirmation.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowserVerifyDialog(
    url: String,
    productTitle: String,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onCaptured: (title: String?, price: Double, mrp: Double?, inStock: Boolean) -> Unit,
    onCapturedWithSelector: ((title: String?, price: Double, mrp: Double?, inStock: Boolean, cssSelector: String, observedText: String) -> Unit)? = null
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var pickModeActive by remember { mutableStateOf(false) }
    var detectedPriceText by remember { mutableStateOf("") }
    var detectedMrp by remember { mutableStateOf<Double?>(null) }
    var detectedTitle by remember { mutableStateOf<String?>(null) }
    var detectedInStock by remember { mutableStateOf(true) }
    var pickedCssSelector by remember { mutableStateOf("") }
    var pickedTextSnippet by remember { mutableStateOf("") }
    var statusNote by remember { mutableStateOf("Auto-scan runs on load, or toggle Tap Element to pick any price or text.") }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(Unit) {
        onDispose {
            val wv = webViewRef
            webViewRef = null
            if (wv != null) {
                runCatching {
                    wv.evaluateJavascript(SmartPriceVerifier.VISUAL_PICKER_DISABLE_JS, null)
                    wv.removeJavascriptInterface("__a2zPickerBridge")
                    wv.stopLoading()
                    wv.webViewClient = WebViewClient()
                    wv.loadUrl("about:blank")
                }
                mainHandler.postDelayed({ runCatching { wv.destroy() } }, 180L)
            }
        }
    }

    LaunchedEffect(pickModeActive, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        runCatching {
            wv.evaluateJavascript(
                if (pickModeActive) SmartPriceVerifier.VISUAL_PICKER_ENABLE_JS
                else SmartPriceVerifier.VISUAL_PICKER_DISABLE_JS,
                null
            )
        }
        statusNote = if (pickModeActive) {
            "Tap the price or status text on the page to highlight & pin it."
        } else {
            "Tap Scan Page to auto-detect, or enable Tap Element to pick manually."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        SyncModalSystemBars()
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(PtPalette.Background),
            color = PtPalette.Background
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PtPalette.NavBarBg)
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = PtPalette.TextPrimary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (pickModeActive) "Tap Any Element to Track" else "Verify in In-App Browser",
                            style = DsType.titleSmall,
                            color = if (pickModeActive) PtPalette.Cyan else PtPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = productTitle,
                            style = DsType.labelSmall,
                            color = PtPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilterChip(
                        selected = pickModeActive,
                        onClick = { pickModeActive = !pickModeActive },
                        label = { Text(if (pickModeActive) "Picking" else "Tap Element", maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("pt_browser_pick_mode_chip")
                    )
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = PtPalette.Cyan)
                    }
                }
                if (isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = PtPalette.Cyan,
                        trackColor = PtPalette.SurfaceHigh
                    )
                }

                // Live WebView (strict HTTPS-only mixed content policy)
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.userAgentString = GenericHtmlPriceProvider.MOBILE_UA
                            runCatching {
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            }
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onElementPicked(payload: String) {
                                        mainHandler.post {
                                            val obj = runCatching { JSONObject(payload) }.getOrNull() ?: return@post
                                            val sel = obj.optString("selector", "").trim()
                                            val txt = obj.optString("text", "").trim()
                                            val parsedPrice = PriceParsingAndAlertRules.parsePriceText(obj.optString("price"))
                                            if (sel.isNotBlank()) pickedCssSelector = sel
                                            if (txt.isNotBlank()) pickedTextSnippet = txt
                                            if (parsedPrice != null) {
                                                detectedPriceText = parsedPrice.toInt().toString()
                                                statusNote = "Pinned element · detected ${formatInr(parsedPrice, currencySymbol)}"
                                            } else {
                                                statusNote = "Pinned text element — save to watch text changes."
                                            }
                                        }
                                    }
                                },
                                "__a2zPickerBridge"
                            )
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val reqUrl = request?.url?.toString().orEmpty()
                                    if (reqUrl.startsWith("https://", true) || reqUrl.startsWith("http://", true)) {
                                        val rewritten = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(reqUrl)
                                        if (rewritten != reqUrl) {
                                            runCatching { view?.loadUrl(rewritten) }
                                            return true
                                        }
                                        return false
                                    }
                                    val fallback = GenericHtmlPriceProvider.extractBrowserFallbackFromIntentUrl(reqUrl)
                                    if (!fallback.isNullOrBlank()) {
                                        runCatching { view?.loadUrl(GenericHtmlPriceProvider.rewriteFlipkartDeepLink(fallback)) }
                                    }
                                    return true
                                }

                                @Suppress("DEPRECATION")
                                override fun shouldOverrideUrlLoading(view: WebView?, targetUrl: String?): Boolean {
                                    val reqUrl = targetUrl.orEmpty()
                                    if (reqUrl.startsWith("https://", true) || reqUrl.startsWith("http://", true)) {
                                        val rewritten = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(reqUrl)
                                        if (rewritten != reqUrl) {
                                            runCatching { view?.loadUrl(rewritten) }
                                            return true
                                        }
                                        return false
                                    }
                                    val fallback = GenericHtmlPriceProvider.extractBrowserFallbackFromIntentUrl(reqUrl)
                                    if (!fallback.isNullOrBlank()) {
                                        runCatching { view?.loadUrl(GenericHtmlPriceProvider.rewriteFlipkartDeepLink(fallback)) }
                                    }
                                    return true
                                }

                                override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                                    isLoading = false
                                    if (pickModeActive) {
                                        runCatching { view?.evaluateJavascript(SmartPriceVerifier.VISUAL_PICKER_ENABLE_JS, null) }
                                    }
                                    runCatching {
                                        view?.evaluateJavascript(HiddenWebViewPriceExtractor.EXTRACTION_JS) { raw ->
                                            val unquoted = runCatching { JSONObject("{\"v\":$raw}").optString("v") }.getOrDefault(raw.orEmpty())
                                            runCatching { JSONObject(unquoted) }.getOrNull()?.let { obj ->
                                                val p = PriceParsingAndAlertRules.parsePriceText(obj.optString("price"))
                                                if (p != null && detectedPriceText.isBlank()) {
                                                    detectedPriceText = p.toInt().toString()
                                                    statusNote = "Detected live price ${formatInr(p, currencySymbol)} — confirm or tap another element."
                                                }
                                                detectedMrp = PriceParsingAndAlertRules.parsePriceText(obj.optString("mrp"))
                                                detectedTitle = obj.optString("title").takeIf { it.length >= 4 }
                                                detectedInStock = obj.optBoolean("inStock", true)
                                            }
                                        }
                                    }
                                }

                                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                    isLoading = false
                                    statusNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && detail?.didCrash() == true) {
                                        "Browser view restarted safely — enter price below or tap Reload."
                                    } else {
                                        "Browser view stopped by system — enter price below."
                                    }
                                    webViewRef = null
                                    return true
                                }
                            }
                            runCatching { loadUrl(GenericHtmlPriceProvider.rewriteFlipkartDeepLink(url)) }
                            webViewRef = this
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )

                // Capture Control Footer
                Surface(
                    color = PtPalette.Surface,
                    border = BorderStroke(1.dp, PtPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(statusNote, style = DsType.labelSmall, color = PtPalette.Cyan)
                        if (pickedCssSelector.isNotBlank() || pickedTextSnippet.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = PtPalette.CyanContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        if (pickedCssSelector.isNotBlank()) {
                                            Text(
                                                text = "Selector: $pickedCssSelector",
                                                style = DsType.monoLabel,
                                                color = PtPalette.Cyan,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (pickedTextSnippet.isNotBlank()) {
                                            Text(
                                                text = pickedTextSnippet,
                                                style = DsType.labelSmall,
                                                color = PtPalette.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            pickedCssSelector = ""
                                            pickedTextSnippet = ""
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear picked element", tint = PtPalette.Cyan, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = detectedPriceText,
                                onValueChange = { detectedPriceText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Verified Price ($currencySymbol)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        webViewRef?.evaluateJavascript(HiddenWebViewPriceExtractor.EXTRACTION_JS) { raw ->
                                            val unquoted = runCatching { JSONObject("{\"v\":$raw}").optString("v") }.getOrDefault(raw.orEmpty())
                                            runCatching { JSONObject(unquoted) }.getOrNull()?.let { obj ->
                                                val p = PriceParsingAndAlertRules.parsePriceText(obj.optString("price"))
                                                if (p != null) {
                                                    detectedPriceText = p.toInt().toString()
                                                    statusNote = "Captured ${formatInr(p, currencySymbol)} from page"
                                                } else {
                                                    statusNote = "No auto-price found — enable Tap Element or enter price manually."
                                                }
                                                detectedMrp = PriceParsingAndAlertRules.parsePriceText(obj.optString("mrp"))
                                                detectedTitle = obj.optString("title").takeIf { it.length >= 4 }
                                                detectedInStock = obj.optBoolean("inStock", true)
                                            }
                                        }
                                    }
                                }
                            ) {
                                Text("Scan Page", maxLines = 1, softWrap = false)
                            }
                        }
                        Button(
                            onClick = {
                                val parsed = detectedPriceText.toDoubleOrNull()
                                if (parsed != null && parsed > 0.0) {
                                    if (onCapturedWithSelector != null) {
                                        onCapturedWithSelector(
                                            detectedTitle,
                                            parsed,
                                            detectedMrp,
                                            detectedInStock,
                                            pickedCssSelector,
                                            pickedTextSnippet
                                        )
                                    } else {
                                        onCaptured(detectedTitle, parsed, detectedMrp, detectedInStock)
                                    }
                                } else {
                                    statusNote = "Tap Scan Page, Tap Element, or enter the price shown above."
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("pt_browser_save_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PtPalette.EmeraldDeep,
                                contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF04140E) else Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (pickedCssSelector.isNotBlank()) "Save Price & Pin Element" else "Save Verified Price",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditProductSheet(
    product: TrackedProductEntity,
    extraConfig: ProductExtraConfig,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        targetPriceText: String,
        alertMode: PriceAlertMode,
        significantDropPct: Int,
        alertEnabled: Boolean,
        isWatchlisted: Boolean,
        isPaused: Boolean,
        notes: String,
        backInStockAlert: Boolean,
        priceIncreaseAlert: Boolean,
        customCssSelector: String,
        watchTextEnabled: Boolean,
        watchTextContains: String,
        smartVerifyGuard: Boolean,
        customCheckMinutes: Int
    ) -> Unit
) {
    var title by remember(product.id) { mutableStateOf(product.title) }
    var targetPrice by remember(product.id) { mutableStateOf(product.targetPrice?.toInt()?.toString().orEmpty()) }
    var alertMode by remember(product.id) { mutableStateOf(PriceAlertMode.fromStored(product.alertMode)) }
    var significantPct by remember(product.id) { mutableIntStateOf(product.significantDropPct.coerceIn(5, 30)) }
    var alertEnabled by remember(product.id) { mutableStateOf(product.alertEnabled) }
    var isWatchlisted by remember(product.id) { mutableStateOf(product.isWatchlisted) }
    var isPaused by remember(product.id) { mutableStateOf(product.isPaused) }
    var notes by remember(product.id) { mutableStateOf(product.notes) }
    var backInStockAlert by remember(product.id) { mutableStateOf(extraConfig.backInStockAlert) }
    var priceIncreaseAlert by remember(product.id) { mutableStateOf(extraConfig.priceIncreaseAlert) }
    var customCssSelector by remember(product.id) { mutableStateOf(extraConfig.customCssSelector) }
    var watchTextEnabled by remember(product.id) { mutableStateOf(extraConfig.watchTextEnabled) }
    var watchTextContains by remember(product.id) { mutableStateOf(extraConfig.watchTextContains) }
    var smartVerifyGuard by remember(product.id) { mutableStateOf(extraConfig.smartVerifyGuard) }
    var customCheckMinutes by remember(product.id) { mutableIntStateOf(extraConfig.customCheckMinutes) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.statusBarsPadding(),
        containerColor = PtPalette.Surface
    ) {
        SyncModalSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Edit Product & Alert Rules", style = DsType.titleLarge, color = PtPalette.TextPrimary)

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Product Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = targetPrice,
                onValueChange = { targetPrice = it.filter { ch -> ch.isDigit() || ch == '.' } },
                label = { Text("Target Price (${product.currencySymbol})") },
                placeholder = { Text("e.g. 14999") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Alert Mode", style = DsType.labelSmall, color = PtPalette.TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PriceAlertMode.entries.forEach { mode ->
                    FilterChip(
                        selected = alertMode == mode,
                        onClick = { alertMode = mode },
                        label = { Text(mode.label, maxLines = 1, softWrap = false) }
                    )
                }
            }

            Text("Significant Drop Threshold", style = DsType.labelSmall, color = PtPalette.TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 20).forEach { pct ->
                    FilterChip(
                        selected = significantPct == pct,
                        onClick = { significantPct = pct },
                        label = { Text("$pct%", style = DsType.monoLabel) }
                    )
                }
            }

            Text("Check Interval (this item)", style = DsType.labelSmall, color = PtPalette.TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 15, 30, 60, 180, 360).forEach { mins ->
                    FilterChip(
                        selected = customCheckMinutes == mins,
                        onClick = { customCheckMinutes = mins },
                        label = { Text(SmartPriceVerifier.formatCheckIntervalLabel(mins), maxLines = 1, softWrap = false) }
                    )
                }
            }

            DetailToggleRow("Smart Verification Guard", "Re-verify sudden >60% drops or >200% spikes before alerting", smartVerifyGuard) { smartVerifyGuard = it }
            DetailToggleRow("Custom Text Watch", "Alert when pinned page text changes or matches keyword", watchTextEnabled) { watchTextEnabled = it }
            if (watchTextEnabled) {
                OutlinedTextField(
                    value = watchTextContains,
                    onValueChange = { watchTextContains = it },
                    label = { Text("Watch Keyword (optional)") },
                    placeholder = { Text("e.g. In stock, Only 2 left, Delivered") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            OutlinedTextField(
                value = customCssSelector,
                onValueChange = { customCssSelector = it },
                label = { Text("Pinned CSS Selector (optional)") },
                placeholder = { Text("Pick visually via In-App Browser") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            DetailToggleRow("Price Drop Alerts", "Send alerts when price drops", alertEnabled) { alertEnabled = it }
            DetailToggleRow("Back-in-Stock Alert", "Notify immediately when restocked", backInStockAlert) { backInStockAlert = it }
            DetailToggleRow("Price Increase Alert", "Notify if price goes up", priceIncreaseAlert) { priceIncreaseAlert = it }
            DetailToggleRow("Pin to Watchlist", "Keep in priority Watchlist tab", isWatchlisted) { isWatchlisted = it }
            DetailToggleRow("Pause Tracking", "Skip during background checks", isPaused) { isPaused = it }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Personal Notes (e.g. color, card offer)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        onSave(
                            title,
                            targetPrice,
                            alertMode,
                            significantPct,
                            alertEnabled,
                            isWatchlisted,
                            isPaused,
                            notes,
                            backInStockAlert,
                            priceIncreaseAlert,
                            customCssSelector,
                            watchTextEnabled,
                            watchTextContains,
                            smartVerifyGuard,
                            customCheckMinutes
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PtPalette.EmeraldDeep,
                        contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF04140E) else Color.White
                    )
                ) {
                    Text("Save Changes", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
