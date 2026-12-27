package com.example.feature.tools.ottmovies

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.core.ui.DroidHubType
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

@OptIn(UnstableApi::class)
@Composable
internal fun OttPlayerScreen(
    request: OttPlaybackRequest,
    onSaveProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(request.startPositionMs) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableStateOf(1.0f) }
    var isLandscape by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSubMenu by remember { mutableStateOf(false) }
    var selectedSubUrl by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }

    val okHttpClient = remember {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    val exoPlayer = remember(request.streamUrl, retryCounter, selectedSubUrl) {
        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient).apply {
            val defaultHeaders = buildMap {
                put("User-Agent", "A2Z-DroidHub/2.1 (Android)")
                putAll(request.headers)
            }
            setDefaultRequestProperties(defaultHeaders)
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val subConfigs = request.subtitles
            .firstOrNull { it.url == selectedSubUrl }
            ?.let { sub ->
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                        .setMimeType(if (sub.url.endsWith(".srt", true)) "application/x-subrip" else "text/vtt")
                        .setLanguage(sub.language)
                        .setLabel(sub.label)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                )
            } ?: emptyList()

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(request.streamUrl))
            .setSubtitleConfigurations(subConfigs)
            .build()

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                setMediaItem(mediaItem)
                if (!request.isLive && positionMs > 0L) {
                    seekTo(positionMs)
                }
                setPlaybackSpeed(playbackSpeed)
                playWhenReady = true
                prepare()
            }
    }

    // Attach listener & release cleanly
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playerError = null
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                } else if (state == Player.STATE_ENDED && !request.isLive) {
                    controlsVisible = true
                    onSaveProgress(exoPlayer.duration.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Network error. Check your internet connection and try again."
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Stream returned an error (${error.message ?: "unavailable"})."
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                        "Video format not supported by built-in player. Try opening in VLC or mpv."
                    else -> error.localizedMessage ?: "Playback failed. Try again or use an external player."
                }
                controlsVisible = true
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            if (!request.isLive && exoPlayer.currentPosition > 1_500L) {
                onSaveProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Pause on background
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    exoPlayer.pause()
                    if (!request.isLive && exoPlayer.currentPosition > 1_500L) {
                        onSaveProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Orientation + immersive system bars cleanup
    DisposableEffect(activity, isLandscape) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (isLandscape) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
            controller?.isAppearanceLightStatusBars = false
        }
        onDispose {
            if (isLandscape) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Progress polling & auto-save every 10s
    LaunchedEffect(exoPlayer, isPlaying) {
        var tick = 0
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            bufferedMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            val d = exoPlayer.duration
            if (d > 0L) durationMs = d
            if (!request.isLive && isPlaying && positionMs > 3_000L && tick % 10 == 0) {
                onSaveProgress(positionMs, durationMs)
            }
            tick++
            delay(1_000L)
        }
    }

    // Auto-hide controls
    LaunchedEffect(controlsVisible, isPlaying, playerError, showSpeedMenu, showSubMenu) {
        if (controlsVisible && isPlaying && playerError == null && !showSpeedMenu && !showSubMenu) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    BackHandler {
        if (isLandscape) {
            isLandscape = false
        } else {
            onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { controlsVisible = !controlsVisible }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    this.resizeMode = resizeMode
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    player = exoPlayer
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier.align(Alignment.Center).size(44.dp)
            )
        }

        if (playerError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .background(Color(0xD91A2035), RoundedCornerShape(20.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(36.dp))
                Text(
                    text = playerError.orEmpty(),
                    style = DroidHubType.body,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            playerError = null
                            retryCounter++
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2447D5), contentColor = Color.White)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Try again")
                    }
                    Button(
                        onClick = { openInExternalPlayer(context, request.streamUrl, request.title) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A324C), contentColor = Color.White)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("External")
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xB8000000),
                                Color(0x28000000),
                                Color(0xCC000000)
                            )
                        )
                    )
            ) {
                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        if (isLandscape) isLandscape = false else onClose()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close player", tint = Color.White)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = request.title,
                            style = DroidHubType.cardTitle,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (request.subtitleText.isNotBlank()) {
                            Text(
                                text = request.subtitleText,
                                style = DroidHubType.caption,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (request.isLive) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFE11D48),
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Text(
                                "LIVE",
                                style = DroidHubType.caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    IconButton(onClick = { openInExternalPlayer(context, request.streamUrl, request.title) }) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open in external player", tint = Color.White)
                    }
                }

                // Center transport controls
                if (playerError == null) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(26.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!request.isLive) {
                            IconButton(
                                onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                                modifier = Modifier.size(52.dp).background(Color(0x66000000), CircleShape)
                            ) {
                                Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                        }
                        IconButton(
                            onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                            modifier = Modifier.size(64.dp).background(Color(0x992447D5), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        if (!request.isLive) {
                            IconButton(
                                onClick = {
                                    val target = exoPlayer.currentPosition + 10_000L
                                    exoPlayer.seekTo(if (durationMs > 0L) target.coerceAtMost(durationMs) else target)
                                },
                                modifier = Modifier.size(52.dp).background(Color(0x66000000), CircleShape)
                            ) {
                                Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                        }
                    }
                }

                // Bottom seekbar & quick controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!request.isLive && durationMs > 0L) {
                        Slider(
                            value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                            onValueChange = { pos ->
                                positionMs = pos.toLong()
                                exoPlayer.seekTo(pos.toLong())
                            },
                            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color(0xFF7C9BFF),
                                inactiveTrackColor = Color.White.copy(alpha = 0.30f)
                            )
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (request.isLive) {
                                "Live stream"
                            } else {
                                "${OttParsers.formatDurationMs(positionMs)} / ${OttParsers.formatDurationMs(durationMs)}"
                            },
                            style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (request.subtitles.isNotEmpty()) {
                                Box {
                                    IconButton(onClick = { showSubMenu = true }) {
                                        Icon(
                                            Icons.Rounded.ClosedCaption,
                                            contentDescription = "Subtitles",
                                            tint = if (selectedSubUrl != null) Color(0xFF7C9BFF) else Color.White
                                        )
                                    }
                                    DropdownMenu(expanded = showSubMenu, onDismissRequest = { showSubMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Off") },
                                            onClick = {
                                                selectedSubUrl = null
                                                showSubMenu = false
                                            }
                                        )
                                        request.subtitles.forEach { sub ->
                                            DropdownMenuItem(
                                                text = { Text(sub.label) },
                                                onClick = {
                                                    selectedSubUrl = sub.url
                                                    showSubMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            if (!request.isLive) {
                                Box {
                                    IconButton(onClick = { showSpeedMenu = true }) {
                                        Icon(Icons.Rounded.Speed, contentDescription = "Playback speed", tint = Color.White)
                                    }
                                    DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                            DropdownMenuItem(
                                                text = { Text("${spd}x") },
                                                onClick = {
                                                    playbackSpeed = spd
                                                    exoPlayer.setPlaybackSpeed(spd)
                                                    showSpeedMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            IconButton(onClick = {
                                resizeMode = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            }) {
                                Icon(Icons.Rounded.AspectRatio, contentDescription = "Toggle aspect ratio", tint = Color.White)
                            }
                            IconButton(onClick = { isLandscape = !isLandscape }) {
                                Icon(Icons.Rounded.ScreenRotation, contentDescription = "Toggle fullscreen rotation", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}
