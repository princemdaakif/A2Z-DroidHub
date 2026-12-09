package com.example.feature.tools.pricetracker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsType
import com.example.data.local.TrackedProductEntity

internal val PRIMARY_SUPPORTED_STORES = listOf(
    ShoppingPlatform.AMAZON,
    ShoppingPlatform.FLIPKART,
    ShoppingPlatform.MYNTRA,
    ShoppingPlatform.CROMA,
    ShoppingPlatform.RELIANCE_DIGITAL,
    ShoppingPlatform.TATA_CLIQ
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddProductScreenView(
    ui: PriceTrackerUiState,
    initialUrlValue: String = "",
    onBack: () -> Unit,
    onTrackUrl: (url: String, targetPrice: Double?, addToWatchlist: Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSearchPlatform: (ShoppingPlatform) -> Unit,
    onSearchStore: () -> Unit,
    onOpenBrowserSearch: (String, ShoppingPlatform) -> Unit,
    onTrackSearchResult: (ProductSearchResult) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var urlInput by remember(initialUrlValue) { mutableStateOf(initialUrlValue) }
    var targetPriceInput by remember { mutableStateOf("") }
    var addToWatchlist by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("pt_add_product_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "add_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("pt_add_back_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to dashboard")
                }
                Column(Modifier.weight(1f)) {
                    Text("Add Product", style = DsType.screenTitle, color = PtPalette.TextPrimary)
                    Text(
                        "Search, paste a link, or share from shopping apps",
                        style = DsType.bodySecondary,
                        color = PtPalette.TextSecondary
                    )
                }
            }
        }

        item(key = "supported_stores") {
            PtGlassCard(contentPadding = PaddingValues(14.dp)) {
                Text("Supported Indian Shopping Apps & Stores", style = DsType.label, color = PtPalette.TealBright)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PRIMARY_SUPPORTED_STORES.forEach { store ->
                        PtPillBadge(
                            text = store.displayName,
                            containerColor = PtPalette.BlueContainer,
                            contentColor = PtPalette.OnBlueContainer
                        )
                    }
                    PtPillBadge(
                        text = "Meesho · Ajio · Web Stores",
                        containerColor = PtPalette.SurfaceHigh,
                        contentColor = PtPalette.TextSecondary
                    )
                }
            }
        }

        // 1) Paste Product URL
        item(key = "paste_url_card") {
            PtGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AddLink, contentDescription = null, tint = PtPalette.Teal)
                    Text("Paste Product URL", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                }
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Product link") },
                    placeholder = { Text("https://www.amazon.in/dp/...") },
                    singleLine = true,
                    trailingIcon = {
                        Row {
                            if (urlInput.isNotEmpty()) {
                                IconButton(onClick = { urlInput = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear URL")
                                }
                            }
                            IconButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text.orEmpty()
                                    if (clip.isNotBlank()) {
                                        urlInput = PriceParsingAndAlertRules.extractFirstUrl(clip) ?: clip.trim()
                                    } else {
                                        onNotify("Clipboard is empty")
                                    }
                                },
                                modifier = Modifier.testTag("price_tracker_paste_btn")
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste link", tint = PtPalette.TealBright)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("price_tracker_url_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = targetPriceInput,
                        onValueChange = { targetPriceInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Target ₹ (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = addToWatchlist,
                        onClick = { addToWatchlist = !addToWatchlist },
                        label = { Text("Watchlist") },
                        leadingIcon = {
                            Icon(
                                if (addToWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
                Button(
                    onClick = {
                        onTrackUrl(urlInput, targetPriceInput.toDoubleOrNull(), addToWatchlist)
                        urlInput = ""
                        targetPriceInput = ""
                    },
                    enabled = urlInput.isNotBlank() && !ui.isTrackingNew,
                    modifier = Modifier.fillMaxWidth().testTag("price_tracker_track_btn")
                ) {
                    Icon(Icons.Rounded.TrackChanges, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (ui.isTrackingNew) "Fetching price & offers…" else "Track Product")
                }
                if (ui.isTrackingNew) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // 2) Search Products by Name
        item(key = "search_by_name_card") {
            PtGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = PtPalette.Blue)
                    Text("Search Products by Name", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                }
                Text(
                    "Pick a store and search live listings, or open the store search page directly.",
                    style = DsType.bodySecondary,
                    color = PtPalette.TextSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PRIMARY_SUPPORTED_STORES, key = { it.name }) { store ->
                        FilterChip(
                            selected = ui.searchPlatform == store,
                            onClick = { onSelectSearchPlatform(store) },
                            label = { Text(store.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = ui.searchQuery,
                    onValueChange = onSearchQueryChange,
                    label = { Text("Product name (e.g., Sony WH-1000XM5)") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth().testTag("price_tracker_search_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSearchStore,
                        enabled = ui.searchQuery.isNotBlank() && !ui.isSearching,
                        modifier = Modifier.weight(1f).testTag("price_tracker_search_btn")
                    ) {
                        Text(if (ui.isSearching) "Searching…" else "Search Store")
                    }
                    OutlinedButton(
                        onClick = { onOpenBrowserSearch(ui.searchQuery, ui.searchPlatform) },
                        enabled = ui.searchQuery.isNotBlank()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open App/Web")
                    }
                }
                if (ui.isSearching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                ui.searchError?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PtPalette.ErrorCoral.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = DsType.bodySecondary,
                            color = PtPalette.ErrorCoral,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        if (ui.searchResults.isNotEmpty()) {
            items(ui.searchResults, key = { it.url }) { res ->
                SearchResultCard(
                    result = res,
                    isBusy = ui.isTrackingNew,
                    onTrack = { onTrackSearchResult(res) }
                )
            }
        }

        // 3) Share Option Guide
        item(key = "share_import_guide") {
            PtGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Share, contentDescription = null, tint = PtPalette.TealBright)
                    Text("Import Using Share from Shopping Apps", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                }
                Text(
                    "1. Open any product on Amazon, Flipkart, Myntra, Croma, Reliance Digital, or Tata CLiQ.\n" +
                        "2. Tap the Share button and choose A2Z DroidHub.\n" +
                        "3. The product opens straight inside Price Tracker with live price, MRP, and offers.",
                    style = DsType.bodySecondary,
                    color = PtPalette.TextSecondary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExploreDealsTabContent(
    ui: PriceTrackerUiState,
    products: List<TrackedProductEntity>,
    onSearchQueryChange: (String) -> Unit,
    onSelectSearchPlatform: (ShoppingPlatform) -> Unit,
    onSearchStore: () -> Unit,
    onOpenBrowserSearch: (String, ShoppingPlatform) -> Unit,
    onTrackSearchResult: (ProductSearchResult) -> Unit,
    onCheckOffersProduct: (TrackedProductEntity) -> Unit,
    onEvaluateStandaloneOffer: (rawOffer: String, samplePrice: Double?, platform: ShoppingPlatform) -> Unit,
    onOpenProduct: (String) -> Unit,
    onOpenAddProduct: () -> Unit,
    onOpenCompare: () -> Unit
) {
    var checkerOfferText by remember { mutableStateOf("") }
    var checkerSamplePrice by remember { mutableStateOf("") }
    var checkerStore by remember { mutableStateOf(ShoppingPlatform.AMAZON) }

    val dealItems = remember(products) {
        products.mapNotNull { p ->
            val cur = p.currentPrice ?: return@mapNotNull null
            val offers = PriceDiscountEngine.deserializeOffers(p.offersJson)
            val eval = PriceDiscountEngine.evaluateDiscounts(
                originalPrice = p.originalPrice ?: p.highestPrice,
                sellingPrice = cur,
                offers = offers,
                includeUnverified = false
            )
            val refPrice = eval.originalPrice ?: p.previousPrice ?: p.highestPrice
            val dropPct = if (refPrice != null && refPrice > cur) {
                PriceParsingAndAlertRules.computeDropPercent(refPrice, cur)
            } else 0
            if (dropPct > 0 || eval.verifiedOffers.isNotEmpty() || eval.extraOfferSavings > 0.0) {
                Triple(p, eval, dropPct)
            } else null
        }.sortedByDescending { (_, eval, dropPct) ->
            maxOf(dropPct, eval.totalEffectiveDiscountPct)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("pt_explore_deals_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1) Discount Checker Workbench
        item(key = "discount_checker_workbench") {
            PtGlassCard(
                containerColor = PtPalette.SurfaceHigh,
                borderColor = PtPalette.Teal.copy(alpha = 0.4f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = PtPalette.TealBright)
                        Column {
                            Text("Discount & Coupon Checker", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                            Text(
                                "Check coupons, bank offers & cashback before checkout",
                                style = DsType.labelSmall,
                                color = PtPalette.TextSecondary
                            )
                        }
                    }
                    FilledTonalButton(onClick = onOpenCompare, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Icon(Icons.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Compare")
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PRIMARY_SUPPORTED_STORES, key = { it.name }) { store ->
                        FilterChip(
                            selected = checkerStore == store,
                            onClick = { checkerStore = store },
                            label = { Text(store.displayName) }
                        )
                    }
                }

                OutlinedTextField(
                    value = checkerOfferText,
                    onValueChange = { checkerOfferText = it },
                    label = { Text("Paste coupon code or bank offer text") },
                    placeholder = { Text("e.g. HDFC 10% up to 1500 min 5000, or FLAT500") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pt_checker_offer_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = checkerSamplePrice,
                        onValueChange = { checkerSamplePrice = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Product price ₹") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onEvaluateStandaloneOffer(
                                checkerOfferText,
                                checkerSamplePrice.toDoubleOrNull(),
                                checkerStore
                            )
                        },
                        enabled = checkerOfferText.isNotBlank(),
                        modifier = Modifier.testTag("pt_checker_evaluate_btn")
                    ) {
                        Text("Verify Offer")
                    }
                }

                ui.standaloneCheckedOffer?.let { checked ->
                    val priceVal = checkerSamplePrice.toDoubleOrNull()
                    val eval = if (priceVal != null) {
                        PriceDiscountEngine.evaluateDiscounts(
                            originalPrice = null,
                            sellingPrice = priceVal,
                            offers = listOf(checked),
                            includeUnverified = checked.verificationStatus != OfferVerificationStatus.EXPIRED
                        )
                    } else null

                    PtOfferCard(
                        offer = checked,
                        sellingPrice = priceVal,
                        currencySymbol = "₹"
                    )
                    if (eval?.finalPayablePrice != null && eval.extraOfferSavings > 0.0) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PtPalette.DropGreen.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Estimated Payable Price", style = DsType.bodySecondary, color = PtPalette.TextPrimary)
                                Text(
                                    text = formatInr(eval.finalPayablePrice, "₹"),
                                    style = DsType.titleLarge.copy(fontFamily = DsType.mono.fontFamily),
                                    color = PtPalette.DropGreen
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2) Live Search Deals Across Stores
        item(key = "explore_search_box") {
            PtGlassCard {
                Text("Search Live Store Deals", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PRIMARY_SUPPORTED_STORES, key = { it.name }) { store ->
                        FilterChip(
                            selected = ui.searchPlatform == store,
                            onClick = { onSelectSearchPlatform(store) },
                            label = { Text(store.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = ui.searchQuery,
                    onValueChange = onSearchQueryChange,
                    label = { Text("Search product deals by name") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSearchStore,
                        enabled = ui.searchQuery.isNotBlank() && !ui.isSearching,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (ui.isSearching) "Searching…" else "Search Deals")
                    }
                    OutlinedButton(
                        onClick = { onOpenBrowserSearch(ui.searchQuery, ui.searchPlatform) },
                        enabled = ui.searchQuery.isNotBlank()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Store Web")
                    }
                }
                if (ui.isSearching) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                ui.searchError?.let { err ->
                    Text(err, style = DsType.bodySecondary, color = PtPalette.ErrorCoral)
                }
            }
        }

        if (ui.searchResults.isNotEmpty()) {
            items(ui.searchResults, key = { "explore_${it.url}" }) { res ->
                SearchResultCard(
                    result = res,
                    isBusy = ui.isTrackingNew,
                    onTrack = { onTrackSearchResult(res) }
                )
            }
        }

        // 3) Today's Best Discounts & Verified Offers from Tracked Products
        item(key = "explore_best_deals_hdr") {
            Text(
                text = "Best Discounts & Offers (${dealItems.size})",
                style = DsType.sectionTitle,
                color = PtPalette.TextPrimary
            )
        }

        if (dealItems.isEmpty()) {
            item(key = "explore_deals_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.Storefront,
                    title = "No active discounts detected yet",
                    subtitle = "Track products from Amazon, Flipkart, Myntra, Croma, Reliance Digital, or Tata CLiQ to automatically scan live coupons and bank offers."
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenAddProduct, modifier = Modifier.fillMaxWidth()) {
                    Text("Add Product to Check Discounts")
                }
            }
        } else {
            items(dealItems, key = { "deal_${it.first.id}" }) { (product, eval, dropPct) ->
                val platform = ShoppingPlatform.fromStored(product.platform)
                PtGlassCard(modifier = Modifier.clickable { onOpenProduct(product.id) }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ProductThumbnail(
                            imageUrl = product.imageUrl,
                            title = product.title,
                            modifier = Modifier.size(60.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(product.title, style = DsType.titleSmall, color = PtPalette.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                PtPillBadge(platform.displayName, PtPalette.BlueContainer, PtPalette.OnBlueContainer)
                                if (maxOf(dropPct, eval.totalEffectiveDiscountPct) > 0) {
                                    PtPillBadge(
                                        "-${maxOf(dropPct, eval.totalEffectiveDiscountPct)}% OFF",
                                        PtPalette.DropGreen.copy(alpha = 0.18f),
                                        PtPalette.DropGreen
                                    )
                                }
                                if (eval.verifiedOffers.isNotEmpty()) {
                                    PtPillBadge(
                                        "${eval.verifiedOffers.size} Verified Offer${if (eval.verifiedOffers.size > 1) "s" else ""}",
                                        PtPalette.TealContainer,
                                        PtPalette.OnTealContainer
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                eval.originalPrice?.let { mrp ->
                                    Text(
                                        text = formatInr(mrp, product.currencySymbol),
                                        style = DsType.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                                        color = PtPalette.TextSecondary
                                    )
                                }
                                Text(
                                    text = formatInr(eval.finalPayablePrice ?: product.currentPrice, product.currencySymbol),
                                    style = DsType.titleLarge.copy(fontFamily = DsType.mono.fontFamily),
                                    color = PtPalette.DropGreen
                                )
                            }
                        }
                        IconButton(onClick = { onCheckOffersProduct(product) }, enabled = !ui.isCheckingOffers) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh offers", tint = PtPalette.TealBright)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ComparePricesScreenView(
    products: List<TrackedProductEntity>,
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onOpenProduct: (String) -> Unit,
    onSearchStoreToCompare: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val compared = remember(products, selectedIds) {
        val chosen = products.filter { it.id in selectedIds }
        if (chosen.size >= 2) chosen else products.take(3)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("pt_compare_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "cmp_header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("pt_compare_back_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text("Compare Prices", style = DsType.screenTitle, color = PtPalette.TextPrimary)
                    Text(
                        "Compare MRP, selling price, verified discounts & lowest recorded price",
                        style = DsType.bodySecondary,
                        color = PtPalette.TextSecondary
                    )
                }
            }
        }

        if (products.isEmpty()) {
            item(key = "cmp_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.CompareArrows,
                    title = "No tracked products to compare",
                    subtitle = "Add the same product from two stores (like Amazon and Flipkart or Croma) to compare final payable prices side-by-side."
                )
            }
        } else {
            item(key = "cmp_picker") {
                PtGlassCard {
                    Text("Select 2 to 4 items to compare", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    products.take(8).forEach { item ->
                        val checked = item.id in compared.map { it.id }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleSelect(item.id) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleSelect(item.id) })
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = DsType.bodySecondary, color = PtPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${ShoppingPlatform.fromStored(item.platform).displayName} · ${formatInr(item.currentPrice, item.currencySymbol)}",
                                    style = DsType.labelSmall,
                                    color = PtPalette.TealBright
                                )
                            }
                        }
                    }
                }
            }

            items(compared, key = { "cmp_${it.id}" }) { p ->
                val offers = PriceDiscountEngine.deserializeOffers(p.offersJson)
                val eval = PriceDiscountEngine.evaluateDiscounts(p.originalPrice ?: p.highestPrice, p.currentPrice, offers)
                val platform = ShoppingPlatform.fromStored(p.platform)

                PtGlassCard(modifier = Modifier.clickable { onOpenProduct(p.id) }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ProductThumbnail(p.imageUrl, p.title, Modifier.size(56.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            PtPillBadge(platform.displayName, PtPalette.BlueContainer, PtPalette.OnBlueContainer)
                            Spacer(Modifier.height(4.dp))
                            Text(p.title, style = DsType.titleSmall, color = PtPalette.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    HorizontalDivider(color = PtPalette.Border.copy(alpha = 0.5f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        CompareCol("Original", formatInr(eval.originalPrice, p.currencySymbol))
                        CompareCol("Current", formatInr(p.currentPrice, p.currencySymbol), PtPalette.TealBright)
                        CompareCol("Payable", formatInr(eval.finalPayablePrice, p.currencySymbol), PtPalette.DropGreen)
                        CompareCol("All-Time Low", formatInr(p.lowestPrice, p.currencySymbol))
                    }
                    OutlinedButton(
                        onClick = { onSearchStoreToCompare(p.title.take(40)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Search this item on other stores")
                    }
                }
            }
        }
    }
}

@Composable
private fun CompareCol(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color = PtPalette.TextPrimary) {
    Column {
        Text(label, style = DsType.labelSmall, color = PtPalette.TextSecondary)
        Text(value, style = DsType.mono, color = valueColor)
    }
}

@Composable
private fun SearchResultCard(
    result: ProductSearchResult,
    isBusy: Boolean,
    onTrack: () -> Unit
) {
    PtGlassCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ProductThumbnail(
                imageUrl = result.imageUrl,
                title = result.title,
                modifier = Modifier.size(58.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(result.title, style = DsType.titleSmall, color = PtPalette.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PtPillBadge(result.platform.displayName, PtPalette.BlueContainer, PtPalette.OnBlueContainer)
                    result.price?.let { p ->
                        Text(formatInr(p, result.currencySymbol), style = DsType.mono, color = PtPalette.TealBright)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onTrack, enabled = !isBusy) {
                Text("Track")
            }
        }
    }
}
