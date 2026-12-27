package com.example.feature.tools.ottmovies

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.DroidHubBottomSheet
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.data.local.OttAddonEntity
import com.example.data.local.OttPlaylistEntity
import com.example.data.local.OttWatchHistoryEntity

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OttDetailScreen(
    detail: OttMediaDetail,
    isSaved: Boolean,
    isLoadingDetail: Boolean,
    isLoadingStreams: Boolean,
    selectedSeason: Int,
    streams: List<OttStreamOption>,
    subtitles: List<OttSubtitleOption>,
    resumeHistory: OttWatchHistoryEntity?,
    playerPref: OttPlayerPreference,
    onSelectSeason: (Int) -> Unit,
    onEpisodeSelected: (OttEpisode) -> Unit,
    onToggleSave: () -> Unit,
    onPlayStream: (OttStreamOption, OttEpisode?) -> Unit,
    onOpenSourcesSheet: () -> Unit,
    onRefreshStreams: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val accent = ottAccent()
    val item = detail.item
    var expandSynopsis by remember(item.id) { mutableStateOf(false) }
    var activeEpisode by remember(item.id) { mutableStateOf<OttEpisode?>(null) }

    val seasonEpisodes = remember(detail.episodes, selectedSeason) {
        detail.episodes.filter { it.season == selectedSeason }
    }

    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Hero Backdrop Header
            item(key = "detail_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp)
                        .background(t.cardSub)
                ) {
                    val art = item.backdropUrl.ifBlank { item.posterUrl }
                    if (art.isNotBlank()) {
                        OttPosterImage(
                            url = art,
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
                                        Color(0x660E1220),
                                        Color(0x330E1220),
                                        t.background
                                    )
                                )
                            )
                    )
                    // Status-bar-safe top actions
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0x880E1220),
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(shape = CircleShape, color = Color(0x880E1220), modifier = Modifier.size(48.dp)) {
                                IconButton(onClick = {
                                    shareOttText(context, "${item.title} (${item.year}) — Discovered on A2Z DroidHub")
                                }) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            Surface(shape = CircleShape, color = Color(0x880E1220), modifier = Modifier.size(48.dp)) {
                                IconButton(onClick = onToggleSave) {
                                    Icon(
                                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = if (isSaved) "Remove from library" else "Save to library",
                                        tint = if (isSaved) Color(0xFFFB7185) else Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Poster + Title overlay
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        OttPosterImage(
                            url = item.posterUrl,
                            contentDescription = item.title,
                            modifier = Modifier
                                .width(98.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = item.title,
                                style = DroidHubType.pageTitle.copy(fontSize = 21.sp, lineHeight = 25.sp),
                                color = t.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val metaLine = listOfNotNull(
                                item.type.label,
                                item.year.takeIf { it.isNotBlank() },
                                item.runtime.takeIf { it.isNotBlank() },
                                item.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }
                            ).joinToString(" · ")
                            Text(
                                text = metaLine,
                                style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium),
                                color = t.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (detail.country.isNotBlank() || detail.status.isNotBlank()) {
                                Text(
                                    text = listOfNotNull(
                                        detail.country.takeIf { it.isNotBlank() },
                                        detail.status.takeIf { it.isNotBlank() }
                                    ).joinToString(" · "),
                                    style = DroidHubType.caption.copy(fontSize = 11.5.sp),
                                    color = t.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Primary actions
            item(key = "detail_actions") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val primaryStream = streams.firstOrNull { !it.isExternalOnly } ?: streams.firstOrNull()
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        DroidHubPrimaryButton(
                            label = when {
                                isLoadingStreams && primaryStream == null -> "Finding streams…"
                                primaryStream != null && resumeHistory != null && resumeHistory.positionMs > 10_000L ->
                                    "Resume (${OttParsers.formatDurationMs(resumeHistory.positionMs)})"
                                primaryStream != null -> "Watch now"
                                detail.trailerUrl.isNotBlank() -> "Watch trailer"
                                else -> "Manage sources"
                            },
                            icon = Icons.Rounded.PlayArrow,
                            loading = isLoadingStreams && primaryStream == null,
                            containerColor = accent,
                            onClick = {
                                when {
                                    primaryStream != null -> {
                                        if (playerPref == OttPlayerPreference.EXTERNAL || primaryStream.isExternalOnly) {
                                            openInExternalPlayer(context, primaryStream.url, item.title)
                                        } else {
                                            onPlayStream(primaryStream, activeEpisode)
                                        }
                                    }
                                    detail.trailerUrl.isNotBlank() -> openInExternalPlayer(context, detail.trailerUrl, "${item.title} Trailer")
                                    else -> onOpenSourcesSheet()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DroidHubSecondaryButton(
                            label = if (isSaved) "Saved" else "Save",
                            icon = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            onClick = onToggleSave
                        )
                    }

                    if (item.genres.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item.genres.take(6).forEach { genre ->
                                Surface(shape = CircleShape, color = t.card) {
                                    Text(
                                        text = genre,
                                        style = DroidHubType.caption.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                                        color = t.textSecondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Synopsis & Cast
            if (item.description.isNotBlank() || detail.cast.isNotEmpty() || detail.directors.isNotEmpty() || isLoadingDetail) {
                item(key = "detail_overview") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        DroidHubCard {
                            if (isLoadingDetail && item.description.isBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                                    Text("Loading details…", style = DroidHubType.body, color = t.textSecondary)
                                }
                            }
                            if (item.description.isNotBlank()) {
                                Text("Overview", style = DroidHubType.cardTitle, color = t.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = item.description,
                                    style = DroidHubType.body,
                                    color = t.textSecondary,
                                    maxLines = if (expandSynopsis) 30 else 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.description.length > 160) {
                                    Text(
                                        text = if (expandSynopsis) "Show less" else "Read more",
                                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = accent,
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .clickable { expandSynopsis = !expandSynopsis }
                                    )
                                }
                            }
                            if (detail.directors.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Director: ${detail.directors.joinToString(", ")}",
                                    style = DroidHubType.caption,
                                    color = t.textPrimary
                                )
                            }
                            if (detail.cast.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Cast: ${detail.cast.joinToString(", ")}",
                                    style = DroidHubType.caption,
                                    color = t.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Playable Streams & Addon Sources
            item(key = "detail_streams_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Streams & Sources",
                                style = DroidHubType.cardTitle.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            val subText = if (subtitles.isNotEmpty()) "${subtitles.size} subtitle track${if (subtitles.size > 1) "s" else ""} available" else "Open streams & Stremio addons"
                            Text(subText, style = DroidHubType.caption, color = t.textSecondary)
                        }
                        IconButton(onClick = onRefreshStreams) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh streams", tint = t.textPrimary)
                        }
                        IconButton(onClick = onOpenSourcesSheet) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Manage addons and sources", tint = t.textPrimary)
                        }
                    }

                    when {
                        isLoadingStreams -> {
                            DroidHubCard {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = accent)
                                    Text("Checking open streams and enabled addons…", style = DroidHubType.body, color = t.textSecondary)
                                }
                            }
                        }
                        streams.isEmpty() -> {
                            DroidHubEmptyState(
                                icon = Icons.Rounded.Extension,
                                title = "No playable streams attached",
                                description = "Add a Stremio-compatible addon URL in Sources or browse Open Films & Live TV for direct playback.",
                                actionLabel = "Add addon / source",
                                onAction = onOpenSourcesSheet,
                                accent = accent
                            )
                        }
                        else -> {
                            streams.forEach { option ->
                                Surface(
                                    shape = DroidHubShapes.Card,
                                    color = t.card,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(DroidHubShapes.Card)
                                        .clickable(role = Role.Button) {
                                            if (option.isExternalOnly || playerPref == OttPlayerPreference.EXTERNAL) {
                                                openInExternalPlayer(context, option.url, item.title)
                                            } else {
                                                onPlayStream(option, activeEpisode)
                                            }
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            DroidHubIconBox(
                                                icon = if (option.isLive) Icons.Rounded.LiveTv else Icons.Rounded.PlayArrow,
                                                tint = accent,
                                                size = 42.dp,
                                                iconSize = 20.dp
                                            )
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = option.sourceName,
                                                    style = DroidHubType.itemTitle,
                                                    color = t.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = option.title,
                                                    style = DroidHubType.caption,
                                                    color = t.textSecondary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (option.qualityLabel.isNotBlank()) {
                                                    Surface(shape = RoundedCornerShape(8.dp), color = accent.copy(alpha = t.iconBoxAlpha)) {
                                                        Text(
                                                            option.qualityLabel,
                                                            style = DroidHubType.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                                            color = accent,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                }
                                                if (option.sizeLabel.isNotBlank()) {
                                                    Surface(shape = RoundedCornerShape(8.dp), color = t.cardSub) {
                                                        Text(
                                                            option.sizeLabel,
                                                            style = DroidHubType.caption.copy(fontSize = 11.sp),
                                                            color = t.textSecondary,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                }
                                                if (subtitles.isNotEmpty() || option.subtitles.isNotEmpty()) {
                                                    Surface(shape = RoundedCornerShape(8.dp), color = t.cardSub) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                        ) {
                                                            Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = t.textSecondary, modifier = Modifier.size(12.dp))
                                                            Text("CC", style = DroidHubType.caption.copy(fontSize = 10.5.sp), color = t.textSecondary)
                                                        }
                                                    }
                                                }
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(onClick = { copyOttText(context, "stream URL", option.url) }) {
                                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy stream URL", tint = t.textSecondary, modifier = Modifier.size(18.dp))
                                                }
                                                IconButton(onClick = { openInExternalPlayer(context, option.url, item.title) }) {
                                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open in external player", tint = t.textSecondary, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Seasons & Episodes (for Series)
            if (detail.totalSeasons.isNotEmpty()) {
                item(key = "detail_seasons") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Episodes",
                            style = DroidHubType.cardTitle.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(detail.totalSeasons, key = { it }) { season ->
                                DroidHubChip(
                                    label = "Season $season",
                                    selected = season == selectedSeason,
                                    onClick = { onSelectSeason(season) }
                                )
                            }
                        }
                    }
                }
                items(seasonEpisodes, key = { it.id }) { ep ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                        Surface(
                            shape = DroidHubShapes.Card,
                            color = if (activeEpisode?.id == ep.id) accent.copy(alpha = t.iconBoxAlpha) else t.card,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DroidHubShapes.Card)
                                .clickable(role = Role.Button) {
                                    activeEpisode = ep
                                    onEpisodeSelected(ep)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OttPosterImage(
                                    url = ep.thumbnailUrl.ifBlank { item.backdropUrl.ifBlank { item.posterUrl } },
                                    contentDescription = ep.title,
                                    modifier = Modifier
                                        .width(96.dp)
                                        .height(58.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${ep.episode}. ${ep.title}",
                                        style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp),
                                        color = t.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ep.overview.isNotBlank()) {
                                        Text(
                                            text = ep.overview,
                                            style = DroidHubType.caption.copy(fontSize = 11.5.sp),
                                            color = t.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Select episode", tint = accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OttSourcesAndSettingsSheet(
    addons: List<OttAddonEntity>,
    playlists: List<OttPlaylistEntity>,
    playerPref: OttPlayerPreference,
    qualityPref: OttQualityPreference,
    isBusy: Boolean,
    hostConfig: OttHostConfig,
    isSyncingHostConfig: Boolean,
    onToggleAutoSyncConfig: (Boolean) -> Unit,
    onSyncHostConfig: (String) -> Unit,
    onResetHostConfig: () -> Unit,
    onInstallAddon: (String) -> Unit,
    onToggleAddon: (String, Boolean) -> Unit,
    onDeleteAddon: (String) -> Unit,
    onAddPlaylistUrl: (String, String) -> Unit,
    onAddPlaylistRaw: (String, String) -> Unit,
    onRefreshPlaylist: (OttPlaylistEntity) -> Unit,
    onTogglePlaylist: (String, Boolean) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onSelectPlayerPref: (OttPlayerPreference) -> Unit,
    onSelectQualityPref: (OttQualityPreference) -> Unit,
    onClearCache: () -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    var addonUrlInput by remember { mutableStateOf("") }
    var playlistNameInput by remember { mutableStateOf("") }
    var playlistInput by remember { mutableStateOf("") }
    var configUrlInput by remember(hostConfig.configSourceUrl) { mutableStateOf(hostConfig.configSourceUrl) }

    DroidHubBottomSheet(
        onDismissRequest = onDismiss,
        title = "Sources & Settings",
        subtitle = "Configure playback, Stremio addons, and M3U Live TV playlists."
    ) {
        // Player Preference
        Text("Playback player", style = DroidHubType.sectionLabel, color = t.textSecondary)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OttPlayerPreference.entries.forEach { pref ->
                Surface(
                    shape = DroidHubShapes.InnerCard,
                    color = if (playerPref == pref) accent.copy(alpha = t.iconBoxAlpha) else t.cardSub,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(DroidHubShapes.InnerCard)
                        .clickable(role = Role.RadioButton) { onSelectPlayerPref(pref) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pref.label,
                            style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp),
                            color = if (playerPref == pref) accent else t.textPrimary
                        )
                    }
                }
            }
        }

        // Preferred Quality
        Text("Preferred quality", style = DroidHubType.sectionLabel, color = t.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(OttQualityPreference.entries) { q ->
                DroidHubChip(
                    label = q.label,
                    selected = qualityPref == q,
                    onClick = { onSelectQualityPref(q) }
                )
            }
        }

        HorizontalDivider(color = t.divider)

        // Stremio Addons
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DroidHubIconBox(Icons.Rounded.Extension, tint = t.accent, size = 34.dp, iconSize = 18.dp)
            Column(Modifier.weight(1f)) {
                Text("Stremio addons", style = DroidHubType.cardTitle, color = t.textPrimary)
                Text("Add any manifest.json URL you choose to use", style = DroidHubType.caption, color = t.textSecondary)
            }
        }
        OutlinedTextField(
            value = addonUrlInput,
            onValueChange = { addonUrlInput = it },
            placeholder = { Text("https://example.com/manifest.json") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        DroidHubPrimaryButton(
            label = "Add Stremio addon",
            icon = Icons.Rounded.Add,
            loading = isBusy,
            enabled = addonUrlInput.isNotBlank(),
            onClick = {
                onInstallAddon(addonUrlInput.trim())
                addonUrlInput = ""
            },
            modifier = Modifier.fillMaxWidth()
        )
        addons.forEach { addon ->
            Surface(shape = DroidHubShapes.InnerCard, color = t.cardSub, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(addon.name, style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp), color = t.textPrimary)
                        Text(
                            addon.description.ifBlank { addon.manifestUrl },
                            style = DroidHubType.caption.copy(fontSize = 11.5.sp),
                            color = t.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = addon.enabled,
                        onCheckedChange = { onToggleAddon(addon.id, it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = t.heroCard)
                    )
                    IconButton(onClick = { onDeleteAddon(addon.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete addon", tint = t.error)
                    }
                }
            }
        }

        HorizontalDivider(color = t.divider)

        // M3U Live TV Playlists
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DroidHubIconBox(Icons.Rounded.LiveTv, tint = accent, size = 34.dp, iconSize = 18.dp)
            Column(Modifier.weight(1f)) {
                Text("Live TV playlists (M3U)", style = DroidHubType.cardTitle, color = t.textPrimary)
                Text("Load an M3U/M3U8 URL or paste playlist text", style = DroidHubType.caption, color = t.textSecondary)
            }
        }
        DroidHubSecondaryButton(
            label = "Load public free-to-air IPTV-org list",
            icon = Icons.Rounded.LiveTv,
            enabled = !isBusy,
            onClick = { onAddPlaylistUrl("IPTV-org Public", OttGenres.IPTV_ORG_PUBLIC_M3U) },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = playlistNameInput,
            onValueChange = { playlistNameInput = it },
            placeholder = { Text("Playlist name (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = playlistInput,
            onValueChange = { playlistInput = it },
            placeholder = { Text("https://.../list.m3u8 or paste #EXTINF text") },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        DroidHubPrimaryButton(
            label = "Import playlist",
            icon = Icons.Rounded.Add,
            loading = isBusy,
            enabled = playlistInput.isNotBlank(),
            containerColor = accent,
            onClick = {
                val raw = playlistInput.trim()
                if (raw.contains("#EXTINF", ignoreCase = true) || raw.lines().size > 2) {
                    onAddPlaylistRaw(playlistNameInput, raw)
                } else {
                    onAddPlaylistUrl(playlistNameInput, raw)
                }
                playlistNameInput = ""
                playlistInput = ""
            },
            modifier = Modifier.fillMaxWidth()
        )
        playlists.forEach { pl ->
            Surface(shape = DroidHubShapes.InnerCard, color = t.cardSub, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(pl.name, style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp), color = t.textPrimary)
                        Text(
                            "${pl.channelCount} channels",
                            style = DroidHubType.caption.copy(fontSize = 11.5.sp),
                            color = t.textSecondary
                        )
                    }
                    if (pl.url.startsWith("http")) {
                        IconButton(onClick = { onRefreshPlaylist(pl) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh playlist", tint = t.textPrimary)
                        }
                    }
                    Switch(
                        checked = pl.enabled,
                        onCheckedChange = { onTogglePlaylist(pl.id, it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = accent)
                    )
                    IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete playlist", tint = t.error)
                    }
                }
            }
        }

        HorizontalDivider(color = t.divider)

        // Remote Host Auto-Update (declarative JSON only — zero dynamic code loading)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DroidHubIconBox(Icons.Rounded.Refresh, tint = t.accent, size = 34.dp, iconSize = 18.dp)
            Column(Modifier.weight(1f)) {
                Text("Remote host auto-update", style = DroidHubType.cardTitle, color = t.textPrimary)
                Text(
                    "Active: ${hostConfig.label} (v${hostConfig.version})",
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
            }
            Switch(
                checked = hostConfig.autoSyncEnabled,
                onCheckedChange = onToggleAutoSyncConfig,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = t.heroCard)
            )
        }
        OutlinedTextField(
            value = configUrlInput,
            onValueChange = { configUrlInput = it },
            placeholder = { Text("https://raw.githubusercontent.com/.../ott-config.json") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            DroidHubPrimaryButton(
                label = "Sync hosts",
                icon = Icons.Rounded.Refresh,
                loading = isSyncingHostConfig,
                enabled = configUrlInput.isNotBlank() || hostConfig.configSourceUrl.isNotBlank(),
                onClick = { onSyncHostConfig(configUrlInput.trim()) },
                modifier = Modifier.weight(1f)
            )
            DroidHubSecondaryButton(
                label = "Defaults",
                enabled = !isSyncingHostConfig,
                onClick = onResetHostConfig
            )
        }
        Text(
            text = "JSON schema: { version, label, hosts: { cinemeta, jikan, archive, iptv }, addons: [...], playlists: [{ name, url }] }. Checks every 6h automatically when enabled.",
            style = DroidHubType.caption.copy(fontSize = 11.sp),
            color = t.textMuted
        )

        HorizontalDivider(color = t.divider)

        // Maintenance
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            DroidHubSecondaryButton(
                label = "Clear cache",
                onClick = onClearCache,
                modifier = Modifier.weight(1f)
            )
            DroidHubSecondaryButton(
                label = "Clear history",
                contentColor = t.error,
                onClick = onClearHistory,
                modifier = Modifier.weight(1f)
            )
        }

        Surface(shape = DroidHubShapes.InnerCard, color = t.cardSub, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = t.textSecondary, modifier = Modifier.size(18.dp))
                Text(
                    text = "A2Z DroidHub stores your library, history, addons, and playlists strictly on your device with zero tracking. Metadata is powered by Cinemeta & Jikan; playable Open Films come from Blender Foundation & Internet Archive. Only add addons and playlists you have the right to access.",
                    style = DroidHubType.caption.copy(fontSize = 11.5.sp),
                    color = t.textSecondary
                )
            }
        }
    }
}
