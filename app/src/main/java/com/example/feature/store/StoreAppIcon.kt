package com.example.feature.store

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Thread-safe memory cache for genuine installed Android launcher icons.
 * Prevents binder calls to PackageManager on every LazyColumn / LazyRow recompose.
 */
object InstalledAppIconCache {
    private val cache = object : LruCache<String, ImageBitmap>(120) {}
    private val missingPackages = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun getCached(packageName: String): ImageBitmap? = cache.get(packageName)

    fun evict(packageName: String) {
        cache.remove(packageName)
        missingPackages.remove(packageName)
    }

    suspend fun load(context: Context, packageName: String): ImageBitmap? {
        if (packageName.isBlank() || packageName.startsWith("github.")) return null
        cache.get(packageName)?.let { return it }
        if (packageName in missingPackages) return null

        return withContext(Dispatchers.IO) {
            val bitmap = runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                drawableToBitmap(drawable, sizePx = 192)
            }.getOrNull()

            if (bitmap != null) {
                val imageBitmap = bitmap.asImageBitmap()
                cache.put(packageName, imageBitmap)
                imageBitmap
            } else {
                missingPackages.add(packageName)
                null
            }
        }
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            val src = drawable.bitmap
            if (src.width <= sizePx && src.height <= sizePx) return src
            return Bitmap.createScaledBitmap(src, sizePx, sizePx, true)
        }
        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth.coerceAtMost(sizePx) else sizePx
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight.coerceAtMost(sizePx) else sizePx
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }
}

private val monogramPalette = listOf(
    Color(0xFF2563EB) to Color(0xFF1D4ED8), // Blue
    Color(0xFF059669) to Color(0xFF047857), // Emerald
    Color(0xFF7C3AED) to Color(0xFF6D28D9), // Violet
    Color(0xFF0891B2) to Color(0xFF0E7490), // Cyan
    Color(0xFFD97706) to Color(0xFFB45309), // Amber
    Color(0xFFE11D48) to Color(0xFFBE123C), // Rose
    Color(0xFF4F46E5) to Color(0xFF4338CA), // Indigo
    Color(0xFF0D9488) to Color(0xFF0F766E)  // Teal
)

private fun monogramColorsFor(seed: String): Pair<Color, Color> {
    val idx = abs(seed.hashCode()) % monogramPalette.size
    return monogramPalette[idx]
}

/**
 * Resolves the best real remote icon URL for an uninstalled open-source app.
 */
fun resolveRealStoreIconUrl(
    packageName: String,
    explicitIconUrl: String? = null,
    githubRepo: String? = null
): String? {
    if (!explicitIconUrl.isNullOrBlank()) return explicitIconUrl

    // Known curated GitHub/FOSS apps -> prefer official repo/F-Droid icon URLs
    val knownIconUrl = when (packageName) {
        "com.brave.browser" -> "https://f-droid.org/repo/com.brave.browser/en-US/icon.png"
        "org.videolan.vlc" -> "https://f-droid.org/repo/org.videolan.vlc/en-US/icon.png"
        "org.schabi.newpipe" -> "https://f-droid.org/repo/org.schabi.newpipe/en-US/icon.png"
        "org.fdroid.fdroid" -> "https://f-droid.org/repo/org.fdroid.fdroid/en-US/icon.png"
        "com.looker.droidify" -> "https://f-droid.org/repo/com.looker.droidify/en-US/icon.png"
        "com.beemdevelopment.aegis" -> "https://f-droid.org/repo/com.beemdevelopment.aegis/en-US/icon.png"
        "com.termux" -> "https://f-droid.org/repo/com.termux/en-US/icon.png"
        "com.github.libretube" -> "https://f-droid.org/repo/com.github.libretube/en-US/icon.png"
        "com.junkfood.seal" -> "https://f-droid.org/repo/com.junkfood.seal/en-US/icon.png"
        "org.telegram.messenger" -> "https://f-droid.org/repo/org.telegram.messenger/en-US/icon.png"
        "dev.imranr.obtainium" -> "https://github.com/ImranR98.png"
        "com.x8bit.bitwarden" -> "https://github.com/bitwarden.png"
        else -> null
    }
    if (knownIconUrl != null) return knownIconUrl

    if (packageName == "com.revanced.net.revancedmanager" || packageName == "app.morphe.android.gms") {
        return "https://github.com/vancedto.png"
    }
    if (packageName == "app.revanced.android.gms" || githubRepo.equals("ReVanced/GmsCore", ignoreCase = true)) {
        return "https://github.com/ReVanced.png"
    }
    if (githubRepo.equals("vancedto/vanced.to", ignoreCase = true)) {
        // Distinct color-coded monograms for each uninstalled patched app instead of 24 identical vanced.to logos;
        // once installed, InstalledAppIconCache renders the genuine Android launcher icon.
        return null
    }

    val slug = githubRepo?.trim()?.takeIf { it.contains("/") && !it.startsWith("http") }
    if (slug != null) {
        val owner = slug.substringBefore("/").trim()
        if (owner.isNotBlank()) return "https://github.com/$owner.png"
    }

    if (packageName.contains(".") && !packageName.startsWith("github.")) {
        return "https://f-droid.org/repo/$packageName/en-US/icon.png"
    }
    return null
}

/**
 * Genuine Play Store–style app icon loader:
 * 1. Installed app -> real Android launcher icon via PackageManager (0 KB network, LRU-cached).
 * 2. Uninstalled app -> Coil remote icon (F-Droid / IzzyOnDroid / GitHub owner avatar).
 * 3. Clean fallback -> crisp colored Material monogram letter (never generic identical shields).
 */
@Composable
fun StoreRealAppIcon(
    packageName: String,
    appName: String,
    modifier: Modifier = Modifier,
    iconUrl: String? = null,
    githubRepo: String? = null,
    size: Dp = 56.dp,
    cornerRadius: Dp = 14.dp
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius)

    val installedBitmap by produceState<ImageBitmap?>(
        initialValue = InstalledAppIconCache.getCached(packageName),
        key1 = packageName
    ) {
        if (value == null) {
            value = InstalledAppIconCache.load(context, packageName)
        }
    }

    val fallbackUrl = remember(packageName, iconUrl, githubRepo) {
        resolveRealStoreIconUrl(
            packageName = packageName,
            explicitIconUrl = iconUrl,
            githubRepo = githubRepo
        )
    }

    val (bgStart, bgEnd) = remember(packageName, appName) {
        monogramColorsFor(packageName.ifBlank { appName })
    }
    val initial = remember(appName) {
        appName.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "A"
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(bgStart, bgEnd)))
            .border(0.75.dp, Color.White.copy(alpha = 0.08f), shape),
        contentAlignment = Alignment.Center
    ) {
        when {
            installedBitmap != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PlayStoreColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = installedBitmap!!,
                        contentDescription = appName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            !fallbackUrl.isNullOrBlank() -> {
                val request = remember(fallbackUrl) {
                    ImageRequest.Builder(context)
                        .data(fallbackUrl)
                        .crossfade(true)
                        .build()
                }
                val painter = rememberAsyncImagePainter(model = request)
                val state = painter.state

                if (state !is AsyncImagePainter.State.Success) {
                    Text(
                        text = initial,
                        color = Color.White,
                        fontSize = (size.value * 0.42f).sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Image(
                    painter = painter,
                    contentDescription = appName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (state is AsyncImagePainter.State.Success) {
                                Modifier.background(PlayStoreColors.SurfaceElevated)
                            } else {
                                Modifier
                            }
                        )
                )
            }
            else -> {
                Text(
                    text = initial,
                    color = Color.White,
                    fontSize = (size.value * 0.42f).sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Wraps [StoreRealAppIcon] with a sleek Play Store circular progress ring during downloads,
 * pause, verification, and installation without recomposing sibling rows.
 */
@Composable
fun StoreAnimatedRealIcon(
    packageName: String,
    appName: String,
    downloadState: DownloadTaskState?,
    modifier: Modifier = Modifier,
    iconUrl: String? = null,
    githubRepo: String? = null,
    size: Dp = 56.dp,
    cornerRadius: Dp = 14.dp
) {
    val phase = downloadState?.phase
    val showRing = phase == DownloadPhase.DOWNLOADING ||
        phase == DownloadPhase.PAUSED ||
        phase == DownloadPhase.VERIFYING ||
        phase == DownloadPhase.INSTALLING

    if (!showRing) {
        StoreRealAppIcon(
            packageName = packageName,
            appName = appName,
            iconUrl = iconUrl,
            githubRepo = githubRepo,
            size = size,
            cornerRadius = cornerRadius,
            modifier = modifier
        )
        return
    }

    val ringColor = when (phase) {
        DownloadPhase.PAUSED -> Color(0xFFFBBF24)
        DownloadPhase.VERIFYING, DownloadPhase.INSTALLING -> PlayStoreColors.AccentEmerald
        else -> PlayStoreColors.AccentBlue
    }
    val rawProgress = (downloadState?.progress ?: 0f).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 180),
        label = "icon_dl_progress"
    )
    val indeterminate = phase == DownloadPhase.VERIFYING ||
        phase == DownloadPhase.INSTALLING ||
        (phase == DownloadPhase.DOWNLOADING && (downloadState?.totalBytes ?: 0L) <= 0L)

    val sweepAngle = if (indeterminate) 92f else (animatedProgress * 360f).coerceAtLeast(14f)
    val rotationOffset = if (indeterminate) {
        val transition = rememberInfiniteTransition(label = "ring_spin")
        val rot by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ring_angle"
        )
        rot
    } else {
        -90f
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 3.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = ringColor.copy(alpha = 0.18f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = rotationOffset,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        val innerSize = (size.value * 0.72f).dp
        StoreRealAppIcon(
            packageName = packageName,
            appName = appName,
            iconUrl = iconUrl,
            githubRepo = githubRepo,
            size = innerSize,
            cornerRadius = (cornerRadius.value * 0.75f).dp
        )
    }
}
