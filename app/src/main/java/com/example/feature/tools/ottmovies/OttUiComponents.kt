package com.example.feature.tools.ottmovies

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.data.local.OttWatchHistoryEntity
import com.example.data.local.OttWatchlistEntity

internal val OttAccentColor = Color(0xFFE11D48) // Cinema crimson-rose accent

@Composable
internal fun ottAccent(): Color {
    val t = droidHubTokens()
    return if (t.isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
}

@Composable
internal fun OttPosterImage(
    url: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    Box(
        modifier = modifier.background(t.cardSub),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNotBlank()) {
            val request = remember(context, url) {
                ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(150)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = contentDescription,
                tint = t.textMuted.copy(alpha = 0.55f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
internal fun OttHeroBanner(
    item: OttMediaItem,
    isSaved: Boolean,
    onWatchClick: () -> Unit,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    val shape = DroidHubShapes.Hero

    Surface(
        shape = shape,
        color = t.heroCard,
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onWatchClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val artUrl = item.backdropUrl.ifBlank { item.posterUrl }
            if (artUrl.isNotBlank()) {
                OttPosterImage(
                    url = artUrl,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x280E1220),
                                Color(0x990E1220),
                                Color(0xEB0E1220)
                            )
                        )
                    )
            )
            // Top badges
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OttOverlayPill(
                        text = if (item.isPlayableDirect) "PLAY NOW" else item.type.label.uppercase(),
                        bg = if (item.isPlayableDirect) accent else Color(0xB30E1220),
                        fg = Color.White
                    )
                    if (item.rating.isNotBlank()) {
                        OttOverlayPill(
                            text = "★ ${item.rating}",
                            bg = Color(0xB30E1220),
                            fg = Color(0xFFFBBF24)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color(0x990E1220),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onSaveClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = if (isSaved) "Remove from library" else "Save to library",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Bottom title & CTA
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = DroidHubType.pageTitle.copy(fontSize = 20.sp),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val metaText = listOfNotNull(
                    item.year.takeIf { it.isNotBlank() },
                    item.runtime.takeIf { it.isNotBlank() },
                    item.genres.take(2).joinToString(" · ").takeIf { it.isNotBlank() }
                ).joinToString("  •  ")
                if (metaText.isNotBlank()) {
                    Text(
                        text = metaText,
                        style = DroidHubType.caption,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onWatchClick)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color(0xFF141B34),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (item.isPlayableDirect) "Watch" else "Details",
                                style = DroidHubType.button.copy(fontSize = 13.sp),
                                color = Color(0xFF141B34)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OttOverlayPill(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = DroidHubType.caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun OttMediaPosterCard(
    item: OttMediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    widthDp: Int = 128
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    Column(
        modifier = modifier
            .width(widthDp.dp)
            .clip(DroidHubShapes.Card)
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(16.dp))
                .background(t.card)
        ) {
            OttPosterImage(
                url = item.posterUrl,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize()
            )
            if (item.rating.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xC20E1220),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = item.rating,
                            style = DroidHubType.caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }
            if (item.isPlayableDirect) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.94f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = "FREE",
                        style = DroidHubType.caption.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(horizontal = 2.dp)) {
            Text(
                text = item.title,
                style = DroidHubType.itemTitle.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = t.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = listOfNotNull(
                item.year.takeIf { it.isNotBlank() },
                item.type.label
            ).joinToString(" · ")
            Text(
                text = sub,
                style = DroidHubType.caption.copy(fontSize = 11.5.sp),
                color = t.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun OttMediaRail(
    title: String,
    items: List<OttMediaItem>,
    onItemClick: (OttMediaItem) -> Unit,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    if (items.isEmpty()) return
    val t = droidHubTokens()
    val accent = ottAccent()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = DroidHubType.cardTitle.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                color = t.textPrimary
            )
            if (actionLabel != null && onActionClick != null) {
                Text(
                    text = actionLabel,
                    style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onActionClick)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items = items, key = { it.id }) { item ->
                OttMediaPosterCard(item = item, onClick = { onItemClick(item) })
            }
        }
    }
}

@Composable
internal fun OttContinueWatchingCard(
    entry: OttWatchHistoryEntity,
    onResume: () -> Unit,
    onRemove: () -> Unit
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    val progress = if (entry.durationMs > 0L) {
        (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = DroidHubShapes.Card,
        color = t.card,
        modifier = Modifier
            .width(236.dp)
            .clip(DroidHubShapes.Card)
            .clickable(role = Role.Button, onClick = onResume)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(t.cardSub)
            ) {
                OttPosterImage(
                    url = entry.backdropUrl.ifBlank { entry.posterUrl },
                    contentDescription = entry.title,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(Color(0x20000000), Color(0x99000000)))
                        )
                )
                Surface(
                    shape = CircleShape,
                    color = Color(0xCC0E1220),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", tint = Color.White)
                    }
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Surface(shape = CircleShape, color = Color(0x99000000), modifier = Modifier.size(26.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove from history",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                color = accent,
                trackColor = t.progressTrack,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.title,
                    style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp),
                    color = t.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = buildString {
                    if (entry.season > 0 && entry.episode > 0) append("S${entry.season}·E${entry.episode} ")
                    if (entry.durationMs > 0L) {
                        val remaining = (entry.durationMs - entry.positionMs).coerceAtLeast(0L)
                        append("${OttParsers.formatDurationMs(remaining)} left")
                    } else {
                        append("Tap to resume")
                    }
                }
                Text(
                    text = sub,
                    style = DroidHubType.caption.copy(fontSize = 11.5.sp),
                    color = t.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun OttLiveChannelRow(
    channel: OttLiveChannel,
    onClick: () -> Unit
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    Surface(
        shape = DroidHubShapes.Card,
        color = t.card,
        modifier = Modifier
            .fillMaxWidth()
            .clip(DroidHubShapes.Card)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(DroidHubShapes.IconBox)
                    .background(accent.copy(alpha = t.iconBoxAlpha)),
                contentAlignment = Alignment.Center
            ) {
                if (channel.logoUrl.isNotBlank()) {
                    OttPosterImage(
                        url = channel.logoUrl,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.LiveTv,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = channel.name,
                    style = DroidHubType.itemTitle,
                    color = t.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        channel.group.takeIf { it.isNotBlank() },
                        channel.playlistName.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    style = DroidHubType.caption,
                    color = t.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = t.iconBoxAlpha)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Text("LIVE", style = DroidHubType.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = accent)
                }
            }
        }
    }
}

internal fun OttWatchlistEntity.toMediaItem(): OttMediaItem = OttMediaItem(
    id = id,
    title = title,
    type = OttMediaType.fromWire(mediaType),
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    year = year,
    rating = rating,
    genres = genresCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
    provider = provider,
    directStreamUrl = directStreamUrl,
    isPlayableDirect = directStreamUrl.isNotBlank() && (provider == "open" || provider == "m3u")
)

internal fun openInExternalPlayer(context: Context, url: String, title: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), "video/*")
            putExtra("title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open with video player"))
    }.onFailure {
        runCatching {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
        }.onFailure {
            Toast.makeText(context, "No external video player found.", Toast.LENGTH_SHORT).show()
        }
    }
}

internal fun shareOttText(context: Context, text: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share"))
    }
}

internal fun copyOttText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
}
