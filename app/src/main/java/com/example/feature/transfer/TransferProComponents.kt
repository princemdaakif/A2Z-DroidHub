package com.example.feature.transfer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.home.formatBytes
import kotlin.math.PI
import kotlin.math.sin

/**
 * 5-stage animated pipeline header:
 * Connecting -> Handshaking -> Transferring -> Verifying -> Done
 */
@Composable
fun TransferPipelineStepper(
    activeStepIndex: Int, // 0..4
    accent: Color = ObsidianPalette.CatTransfer,
    modifier: Modifier = Modifier
) {
    val steps = listOf("Connect", "Handshake", "Transfer", "Verify", "Done")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianPalette.Surface)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        steps.forEachIndexed { idx, label ->
            val completed = idx < activeStepIndex
            val active = idx == activeStepIndex
            val dotColor = when {
                completed -> ObsidianPalette.CatBattery
                active -> accent
                else -> ObsidianPalette.BorderStrong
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
                    color = when {
                        active -> ObsidianPalette.TextPrimary
                        completed -> ObsidianPalette.CatBattery
                        else -> ObsidianPalette.TextMuted
                    },
                    fontSize = 10.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (idx < steps.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(12.dp)
                        .height(2.dp)
                        .background(
                            if (idx < activeStepIndex) ObsidianPalette.CatBattery
                            else ObsidianPalette.Border
                        )
                )
            }
        }
    }
}

/**
 * Smooth 60fps animated horizontal data-transfer wave.
 */
@Composable
fun AnimatedTransferWaveBar(
    accent: Color,
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "transfer_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
    ) {
        val midY = size.height / 2f
        val amp = if (isPaused) 2f else size.height * 0.28f
        val activePhase = if (isPaused) 0f else phase
        val path = Path()
        val steps = 48
        for (i in 0..steps) {
            val x = (i.toFloat() / steps) * size.width
            val rad = (i.toFloat() / steps) * (4f * PI.toFloat()) - activePhase
            val y = midY + sin(rad) * amp
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = accent.copy(alpha = 0.85f),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
        // Secondary subtle ghost wave
        val path2 = Path()
        for (i in 0..steps) {
            val x = (i.toFloat() / steps) * size.width
            val rad = (i.toFloat() / steps) * (4f * PI.toFloat()) - activePhase * 1.4f + 1.2f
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
 * Animated Old Phone -> New Phone transfer visual for Phone Clone live progress.
 */
@Composable
fun PhoneCloneBridgeVisual(
    isSending: Boolean,
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = if (isSending) ObsidianPalette.CatTransfer else ObsidianPalette.CatApps
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianPalette.CatTransfer.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = "Old Phone",
                        tint = ObsidianPalette.CatTransfer,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("Old Phone", color = ObsidianPalette.TextSecondary, fontSize = 11.sp)
            }

            Box(modifier = Modifier.weight(1f)) {
                AnimatedTransferWaveBar(accent = accent, isPaused = isPaused)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianPalette.CatBattery.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = "New Phone",
                        tint = ObsidianPalette.CatBattery,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("New Phone", color = ObsidianPalette.TextSecondary, fontSize = 11.sp)
            }
        }
    }
}

/**
 * "Save To" pill showing current destination (Internal Storage/Download/A2Z-DroidHub or SD Card)
 * with instant switching when an SD card is mounted.
 */
@Composable
fun StorageDestinationPill(
    selected: StorageDestination,
    available: List<StorageRootInfo>,
    displayPath: String,
    onSelect: (StorageDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasSd = available.any { it.destination == StorageDestination.SD_CARD }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border),
        modifier = modifier
            .fillMaxWidth()
            .testTag("storage_destination_pill")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (selected == StorageDestination.SD_CARD) Icons.Rounded.SdStorage else Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = ObsidianPalette.CatBattery,
                    modifier = Modifier.size(18.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Save To",
                        color = ObsidianPalette.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = displayPath,
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (hasSd) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    available.forEach { root ->
                        val isChosen = root.destination == selected
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isChosen) ObsidianPalette.CatBattery.copy(alpha = 0.16f) else ObsidianPalette.SubCard,
                            border = BorderStroke(
                                1.dp,
                                if (isChosen) ObsidianPalette.CatBattery.copy(alpha = 0.55f) else ObsidianPalette.Border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(root.destination) }
                                .testTag("save_dest_${root.destination.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "${root.label} (${formatBytes(root.availableBytes)} free)",
                                    color = if (isChosen) ObsidianPalette.CatBattery else ObsidianPalette.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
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
}

/**
 * Per-file transfer queue card showing completed checkmarks, current active item, and upcoming files.
 */
@Composable
fun LiveFileQueueCard(
    progress: LiveTransferProgress,
    isClone: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isClone) "CATEGORY & FILE QUEUE" else "TRANSFER QUEUE",
                color = ObsidianPalette.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp
            )

            if (isClone && (progress.completedCategories.isNotEmpty() || progress.currentCategory.isNotBlank())) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val chips = (progress.completedCategories + listOfNotNull(progress.currentCategory.takeIf { it.isNotBlank() })).take(4)
                    chips.forEach { cat ->
                        val isDone = cat in progress.completedCategories && cat != progress.currentCategory
                        Surface(
                            shape = CircleShape,
                            color = if (isDone) ObsidianPalette.CatBattery.copy(alpha = 0.14f)
                            else ObsidianPalette.CatTransfer.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.Sync,
                                    contentDescription = null,
                                    tint = if (isDone) ObsidianPalette.CatBattery else ObsidianPalette.CatTransfer,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = cat,
                                    color = ObsidianPalette.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Active file row
            if (progress.currentFileName.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianPalette.CatTransfer.copy(alpha = 0.10f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = ObsidianPalette.CatTransfer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = progress.currentFileName,
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (progress.isVerifying) "Verifying" else "Active",
                        color = ObsidianPalette.CatTransfer,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Recently completed files with green checkmarks
            progress.completedFileNames.takeLast(4).reversed().forEach { name ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Verified",
                        tint = ObsidianPalette.CatBattery,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = name,
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Upcoming queued files
            progress.queuedFileNames.take(3).forEach { name ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = "Queued",
                        tint = ObsidianPalette.TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = name,
                        color = ObsidianPalette.TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
