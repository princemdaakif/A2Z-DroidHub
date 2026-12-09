package com.example.feature.tools.pricetracker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.core.ui.DsType
import com.example.data.local.PricePointEntity
import com.example.data.local.TrackedProductEntity
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProductDetailView(
    product: TrackedProductEntity,
    points: List<PricePointEntity>,
    historyRange: PriceHistoryRange,
    customOfferInput: String,
    includeUnverifiedOffers: Boolean,
    isRefreshing: Boolean,
    isCheckingOffers: Boolean,
    onSelectHistoryRange: (PriceHistoryRange) -> Unit,
    onBack: () -> Unit,
    onCheckNow: () -> Unit,
    onCheckOffersNow: () -> Unit,
    onCustomOfferInputChange: (String) -> Unit,
    onEvaluateCustomOffer: () -> Unit,
    onToggleIncludeUnverified: (Boolean) -> Unit,
    onToggleWatchlist: () -> Unit,
    onTogglePaused: () -> Unit,
    onToggleAlertEnabled: () -> Unit,
    onSaveAlert: (Double?, String, Int, Boolean) -> Unit,
    onEditProduct: (title: String, notes: String, target: Double?, mode: String, sigPct: Int, alertOn: Boolean, watchlisted: Boolean) -> Unit,
    onOpenStore: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showTargetDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var inspectedIndex by remember(historyRange, points.size) { mutableIntStateOf(-1) }

    val filteredPoints = remember(points, historyRange) {
        PriceParsingAndAlertRules.filterHistoryByRange(points, historyRange)
    }

    val offers = remember(product.offersJson) {
        PriceDiscountEngine.deserializeOffers(product.offersJson)
    }
    val discountEval = remember(product.originalPrice, product.highestPrice, product.currentPrice, offers, includeUnverifiedOffers) {
        PriceDiscountEngine.evaluateDiscounts(
            originalPrice = product.originalPrice ?: product.highestPrice,
            sellingPrice = product.currentPrice,
            offers = offers,
            includeUnverified = includeUnverifiedOffers
        )
    }

    val modelProducer = remember { CartesianChartModelProducer() }
    val chartPrices = remember(filteredPoints, product.currentPrice) {
        val raw = filteredPoints.map { it.price.toFloat() }
        when {
            raw.size >= 2 -> raw
            raw.size == 1 -> listOf(raw.first(), raw.first())
            product.currentPrice != null -> listOf(product.currentPrice.toFloat(), product.currentPrice.toFloat())
            else -> emptyList()
        }
    }

    LaunchedEffect(chartPrices) {
        if (chartPrices.isNotEmpty()) {
            modelProducer.runTransaction {
                lineSeries { series(chartPrices) }
            }
        }
    }

    val cur = product.currentPrice
    val prev = product.previousPrice
    val original = discountEval.originalPrice
    val dropVsPrevPct = if (cur != null && prev != null && prev > cur) {
        PriceParsingAndAlertRules.computeDropPercent(prev, cur)
    } else 0
    val discountVsOrigPct = if (cur != null && original != null && original > cur) {
        PriceParsingAndAlertRules.computeDropPercent(original, cur)
    } else 0
    val platform = ShoppingPlatform.fromStored(product.platform)

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("price_detail_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Detail Bar
        item(key = "detail_hdr") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("price_detail_back_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text("Product Details", style = DsType.screenTitle, color = PtPalette.TextPrimary)
                    Text(platform.displayName, style = DsType.labelSmall, color = PtPalette.TealBright)
                }
                IconButton(onClick = onToggleWatchlist, modifier = Modifier.testTag("price_detail_watchlist_btn")) {
                    Icon(
                        imageVector = if (product.isWatchlisted) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (product.isWatchlisted) "Remove from Watchlist" else "Add to Watchlist",
                        tint = if (product.isWatchlisted) PtPalette.TealBright else PtPalette.TextSecondary
                    )
                }
                IconButton(onClick = onTogglePaused, modifier = Modifier.testTag("price_detail_pause_btn")) {
                    Icon(
                        imageVector = if (product.isPaused) Icons.Rounded.PlayCircleOutline else Icons.Rounded.PauseCircleOutline,
                        contentDescription = if (product.isPaused) "Resume tracking" else "Pause tracking"
                    )
                }
                IconButton(onClick = { showEditDialog = true }, modifier = Modifier.testTag("price_detail_edit_btn")) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit product")
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete product", tint = PtPalette.ErrorCoral)
                }
            }
            if (isRefreshing || isCheckingOffers) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        // 1) Large Product Image & Header Card
        item(key = "detail_hero_image") {
            PtGlassCard(contentPadding = PaddingValues(14.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(196.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PtPalette.HeroGradient),
                    contentAlignment = Alignment.Center
                ) {
                    if (!product.imageUrl.isNullOrBlank()) {
                        SubcomposeAsyncImage(
                            model = product.imageUrl,
                            contentDescription = product.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(12.dp)
                        )
                    } else {
                        ProductThumbnail(
                            imageUrl = null,
                            title = product.title,
                            modifier = Modifier.size(96.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PtPillBadge(platform.displayName, PtPalette.BlueContainer, PtPalette.OnBlueContainer)
                        PtPillBadge(
                            if (product.inStock) "In Stock" else "Out of Stock",
                            if (product.inStock) PtPalette.DropGreen.copy(alpha = 0.2f) else PtPalette.ErrorCoral.copy(alpha = 0.2f),
                            if (product.inStock) PtPalette.DropGreen else PtPalette.ErrorCoral
                        )
                    }
                    if (discountVsOrigPct > 0) {
                        PtPillBadge(
                            text = "-$discountVsOrigPct% OFF",
                            containerColor = PtPalette.DropGreen,
                            contentColor = Color(0xFF032318),
                            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                        )
                    }
                }

                Text(product.title, style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                if (product.detailsText.isNotBlank()) {
                    Text(
                        text = product.detailsText,
                        style = DsType.bodySecondary,
                        color = PtPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (product.notes.isNotBlank()) {
                    Text("Note: ${product.notes}", style = DsType.labelSmall, color = PtPalette.TealBright)
                }
            }
        }

        // 2) Original vs Current Price + Discount % + Set Target Price + Alert Toggle
        item(key = "detail_price_card") {
            PtGlassCard(
                containerColor = PtPalette.SurfaceHigh,
                borderColor = PtPalette.Teal.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column {
                        Text("CURRENT PRICE", style = DsType.monoLabel, color = PtPalette.TextSecondary)
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = cur?.let { formatInr(it, product.currencySymbol) } ?: "Unavailable",
                                style = DsType.display.copy(fontFamily = DsType.mono.fontFamily),
                                color = PtPalette.TealBright
                            )
                            if (original != null && cur != null && original > cur) {
                                Text(
                                    text = formatInr(original, product.currencySymbol),
                                    style = DsType.body.copy(
                                        fontFamily = DsType.mono.fontFamily,
                                        textDecoration = TextDecoration.LineThrough
                                    ),
                                    color = PtPalette.TextSecondary
                                )
                            }
                        }
                    }

                    if (dropVsPrevPct > 0) {
                        PtPillBadge(
                            text = "▼ -$dropVsPrevPct% DROP",
                            containerColor = PtPalette.DropGreen.copy(alpha = 0.18f),
                            contentColor = PtPalette.DropGreen
                        )
                    } else if (discountVsOrigPct > 0) {
                        PtPillBadge(
                            text = "-$discountVsOrigPct% OFF MRP",
                            containerColor = PtPalette.TealContainer,
                            contentColor = PtPalette.OnTealContainer
                        )
                    }
                }

                if (discountEval.extraOfferSavings > 0.0 && discountEval.finalPayablePrice != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PtPalette.DropGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, PtPalette.DropGreen.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("FINAL PAYABLE PRICE AFTER OFFERS", style = DsType.monoLabel, color = PtPalette.DropGreen)
                                Text(
                                    text = "Saves extra ${formatInr(discountEval.extraOfferSavings, product.currencySymbol)} (${discountEval.totalEffectiveDiscountPct}% total off)",
                                    style = DsType.labelSmall,
                                    color = PtPalette.TextPrimary
                                )
                            }
                            Text(
                                text = formatInr(discountEval.finalPayablePrice, product.currencySymbol),
                                style = DsType.titleLarge.copy(fontFamily = DsType.mono.fontFamily),
                                color = PtPalette.DropGreen
                            )
                        }
                    }
                }

                HorizontalDivider(color = PtPalette.Border.copy(alpha = 0.55f))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RetroStatCell(
                        label = "ORIGINAL MRP",
                        value = original?.let { formatInr(it, product.currencySymbol) } ?: "—",
                        modifier = Modifier.weight(1f)
                    )
                    RetroStatCell(
                        label = "PREVIOUS",
                        value = prev?.let { formatInr(it, product.currencySymbol) } ?: "—",
                        modifier = Modifier.weight(1f)
                    )
                    RetroStatCell(
                        label = "LOWEST",
                        value = product.lowestPrice?.let { formatInr(it, product.currencySymbol) } ?: "—",
                        modifier = Modifier.weight(1f),
                        highlightColor = PtPalette.DropGreen
                    )
                }

                // Price Drop Alert Toggle + Set Target Price Button
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PtPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (product.alertEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                                contentDescription = null,
                                tint = if (product.alertEnabled) PtPalette.TealBright else PtPalette.TextSecondary
                            )
                            Column {
                                Text("Price Drop Alert", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                                Text(
                                    text = product.targetPrice?.let {
                                        "Target: ${formatInr(it, product.currencySymbol)} · ${product.alertMode.replace("_", " ").lowercase()}"
                                    } ?: "Notify when price drops",
                                    style = DsType.labelSmall,
                                    color = PtPalette.TextSecondary
                                )
                            }
                        }
                        Switch(
                            checked = product.alertEnabled,
                            onCheckedChange = { onToggleAlertEnabled() },
                            modifier = Modifier.testTag("pt_detail_alert_switch")
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showTargetDialog = true },
                        modifier = Modifier.weight(1f).testTag("pt_set_target_btn")
                    ) {
                        Icon(Icons.Rounded.TrackChanges, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(product.targetPrice?.let { "Target: ${formatInr(it, product.currencySymbol)}" } ?: "Set Target Price")
                    }
                    FilledTonalButton(
                        onClick = onCheckNow,
                        enabled = !isRefreshing && !product.isPaused
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh")
                    }
                    OutlinedButton(onClick = onOpenStore) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open store page", modifier = Modifier.size(17.dp))
                    }
                }
            }
        }

        // 3) Price History Graph
        item(key = "detail_chart") {
            PtGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Price History (${filteredPoints.size})", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    PtPillBadge(historyRange.label, PtPalette.BlueContainer, PtPalette.OnBlueContainer)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PriceHistoryRange.entries.forEach { range ->
                        FilterChip(
                            selected = historyRange == range,
                            onClick = { onSelectHistoryRange(range) },
                            label = { Text(range.label, style = DsType.label) }
                        )
                    }
                }
                if (chartPrices.isNotEmpty()) {
                    CartesianChartHost(
                        chart = rememberCartesianChart(
                            rememberLineCartesianLayer(),
                            startAxis = VerticalAxis.rememberStart(),
                            bottomAxis = HorizontalAxis.rememberBottom()
                        ),
                        modelProducer = modelProducer,
                        modifier = Modifier.fillMaxWidth().height(210.dp)
                    )
                    if (filteredPoints.isNotEmpty()) {
                        val displayPoints = filteredPoints.reversed()
                        val selectedIdx = inspectedIndex.takeIf { it in displayPoints.indices } ?: 0
                        val chosen = displayPoints[selectedIdx]
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PtPalette.SurfaceHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                            .format(Date(chosen.timestampMs)),
                                        style = DsType.monoLabel,
                                        color = PtPalette.TextSecondary
                                    )
                                    Text(
                                        text = chosen.note.ifBlank { chosen.source.ifBlank { "Recorded check" } },
                                        style = DsType.bodySecondary,
                                        color = PtPalette.TextPrimary
                                    )
                                }
                                Text(
                                    text = formatInr(chosen.price, product.currencySymbol),
                                    style = DsType.mono,
                                    color = PtPalette.TealBright
                                )
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(displayPoints) { idx, pt ->
                                FilterChip(
                                    selected = idx == selectedIdx,
                                    onClick = { inspectedIndex = idx },
                                    label = { Text(formatInr(pt.price, product.currencySymbol), style = DsType.monoLabel) }
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        "No price points recorded yet. Tap Refresh above to check now.",
                        style = DsType.bodySecondary,
                        color = PtPalette.TextSecondary
                    )
                }
            }
        }

        // 4) Discount Checker — Available Coupons, Bank Offers, Cashback & Payable Breakdown
        item(key = "detail_offers_checker") {
            PtGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = PtPalette.Blue)
                        Column {
                            Text("Coupons & Bank Offers", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                            Text(
                                "Verified, unverified & expired offers with How-To-Apply",
                                style = DsType.labelSmall,
                                color = PtPalette.TextSecondary
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = onCheckOffersNow,
                        enabled = !isCheckingOffers && !product.isPaused,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("pt_check_offers_btn")
                    ) {
                        Text(if (isCheckingOffers) "Checking…" else "Check Offers")
                    }
                }

                // Custom promo/bank offer test input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customOfferInput,
                        onValueChange = onCustomOfferInputChange,
                        label = { Text("Test promo or bank offer") },
                        placeholder = { Text("SAVE10 or SBI 10% up to 1500") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("pt_detail_custom_offer_input")
                    )
                    Button(
                        onClick = onEvaluateCustomOffer,
                        enabled = customOfferInput.isNotBlank(),
                        modifier = Modifier.testTag("pt_detail_custom_offer_btn")
                    ) {
                        Text("Check")
                    }
                }

                if (discountEval.unverifiedOffers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Include unverified offers in payable estimate",
                            style = DsType.labelSmall,
                            color = PtPalette.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = includeUnverifiedOffers, onCheckedChange = onToggleIncludeUnverified)
                    }
                }

                if (offers.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PtPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No coupons or bank offers extracted yet for this listing. Tap 'Check Offers' to scan the live store page, or test a coupon/card offer above.",
                            style = DsType.bodySecondary,
                            color = PtPalette.TextSecondary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PtPillBadge("${discountEval.verifiedOffers.size} Verified", PtPalette.DropGreen.copy(alpha = 0.16f), PtPalette.DropGreen)
                        if (discountEval.unverifiedOffers.isNotEmpty()) {
                            PtPillBadge("${discountEval.unverifiedOffers.size} Unverified", PtPalette.WarnAmber.copy(alpha = 0.16f), PtPalette.WarnAmber)
                        }
                        if (discountEval.expiredOffers.isNotEmpty()) {
                            PtPillBadge("${discountEval.expiredOffers.size} Expired", PtPalette.ErrorCoral.copy(alpha = 0.16f), PtPalette.ErrorCoral)
                        }
                    }

                    offers.forEach { offer ->
                        PtOfferCard(
                            offer = offer,
                            sellingPrice = cur,
                            currencySymbol = product.currencySymbol
                        )
                    }
                }
            }
        }
    }

    if (showTargetDialog) {
        SetTargetPriceDialog(
            product = product,
            onDismiss = { showTargetDialog = false },
            onSave = { target, mode, sigPct, enabled ->
                showTargetDialog = false
                onSaveAlert(target, mode, sigPct, enabled)
            }
        )
    }

    if (showEditDialog) {
        EditTrackedProductDialog(
            product = product,
            onDismiss = { showEditDialog = false },
            onSave = { title, notes, target, mode, sPct, alertOn, watch ->
                showEditDialog = false
                onEditProduct(title, notes, target, mode, sPct, alertOn, watch)
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Remove tracked product?") },
            text = { Text("This removes \"${product.title}\" and its saved price history.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SetTargetPriceDialog(
    product: TrackedProductEntity,
    onDismiss: () -> Unit,
    onSave: (targetPrice: Double?, alertMode: String, sigPct: Int, alertEnabled: Boolean) -> Unit
) {
    var targetInput by remember(product.id, product.targetPrice) {
        mutableStateOf(product.targetPrice?.toInt()?.toString().orEmpty())
    }
    var alertMode by remember(product.id, product.alertMode) { mutableStateOf(product.alertMode) }
    var sigPct by remember(product.id, product.significantDropPct) { mutableIntStateOf(product.significantDropPct) }
    var alertEnabled by remember(product.id, product.alertEnabled) { mutableStateOf(product.alertEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Target Price & Alert") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = targetInput,
                    onValueChange = { targetInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Desired target price (${product.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Notify me when:", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = alertMode == "ANY_DROP", onClick = { alertMode = "ANY_DROP" }, label = { Text("Any drop") })
                    FilterChip(selected = alertMode == "TARGET_ONLY", onClick = { alertMode = "TARGET_ONLY" }, label = { Text("Target reached") })
                    FilterChip(selected = alertMode == "SIGNIFICANT_CHANGE", onClick = { alertMode = "SIGNIFICANT_CHANGE" }, label = { Text("Big drop") })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 20).forEach { pct ->
                        FilterChip(selected = sigPct == pct, onClick = { sigPct = pct }, label = { Text("$pct%+") })
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Price Drop Alert", style = DsType.body)
                    Switch(checked = alertEnabled, onCheckedChange = { alertEnabled = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(targetInput.toDoubleOrNull(), alertMode, sigPct, alertEnabled) }) {
                Text("Save Target")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditTrackedProductDialog(
    product: TrackedProductEntity,
    onDismiss: () -> Unit,
    onSave: (title: String, notes: String, target: Double?, mode: String, sigPct: Int, alertOn: Boolean, watchlisted: Boolean) -> Unit
) {
    var title by remember(product.id) { mutableStateOf(product.title) }
    var notes by remember(product.id) { mutableStateOf(product.notes) }
    var target by remember(product.id) { mutableStateOf(product.targetPrice?.toInt()?.toString().orEmpty()) }
    var mode by remember(product.id) { mutableStateOf(product.alertMode) }
    var sigPct by remember(product.id) { mutableIntStateOf(product.significantDropPct) }
    var alertOn by remember(product.id) { mutableStateOf(product.alertEnabled) }
    var watch by remember(product.id) { mutableStateOf(product.isWatchlisted) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Tracked Product") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Product name") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Note (color, storage, size)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Target price (${product.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = mode == "ANY_DROP", onClick = { mode = "ANY_DROP" }, label = { Text("Any drop") })
                    FilterChip(selected = mode == "TARGET_ONLY", onClick = { mode = "TARGET_ONLY" }, label = { Text("Target") })
                    FilterChip(selected = mode == "SIGNIFICANT_CHANGE", onClick = { mode = "SIGNIFICANT_CHANGE" }, label = { Text("Big drop") })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Watchlist", style = DsType.bodySecondary)
                    Switch(checked = watch, onCheckedChange = { watch = it })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Price Drop Alerts", style = DsType.bodySecondary)
                    Switch(checked = alertOn, onCheckedChange = { alertOn = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title, notes, target.toDoubleOrNull(), mode, sigPct, alertOn, watch) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun NotificationsOverviewDialog(
    products: List<TrackedProductEntity>,
    alertsEnabledGlobal: Boolean,
    onToggleGlobalAlerts: (Boolean) -> Unit,
    onOpenProduct: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val activeAlertItems = remember(products) {
        products.filter { it.alertEnabled || it.targetPrice != null || it.lastAlertAtMs > 0L }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Price Drop Notifications") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Master Price Alerts", style = DsType.body)
                    Switch(checked = alertsEnabledGlobal, onCheckedChange = onToggleGlobalAlerts)
                }
                HorizontalDivider(color = PtPalette.Border.copy(alpha = 0.45f))
                if (activeAlertItems.isEmpty()) {
                    Text(
                        "No active product alerts yet. Open any product and set a target price or turn on Price Drop Alert.",
                        style = DsType.bodySecondary,
                        color = PtPalette.TextSecondary
                    )
                } else {
                    activeAlertItems.take(5).forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onDismiss()
                                    onOpenProduct(p.id)
                                }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(p.title, style = DsType.label, color = PtPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    p.lastAlertReason.ifBlank { p.targetPrice?.let { "Target ${formatInr(it, p.currencySymbol)}" } ?: "Watching drops" },
                                    style = DsType.labelSmall,
                                    color = PtPalette.TealBright
                                )
                            }
                            Text(formatInr(p.currentPrice, p.currencySymbol), style = DsType.mono, color = PtPalette.TextPrimary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onDismiss()
                onOpenSettings()
            }) { Text("Alert Settings") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
internal fun RetroStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlightColor: Color = PtPalette.TextPrimary
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = DsType.monoLabel, color = PtPalette.TextSecondary)
        Text(
            text = value,
            style = DsType.mono,
            color = highlightColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
