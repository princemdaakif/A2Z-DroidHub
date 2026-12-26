package com.example.feature.transfer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.feature.home.formatBytes
import kotlin.math.PI
import kotlin.math.sin

/**
 * 5-stage pipeline header:
 * Connect -> Handshake -> Transfer -> Verify -> Done
 */
@Composable
fun TransferPipelineStepper(
    activeStepIndex: Int,
    accent: Color? = null,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val effectiveAccent = accent ?: t.accent
    val steps = listOf("Connect", "Handshake", "Transfer", "Verify", "Done")
    DroidHubCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            steps.forEachIndexed { idx, label ->
                val completed = idx < activeStepIndex
                val active = idx == activeStepIndex
                val dotColor = when {
                    completed -> t.success
                    active -> effectiveAccent
                    else -> t.divider
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (active) 12.dp else 9.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = label,
                        style = DroidHubType.caption.copy(
                            fontSize = 10.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = when {
                            active -> t.textPrimary
                            completed -> t.success
                            else -> t.textMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (idx < steps.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(2.dp)
                            .background(if (idx < activeStepIndex) t.success else t.divider)
                    )
                }
            }
        }
    }
}

/**
 * Animated horizontal data-transfer wave. Stops animating when paused to save battery.
 */
@Composable
fun AnimatedTransferWaveBar(
    accent: Color,
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val phase = if (isPaused) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "transfer_wave")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        animated
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
    ) {
        val midY = size.height / 2f
        val amp = if (isPaused) 2f else size.height * 0.28f
        val path = Path()
        val steps = 48
        for (i in 0..steps) {
            val x = (i.toFloat() / steps) * size.width
            val rad = (i.toFloat() / steps) * (4f * PI.toFloat()) - phase
            val y = midY + sin(rad) * amp
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = accent.copy(alpha = 0.88f),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
        val path2 = Path()
        for (i in 0..steps) {
            val x = (i.toFloat() / steps) * size.width
            val rad = (i.toFloat() / steps) * (4f * PI.toFloat()) - phase * 1.4f + 1.2f
            val y = midY + sin(rad) * (amp * 0.65f)
            if (i == 0) path2.moveTo(x, y) else path2.lineTo(x, y)
        }
        drawPath(
            path = path2,
            color = accent.copy(alpha = 0.28f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

/**
 * Old Phone -> New Phone transfer visual for Phone Clone live progress.
 */
@Composable
fun PhoneCloneBridgeVisual(
    isSending: Boolean,
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val accent = if (isSending) t.accent else Color(0xFF6D5CE7)
    DroidHubCard(modifier = modifier, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DroidHubIconBox(
                    icon = Icons.Rounded.PhoneAndroid,
                    tint = t.accent,
                    size = 44.dp,
                    iconSize = 22.dp,
                    contentDescription = "Old Phone"
                )
                Spacer(Modifier.height(4.dp))
                Text("Old phone", style = DroidHubType.caption.copy(fontSize = 11.sp), color = t.textSecondary)
            }
            Box(modifier = Modifier.weight(1f)) {
                AnimatedTransferWaveBar(accent = accent, isPaused = isPaused)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DroidHubIconBox(
                    icon = Icons.Rounded.Smartphone,
                    tint = t.success,
                    size = 44.dp,
                    iconSize = 22.dp,
                    contentDescription = "New Phone"
                )
                Spacer(Modifier.height(4.dp))
                Text("New phone", style = DroidHubType.caption.copy(fontSize = 11.sp), color = t.textSecondary)
            }
        }
    }
}

/**
 * "Save To" card showing current destination with instant switching when an SD card is mounted.
 */
@Composable
fun StorageDestinationPill(
    selected: StorageDestination,
    available: List<StorageRootInfo>,
    displayPath: String,
    onSelect: (StorageDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val hasSd = available.any { it.destination == StorageDestination.SD_CARD }
    DroidHubCard(
        modifier = modifier.testTag("storage_destination_pill"),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DroidHubIconBox(
                icon = if (selected == StorageDestination.SD_CARD) Icons.Rounded.SdStorage else Icons.Rounded.Folder,
                tint = t.success,
                size = 38.dp,
                iconSize = 20.dp
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Save to",
                    style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                    color = t.textMuted
                )
                Text(
                    text = displayPath,
                    style = DroidHubType.itemTitle.copy(fontSize = 13.sp),
                    color = t.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (hasSd) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                available.forEach { root ->
                    val isChosen = root.destination == selected
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isChosen) t.success.copy(alpha = t.iconBoxAlpha) else t.cardSub,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(root.destination) }
                            .testTag("save_dest_${root.destination.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "${root.label} (${formatBytes(root.availableBytes)} free)",
                                style = DroidHubType.caption.copy(
                                    fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 11.5.sp
                                ),
                                color = if (isChosen) t.success else t.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Per-file transfer queue card showing completed checkmarks, active item, and upcoming files.
 */
@Composable
fun LiveFileQueueCard(
    progress: LiveTransferProgress,
    isClone: Boolean,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    DroidHubCard(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
        Text(
            text = if (isClone) "Transfer queue" else "Files in queue",
            style = DroidHubType.sectionLabel,
            color = t.textSecondary
        )
        Spacer(Modifier.height(8.dp))

        if (isClone && (progress.completedCategories.isNotEmpty() || progress.currentCategory.isNotBlank())) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val chips = (progress.completedCategories + listOfNotNull(progress.currentCategory.takeIf { it.isNotBlank() })).take(4)
                chips.forEach { cat ->
                    val isDone = cat in progress.completedCategories && cat != progress.currentCategory
                    val tint = if (isDone) t.success else t.accent
                    Surface(
                        shape = CircleShape,
                        color = tint.copy(alpha = t.iconBoxAlpha)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.Sync,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(cat, style = DroidHubType.caption.copy(fontSize = 11.sp), color = t.textPrimary, maxLines = 1)
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (progress.currentFileName.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DroidHubShapes.InnerCard)
                        .background(t.accent.copy(alpha = t.iconBoxAlpha))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, tint = t.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = progress.currentFileName,
                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (progress.isVerifying) "Verifying" else "Active",
                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                        color = t.accent
                    )
                }
            }

            progress.completedFileNames.takeLast(4).reversed().forEach { name ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Verified", tint = t.success, modifier = Modifier.size(15.dp))
                    Text(
                        text = name,
                        style = DroidHubType.caption,
                        color = t.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            progress.queuedFileNames.take(3).forEach { name ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = "Queued", tint = t.textMuted, modifier = Modifier.size(14.dp))
                    Text(
                        text = name,
                        style = DroidHubType.caption,
                        color = t.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
