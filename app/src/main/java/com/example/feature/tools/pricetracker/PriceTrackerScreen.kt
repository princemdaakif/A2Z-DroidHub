package com.example.feature.tools.pricetracker

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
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
fun PriceTrackerScreen(
    initialSharedUrl: String? = null,
    initialProductId: String? = null,
    initialRefreshNow: Boolean = false,
    onConsumeInitialArg: () -> Unit = {},
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: PriceTrackerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val selectedProduct by viewModel.selectedProduct.collectAsStateWithLifecycle()
    val selectedHistory by viewModel.selectedHistory.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var urlInput by remember { mutableStateOf("") }
    var hasNotifPerm by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var showNotifRationale by remember { mutableStateOf(false) }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hasNotifPerm = ok
    }

    LaunchedEffect(initialSharedUrl, initialProductId, initialRefreshNow) {
        if (!initialProductId.isNullOrBlank()) {
            viewModel.selectProduct(initialProductId)
            onConsumeInitialArg()
        } else if (!initialSharedUrl.isNullOrBlank()) {
            urlInput = initialSharedUrl
            viewModel.trackProductUrl(initialSharedUrl)
            onConsumeInitialArg()
        } else if (initialRefreshNow) {
            viewModel.checkAllNow()
            onConsumeInitialArg()
        }
    }

    LaunchedEffect(ui.bannerMessage) {
        val msg = ui.bannerMessage ?: return@LaunchedEffect
        onNotify(msg)
        viewModel.clearBanner()
    }

    val activeDetail = selectedProduct
    if (activeDetail != null) {
        BackHandler { viewModel.selectProduct(null) }
        ProductDetailView(
            product = activeDetail,
            points = selectedHistory,
            isRefreshing = ui.isRefreshingAll,
            onBack = { viewModel.selectProduct(null) },
            onCheckNow = { viewModel.checkSingleProduct(activeDetail) },
            onSaveAlert = { target, mode -> viewModel.updateTargetAndAlertMode(activeDetail, target, mode) },
            onOpenStore = { viewModel.openProductInAppOrBrowser(activeDetail.resolvedUrl.ifBlank { activeDetail.url }) },
            onDelete = { viewModel.deleteProduct(activeDetail.id) },
            modifier = modifier
        )
        return
    }

    Column(modifier = modifier.fillMaxSize().testTag("tool_price_tracker")) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Tracked (${products.size})") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Schedule & Settings") })
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectedTab == 0) {
                if (settings.offlineModeEnabled) {
                    item(key = "offline_warn") {
                        DsSurfaceCard {
                            Text("Offline Mode is enabled", style = DsType.sectionTitle)
                            Text(
                                "Turn off Offline Mode in Settings to fetch new product prices from Amazon, Flipkart, Meesho, Myntra, or Ajio.",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    item(key = "notif_perm") {
                        DsSurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Enable Price Alerts notifications", style = DsType.sectionTitle)
                                    Text("Required to notify you immediately when a product price drops.", style = DsType.bodySecondary)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { showNotifRationale = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Grant Notification Permission")
                            }
                        }
                    }
                }

                item(key = "add_product_card") {
                    DsSurfaceCard {
                        Text("Add by link or Android Share Sheet", style = DsType.sectionTitle)
                        Text(
                            "Supports Amazon (amzn.in), Flipkart (fkrt.it), Meesho, Myntra, and Ajio links.",
                            style = DsType.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Paste shopping product URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("price_tracker_url_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    viewModel.trackProductUrl(urlInput)
                                    urlInput = ""
                                },
                                enabled = urlInput.isNotBlank() && !ui.isTrackingNew,
                                modifier = Modifier.weight(1f).testTag("price_tracker_track_btn")
                            ) {
                                Icon(Icons.Rounded.TrackChanges, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (ui.isTrackingNew) "Resolving…" else "Track")
                            }
                            OutlinedButton(
                                onClick = viewModel::checkAllNow,
                                enabled = products.isNotEmpty() && !ui.isRefreshingAll
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Check all")
                            }
                        }
                        if (ui.isTrackingNew || ui.isRefreshingAll) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                if (products.isEmpty()) {
                    item(key = "empty_products") {
                        CleanEmptyState(
                            Icons.Rounded.ShoppingBag,
                            "No tracked products yet",
                            "Paste a product link above or tap Share inside Amazon, Flipkart, Meesho, Myntra, or Ajio and choose A2Z DroidHub."
                        )
                    }
                } else {
                    items(products, key = { it.id }) { p ->
                        ProductRowCard(product = p, onClick = { viewModel.selectProduct(p.id) })
                    }
                }
            } else {
                item(key = "schedule_card") {
                    DsSurfaceCard {
                        Text("Periodic Price Check Interval", style = DsType.sectionTitle)
                        Text("Requires active internet connection (NetworkType.CONNECTED).", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour", 360 to "6 hours").forEach { (minVal, label) ->
                                FilterChip(
                                    selected = settings.priceCheckIntervalMinutes == minVal,
                                    onClick = { viewModel.setCheckIntervalMinutes(minVal) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }

                item(key = "live_mode_card") {
                    DsSurfaceCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Live Mode (Every 1 min · FGS)", style = DsType.sectionTitle)
                                Text(
                                    "Warning: Keeps a foreground service running every 60 seconds and increases battery usage. Limited to the first 5 tracked products.",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.priceLiveModeEnabled,
                                onCheckedChange = viewModel::setLiveModeEnabled
                            )
                        }
                    }
                }

                item(key = "battery_opt_help") {
                    DsSurfaceCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (ui.isIgnoringBatteryOptimizations) "Battery optimization: Unrestricted"
                                    else "Background check reliability",
                                    style = DsType.sectionTitle
                                )
                                Text(
                                    "On Xiaomi, Realme, Vivo, Oppo, OnePlus, or Samsung phones, aggressive battery savers may delay background price checks unless A2Z DroidHub is set to Unrestricted.",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = viewModel::openBatteryOptimizationSettings, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Battery Optimization Settings")
                        }
                    }
                }
            }
        }
    }

    if (showNotifRationale && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AlertDialog(
            onDismissRequest = { showNotifRationale = false },
            title = { Text("Notification Permission") },
            text = { Text("Price Tracker uses notifications solely to alert you with the high-priority Price Alerts channel when a tracked product drops in price.") },
            confirmButton = {
                Button(onClick = {
                    showNotifRationale = false
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showNotifRationale = false }) { Text("Not now") }
            }
        )
    }
}

@Composable
private fun ProductRowCard(product: TrackedProductEntity, onClick: () -> Unit) {
    val cur = product.currentPrice
    val prev = product.previousPrice
    val delta = if (cur != null && prev != null) cur - prev else 0.0
    val platform = ShoppingPlatform.fromStored(product.platform)

    DsSurfaceCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = product.imageUrl,
                contentDescription = product.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(product.title, style = DsType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SubtleStatusChip(platform.displayName)
                    if (product.statusMessage.isNotBlank()) {
                        Text(product.statusMessage, style = DsType.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (cur != null) "${product.currencySymbol}${cur.toInt()}" else "Price unavailable",
                        style = DsType.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (delta < -0.5) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Price dropped", tint = Color(0xFF1B9E4B), modifier = Modifier.size(18.dp))
                    } else if (delta > 0.5) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Price increased", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    }
                    product.lowestPrice?.let { low ->
                        Text("Low: ${product.currencySymbol}${low.toInt()}", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductDetailView(
    product: TrackedProductEntity,
    points: List<PricePointEntity>,
    isRefreshing: Boolean,
    onBack: () -> Unit,
    onCheckNow: () -> Unit,
    onSaveAlert: (Double?, String) -> Unit,
    onOpenStore: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var targetInput by remember(product.id, product.targetPrice) {
        mutableStateOf(product.targetPrice?.toInt()?.toString().orEmpty())
    }
    var alertMode by remember(product.id, product.alertMode) { mutableStateOf(product.alertMode) }
    val modelProducer = remember { CartesianChartModelProducer() }

    val chartPrices = remember(points, product.currentPrice) {
        val raw = points.map { it.price.toFloat() }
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
                lineSeries {
                    series(chartPrices)
                }
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("price_detail_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "detail_hdr") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to list")
                }
                Text("Product Details", style = DsType.screenTitle, modifier = Modifier.weight(1f))
                IconButton(onClick = onCheckNow, enabled = !isRefreshing) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Check price now")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete product")
                }
            }
        }

        item(key = "detail_summary") {
            DsSurfaceCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = product.imageUrl,
                        contentDescription = product.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(84.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleStatusChip(ShoppingPlatform.fromStored(product.platform).displayName)
                        Text(product.title, style = DsType.sectionTitle, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = product.currentPrice?.let { "${product.currencySymbol}${it.toInt()}" } ?: "Price unavailable",
                            style = DsType.screenTitle,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val lowText = product.lowestPrice?.let { "Lowest ${product.currencySymbol}${it.toInt()}" } ?: "Lowest —"
                        val highText = product.highestPrice?.let { "High ${product.currencySymbol}${it.toInt()}" } ?: "High —"
                        Text("$lowText · $highText", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (product.lastCheckedMs > 0L) {
                            Text(
                                "Checked: ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(product.lastCheckedMs))}",
                                style = DsType.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onOpenStore, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open in Store App / Browser")
                }
            }
        }

        item(key = "detail_chart") {
            DsSurfaceCard {
                Text("Price History (${points.size} check(s))", style = DsType.sectionTitle)
                Spacer(Modifier.height(8.dp))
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
                } else {
                    Text("No numeric price points recorded yet. Tap Refresh above to check now.", style = DsType.bodySecondary)
                }
            }
        }

        item(key = "detail_alerts") {
            DsSurfaceCard {
                Text("Target Price & Alert Mode", style = DsType.sectionTitle)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = targetInput,
                    onValueChange = { targetInput = it },
                    label = { Text("Optional target price (${product.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = alertMode == "ANY_DROP",
                        onClick = { alertMode = "ANY_DROP" },
                        label = { Text("Notify on any drop") }
                    )
                    FilterChip(
                        selected = alertMode == "TARGET_ONLY",
                        onClick = { alertMode = "TARGET_ONLY" },
                        label = { Text("Notify at target only") }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onSaveAlert(targetInput.toDoubleOrNull(), alertMode) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Alert Rules")
                }
            }
        }
    }
}
