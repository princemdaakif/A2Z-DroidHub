package com.example.feature.tools.network

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.feature.dashboard.ObsidianPalette
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class QrGeneratorMode(
    val label: String,
    val icon: ImageVector,
    val tag: String
) {
    TEXT("Text", Icons.Rounded.TextFields, "qr_mode_text"),
    URL("URL", Icons.Rounded.Link, "qr_mode_url"),
    WIFI("Wi-Fi", Icons.Rounded.Wifi, "qr_mode_wifi")
}

fun escapeWifiQrValue(value: String): String =
    value.replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace(":", "\\:")
        .replace("\"", "\\\"")

fun buildWifiQrPayload(
    ssid: String,
    password: String,
    security: String = "WPA",
    hidden: Boolean = false
): String {
    val cleanSsid = ssid.trim()
    if (cleanSsid.isEmpty()) return ""
    val normalizedSec = when (security.uppercase(Locale.US)) {
        "WEP" -> "WEP"
        "NOPASS", "OPEN", "" -> "nopass"
        else -> "WPA"
    }
    val passPart = if (normalizedSec == "nopass") "" else escapeWifiQrValue(password)
    val hiddenPart = if (hidden) "H:true;" else ""
    return "WIFI:T:$normalizedSec;S:${escapeWifiQrValue(cleanSsid)};P:$passPart;$hiddenPart;"
}

fun normalizeQrUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    return if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.contains("://")
    ) {
        trimmed
    } else {
        "https://$trimmed"
    }
}

fun isLikelyValidUrl(url: String): Boolean {
    if (url.isBlank()) return false
    val afterScheme = url.substringAfter("://", url)
    val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore(':')
    return host.contains('.') && !host.contains(' ') && host.length >= 4
}

fun generateQrBitmapWithHints(content: String, sizePx: Int = 640): Bitmap? = runCatching {
    if (content.isBlank()) return null
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 2,
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
    )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val pixels = IntArray(sizePx * sizePx)
    for (y in 0 until sizePx) {
        val offset = y * sizePx
        for (x in 0 until sizePx) {
            pixels[offset + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
    }
}.getOrNull()

@Composable
fun QrGeneratorScreen(
    initialMode: QrGeneratorMode = QrGeneratorMode.TEXT,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedModeIndex by rememberSaveable { mutableIntStateOf(initialMode.ordinal) }
    val mode = QrGeneratorMode.entries[selectedModeIndex.coerceIn(0, QrGeneratorMode.entries.lastIndex)]

    var textInput by rememberSaveable { mutableStateOf("") }
    var urlInput by rememberSaveable { mutableStateOf("") }
    var wifiSsid by rememberSaveable { mutableStateOf("") }
    var wifiPassword by rememberSaveable { mutableStateOf("") }
    var wifiSecurity by rememberSaveable { mutableStateOf("WPA") }
    var wifiHidden by rememberSaveable { mutableStateOf(false) }
    var showWifiPassword by rememberSaveable { mutableStateOf(false) }

    val payload = remember(mode, textInput, urlInput, wifiSsid, wifiPassword, wifiSecurity, wifiHidden) {
        when (mode) {
            QrGeneratorMode.TEXT -> textInput.trim()
            QrGeneratorMode.URL -> normalizeQrUrl(urlInput)
            QrGeneratorMode.WIFI -> buildWifiQrPayload(wifiSsid, wifiPassword, wifiSecurity, wifiHidden)
        }
    }

    val urlWarning = mode == QrGeneratorMode.URL && urlInput.isNotBlank() && !isLikelyValidUrl(payload)

    // Render ZXing QR bitmap off the main thread for silky 120Hz typing
    val qrBitmap by produceState<Bitmap?>(initialValue = null, key1 = payload) {
        value = if (payload.isBlank()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                generateQrBitmapWithHints(payload, 640)
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ObsidianPalette.CatTransfer,
        unfocusedBorderColor = ObsidianPalette.Border,
        focusedTextColor = ObsidianPalette.TextPrimary,
        unfocusedTextColor = ObsidianPalette.TextPrimary,
        focusedLabelColor = ObsidianPalette.CatTransfer,
        unfocusedLabelColor = ObsidianPalette.TextSecondary,
        cursorColor = ObsidianPalette.CatTransfer
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .testTag("tool_wifi_qr"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "qr_mode_switcher") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = ObsidianPalette.Surface,
                border = BorderStroke(1.dp, ObsidianPalette.Border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    QrGeneratorMode.entries.forEachIndexed { index, itemMode ->
                        val selected = index == selectedModeIndex
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedModeIndex = index }
                                .testTag(itemMode.tag),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) ObsidianPalette.CatTransfer.copy(alpha = 0.18f) else Color.Transparent,
                            border = if (selected) BorderStroke(1.dp, ObsidianPalette.CatTransfer.copy(alpha = 0.55f)) else null
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = itemMode.icon,
                                    contentDescription = null,
                                    tint = if (selected) ObsidianPalette.CatTransfer else ObsidianPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = itemMode.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) ObsidianPalette.CatTransfer else ObsidianPalette.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "qr_preview_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = ObsidianPalette.Surface,
                border = BorderStroke(1.dp, ObsidianPalette.Border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Fixed preview height avoids layout shift while typing
                    Box(
                        modifier = Modifier
                            .size(228.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (qrBitmap != null) Color.White else ObsidianPalette.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = qrBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Generated QR code",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp)
                                    .testTag("qr_preview_image")
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCode2,
                                    contentDescription = null,
                                    tint = ObsidianPalette.TextSecondary,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = when (mode) {
                                        QrGeneratorMode.TEXT -> "Enter text below to generate"
                                        QrGeneratorMode.URL -> "Enter a website URL below"
                                        QrGeneratorMode.WIFI -> "Enter your Wi-Fi name below"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianPalette.TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            enabled = qrBitmap != null,
                            onClick = {
                                val bmp = qrBitmap ?: return@Button
                                scope.launch {
                                    val saved = saveQrPngToGallery(context, bmp, mode.label)
                                    Toast.makeText(
                                        context,
                                        if (saved) "QR saved to Pictures/A2Z DroidHub" else "Could not save QR image",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ObsidianPalette.CatTransfer,
                                contentColor = ObsidianPalette.Background
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qr_save_btn")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save")
                        }
                        OutlinedButton(
                            enabled = qrBitmap != null,
                            onClick = {
                                val bmp = qrBitmap ?: return@OutlinedButton
                                scope.launch {
                                    shareQrPng(context, bmp)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qr_share_btn")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                        IconButton(
                            enabled = payload.isNotBlank(),
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("QR Content", payload))
                                Toast.makeText(context, "Copied QR payload", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("qr_copy_payload_btn")
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Copy QR content",
                                tint = if (payload.isNotBlank()) ObsidianPalette.TextPrimary else ObsidianPalette.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        item(key = "qr_inputs_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = ObsidianPalette.Surface,
                border = BorderStroke(1.dp, ObsidianPalette.Border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (mode) {
                        QrGeneratorMode.TEXT -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Text content",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ObsidianPalette.TextPrimary
                                )
                                Text(
                                    text = "${textInput.length} chars",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = ObsidianPalette.TextSecondary
                                )
                            }
                            OutlinedTextField(
                                value = textInput,
                                onValueChange = { if (it.length <= 2000) textInput = it },
                                label = { Text("Enter text, note, or contact info") },
                                minLines = 3,
                                maxLines = 5,
                                colors = fieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("qr_text_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                        if (clip.isNotBlank()) textInput = clip.take(2000)
                                    }
                                ) {
                                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Paste")
                                }
                                if (textInput.isNotEmpty()) {
                                    OutlinedButton(onClick = { textInput = "" }) {
                                        Text("Clear")
                                    }
                                }
                            }
                        }

                        QrGeneratorMode.URL -> {
                            Text(
                                text = "Website or Link",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianPalette.TextPrimary
                            )
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                label = { Text("example.com or https://...") },
                                singleLine = true,
                                colors = fieldColors,
                                isError = urlWarning,
                                supportingText = {
                                    if (urlWarning) {
                                        Text("Check the URL domain (e.g. example.com).")
                                    } else if (payload.isNotBlank()) {
                                        Text("Encoded as $payload")
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("qr_url_input")
                            )
                        }

                        QrGeneratorMode.WIFI -> {
                            Text(
                                text = "Wi-Fi Credentials",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianPalette.TextPrimary
                            )
                            Text(
                                text = "Guests can scan this code to join your network instantly.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianPalette.TextSecondary
                            )
                            OutlinedTextField(
                                value = wifiSsid,
                                onValueChange = { wifiSsid = it },
                                label = { Text("Network name (SSID)") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("qr_wifi_ssid_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("WPA" to "WPA/2/3", "WEP" to "WEP", "nopass" to "Open").forEach { (key, label) ->
                                    FilterChip(
                                        selected = wifiSecurity == key,
                                        onClick = { wifiSecurity = key },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = ObsidianPalette.SurfaceElevated,
                                            labelColor = ObsidianPalette.TextSecondary,
                                            selectedContainerColor = ObsidianPalette.CatTransfer.copy(alpha = 0.18f),
                                            selectedLabelColor = ObsidianPalette.CatTransfer
                                        )
                                    )
                                }
                            }
                            if (wifiSecurity != "nopass") {
                                OutlinedTextField(
                                    value = wifiPassword,
                                    onValueChange = { wifiPassword = it },
                                    label = { Text("Wi-Fi password") },
                                    singleLine = true,
                                    visualTransformation = if (showWifiPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showWifiPassword = !showWifiPassword }) {
                                            Icon(
                                                imageVector = if (showWifiPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = if (showWifiPassword) "Hide password" else "Show password"
                                            )
                                        }
                                    },
                                    colors = fieldColors,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("qr_wifi_password_input")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Hidden network",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ObsidianPalette.TextPrimary
                                )
                                Switch(
                                    checked = wifiHidden,
                                    onCheckedChange = { wifiHidden = it },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = ObsidianPalette.Background,
                                        checkedTrackColor = ObsidianPalette.CatTransfer
                                    )
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open System Wi-Fi Settings")
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun saveQrPngToGallery(context: Context, bitmap: Bitmap, label: String): Boolean =
    withContext(Dispatchers.IO) {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeLabel = label.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val fileName = "A2Z_QR_${safeLabel}_$ts.png"
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/A2Z DroidHub")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: return@runCatching false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.cacheDir, "qr")
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                true
            }
        }.getOrDefault(false)
    }

private suspend fun shareQrPng(context: Context, bitmap: Bitmap) {
    val file = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.getExternalFilesDir("exports") ?: context.cacheDir, "qr")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, "A2Z_QR_Share.png")
            FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            outFile
        }.getOrNull()
    } ?: return

    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(shareIntent, "Share QR Code").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
