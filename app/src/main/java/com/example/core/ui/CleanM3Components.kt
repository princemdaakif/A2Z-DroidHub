package com.example.core.ui

import android.annotation.SuppressLint
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/**
 * 5 main bottom-navigation tabs: Home, Apps, Transfer, Tools, Settings.
 * Private DNS lives inside Tools -> Network.
 */
enum class DroidHubTab(
    val route: String,
    val labelRes: Int,
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", R.string.nav_home, R.string.title_home, AppSymbols.TabHome.selected, AppSymbols.TabHome.idle),
    APPS("apps", R.string.nav_apps, R.string.title_apps, AppSymbols.TabStore.selected, AppSymbols.TabStore.idle),
    TRANSFER("transfer", R.string.nav_transfer, R.string.title_transfer, AppSymbols.TabTransfer.selected, AppSymbols.TabTransfer.idle),
    TOOLS("tools", R.string.nav_tools, R.string.title_tools, AppSymbols.TabTools.selected, AppSymbols.TabTools.idle),
    SETTINGS("settings", R.string.nav_settings, R.string.title_settings, AppSymbols.TabSettings.selected, AppSymbols.TabSettings.idle)
}

/**
 * Standard clean Material 3 tonal card aligned with A2Z DroidHub's Light/Dark design system:
 * 18dp radius, borderless theme surface (#FFFFFF light / #1A2035 dark), zero elevation, 16dp padding.
 */
@Composable
fun CleanCard(
    modifier: Modifier = Modifier,
    containerColor: Color = droidHubTokens().card,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = DroidHubShapes.Card,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                content = content
            )
        }
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = DroidHubShapes.Card,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                content = content
            )
        }
    }
}

/**
 * Clean expandable section card with smooth high-refresh-rate spring animation and 48dp touch target.
 */
@Composable
fun ExpandableSectionCard(
    title: String,
    icon: ImageVector,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    trailingChip: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val t = droidHubTokens()
    CleanCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DroidHubShapes.InnerCard)
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DroidHubIconBox(
                icon = icon,
                tint = t.accent,
                size = 42.dp,
                iconSize = 20.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = DroidHubType.itemTitle,
                    color = t.textPrimary
                )
                Text(
                    text = summary,
                    style = DroidHubType.caption,
                    color = t.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (trailingChip != null) {
                SubtleStatusChip(trailingChip)
                Spacer(Modifier.width(6.dp))
            }
            AnimatedSymbolIcon(
                pair = AppSymbols.ExpandChevron,
                selected = expanded,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = t.textSecondary
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut(tween(150)) + shrinkVertically(spring(stiffness = Spring.StiffnessMedium))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

/**
 * Subtle tonal pill status chip aligned with the DroidHub design system.
 */
@Composable
fun SubtleStatusChip(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = droidHubTokens().cardSub,
    contentColor: Color = droidHubTokens().textPrimary
) {
    Surface(
        modifier = modifier,
        shape = DroidHubShapes.Pill,
        color = containerColor
    ) {
        Text(
            text = text,
            style = DroidHubType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * Clean key-value detail row inside expandable sections.
 */
@Composable
fun InfoKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = DroidHubType.caption,
            color = t.textSecondary,
            modifier = Modifier.weight(0.46f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = DroidHubType.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            color = t.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.54f),
            textAlign = TextAlign.End
        )
    }
}

/**
 * Section label header for grouped lists.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    Text(
        text = title,
        style = DroidHubType.sectionLabel,
        color = t.accent,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp)
    )
}

/**
 * Smooth Material 3 circular progress ring for RAM / Battery / Health telemetry.
 */
@Composable
fun CleanProgressRing(
    progress: Float,
    centerTitle: String,
    centerSubtitle: String,
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    strokeWidth: Dp = 10.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "ring_anim"
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = primary,
                startAngle = -90f,
                sweepAngle = animated * 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = centerSubtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Subtle tonal shimmer loading placeholder.
 */
@Composable
fun SubtleShimmerBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmer_alpha"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha))
    )
}

/**
 * Clean minimal empty state card aligned with DroidHubDesignSystem.
 */
@Composable
fun CleanEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    DroidHubEmptyState(
        icon = icon,
        title = title,
        description = subtitle,
        modifier = modifier
    )
}

/**
 * Clean error state card with a "Try again" pill button aligned with DroidHubDesignSystem.
 */
@Composable
fun CleanErrorState(
    title: String,
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    DroidHubErrorState(
        title = title,
        message = message,
        retryLabel = "Try again",
        onRetry = onRetry,
        modifier = modifier
    )
}

/**
 * Friendly permission rationale dialog shared across all features.
 */
@Composable
fun PermissionRationaleDialog(
    title: String,
    message: String,
    confirmLabel: String = "Continue",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    DroidHubDialog(
        title = title,
        onDismissRequest = onDismiss,
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        dismissLabel = "Not now",
        onDismissButton = onDismiss
    ) {
        Text(
            text = message,
            style = DroidHubType.body,
            color = droidHubTokens().textSecondary
        )
    }
}

/**
 * CameraX + ML Kit Barcode Scanner composable shared by Transfer and Tools QR scanner.
 */
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun MlKitQrScannerView(
    onBarcodeDetected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    var delivered by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { scanner.close() }
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                runCatching {
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { imageProxy ->
                        val mediaImage = imageProxy.image
                        if (mediaImage != null && !delivered) {
                            val input = InputImage.fromMediaImage(
                                mediaImage,
                                imageProxy.imageInfo.rotationDegrees
                            )
                            scanner.process(input)
                                .addOnSuccessListener { barcodes ->
                                    val value = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                    if (value != null && !delivered) {
                                        delivered = true
                                        previewView.post { onBarcodeDetected(value) }
                                    }
                                }
                                .addOnCompleteListener { imageProxy.close() }
                        } else {
                            imageProxy.close()
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(14.dp))
    )
}
