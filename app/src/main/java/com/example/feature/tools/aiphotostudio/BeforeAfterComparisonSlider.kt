package com.example.feature.tools.aiphotostudio

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Smooth interactive Before/After split comparison slider aligned cleanly
 * to the fitted image bounds during editing tasks.
 */
@Composable
fun BeforeAfterComparisonSlider(
    originalBitmap: Bitmap?,
    editedBitmap: Bitmap,
    compareEnabled: Boolean,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    imageModifier: Modifier = Modifier
) {
    val colors = LocalAiStudioColors.current
    val safeEdited = editedBitmap.takeUnless { it.isRecycled || it.width <= 0 || it.height <= 0 } ?: return
    val safeOriginal = originalBitmap?.takeUnless { it.isRecycled || it.width <= 0 || it.height <= 0 }
    val previewImg = remember(safeEdited) { safeEdited.asImageBitmap() }
    val originalImg = remember(safeOriginal) { safeOriginal?.asImageBitmap() }

    if (!compareEnabled || originalImg == null || safeOriginal == null) {
        Canvas(
            modifier = modifier
                .fillMaxSize()
                .then(imageModifier)
                .testTag("ai_preview_canvas")
        ) {
            if (!safeEdited.isRecycled && size.width > 0f && size.height > 0f) {
                val imgW = previewImg.width.toFloat().coerceAtLeast(1f)
                val imgH = previewImg.height.toFloat().coerceAtLeast(1f)
                val fitScale = min(size.width / imgW, size.height / imgH)
                val drawW = (imgW * fitScale).coerceAtLeast(1f)
                val drawH = (imgH * fitScale).coerceAtLeast(1f)
                val imgLeft = (size.width - drawW) * 0.5f
                val imgTop = (size.height - drawH) * 0.5f
                drawImage(
                    image = previewImg,
                    dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt()),
                    dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt())
                )
            }
        }
        return
    }

    var isDragging by remember { mutableStateOf(false) }
    val animatedSplit by animateFloatAsState(
        targetValue = splitFraction.coerceIn(0.05f, 0.95f),
        animationSpec = if (isDragging) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        },
        label = "compare_split_fraction"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("ai_before_after_slider")
    ) {
        val density = LocalDensity.current
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val imgW = previewImg.width.toFloat().coerceAtLeast(1f)
        val imgH = previewImg.height.toFloat().coerceAtLeast(1f)
        val fitScale = min(containerW / imgW, containerH / imgH)
        val drawW = (imgW * fitScale).coerceAtLeast(1f)
        val drawH = (imgH * fitScale).coerceAtLeast(1f)
        val imgLeft = (containerW - drawW) * 0.5f
        val imgTop = (containerH - drawH) * 0.5f
        val splitX = imgLeft + drawW * animatedSplit

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imgLeft, drawW) {
                    detectTapGestures { offset ->
                        val frac = ((offset.x - imgLeft) / drawW).coerceIn(0.05f, 0.95f)
                        onSplitChange(frac)
                    }
                }
                .pointerInput(imgLeft, drawW) {
                    detectHorizontalDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val frac = ((change.position.x - imgLeft) / drawW).coerceIn(0.05f, 0.95f)
                            onSplitChange(frac)
                        }
                    )
                }
        ) {
            val dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt())
            val dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt())

            // Draw full "AFTER" edited bitmap inside fitted frame
            if (!safeEdited.isRecycled) {
                drawImage(
                    image = previewImg,
                    dstOffset = dstOffset,
                    dstSize = dstSize
                )
            }

            // Clip and draw "BEFORE" original bitmap on the left side of splitX
            if (!safeOriginal.isRecycled) {
                clipRect(
                    left = imgLeft,
                    top = imgTop,
                    right = splitX,
                    bottom = imgTop + drawH
                ) {
                    drawImage(
                        image = originalImg,
                        dstOffset = dstOffset,
                        dstSize = dstSize
                    )
                }
            }

            // Soft glow along the divider
            drawLine(
                brush = Brush.verticalGradient(
                    listOf(
                        colors.accentPink.copy(alpha = 0.25f),
                        colors.accentPink.copy(alpha = 0.55f),
                        colors.accentCyan.copy(alpha = 0.25f)
                    )
                ),
                start = Offset(splitX, imgTop),
                end = Offset(splitX, imgTop + drawH),
                strokeWidth = 8.dp.toPx()
            )

            // Crisp core divider line
            drawLine(
                brush = Brush.verticalGradient(listOf(colors.accentPink, colors.accentCyan)),
                start = Offset(splitX, imgTop),
                end = Offset(splitX, imgTop + drawH),
                strokeWidth = 2.5.dp.toPx()
            )
        }

        // Draggable 48.dp touch-target comparison handle centered on divider
        val handleSizePx = with(density) { 48.dp.toPx() }
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (splitX - handleSizePx * 0.5f).roundToInt(),
                        y = (imgTop + drawH * 0.5f - handleSizePx * 0.5f).roundToInt()
                    )
                }
                .size(48.dp)
                .testTag("ai_compare_handle"),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = colors.surface.copy(alpha = 0.94f),
                border = BorderStroke(2.dp, colors.accentPink),
                modifier = Modifier
                    .size(38.dp)
                    .shadow(6.dp, CircleShape)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Drag left for After",
                        tint = colors.accentPink,
                        modifier = Modifier.size(16.dp)
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Drag right for Before",
                        tint = colors.accentCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // BEFORE / AFTER corner badges anchored inside fitted image bounds
        val padPx = with(density) { 10.dp.toPx() }
        AnimatedVisibility(
            visible = animatedSplit > 0.14f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (imgLeft + padPx).roundToInt(),
                        y = (imgTop + padPx).roundToInt()
                    )
                }
        ) {
            CompareCornerBadge(
                text = "BEFORE",
                accent = colors.accentPink
            )
        }

        AnimatedVisibility(
            visible = animatedSplit < 0.86f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .offset {
                    val approxBadgeW = with(density) { 64.dp.toPx() }
                    IntOffset(
                        x = (imgLeft + drawW - approxBadgeW - padPx).roundToInt(),
                        y = (imgTop + padPx).roundToInt()
                    )
                }
        ) {
            CompareCornerBadge(
                text = "AFTER",
                accent = colors.accentCyan
            )
        }
    }
}

@Composable
private fun CompareCornerBadge(
    text: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.Black.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.7f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.7.sp
            ),
            color = Color.White,
            modifier = Modifier
                .background(Color.Transparent)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
