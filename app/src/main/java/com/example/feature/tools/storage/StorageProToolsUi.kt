package com.example.feature.tools.storage

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.DeviceStatsCollector
import com.example.feature.home.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// -----------------------------------------------------------------------------
// 1. STORAGE ANALYZER BY CATEGORY
// -----------------------------------------------------------------------------
private data class CategoryUsage(val label: String, val bytes: Long)

@Composable
fun StorageAnalyzerSection(
    collector: DeviceStatsCollector,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val storage = remember { collector.readStorage() }
    var categories by remember { mutableStateOf<List<CategoryUsage>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        categories = withContext(Dispatchers.IO) {
            val images = sumMediaStore(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            val videos = sumMediaStore(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            val audio = sumMediaStore(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
            val docs = sumDownloadDocs(context)
            val tracked = images + videos + audio + docs
            val otherAndApps = (storage.internalUsedBytes - tracked).coerceAtLeast(0L)
            listOf(
                CategoryUsage("Apps & system", otherAndApps),
                CategoryUsage("Videos", videos),
                CategoryUsage("Images", images),
                CategoryUsage("Audio", audio),
                CategoryUsage("Documents & downloads", docs)
            )
        }
        loading = false
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_storage_analyzer"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "ana_summary") {
            CleanCard {
                Text("Internal storage breakdown", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${formatBytes(storage.internalUsedBytes)} used of ${formatBytes(storage.internalTotalBytes)} (${formatBytes(storage.internalFreeBytes)} free)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { storage.internalUsedFraction },
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                )
                if (storage.hasSdCard) {
                    Spacer(Modifier.height(10.dp))
                    InfoKeyValueRow("SD card", "${formatBytes(storage.sdUsedBytes)} / ${formatBytes(storage.sdTotalBytes)}")
                }
            }
        }

        if (loading) {
            item(key = "ana_loading") {
                CleanCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Calculating storage categories…")
                    }
                }
            }
        } else {
            items(categories, key = { it.label }) { cat ->
                val frac = if (storage.internalTotalBytes > 0) (cat.bytes.toFloat() / storage.internalTotalBytes).coerceIn(0f, 1f) else 0f
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(cat.label, style = MaterialTheme.typography.titleMedium)
                        Text(formatBytes(cat.bytes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        item(key = "ana_speed_test") {
            StorageSpeedBenchmarkCard()
        }
    }
}

@Composable
private fun StorageSpeedBenchmarkCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var writeMbps by remember { mutableStateOf<Double?>(null) }
    var readMbps by remember { mutableStateOf<Double?>(null) }

    CleanCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Storage speed test", style = MaterialTheme.typography.titleMedium)
                Text("Sequential 32 MB write & read benchmark in app cache", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(
                enabled = !running,
                onClick = {
                    running = true
                    scope.launch {
                        val (w, r) = withContext(Dispatchers.IO) {
                            val testFile = File(context.cacheDir, "droidhub_io_bench.tmp")
                            val chunk = ByteArray(1024 * 1024) { 0x5A }
                            val totalMb = 32.0
                            val t0 = System.nanoTime()
                            FileOutputStream(testFile).use { fos ->
                                repeat(32) { fos.write(chunk) }
                                fos.fd.sync()
                            }
                            val writeSec = ((System.nanoTime() - t0) / 1_000_000_000.0).coerceAtLeast(0.001)
                            val t1 = System.nanoTime()
                            FileInputStream(testFile).use { fis ->
                                while (fis.read(chunk) != -1) { /* read */ }
                            }
                            val readSec = ((System.nanoTime() - t1) / 1_000_000_000.0).coerceAtLeast(0.001)
                            runCatching { testFile.delete() }
                            (totalMb / writeSec) to (totalMb / readSec)
                        }
                        writeMbps = w
                        readMbps = r
                        running = false
                    }
                }
            ) { Text(if (running) "Testing…" else "Run") }
        }
        if (writeMbps != null && readMbps != null) {
            Spacer(Modifier.height(8.dp))
            InfoKeyValueRow("Sequential write", String.format(Locale.US, "%.1f MB/s", writeMbps))
            InfoKeyValueRow("Sequential read", String.format(Locale.US, "%.1f MB/s", readMbps))
        }
    }
}

private fun sumMediaStore(context: Context, uri: Uri): Long = runCatching {
    var total = 0L
    context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
        val idx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
        while (c.moveToNext()) {
            if (idx >= 0) total += c.getLong(idx).coerceAtLeast(0L)
        }
    }
    total
}.getOrDefault(0L)

private fun sumDownloadDocs(context: Context): Long = runCatching {
    val dir = context.getExternalFilesDir(null) ?: return 0L
    var sum = 0L
    dir.walkTopDown().maxDepth(4).forEach { if (it.isFile) sum += it.length() }
    sum
}.getOrDefault(0L)

// -----------------------------------------------------------------------------
// 2. JUNK CLEANER ("BRUSH CLEAN")
// -----------------------------------------------------------------------------
private data class JunkBucket(
    val id: String,
    val title: String,
    val files: List<File>,
    val totalBytes: Long
)

@Composable
fun JunkCleanerSection(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var buckets by remember { mutableStateOf<List<JunkBucket>>(emptyList()) }
    val selectedIds = remember { mutableStateMapOf<String, Boolean>() }
    var isScanning by remember { mutableStateOf(false) }
    var isBrushing by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var lastSummary by remember { mutableStateOf<String?>(null) }

    fun scanJunk() {
        scope.launch {
            isScanning = true
            val found = withContext(Dispatchers.IO) {
                val roots = buildAccessibleRoots(context)
                val cacheFiles = mutableListOf<File>()
                val emptyDirs = mutableListOf<File>()
                val leftoverApks = mutableListOf<File>()
                val tempFiles = mutableListOf<File>()
                val thumbFiles = mutableListOf<File>()
                val logFiles = mutableListOf<File>()

                listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { dir ->
                    dir.walkTopDown().forEach { if (it.isFile) cacheFiles += it }
                }
                roots.forEach { root ->
                    root.walkTopDown().maxDepth(5).forEach { f ->
                        when {
                            f.isDirectory && f != root && (f.listFiles()?.isEmpty() == true) -> emptyDirs += f
                            f.isFile -> {
                                val name = f.name.lowercase()
                                when {
                                    name.endsWith(".apk") -> leftoverApks += f
                                    name.endsWith(".tmp") || name.endsWith(".temp") || name.endsWith(".bak") -> tempFiles += f
                                    f.path.contains(".thumbnails", ignoreCase = true) -> thumbFiles += f
                                    name.endsWith(".log") -> logFiles += f
                                }
                            }
                        }
                    }
                }
                listOf(
                    JunkBucket("cache", "App cache", cacheFiles, cacheFiles.sumOf { it.length() }),
                    JunkBucket("empty", "Empty folders", emptyDirs, 0L),
                    JunkBucket("apks", "Leftover APKs", leftoverApks, leftoverApks.sumOf { it.length() }),
                    JunkBucket("temp", "Temporary files", tempFiles, tempFiles.sumOf { it.length() }),
                    JunkBucket("thumbs", "Thumbnails", thumbFiles, thumbFiles.sumOf { it.length() }),
                    JunkBucket("logs", "Log files", logFiles, logFiles.sumOf { it.length() })
                )
            }
            buckets = found
            found.forEach { b -> selectedIds[b.id] = b.files.isNotEmpty() && b.id != "apks" }
            isScanning = false
        }
    }

    LaunchedEffect(Unit) { scanJunk() }

    val selectedBytes = buckets.filter { selectedIds[it.id] == true }.sumOf { it.totalBytes }
    val selectedCount = buckets.filter { selectedIds[it.id] == true }.sumOf { it.files.size }

    // Smooth brush-sweep animation while cleaning
    val infinite = rememberInfiniteTransition(label = "brush_sweep")
    val brushRotation by infinite.animateFloat(
        initialValue = -18f,
        targetValue = 18f,
        animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), RepeatMode.Reverse),
        label = "brush_rot"
    )
    val brushOffsetX by infinite.animateFloat(
        initialValue = -16f,
        targetValue = 16f,
        animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), RepeatMode.Reverse),
        label = "brush_tx"
    )

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_junk_cleaner"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "junk_hero") {
            CleanCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CleaningServices,
                        contentDescription = "Brush clean",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(44.dp)
                            .offset(x = if (isBrushing) brushOffsetX.dp else 0.dp)
                            .graphicsLayer { rotationZ = if (isBrushing) brushRotation else 0f }
                    )
                    Text(
                        text = if (isBrushing) "Brushing away junk…" else formatBytes(selectedBytes),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = lastSummary ?: "$selectedCount items selected across ${buckets.count { selectedIds[it.id] == true }} categories",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = ::scanJunk, enabled = !isScanning && !isBrushing, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rescan")
                        }
                        Button(
                            onClick = { showConfirm = true },
                            enabled = selectedCount > 0 && !isBrushing && !isScanning,
                            modifier = Modifier.weight(1f).testTag("brush_clean_btn")
                        ) {
                            Text("Brush clean")
                        }
                    }
                }
            }
        }

        items(buckets, key = { it.id }) { bucket ->
            val checked = selectedIds[bucket.id] == true
            CleanCard(onClick = { selectedIds[bucket.id] = !checked }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = { selectedIds[bucket.id] = it })
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(bucket.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${bucket.files.size} items",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SubtleStatusChip(if (bucket.totalBytes > 0) formatBytes(bucket.totalBytes) else "${bucket.files.size}")
                }
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("Clean selected junk?") },
            text = { Text("Delete $selectedCount items (${formatBytes(selectedBytes)})? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    showConfirm = false
                    scope.launch {
                        isBrushing = true
                        var deletedCount = 0
                        var freedBytes = 0L
                        withContext(Dispatchers.IO) {
                            buckets.filter { selectedIds[it.id] == true }.forEach { b ->
                                b.files.forEach { f ->
                                    val len = if (f.isFile) f.length() else 0L
                                    if (runCatching { f.delete() }.getOrDefault(false)) {
                                        deletedCount++
                                        freedBytes += len
                                    }
                                }
                            }
                            delay(600L) // Let brush animation finish smoothly
                        }
                        isBrushing = false
                        val msg = "Cleaned $deletedCount items · Freed ${formatBytes(freedBytes)}"
                        lastSummary = msg
                        onNotify(msg)
                        scanJunk()
                    }
                }) { Text("Clean") }
            },
            dismissButton = { TextButton(onClick = { showConfirm = false }) { Text("Cancel") } }
        )
    }
}

// -----------------------------------------------------------------------------
// 3. LARGE FILES FINDER
// -----------------------------------------------------------------------------
@Composable
fun LargeFilesFinderSection(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var sortBySize by remember { mutableStateOf(true) }
    var typeFilter by remember { mutableStateOf("ALL") }
    var pendingDelete by remember { mutableStateOf<File?>(null) }

    fun scan() {
        scope.launch {
            isScanning = true
            files = withContext(Dispatchers.IO) {
                val found = mutableListOf<File>()
                buildAccessibleRoots(context).forEach { root ->
                    root.walkTopDown().maxDepth(6).forEach { f ->
                        if (f.isFile && f.length() >= 1_000_000L) found += f
                    }
                }
                found.distinctBy { it.absolutePath }
            }
            isScanning = false
        }
    }

    LaunchedEffect(Unit) { scan() }

    val displayed = remember(files, sortBySize, typeFilter) {
        files.filter { f ->
            val ext = f.extension.lowercase()
            when (typeFilter) {
                "VIDEO" -> ext in setOf("mp4", "mkv", "webm", "mov")
                "APK" -> ext in setOf("apk", "apks", "xapk")
                "IMAGE" -> ext in setOf("jpg", "jpeg", "png", "webp")
                "ARCHIVE" -> ext in setOf("zip", "7z", "tar", "gz", "rar")
                else -> true
            }
        }.let { list ->
            if (sortBySize) list.sortedByDescending { it.length() }
            else list.sortedByDescending { it.lastModified() }
        }.take(60)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_large_files"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "large_filters") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(selected = sortBySize, onClick = { sortBySize = true }, label = { Text("Largest") })
                    FilterChip(selected = !sortBySize, onClick = { sortBySize = false }, label = { Text("Newest") })
                    listOf("ALL" to "All", "VIDEO" to "Video", "APK" to "APKs", "IMAGE" to "Images", "ARCHIVE" to "Archives").forEach { (k, lbl) ->
                        FilterChip(selected = typeFilter == k, onClick = { typeFilter = k }, label = { Text(lbl) })
                    }
                }
            }
        }

        if (isScanning) {
            item(key = "large_loading") {
                CleanCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Scanning for files over 1 MB…")
                    }
                }
            }
        } else if (displayed.isEmpty()) {
            item(key = "large_empty") {
                CleanEmptyState(Icons.Rounded.Storage, "No large files found", "No accessible files over 1 MB match the selected filter.")
            }
        } else {
            items(displayed, key = { it.absolutePath }) { f ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${formatBytes(f.length())} · ${f.parentFile?.name.orEmpty()}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { shareLocalFile(context, f) }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share ${f.name}")
                        }
                        IconButton(onClick = { pendingDelete = f }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete ${f.name}")
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete file?") },
            text = { Text("Permanently delete ${f.name} (${formatBytes(f.length())})?") },
            confirmButton = {
                TextButton(onClick = {
                    val ok = runCatching { f.delete() }.getOrDefault(false)
                    pendingDelete = null
                    if (ok) {
                        onNotify("Deleted ${f.name}")
                        scan()
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

// -----------------------------------------------------------------------------
// 4. DUPLICATE FINDER (SIZE + SHA-256, KEEP NEWEST DEFAULT)
// -----------------------------------------------------------------------------
@Composable
fun DuplicateFilesFinderSection(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<List<File>>>(emptyList()) }
    val checkedForDelete = remember { mutableStateMapOf<String, Boolean>() }
    var isScanning by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun scan() {
        scope.launch {
            isScanning = true
            val found = withContext(Dispatchers.IO) {
                val all = mutableListOf<File>()
                buildAccessibleRoots(context).forEach { root ->
                    root.walkTopDown().maxDepth(6).forEach { f ->
                        if (f.isFile && f.length() > 1024L) all += f
                    }
                }
                all.distinctBy { it.absolutePath }
                    .groupBy { it.length() }
                    .filter { it.value.size > 1 }
                    .values
                    .flatMap { sameSize ->
                        sameSize.mapNotNull { file ->
                            runCatching { file to sha256File(file) }.getOrNull()
                        }.groupBy { it.second }.values
                            .filter { it.size > 1 }
                            .map { g -> g.map { it.first }.sortedByDescending { it.lastModified() } }
                    }
            }
            groups = found
            checkedForDelete.clear()
            found.forEach { group ->
                // Keep newest (index 0) unchecked, check older duplicates for cleanup by default
                group.forEachIndexed { idx, f -> checkedForDelete[f.absolutePath] = idx > 0 }
            }
            isScanning = false
        }
    }

    LaunchedEffect(Unit) { scan() }

    val toDelete = groups.flatten().filter { checkedForDelete[it.absolutePath] == true }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_duplicate_files"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "dup_hdr") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${groups.size} duplicate group(s)", style = MaterialTheme.typography.titleMedium)
                        Text("Verified by size + SHA-256 · Newest copy kept by default", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = ::scan, enabled = !isScanning) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan duplicates")
                    }
                }
                if (toDelete.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { showDeleteConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Delete ${toDelete.size} older copies (${formatBytes(toDelete.sumOf { it.length() })})")
                    }
                }
            }
        }

        if (isScanning) {
            item(key = "dup_loading") {
                CleanCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Hashing potential duplicates…")
                    }
                }
            }
        } else if (groups.isEmpty()) {
            item(key = "dup_empty") {
                CleanEmptyState(Icons.Rounded.ContentCopy, "No duplicates found", "All scanned files have unique SHA-256 hashes.")
            }
        } else {
            items(groups, key = { it.first().absolutePath }) { group ->
                CleanCard {
                    Text("${group.size} identical files · ${formatBytes(group.first().length())} each", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    group.forEachIndexed { idx, f ->
                        val marked = checkedForDelete[f.absolutePath] == true
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = marked, onCheckedChange = { checkedForDelete[f.absolutePath] = it })
                            Column(Modifier.weight(1f)) {
                                Text(f.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(f.parentFile?.name.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (idx == 0) SubtleStatusChip("Keep newest")
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete duplicate copies?") },
            text = { Text("Remove ${toDelete.size} selected copies and free ${formatBytes(toDelete.sumOf { it.length() })}?") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    scope.launch(Dispatchers.IO) {
                        var count = 0
                        toDelete.forEach { if (runCatching { it.delete() }.getOrDefault(false)) count++ }
                        withContext(Dispatchers.Main) {
                            onNotify("Removed $count duplicate files")
                            scan()
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}

// -----------------------------------------------------------------------------
// 5. FILE MANAGER WITH ZIP & 7Z (NO PDF TOOLS)
// -----------------------------------------------------------------------------
@Composable
fun FileManagerSection(
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val rootStorage = remember {
        val ext = Environment.getExternalStorageDirectory()
        if (ext != null && ext.canRead()) ext else (context.getExternalFilesDir(null) ?: context.filesDir)
    }
    var currentDir by remember { mutableStateOf(rootStorage) }
    var search by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf("NAME") } // NAME, SIZE, DATE
    var refreshTick by remember { mutableStateOf(0) }
    var clipboardFile by remember { mutableStateOf<Pair<File, Boolean>?>(null) } // File to isMove
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<File?>(null) }
    var deleteTarget by remember { mutableStateOf<File?>(null) }
    var propsTarget by remember { mutableStateOf<File?>(null) }
    var viewerFile by remember { mutableStateOf<File?>(null) }

    val needsAllFilesAccess = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()

    val entries = remember(currentDir, search, sortMode, refreshTick) {
        val raw = runCatching { currentDir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        val q = search.trim().lowercase()
        raw.filter { q.isBlank() || it.name.lowercase().contains(q) }
            .sortedWith(
                compareByDescending<File> { it.isDirectory }.then(
                    when (sortMode) {
                        "SIZE" -> compareByDescending<File> { it.length() }
                        "DATE" -> compareByDescending<File> { it.lastModified() }
                        else -> compareBy<File> { it.name.lowercase() }
                    }
                )
            )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_file_manager"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (needsAllFilesAccess) {
            item(key = "fm_perm_banner") {
                CleanCard {
                    Text("Full storage access optional", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Grant All Files Access to browse shared internal storage & SD folders beyond DroidHub's workspace.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                                    .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                            )
                        }
                    }) {
                        Text("Grant storage access")
                    }
                }
            }
        }

        item(key = "fm_toolbar") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (currentDir.absolutePath != rootStorage.absolutePath && currentDir.parentFile?.canRead() == true) {
                        IconButton(onClick = { currentDir = currentDir.parentFile!! }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Parent folder")
                        }
                    }
                    Text(
                        text = currentDir.absolutePath,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showNewFolderDialog = true }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New folder")
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search this folder") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("NAME" to "Name", "SIZE" to "Size", "DATE" to "Date").forEach { (k, lbl) ->
                        FilterChip(selected = sortMode == k, onClick = { sortMode = k }, label = { Text(lbl) })
                    }
                }
                clipboardFile?.let { (src, isMove) ->
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    val dest = File(currentDir, src.name)
                                    val ok = runCatching {
                                        if (src.isDirectory) src.copyRecursively(dest, overwrite = true)
                                        else src.copyTo(dest, overwrite = true)
                                        if (isMove) src.deleteRecursively()
                                        true
                                    }.getOrDefault(false)
                                    withContext(Dispatchers.Main) {
                                        clipboardFile = null
                                        refreshTick++
                                        onNotify(if (ok) "${if (isMove) "Moved" else "Copied"} ${src.name}" else "Operation failed")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Paste '${src.name}' here")
                        }
                        TextButton(onClick = { clipboardFile = null }) { Text("Cancel") }
                    }
                }
            }
        }

        if (entries.isEmpty()) {
            item(key = "fm_empty") {
                CleanEmptyState(Icons.Rounded.Folder, "Empty folder", "Create a new folder or navigate up.")
            }
        } else {
            items(entries, key = { it.absolutePath }) { file ->
                var menuExpanded by remember { mutableStateOf(false) }
                CleanCard(onClick = {
                    if (file.isDirectory) currentDir = file
                    else viewerFile = file
                }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = iconForFile(file),
                            contentDescription = null,
                            tint = if (file.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (file.isDirectory) "Folder" else formatBytes(file.length()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "File options")
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("Copy") },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                    onClick = { menuExpanded = false; clipboardFile = file to false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Move") },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null) },
                                    onClick = { menuExpanded = false; clipboardFile = file to true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                    onClick = { menuExpanded = false; renameTarget = file }
                                )
                                DropdownMenuItem(
                                    text = { Text("Create .zip") },
                                    leadingIcon = { Icon(Icons.Rounded.FolderZip, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        scope.launch(Dispatchers.IO) {
                                            val outZip = File(currentDir, "${file.nameWithoutExtension}.zip")
                                            val res = runCatching { zipFileOrDir(file, outZip) }
                                            withContext(Dispatchers.Main) {
                                                refreshTick++
                                                onNotify(if (res.isSuccess) "Created ${outZip.name}" else "Zip failed")
                                            }
                                        }
                                    }
                                )
                                val ext = file.extension.lowercase()
                                if (!file.isDirectory && (ext == "zip" || ext == "7z")) {
                                    DropdownMenuItem(
                                        text = { Text("Extract .$ext") },
                                        leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            scope.launch(Dispatchers.IO) {
                                                val destDir = File(currentDir, file.nameWithoutExtension).apply { mkdirs() }
                                                val res = runCatching {
                                                    if (ext == "7z") extract7z(file, destDir) else extractZip(file, destDir)
                                                }
                                                withContext(Dispatchers.Main) {
                                                    refreshTick++
                                                    onNotify(if (res.isSuccess) "Extracted to ${destDir.name}/" else "Extract failed: ${res.exceptionOrNull()?.localizedMessage}")
                                                }
                                            }
                                        }
                                    )
                                }
                                if (!file.isDirectory) {
                                    DropdownMenuItem(
                                        text = { Text("Share") },
                                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                        onClick = { menuExpanded = false; shareLocalFile(context, file) }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Properties") },
                                    leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                    onClick = { menuExpanded = false; propsTarget = file }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete") },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                                    onClick = { menuExpanded = false; deleteTarget = file }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create folder") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Folder name") }, singleLine = true)
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    runCatching { File(currentDir, name.trim()).mkdirs() }
                    showNewFolderDialog = false
                    refreshTick++
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } }
        )
    }

    renameTarget?.let { target ->
        var newName by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = newName.isNotBlank(), onClick = {
                    val ok = runCatching { target.renameTo(File(target.parentFile, newName.trim())) }.getOrDefault(false)
                    renameTarget = null
                    refreshTick++
                    onNotify(if (ok) "Renamed" else "Rename failed")
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${target.name}?") },
            text = { Text("This action permanently removes the selected item.") },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { target.deleteRecursively() }
                    deleteTarget = null
                    refreshTick++
                    onNotify("Deleted ${target.name}")
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }

    propsTarget?.let { target ->
        val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
        AlertDialog(
            onDismissRequest = { propsTarget = null },
            title = { Text(target.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InfoKeyValueRow("Path", target.absolutePath)
                    InfoKeyValueRow("Type", if (target.isDirectory) "Directory" else target.extension.uppercase().ifBlank { "File" })
                    InfoKeyValueRow("Size", formatBytes(target.length()))
                    InfoKeyValueRow("Modified", fmt.format(Date(target.lastModified())))
                }
            },
            confirmButton = { TextButton(onClick = { propsTarget = null }) { Text("Close") } }
        )
    }

    viewerFile?.let { file ->
        SimpleFileViewerDialog(file = file, onDismiss = { viewerFile = null }, onShare = { shareLocalFile(context, file) })
    }
}

@Composable
private fun SimpleFileViewerDialog(
    file: File,
    onDismiss: () -> Unit,
    onShare: () -> Unit
) {
    val ext = file.extension.lowercase()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            when (ext) {
                "jpg", "jpeg", "png", "webp", "bmp" -> {
                    val bmp = remember(file) { runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() }
                    if (bmp != null) {
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = file.name, modifier = Modifier.fillMaxWidth().height(260.dp))
                    } else {
                        Text("Unable to decode image.")
                    }
                }
                "txt", "md", "json", "xml", "log", "csv", "kt", "java" -> {
                    val text = remember(file) { runCatching { file.readText().take(8000) }.getOrDefault("Unable to read text.") }
                    Box(modifier = Modifier.fillMaxWidth().height(260.dp).verticalScroll(rememberScrollState())) {
                        Text(text, style = MaterialTheme.typography.bodySmall)
                    }
                }
                "mp4", "mkv", "webm", "3gp" -> {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoPath(file.absolutePath)
                                setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                                start()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(240.dp)
                    )
                }
                else -> {
                    Text("Preview supports images, plain text, and video files. Use Share to open this file in another app.")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = onShare) { Text("Share") } }
    )
}

private fun iconForFile(file: File) = when {
    file.isDirectory -> Icons.Rounded.Folder
    file.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp") -> Icons.Rounded.Image
    file.extension.lowercase() in setOf("mp4", "mkv", "webm") -> Icons.Rounded.Movie
    file.extension.lowercase() in setOf("mp3", "m4a", "flac", "wav", "ogg") -> Icons.Rounded.MusicNote
    file.extension.lowercase() in setOf("zip", "7z", "tar", "gz") -> Icons.Rounded.FolderZip
    file.extension.lowercase() in setOf("txt", "md", "json", "log") -> Icons.Rounded.Description
    else -> Icons.Rounded.InsertDriveFile
}

private fun zipFileOrDir(source: File, destZip: File) {
    ZipOutputStream(FileOutputStream(destZip)).use { zos ->
        if (source.isFile) {
            zos.putNextEntry(ZipEntry(source.name))
            FileInputStream(source).use { it.copyTo(zos) }
            zos.closeEntry()
        } else {
            source.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(source).path
                zos.putNextEntry(ZipEntry(rel))
                FileInputStream(f).use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }
}

private fun extractZip(zipFile: File, destDir: File) {
    val canonicalDest = destDir.canonicalPath
    ZipInputStream(FileInputStream(zipFile)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
            val out = File(destDir, entry.name)
            if (out.canonicalPath.startsWith(canonicalDest)) {
                if (entry.isDirectory) out.mkdirs()
                else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { zis.copyTo(it) }
                }
            }
            entry = zis.nextEntry
        }
    }
}

private fun extract7z(archiveFile: File, destDir: File) {
    val canonicalDest = destDir.canonicalPath
    SevenZFile.Builder().setFile(archiveFile).get().use { sevenZ ->
        var entry = sevenZ.nextEntry
        val buf = ByteArray(16 * 1024)
        while (entry != null) {
            val out = File(destDir, entry.name)
            if (out.canonicalPath.startsWith(canonicalDest)) {
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { fos ->
                        var read: Int
                        while (sevenZ.read(buf).also { read = it } > 0) {
                            fos.write(buf, 0, read)
                        }
                    }
                }
            }
            entry = sevenZ.nextEntry
        }
    }
}

private fun buildAccessibleRoots(context: Context): List<File> {
    val list = mutableListOf<File>()
    context.getExternalFilesDir(null)?.let { list += it }
    context.cacheDir?.let { list += it }
    context.externalCacheDir?.let { list += it }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.takeIf { it.canRead() }?.let { list += it }
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)?.takeIf { it.canRead() }?.let { list += it }
    }
    return list.distinctBy { it.absolutePath }
}

private fun sha256File(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { fis ->
        val buf = ByteArray(16 * 1024)
        var n: Int
        while (fis.read(buf).also { n = it } > 0) md.update(buf, 0, n)
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

private fun shareLocalFile(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${file.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
}
