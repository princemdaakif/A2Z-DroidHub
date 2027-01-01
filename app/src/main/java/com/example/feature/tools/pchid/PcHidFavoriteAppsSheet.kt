package com.example.feature.tools.pchid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

/**
 * Crisp Windows four-square brand mark drawn directly on Canvas.
 */
@Composable
fun WindowsGlyph(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val gap = this.size.minDimension * 0.14f
        val cell = (this.size.minDimension - gap) / 2f
        val r = CornerRadius(cell * 0.16f, cell * 0.16f)
        drawRoundRect(tint, topLeft = Offset(0f, 0f), size = Size(cell, cell), cornerRadius = r)
        drawRoundRect(tint, topLeft = Offset(cell + gap, 0f), size = Size(cell, cell), cornerRadius = r)
        drawRoundRect(tint, topLeft = Offset(0f, cell + gap), size = Size(cell, cell), cornerRadius = r)
        drawRoundRect(tint, topLeft = Offset(cell + gap, cell + gap), size = Size(cell, cell), cornerRadius = r)
    }
}

/**
 * Polished colorful app icon matching Chrome, Explorer, VS Code, Spotify, and Windows utilities.
 */
@Composable
fun FavoriteAppIcon(
    iconKey: String,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp
) {
    when (iconKey.lowercase()) {
        "youtube" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val rectTop = h * 0.14f
            val rectH = h * 0.72f
            drawRoundRect(
                color = Color(0xFFFF0033),
                topLeft = Offset(0f, rectTop),
                size = Size(w, rectH),
                cornerRadius = CornerRadius(w * 0.24f, w * 0.24f)
            )
            val playPath = Path().apply {
                moveTo(w * 0.40f, h * 0.34f)
                lineTo(w * 0.70f, h * 0.50f)
                lineTo(w * 0.40f, h * 0.66f)
                close()
            }
            drawPath(playPath, color = Color.White)
        }
        "whatsapp" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val c = Offset(w / 2f, h * 0.48f)
            val r = minOf(w, h) * 0.44f
            drawCircle(Color(0xFF25D366), radius = r, center = c)
            val tail = Path().apply {
                moveTo(w * 0.16f, h * 0.70f)
                lineTo(w * 0.08f, h * 0.94f)
                lineTo(w * 0.34f, h * 0.84f)
                close()
            }
            drawPath(tail, color = Color(0xFF25D366))
            drawCircle(Color.White, radius = r * 0.70f, center = c, style = Stroke(width = w * 0.08f))
            val handset = Path().apply {
                moveTo(w * 0.37f, h * 0.34f)
                quadraticTo(w * 0.35f, h * 0.52f, w * 0.58f, h * 0.62f)
                lineTo(w * 0.66f, h * 0.55f)
            }
            drawPath(handset, color = Color.White, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round))
        }
        "instagram" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(
                color = Color(0xFFE1306C),
                size = this.size,
                cornerRadius = CornerRadius(w * 0.28f, w * 0.28f)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(w * 0.18f, h * 0.18f),
                size = Size(w * 0.64f, h * 0.64f),
                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
                style = Stroke(width = w * 0.085f)
            )
            drawCircle(Color.White, radius = w * 0.16f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = w * 0.085f))
            drawCircle(Color.White, radius = w * 0.05f, center = Offset(w * 0.68f, h * 0.32f))
        }
        "telegram" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawCircle(Color(0xFF26A5E4), radius = minOf(w, h) / 2f, center = Offset(w / 2f, h / 2f))
            val plane = Path().apply {
                moveTo(w * 0.20f, h * 0.50f)
                lineTo(w * 0.78f, h * 0.27f)
                lineTo(w * 0.66f, h * 0.77f)
                lineTo(w * 0.45f, h * 0.61f)
                close()
            }
            drawPath(plane, color = Color.White)
        }
        "netflix" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF141414))
                .border(1.dp, Color(0xFFE50914).copy(alpha = 0.55f), RoundedCornerShape(7.dp))
        ) {
            Text("N", color = Color(0xFFE50914), fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.62f).sp)
        }
        "discord" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF5865F2))
        ) {
            Text("D", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.54f).sp)
        }
        "gmail" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(0f, h * 0.14f),
                size = Size(w, h * 0.72f),
                cornerRadius = CornerRadius(w * 0.14f)
            )
            val mPath = Path().apply {
                moveTo(w * 0.10f, h * 0.76f)
                lineTo(w * 0.10f, h * 0.28f)
                lineTo(w * 0.50f, h * 0.56f)
                lineTo(w * 0.90f, h * 0.28f)
                lineTo(w * 0.90f, h * 0.76f)
            }
            drawPath(mPath, color = Color(0xFFEA4335), style = Stroke(width = w * 0.13f, cap = StrokeCap.Round))
        }
        "twitter" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(7.dp))
        ) {
            Text("X", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.56f).sp)
        }
        "facebook" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(Color(0xFF1877F2))
        ) {
            Text("f", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.66f).sp)
        }
        "chrome" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val c = Offset(w / 2f, h / 2f)
            val r = minOf(w, h) / 2f
            drawArc(Color(0xFFEA4335), startAngle = 200f, sweepAngle = 140f, useCenter = true, topLeft = Offset.Zero, size = this.size)
            drawArc(Color(0xFFFBBC05), startAngle = 340f, sweepAngle = 120f, useCenter = true, topLeft = Offset.Zero, size = this.size)
            drawArc(Color(0xFF34A853), startAngle = 100f, sweepAngle = 100f, useCenter = true, topLeft = Offset.Zero, size = this.size)
            drawCircle(Color.White, radius = r * 0.46f, center = c)
            drawCircle(Color(0xFF4285F4), radius = r * 0.36f, center = c)
        }
        "explorer" -> Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                drawRoundRect(
                    color = Color(0xFFE0A82E),
                    topLeft = Offset(w * 0.06f, h * 0.18f),
                    size = Size(w * 0.44f, h * 0.28f),
                    cornerRadius = CornerRadius(w * 0.08f)
                )
                drawRoundRect(
                    color = Color(0xFFF6C84C),
                    topLeft = Offset(w * 0.06f, h * 0.28f),
                    size = Size(w * 0.88f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.10f)
                )
                drawRoundRect(
                    color = Color(0xFF2B88D8),
                    topLeft = Offset(w * 0.24f, h * 0.62f),
                    size = Size(w * 0.52f, h * 0.18f),
                    cornerRadius = CornerRadius(w * 0.06f)
                )
            }
        }
        "vscode" -> Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val backRibbon = Path().apply {
                moveTo(w * 0.72f, h * 0.10f)
                lineTo(w * 0.90f, h * 0.19f)
                lineTo(w * 0.90f, h * 0.81f)
                lineTo(w * 0.72f, h * 0.90f)
                close()
            }
            drawPath(backRibbon, color = Color(0xFF007ACC))
            drawLine(
                color = Color(0xFF22A7F0),
                start = Offset(w * 0.12f, h * 0.34f),
                end = Offset(w * 0.76f, h * 0.82f),
                strokeWidth = w * 0.18f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF38BDF8),
                start = Offset(w * 0.12f, h * 0.66f),
                end = Offset(w * 0.76f, h * 0.18f),
                strokeWidth = w * 0.18f,
                cap = StrokeCap.Round
            )
        }
        "spotify" -> Canvas(modifier = modifier.size(size)) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val r = this.size.minDimension / 2f
            drawCircle(Color(0xFF1DB954), radius = r, center = c)
            val stroke = Stroke(width = r * 0.14f, cap = StrokeCap.Round)
            drawArc(Color(0xFF0B0F1A), 210f, 115f, false, Offset(r * 0.35f, r * 0.45f), Size(r * 1.3f, r * 0.9f), style = stroke)
            drawArc(Color(0xFF0B0F1A), 210f, 115f, false, Offset(r * 0.45f, r * 0.76f), Size(r * 1.1f, r * 0.74f), style = stroke)
            drawArc(Color(0xFF0B0F1A), 212f, 110f, false, Offset(r * 0.56f, r * 1.06f), Size(r * 0.88f, r * 0.58f), style = stroke)
        }
        "terminal" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF1E293B))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(7.dp))
        ) {
            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(size * 0.68f))
        }
        "notepad" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF1D4ED8).copy(alpha = 0.25f))
        ) {
            Icon(Icons.Rounded.Description, contentDescription = null, tint = Color(0xFF60A5FA), modifier = Modifier.size(size * 0.72f))
        }
        "calc" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF0EA5E9).copy(alpha = 0.22f))
        ) {
            Icon(Icons.Rounded.Calculate, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(size * 0.72f))
        }
        "settings" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF64748B).copy(alpha = 0.28f))
        ) {
            Icon(Icons.Rounded.Settings, contentDescription = null, tint = Color(0xFFCBD5E1), modifier = Modifier.size(size * 0.72f))
        }
        "taskmgr" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF10B981).copy(alpha = 0.20f))
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(size * 0.72f))
        }
        "paint" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFFF472B6).copy(alpha = 0.22f))
        ) {
            Icon(Icons.Rounded.Brush, contentDescription = null, tint = Color(0xFFF472B6), modifier = Modifier.size(size * 0.72f))
        }
        "edge" -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(Color(0xFF0284C7))
        ) {
            Icon(Icons.Rounded.Public, contentDescription = null, tint = Color(0xFF7DD3FC), modifier = Modifier.size(size * 0.70f))
        }
        else -> Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF6C7BFF).copy(alpha = 0.24f))
        ) {
            Icon(Icons.Rounded.Apps, contentDescription = null, tint = Color(0xFF818CF8), modifier = Modifier.size(size * 0.68f))
        }
    }
}

/**
 * Dark-mode sheet to pin, replace, reorder, remove, or add custom Quick Launch Windows apps (3 slots).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FavoriteAppsManagerSheet(
    pinnedApps: List<FavoriteApp>,
    colors: PcHidVisualTokens,
    initialModeEdit: Boolean = false,
    onDismiss: () -> Unit,
    onSaveApp: (FavoriteApp, Int?) -> Unit,
    onRemoveApp: (String) -> Unit,
    onMoveApp: (Int, Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val popular = remember { PcHidPreferencesRepository.popularFavoriteApps() }
    var selectedSlot by remember {
        mutableIntStateOf(
            if (initialModeEdit) 0
            else if (pinnedApps.size < PcHidPreferencesRepository.MAX_FAVORITE_APPS) -1
            else (PcHidPreferencesRepository.MAX_FAVORITE_APPS - 1)
        )
    }
    var customName by remember { mutableStateOf("") }
    var customCmd by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.cardBg,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WindowsGlyph(tint = colors.primaryGlow, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (initialModeEdit) "Manage Favorite Apps" else "Add Quick Launch App",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.textSecondary)
                }
            }

            Text(
                text = "PINNED SLOTS (${pinnedApps.size}/${PcHidPreferencesRepository.MAX_FAVORITE_APPS})",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = colors.textSecondary
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pinnedApps.forEachIndexed { idx, app ->
                    val isSelected = selectedSlot == idx
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) colors.primarySoftBg else colors.recessedBg,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) colors.primary else colors.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedSlot = idx }
                            .testTag("fav_slot_$idx")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val resolvedIcon = PcQuickLaunchHelper.inferIconKey(app.name, app.command, app.iconKey)
                            val launchPlan = remember(app) { PcQuickLaunchHelper.resolveLaunchPlan(app) }
                            FavoriteAppIcon(iconKey = resolvedIcon, size = 26.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (launchPlan.usesNativeFallback) "Native app → else Chrome" else "Win+R → ${app.command}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (idx > 0) {
                                IconButton(onClick = { onMoveApp(idx, idx - 1) }) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (idx < pinnedApps.lastIndex) {
                                IconButton(onClick = { onMoveApp(idx, idx + 1) }) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { onRemoveApp(app.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove ${app.name}", tint = colors.dangerText, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                if (pinnedApps.isEmpty()) {
                    Text(
                        text = "No apps pinned yet. Tap any popular app or add a custom command below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }

            if (pinnedApps.size == PcHidPreferencesRepository.MAX_FAVORITE_APPS) {
                val maxSlots = PcHidPreferencesRepository.MAX_FAVORITE_APPS
                val activeNum = if (selectedSlot in 0 until maxSlots) selectedSlot + 1 else maxSlots
                Text(
                    text = "Tap a slot above to replace (Slot $activeNum selected).",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primaryGlow
                )
            }

            Text(
                text = "POPULAR WINDOWS APPS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = colors.textSecondary
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                popular.forEach { preset ->
                    val alreadyPinned = pinnedApps.any { it.command.equals(preset.command, ignoreCase = true) }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (alreadyPinned) colors.primarySoftBg else colors.keyBg,
                        border = BorderStroke(1.dp, if (alreadyPinned) colors.primary.copy(alpha = 0.6f) else colors.cardBorder),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val targetSlot = if (pinnedApps.size < PcHidPreferencesRepository.MAX_FAVORITE_APPS) null
                                else selectedSlot.takeIf { it in pinnedApps.indices } ?: pinnedApps.lastIndex
                                onSaveApp(
                                    preset.copy(id = "fav_${preset.command}_${UUID.randomUUID().toString().take(4)}"),
                                    targetSlot
                                )
                                if (!initialModeEdit) onDismiss()
                            }
                            .testTag("fav_preset_${preset.command}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            FavoriteAppIcon(iconKey = preset.iconKey, size = 20.dp)
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Text(
                text = "CUSTOM APP (WIN + R COMMAND)",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = colors.textSecondary
            )

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.recessedBg,
                unfocusedContainerColor = colors.recessedBg,
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.cardBorder,
                focusedTextColor = colors.textPrimary,
                unfocusedTextColor = colors.textPrimary,
                focusedPlaceholderColor = colors.textSecondary,
                unfocusedPlaceholderColor = colors.textSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it.take(18) },
                    placeholder = { Text("App Name", fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(0.9f).testTag("fav_custom_name")
                )
                OutlinedTextField(
                    value = customCmd,
                    onValueChange = { customCmd = it.take(160) },
                    placeholder = { Text("e.g. notepad", fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1.1f).testTag("fav_custom_cmd")
                )
            }

            Button(
                onClick = {
                    if (customName.isNotBlank() && customCmd.isNotBlank()) {
                        val targetSlot = if (pinnedApps.size < PcHidPreferencesRepository.MAX_FAVORITE_APPS) null
                        else selectedSlot.takeIf { it in pinnedApps.indices } ?: pinnedApps.lastIndex
                        val trimmedName = customName.trim()
                        val trimmedCmd = customCmd.trim()
                        onSaveApp(
                            FavoriteApp(
                                id = "custom_${UUID.randomUUID().toString().take(8)}",
                                name = trimmedName,
                                command = trimmedCmd,
                                iconKey = PcQuickLaunchHelper.inferIconKey(trimmedName, trimmedCmd)
                            ),
                            targetSlot
                        )
                        customName = ""
                        customCmd = ""
                        onDismiss()
                    }
                },
                enabled = customName.isNotBlank() && customCmd.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                    disabledContainerColor = colors.keyBg,
                    disabledContentColor = colors.textSecondary
                ),
                contentPadding = PaddingValues(vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("fav_custom_save_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                val maxSlots = PcHidPreferencesRepository.MAX_FAVORITE_APPS
                val activeNum = if (selectedSlot in 0 until maxSlots) selectedSlot + 1 else maxSlots
                Text(
                    text = if (pinnedApps.size < maxSlots) "Pin Custom App"
                    else "Pin to Slot $activeNum",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}
