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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.TrackedProductEntity
import com.example.core.ui.DsType
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddProductScreen(
    ui: PriceTrackerUiState,
    onBack: () -> Unit,
    onUrlChange: (String) -> Unit,
    onFetchPreview: (String) -> Unit,
    onCancelFetch: () -> Unit = {},
    onOpenStoreSearch: (String, ShoppingPlatform) -> Unit,
    onOpenExternalUrl: (String) -> Unit = {},
    onSaveProduct: (
        url: String,
        title: String,
        manualPrice: String,
        targetPrice: String,
        alertMode: PriceAlertMode,
        significantPct: Int,
        addToWatchlist: Boolean,
        backInStockAlert: Boolean,
        priceIncreaseAlert: Boolean,
        notes: String,
        customCssSelector: String,
        watchTextEnabled: Boolean,
        watchTextContains: String,
        lastObservedText: String,
        smartVerifyGuard: Boolean,
        customCheckMinutes: Int
    ) -> Unit,
    onSaveAnyway: (
        url: String,
        title: String,
        manualPrice: String,
        targetPrice: String,
        alertMode: PriceAlertMode,
        significantPct: Int,
        addToWatchlist: Boolean,
        backInStockAlert: Boolean,
        priceIncreaseAlert: Boolean,
        notes: String,
        customCssSelector: String,
        watchTextEnabled: Boolean,
        watchTextContains: String,
        lastObservedText: String,
        smartVerifyGuard: Boolean,
        customCheckMinutes: Int
    ) -> Unit = onSaveProduct
) {
    val clipboard = LocalClipboardManager.current
    var titleOverride by remember(ui.inputSessionSeq) {
        mutableStateOf(ui.previewMeta?.title?.ifBlank { null } ?: ui.sharedHintTitle)
    }
    var manualPrice by remember(ui.inputSessionSeq) {
        val metaPrice = ui.previewMeta?.price?.let { p ->
            if (p % 1.0 == 0.0) p.toInt().toString() else String.format(java.util.Locale.US, "%.2f", p)
        }
        mutableStateOf(metaPrice ?: ui.sharedHintPriceText)
    }
    var targetPrice by remember(ui.inputSessionSeq) { mutableStateOf("") }
    var alertMode by remember { mutableStateOf(PriceAlertMode.ANY_DROP) }
    var significantPct by remember { mutableIntStateOf(10) }
    var addToWatchlist by remember { mutableStateOf(true) }
    var backInStockAlert by remember { mutableStateOf(true) }
    var priceIncreaseAlert by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var customCssSelector by remember { mutableStateOf("") }
    var watchTextEnabled by remember { mutableStateOf(false) }
    var watchTextContains by remember { mutableStateOf("") }
    var lastObservedText by remember { mutableStateOf("") }
    var smartVerifyGuard by remember { mutableStateOf(true) }
    var customCheckMinutes by remember { mutableIntStateOf(0) }
    var storeSearchQuery by remember { mutableStateOf("") }
    var showVerifyBrowser by remember { mutableStateOf(false) }
    var logCopied by remember(ui.fetchLogs) { mutableStateOf(false) }

    LaunchedEffect(ui.sharedHintTitle, ui.sharedHintPriceText) {
        if (titleOverride.isBlank() && ui.sharedHintTitle.isNotBlank()) {
            titleOverride = ui.sharedHintTitle
        }
        if (manualPrice.isBlank() && ui.sharedHintPriceText.isNotBlank()) {
            manualPrice = ui.sharedHintPriceText
        }
    }

    LaunchedEffect(ui.previewMeta) {
        ui.previewMeta?.let { meta ->
            if (meta.title.isNotBlank() && (!meta.title.endsWith(" Product") || titleOverride.isBlank())) {
                titleOverride = meta.title
            }
            if (meta.price != null) {
                manualPrice = if (meta.price % 1.0 == 0.0) meta.price.toInt().toString()
                else String.format(java.util.Locale.US, "%.2f", meta.price)
            }
        }
    }

    if (showVerifyBrowser && ui.addInputUrl.isNotBlank()) {
        val targetUrl = PriceParsingAndAlertRules.extractFirstUrl(ui.addInputUrl) ?: ui.addInputUrl
        InAppBrowserVerifyDialog(
            url = targetUrl,
            productTitle = titleOverride.ifBlank { "Product Page" },
            currencySymbol = "₹",
            onDismiss = { showVerifyBrowser = false },
            onCaptured = { title, price, _, _ ->
                showVerifyBrowser = false
                if (!title.isNullOrBlank()) titleOverride = title
                manualPrice = price.toInt().toString()
            },
            onCapturedWithSelector = { title, price, _, _, selector, obsText ->
                showVerifyBrowser = false
                if (!title.isNullOrBlank()) titleOverride = title
                manualPrice = price.toInt().toString()
                if (selector.isNotBlank()) customCssSelector = selector
                if (obsText.isNotBlank()) lastObservedText = obsText
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PtPalette.Background)
            .testTag("pt_add_product_screen"),
        contentPadding = PaddingValues(top = 10.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "add_hdr") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("pt_add_back_btn")) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = PtPalette.TextPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text("Track New Product", style = DsType.titleLarge, color = PtPalette.TextPrimary)
                    Text(
                        "Paste any Indian store link or share directly from Amazon, Flipkart & more",
                        style = DsType.labelSmall,
                        color = PtPalette.TextSecondary
                    )
                }
            }
        }

        // URL Paste & Fetch Card
        item(key = "add_link_card") {
            PtGlassCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text("Product Link", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                OutlinedTextField(
                    value = ui.addInputUrl,
                    onValueChange = onUrlChange,
                    label = { Text("Paste Amazon, Flipkart, Myntra, Croma, Reliance… link") },
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = PtPalette.Cyan) },
                    trailingIcon = {
                        Row {
                            if (ui.addInputUrl.isNotBlank()) {
                                IconButton(onClick = { onUrlChange("") }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear", tint = PtPalette.TextSecondary)
                                }
                            }
                            IconButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text.orEmpty().trim()
                                    if (clip.isNotBlank()) {
                                        // Pass full raw share text so product title & ₹ price fill instantly
                                        onUrlChange(clip)
                                        onFetchPreview(clip)
                                    }
                                },
                                modifier = Modifier.testTag("pt_add_paste_btn")
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste", tint = PtPalette.Emerald)
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onFetchPreview(ui.addInputUrl) }),
                    modifier = Modifier.fillMaxWidth().testTag("pt_add_url_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onFetchPreview(ui.addInputUrl) },
                        enabled = ui.addInputUrl.isNotBlank() && !ui.isPreviewLoading,
                        modifier = Modifier.weight(1f).testTag("pt_add_fetch_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PtPalette.Cyan,
                            contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF041421) else Color.White
                        )
                    ) {
                        if (ui.isPreviewLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF041421) else Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = ui.fetchProgressText.ifBlank { "Resolving link" },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Fetch Live Price", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (ui.isPreviewLoading) {
                        OutlinedButton(
                            onClick = onCancelFetch,
                            border = BorderStroke(1.dp, PtPalette.Amber.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("pt_cancel_fetch_btn")
                        ) {
                            Text("Cancel", color = PtPalette.Amber, maxLines = 1, softWrap = false)
                        }
                    } else if (ui.addInputUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { showVerifyBrowser = true },
                            border = BorderStroke(1.dp, PtPalette.Emerald.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, tint = PtPalette.Emerald, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Browser", color = PtPalette.Emerald, maxLines = 1, softWrap = false)
                        }
                    }
                }

                if (ui.fetchProgressText == "Found title and price" && !ui.isPreviewLoading && !ui.fetchFailed) {
                    Text(
                        text = "Found title and price",
                        style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PtPalette.Emerald
                    )
                }

                if (ui.fetchFailed || ui.previewError != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PtPalette.AmberContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, PtPalette.Amber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().testTag("pt_fetch_fallback_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = ui.previewError ?: PriceProviderRouter.FAILURE_USER_MESSAGE,
                                style = DsType.bodySecondary,
                                color = PtPalette.TextPrimary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val target = PriceParsingAndAlertRules.extractFirstUrl(ui.previewMeta?.resolvedUrl ?: ui.addInputUrl)
                                            ?: ui.addInputUrl
                                        onOpenExternalUrl(target)
                                    },
                                    modifier = Modifier.testTag("pt_open_page_btn")
                                ) {
                                    Text("Open page", maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { onFetchPreview(ui.addInputUrl) },
                                    modifier = Modifier.testTag("pt_retry_fetch_btn")
                                ) {
                                    Text("Retry", maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = {
                                        onSaveAnyway(
                                            ui.previewMeta?.resolvedUrl?.ifBlank { ui.addInputUrl } ?: ui.addInputUrl,
                                            titleOverride,
                                            manualPrice,
                                            targetPrice,
                                            alertMode,
                                            significantPct,
                                            addToWatchlist,
                                            backInStockAlert,
                                            priceIncreaseAlert,
                                            notes,
                                            customCssSelector,
                                            watchTextEnabled,
                                            watchTextContains,
                                            lastObservedText,
                                            smartVerifyGuard,
                                            customCheckMinutes
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = PtPalette.EmeraldDeep),
                                    modifier = Modifier.testTag("pt_save_anyway_btn")
                                ) {
                                    Text("Save anyway", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                if (ui.fetchLogs.isNotEmpty()) {
                    val formattedLog = remember(ui.fetchLogs) { SharedProductTextParser.formatFetchLog(ui.fetchLogs) }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PtPalette.SurfaceAlt,
                        border = BorderStroke(1.dp, PtPalette.TextSecondary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth().testTag("pt_fetch_log_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Fetch log (${ui.fetchLogs.size})",
                                    style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = PtPalette.TextSecondary
                                )
                                androidx.compose.material3.TextButton(
                                    onClick = {
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(formattedLog))
                                        logCopied = true
                                    },
                                    modifier = Modifier.testTag("pt_copy_fetch_log_btn")
                                ) {
                                    Text(if (logCopied) "Copied" else "Copy", style = DsType.labelSmall, color = PtPalette.Cyan)
                                }
                            }
                            Text(
                                text = formattedLog,
                                style = DsType.labelSmall.copy(fontFamily = DsType.mono.fontFamily),
                                color = PtPalette.TextSecondary,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                ui.previewMeta?.let { meta ->
                    val accent = PtPalette.storeAccent(meta.platform)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = PtPalette.SurfaceAlt,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PtPalette.SurfaceHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!meta.imageUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = meta.imageUrl,
                                        contentDescription = meta.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Rounded.Storefront, contentDescription = null, tint = accent)
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = meta.title,
                                    style = DsType.titleSmall,
                                    color = PtPalette.TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    PtPillBadge(meta.platform.displayName, accent.copy(alpha = 0.16f), accent)
                                    PtPillBadge(
                                        text = meta.confidenceLabel,
                                        containerColor = if (meta.confidenceLabel == "Verified") PtPalette.EmeraldContainer else PtPalette.AmberContainer,
                                        contentColor = if (meta.confidenceLabel == "Verified") PtPalette.Emerald else PtPalette.Amber
                                    )
                                    PtPillBadge(
                                        text = if (meta.inStock) "In Stock" else "Out of Stock",
                                        containerColor = if (meta.inStock) PtPalette.CyanContainer else PtPalette.RoseContainer,
                                        contentColor = if (meta.inStock) PtPalette.Cyan else PtPalette.Rose
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = meta.price?.let { formatInr(it, meta.currencySymbol) } ?: "Tap Browser to verify",
                                        style = DsType.titleSmall.copy(fontFamily = DsType.mono.fontFamily, fontWeight = FontWeight.Bold),
                                        color = if (meta.price != null) PtPalette.Emerald else PtPalette.Amber
                                    )
                                    if (meta.originalPrice != null && meta.price != null && meta.originalPrice > meta.price) {
                                        Text(
                                            text = formatInr(meta.originalPrice, meta.currencySymbol),
                                            style = DsType.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                                            color = PtPalette.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Store Search Bar (edge-to-edge LazyRow chips — never clipped!)
        item(key = "add_browse_stores") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PtGlassCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Or Find on Indian Stores", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                    OutlinedTextField(
                        value = storeSearchQuery,
                        onValueChange = { storeSearchQuery = it },
                        placeholder = { Text("Type product name (e.g. Sony WH-1000XM5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Tap a store below to open its search page, then copy or Share the product link back to A2Z DroidHub.",
                        style = DsType.labelSmall,
                        color = PtPalette.TextSecondary
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ShoppingPlatform.primaryIndianStores, key = { "add_store_${it.name}" }) { store ->
                        val accent = PtPalette.storeAccent(store)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                            modifier = Modifier.clickable {
                                onOpenStoreSearch(storeSearchQuery.ifBlank { "best deals" }, store)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                                Text(
                                    text = store.displayName,
                                    style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = accent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        // Alert Configuration Card
        item(key = "add_rules_card") {
            PtGlassCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text("Tracking & Alert Rules", style = DsType.sectionTitle, color = PtPalette.TextPrimary)

                OutlinedTextField(
                    value = titleOverride,
                    onValueChange = { titleOverride = it },
                    label = { Text("Product Title (auto-filled)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = manualPrice,
                        onValueChange = { manualPrice = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Current Price (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = targetPrice,
                        onValueChange = { targetPrice = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Target Price (₹)") },
                        placeholder = { Text("Optional") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Notify Me On", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PriceAlertMode.entries.forEach { mode ->
                        FilterChip(
                            selected = alertMode == mode,
                            onClick = { alertMode = mode },
                            label = { Text(mode.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Back-in-Stock Alert", style = DsType.body, color = PtPalette.TextPrimary)
                        Text("Alert immediately when out-of-stock item returns", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                    }
                    Switch(checked = backInStockAlert, onCheckedChange = { backInStockAlert = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Pin to Watchlist", style = DsType.body, color = PtPalette.TextPrimary)
                        Text("Keep in priority Watchlist & Live Mode", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                    }
                    Switch(checked = addToWatchlist, onCheckedChange = { addToWatchlist = it })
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Smart Verification Guard", style = DsType.body, color = PtPalette.TextPrimary)
                        Text("Hold sudden >60% drops or >200% spikes for re-verification", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                    }
                    Switch(checked = smartVerifyGuard, onCheckedChange = { smartVerifyGuard = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Custom Text Watch", style = DsType.body, color = PtPalette.TextPrimary)
                        Text("Alert on text changes (e.g. Only 2 left, In stock, Sale live)", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                    }
                    Switch(checked = watchTextEnabled, onCheckedChange = { watchTextEnabled = it })
                }

                if (watchTextEnabled) {
                    OutlinedTextField(
                        value = watchTextContains,
                        onValueChange = { watchTextContains = it },
                        label = { Text("Match Keyword (optional)") },
                        placeholder = { Text("e.g. In stock, Only 2 left") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (customCssSelector.isNotBlank()) {
                    PtPillBadge(
                        text = "Pinned selector: ${customCssSelector.take(40)}",
                        containerColor = PtPalette.CyanContainer,
                        contentColor = PtPalette.Cyan
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    placeholder = { Text("e.g. 256GB Titanium, HDFC 10% offer") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onSaveProduct(
                            ui.addInputUrl,
                            titleOverride,
                            manualPrice,
                            targetPrice,
                            alertMode,
                            significantPct,
                            addToWatchlist,
                            backInStockAlert,
                            priceIncreaseAlert,
                            notes,
                            customCssSelector,
                            watchTextEnabled,
                            watchTextContains,
                            lastObservedText,
                            smartVerifyGuard,
                            customCheckMinutes
                        )
                    },
                    enabled = ui.addInputUrl.isNotBlank() && !ui.isPreviewLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("pt_add_save_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PtPalette.EmeraldDeep,
                        contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF04140E) else Color.White
                    )
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Start Tracking Product", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/**
 * Upgraded Deals Tab:
 * 1) Smart Effective Payable Price & Bank Offer Calculator (MRP, Sale, Coupon %/₹, Bank % + Max Cap, Exchange/EMI, Cashback)
 * 2) Cross-Store Compare across Amazon, Flipkart, Croma, Reliance Digital, Tata CLiQ, Myntra with variant-matching hints
 * 3) Live Store Deals Search with zero clipped buttons or sliced filter chips!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DealsAndOffersTabContent(
    ui: PriceTrackerUiState,
    products: List<TrackedProductEntity>,
    prefillCalcProduct: TrackedProductEntity?,
    onConsumePrefillCalc: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectStore: (ShoppingPlatform?) -> Unit,
    onSearchDeals: () -> Unit,
    onCompareAcrossStores: (String) -> Unit,
    onTrackDeal: (StoreDealResult) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenStoreSearch: (String, ShoppingPlatform) -> Unit,
    onTrackDirectUrl: (String) -> Unit
) {
    // Effective Payable Price Calculator State
    var mrpText by remember { mutableStateOf("") }
    var salePriceText by remember { mutableStateOf("") }
    var couponValueText by remember { mutableStateOf("") }
    var couponIsPercent by remember { mutableStateOf(true) }
    var bankPctText by remember { mutableStateOf("10") }
    var bankMaxCapText by remember { mutableStateOf("1500") }
    var exchangeText by remember { mutableStateOf("") }
    var cashbackText by remember { mutableStateOf("") }
    var selectedCalcLabel by remember { mutableStateOf("") }

    LaunchedEffect(prefillCalcProduct) {
        if (prefillCalcProduct != null) {
            salePriceText = prefillCalcProduct.currentPrice?.toInt()?.toString().orEmpty()
            mrpText = (prefillCalcProduct.originalPrice ?: prefillCalcProduct.currentPrice)?.toInt()?.toString().orEmpty()
            selectedCalcLabel = prefillCalcProduct.title.take(32)
            onConsumePrefillCalc()
        }
    }

    val breakdown = remember(
        mrpText, salePriceText, couponValueText, couponIsPercent,
        bankPctText, bankMaxCapText, exchangeText, cashbackText
    ) {
        val sale = salePriceText.toDoubleOrNull() ?: 0.0
        val mrp = mrpText.toDoubleOrNull() ?: sale
        PriceDiscountEngine.calculateEffectivePrice(
            EffectivePriceInput(
                mrp = mrp,
                salePrice = sale,
                couponValue = couponValueText.toDoubleOrNull() ?: 0.0,
                couponIsPercent = couponIsPercent,
                bankDiscountPct = bankPctText.toDoubleOrNull() ?: 0.0,
                bankMaxCap = bankMaxCapText.toDoubleOrNull() ?: 0.0,
                exchangeOrEmiDeduction = exchangeText.toDoubleOrNull() ?: 0.0,
                cashbackAmount = cashbackText.toDoubleOrNull() ?: 0.0
            )
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PtPalette.Background)
            .testTag("pt_deals_tab"),
        contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Cross-Store Compare & Live Store Search Card
        item(key = "deals_search_card") {
            PtGlassCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                borderColor = PtPalette.Cyan.copy(alpha = 0.30f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Compare & Live Store Deals",
                            style = DsType.sectionTitle,
                            color = PtPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Compare Amazon, Flipkart, Croma, Reliance, Tata CLiQ & Myntra",
                            style = DsType.labelSmall,
                            color = PtPalette.TextSecondary,
                            maxLines = 2
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val q = ui.dealsSearchQuery.ifBlank { products.firstOrNull()?.title.orEmpty() }
                            if (q.isNotBlank()) onCompareAcrossStores(q)
                        },
                        enabled = !ui.isComparing && (ui.dealsSearchQuery.isNotBlank() || products.isNotEmpty()),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("pt_deals_compare_btn")
                    ) {
                        Icon(Icons.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Compare", maxLines = 1, softWrap = false)
                    }
                }

                OutlinedTextField(
                    value = ui.dealsSearchQuery,
                    onValueChange = onQueryChange,
                    placeholder = { Text("e.g. iPhone 16 128GB, Sony XM5, AirPods") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = PtPalette.Cyan) },
                    trailingIcon = {
                        if (ui.dealsSearchQuery.isNotBlank()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear", tint = PtPalette.TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        onCompareAcrossStores(ui.dealsSearchQuery)
                        onSearchDeals()
                    }),
                    modifier = Modifier.fillMaxWidth().testTag("pt_deals_search_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onCompareAcrossStores(ui.dealsSearchQuery) },
                        enabled = ui.dealsSearchQuery.isNotBlank() && !ui.isComparing,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PtPalette.Cyan,
                            contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF041421) else Color.White
                        )
                    ) {
                        if (ui.isComparing) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF041421) else Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("Comparing…", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Compare Stores", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    OutlinedButton(
                        onClick = onSearchDeals,
                        enabled = ui.dealsSearchQuery.isNotBlank() && !ui.isSearchingDeals,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (ui.isSearchingDeals) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Live Deals", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Edge-to-edge Store Filter Chips (proper horizontal contentPadding = 16.dp — ZERO clipping!)
        item(key = "deals_store_chips") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "store_all") {
                    FilterChip(
                        selected = ui.dealsSelectedStore == null,
                        onClick = { onSelectStore(null) },
                        label = { Text("All Stores", maxLines = 1, softWrap = false) }
                    )
                }
                items(ShoppingPlatform.primaryIndianStores, key = { "deal_st_${it.name}" }) { store ->
                    FilterChip(
                        selected = ui.dealsSelectedStore == store,
                        onClick = { onSelectStore(if (ui.dealsSelectedStore == store) null else store) },
                        label = { Text(store.displayName, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        // Side-by-Side Cross-Store Compare Results
        if (ui.compareItems.isNotEmpty()) {
            item(key = "compare_hdr") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Cross-Store Comparison", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                        Text(
                            text = "Query: ${ui.compareQuery}",
                            style = DsType.labelSmall,
                            color = PtPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    PtPillBadge("${ui.compareItems.size} stores", PtPalette.IndigoContainer, PtPalette.Indigo)
                }
            }

            val lowestFoundPrice = ui.compareItems.mapNotNull { it.price }.minOrNull()
            items(ui.compareItems, key = { "cmp_${it.platform.name}" }) { item ->
                val accent = PtPalette.storeAccent(item.platform)
                val isLowest = item.price != null && lowestFoundPrice != null && item.price <= lowestFoundPrice + 1.0
                PtGlassCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    borderColor = if (isLowest) PtPalette.Emerald.copy(alpha = 0.55f) else PtPalette.Border,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                PtPillBadge(item.platform.displayName, accent.copy(alpha = 0.16f), accent)
                                if (isLowest) {
                                    PtPillBadge("Lowest Found", PtPalette.EmeraldContainer, PtPalette.Emerald)
                                }
                                item.variantHints.take(3).forEach { hint ->
                                    PtPillBadge(hint, PtPalette.SurfaceHigh, PtPalette.TextSecondary)
                                }
                            }
                            Text(
                                text = item.title,
                                style = DsType.titleSmall,
                                color = PtPalette.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.statusText,
                                style = DsType.labelSmall,
                                color = PtPalette.TextSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.price?.let { formatInr(it) } ?: "Check Store",
                                style = DsType.titleSmall.copy(fontFamily = DsType.mono.fontFamily, fontWeight = FontWeight.Bold),
                                color = if (isLowest) PtPalette.Emerald else if (item.price != null) PtPalette.TextPrimary else PtPalette.TextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (item.originalPrice != null && item.price != null && item.originalPrice > item.price) {
                                Text(
                                    text = formatInr(item.originalPrice),
                                    style = DsType.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                                    color = PtPalette.TextSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (item.productUrl != null) {
                            FilledTonalButton(
                                onClick = {
                                    onTrackDeal(
                                        StoreDealResult(
                                            id = "cmp_${item.platform.name}_${item.title.hashCode()}",
                                            platform = item.platform,
                                            title = item.title,
                                            url = item.productUrl,
                                            imageUrl = item.imageUrl,
                                            currentPrice = item.price,
                                            originalPrice = item.originalPrice,
                                            variantHints = item.variantHints
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Track", maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = { onOpenUrl(item.productUrl ?: item.searchUrl) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open Store", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // Live Store Deals Results
        if (ui.liveDeals.isNotEmpty()) {
            item(key = "live_deals_hdr") {
                Text(
                    text = "Live Store Listings (${ui.liveDeals.size})",
                    style = DsType.sectionTitle,
                    color = PtPalette.TextPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            items(ui.liveDeals, key = { it.id }) { deal ->
                val accent = PtPalette.storeAccent(deal.platform)
                PtGlassCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(PtPalette.SurfaceHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!deal.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = deal.imageUrl,
                                    contentDescription = deal.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = accent)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(deal.title, style = DsType.titleSmall, color = PtPalette.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                PtPillBadge(deal.platform.displayName, accent.copy(alpha = 0.16f), accent)
                                if (deal.badge.isNotBlank() && deal.badge != deal.platform.displayName) {
                                    PtPillBadge(deal.badge, PtPalette.EmeraldContainer, PtPalette.Emerald)
                                }
                                deal.variantHints.take(2).forEach { h ->
                                    PtPillBadge(h, PtPalette.SurfaceHigh, PtPalette.TextSecondary)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = deal.currentPrice?.let { formatInr(it, deal.currencySymbol) } ?: "Check Price",
                                    style = DsType.titleSmall.copy(fontFamily = DsType.mono.fontFamily, fontWeight = FontWeight.Bold),
                                    color = PtPalette.Emerald
                                )
                                if (deal.originalPrice != null && deal.currentPrice != null && deal.originalPrice > deal.currentPrice) {
                                    Text(
                                        text = formatInr(deal.originalPrice, deal.currencySymbol),
                                        style = DsType.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                                        color = PtPalette.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { onTrackDeal(deal) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Track", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(onClick = { onOpenUrl(deal.url) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open Store", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        } else if (!ui.dealsError.isNullOrBlank()) {
            item(key = "deals_err") {
                PtGlassCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    borderColor = PtPalette.Amber.copy(alpha = 0.4f)
                ) {
                    Text(ui.dealsError, style = DsType.bodySecondary, color = PtPalette.Amber)
                }
            }
        }

        // 2. Smart Effective Payable Price & Bank Offer Calculator
        item(key = "effective_calc_card") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PtGlassCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    borderColor = PtPalette.Emerald.copy(alpha = 0.30f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Calculate, contentDescription = null, tint = PtPalette.Emerald, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Effective Payable Price Calculator", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                            Text(
                                text = if (selectedCalcLabel.isNotBlank()) "Loaded: $selectedCalcLabel"
                                else "Calculate final checkout price after coupon, bank card cap, exchange & cashback",
                                style = DsType.labelSmall,
                                color = PtPalette.TextSecondary,
                                maxLines = 2
                            )
                        }
                    }

                    // Auto-fill chips from tracked products
                    if (products.any { it.currentPrice != null }) {
                        Text("Auto-fill from tracked products:", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(products.filter { it.currentPrice != null }.take(8), key = { "calc_fill_${it.id}" }) { p ->
                                FilterChip(
                                    selected = selectedCalcLabel == p.title.take(32),
                                    onClick = {
                                        salePriceText = p.currentPrice?.toInt()?.toString().orEmpty()
                                        mrpText = (p.originalPrice ?: p.currentPrice)?.toInt()?.toString().orEmpty()
                                        selectedCalcLabel = p.title.take(32)
                                    },
                                    label = {
                                        Text(
                                            "${p.title.take(18)} · ${p.currentPrice?.let { formatInr(it) }.orEmpty()}",
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // MRP + Sale Price
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = mrpText,
                            onValueChange = { mrpText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("MRP (₹)") },
                            placeholder = { Text("79900") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("pt_calc_mrp_input")
                        )
                        OutlinedTextField(
                            value = salePriceText,
                            onValueChange = { salePriceText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Sale Price (₹)") },
                            placeholder = { Text("64999") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("pt_calc_sale_input")
                        )
                    }

                    // Coupon input + % / ₹ toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = couponValueText,
                            onValueChange = { couponValueText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text(if (couponIsPercent) "Coupon (%)" else "Coupon Flat (₹)") },
                            placeholder = { Text(if (couponIsPercent) "5" else "500") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = couponIsPercent,
                            onClick = { couponIsPercent = true },
                            label = { Text("%", maxLines = 1, softWrap = false) }
                        )
                        FilterChip(
                            selected = !couponIsPercent,
                            onClick = { couponIsPercent = false },
                            label = { Text("₹ Flat", maxLines = 1, softWrap = false) }
                        )
                    }

                    // Bank Instant Discount % + Max Cap ₹
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = bankPctText,
                            onValueChange = { bankPctText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Bank Card (%)") },
                            placeholder = { Text("10") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = bankMaxCapText,
                            onValueChange = { bankMaxCapText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Max Cap (₹)") },
                            placeholder = { Text("1500") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Exchange / No-Cost EMI + Cashback
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = exchangeText,
                            onValueChange = { exchangeText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Exchange / EMI (₹)") },
                            placeholder = { Text("0") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cashbackText,
                            onValueChange = { cashbackText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Cashback (₹)") },
                            placeholder = { Text("0") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Payable Breakdown Summary Surface
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = PtPalette.SurfaceAlt,
                        border = BorderStroke(1.dp, PtPalette.Emerald.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CalcBreakdownRow("Original MRP", formatInr(breakdown.mrp), PtPalette.TextSecondary)
                            CalcBreakdownRow(
                                label = "Store Sale Price",
                                value = formatInr(breakdown.salePrice),
                                valueColor = PtPalette.TextPrimary
                            )
                            if (breakdown.couponSavings > 0.5) {
                                CalcBreakdownRow("Coupon Discount", "-${formatInr(breakdown.couponSavings)}", PtPalette.Cyan)
                            }
                            if (breakdown.bankSavings > 0.5) {
                                CalcBreakdownRow("Bank Instant Discount", "-${formatInr(breakdown.bankSavings)}", PtPalette.Cyan)
                            }
                            if (breakdown.exchangeOrEmiSavings > 0.5) {
                                CalcBreakdownRow("Exchange / No-Cost EMI", "-${formatInr(breakdown.exchangeOrEmiSavings)}", PtPalette.Indigo)
                            }
                            if (breakdown.cashbackSavings > 0.5) {
                                CalcBreakdownRow("Cashback", "-${formatInr(breakdown.cashbackSavings)}", PtPalette.Amber)
                            }
                            HorizontalDivider(color = PtPalette.Border, thickness = 0.75.dp, modifier = Modifier.padding(vertical = 2.dp))
                            CalcBreakdownRow(
                                label = "Total Extra Savings",
                                value = "-${formatInr(breakdown.totalExtraSavings)}",
                                valueColor = PtPalette.Emerald
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Final Payable Price",
                                        style = DsType.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = PtPalette.TextPrimary
                                    )
                                    if (breakdown.effectiveDiscountPct > 0) {
                                        Text(
                                            text = "Effective ${breakdown.effectiveDiscountPct}% off MRP (Save ${formatInr(breakdown.totalCombinedSavings)})",
                                            style = DsType.labelSmall,
                                            color = PtPalette.Emerald
                                        )
                                    }
                                }
                                Text(
                                    text = formatInr(breakdown.finalPayablePrice),
                                    style = DsType.titleLarge.copy(
                                        fontFamily = DsType.mono.fontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = PtPalette.Emerald,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Store Portals footer (always clearly readable above nav bar)
        item(key = "deals_supported_stores_footer") {
            PtGlassCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text("Supported Indian Stores", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                Text(
                    text = "Track and compare live listings from Amazon India, Flipkart, Myntra, Croma, Reliance Digital, Tata CLiQ, Ajio, Meesho, and JioMart.",
                    style = DsType.bodySecondary,
                    color = PtPalette.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun CalcBreakdownRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = DsType.bodySecondary, color = PtPalette.TextSecondary)
        Text(
            text = value,
            style = DsType.monoLabel.copy(fontWeight = FontWeight.SemiBold),
            color = valueColor,
            maxLines = 1,
            softWrap = false
        )
    }
}
