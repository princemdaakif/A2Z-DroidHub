package com.example.feature.tvremote.companion

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import com.example.feature.tvremote.adb.WifiAdbClient
import dagger.hilt.android.qualifiers.ApplicationContext
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FilterInputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Casts local phone media (videos, photos, audio) and web/stream URLs directly to Smart TVs
 * over Wi-Fi without Bluetooth:
 * - Local media is served from an embedded HTTP Range server on the active Wi-Fi LAN IP.
 * - Playback on the TV is triggered over Wi-Fi ADB (`am start -a VIEW`) or UPnP/DLNA AVTransport.
 */
@Singleton
class TvMediaCastServer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val wifiAdbClient: WifiAdbClient
) {
    private var httpd: LocalCastHttpServer? = null
    private var activePort: Int = 0
    @Volatile
    private var hostedEntry: HostedMedia? = null

    data class HostedMedia(
        val token: String,
        val uri: Uri,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long
    )

    data class CastLaunchResult(
        val success: Boolean,
        val message: String,
        val servedUrl: String? = null
    )

    val isHosting: Boolean
        get() = httpd?.isAlive == true && hostedEntry != null

    val currentHostedLabel: String?
        get() = hostedEntry?.fileName

    fun findLanIpv4Address(): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            runCatching {
                cm.allNetworks.forEach { net ->
                    val caps = cm.getNetworkCapabilities(net) ?: return@forEach
                    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return@forEach
                    val lp = cm.getLinkProperties(net) ?: return@forEach
                    val v4 = lp.linkAddresses.mapNotNull { it.address as? Inet4Address }
                        .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    if (v4 != null) return v4.hostAddress
                }
            }
        }
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()
    }

    suspend fun castLocalMediaUri(
        uri: Uri,
        tvIp: String?
    ): CastLaunchResult = withContext(Dispatchers.IO) {
        val lanIp = findLanIpv4Address()
            ?: return@withContext CastLaunchResult(false, "Connect phone to the same Wi-Fi as your TV first.")

        val meta = queryUriMetadata(uri)
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        val hosted = HostedMedia(
            token = token,
            uri = uri,
            fileName = meta.fileName,
            mimeType = meta.mimeType,
            sizeBytes = meta.sizeBytes
        )
        hostedEntry = hosted

        val port = ensureServerStarted()
            ?: return@withContext CastLaunchResult(false, "Could not start local Wi-Fi cast server.")

        val encodedName = URLEncoder.encode(hosted.fileName, "UTF-8").replace("+", "%20")
        val mediaUrl = "http://$lanIp:$port/cast/$token/$encodedName"

        val dispatch = dispatchUrlToTv(mediaUrl, hosted.mimeType, tvIp)
        CastLaunchResult(
            success = dispatch.first,
            message = dispatch.second,
            servedUrl = mediaUrl
        )
    }

    suspend fun castWebOrStreamUrl(
        rawUrl: String,
        tvIp: String?
    ): CastLaunchResult = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext CastLaunchResult(false, "Enter a valid http:// or https:// media or YouTube link.")
        }
        val mime = guessMimeFromUrl(url)
        val dispatch = dispatchUrlToTv(url, mime, tvIp)
        CastLaunchResult(dispatch.first, dispatch.second, url)
    }

    private suspend fun dispatchUrlToTv(
        url: String,
        mimeType: String,
        tvIp: String?
    ): Pair<Boolean, String> {
        // Path 1: Wi-Fi ADB VIEW intent (works on Google TV, Android TV, Fire TV, Xiaomi, XGIMI)
        if (wifiAdbClient.isConnected) {
            val safeUrl = url.replace("'", "")
            val cmd = if (mimeType.startsWith("video/") || mimeType.startsWith("image/") || mimeType.startsWith("audio/")) {
                "am start -a android.intent.action.VIEW -d '$safeUrl' -t '$mimeType'"
            } else {
                "am start -a android.intent.action.VIEW -d '$safeUrl'"
            }
            val res = wifiAdbClient.runShell(cmd, timeoutMs = 8_000L)
            val out = res.getOrNull().orEmpty()
            if (res.isSuccess && !out.contains("Error:", ignoreCase = true)) {
                return true to "Casting to TV over Wi-Fi!"
            }
            // Fallback without explicit -t mime if TV player prefers URI inference
            val retry = wifiAdbClient.runShell("am start -a android.intent.action.VIEW -d '$safeUrl'", timeoutMs = 8_000L)
            val retryOut = retry.getOrNull().orEmpty()
            if (retry.isSuccess && !retryOut.contains("Error:", ignoreCase = true)) {
                return true to "Casting to TV over Wi-Fi!"
            }
        }

        // Path 2: Common UPnP / DLNA AVTransport ports on Smart TVs
        if (!tvIp.isNullOrBlank()) {
            val upnpOk = tryUpnpCast(tvIp, url, mimeType)
            if (upnpOk) {
                return true to "Sent stream to TV via Wi-Fi DLNA renderer!"
            }
        }

        return false to "Connect to your TV via Wi-Fi ADB first (or keep stream URL ready if using DLNA)."
    }

    private fun tryUpnpCast(tvIp: String, mediaUrl: String, mimeType: String): Boolean {
        val client = OkHttpClient.Builder()
            .connectTimeout(1500L, TimeUnit.MILLISECONDS)
            .readTimeout(2500L, TimeUnit.MILLISECONDS)
            .build()
        val candidateEndpoints = listOf(
            "http://$tvIp:9197/upnp/control/AVTransport1",
            "http://$tvIp:7676/smp_15_",
            "http://$tvIp:49152/upnp/control/AVTransport1",
            "http://$tvIp:1400/MediaRenderer/AVTransport/Control"
        )
        val xmlMedia = "text/xml; charset=utf-8".toMediaType()
        val escapedUrl = mediaUrl
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        val setUriBody = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <InstanceID>0</InstanceID>
                  <CurrentURI>$escapedUrl</CurrentURI>
                  <CurrentURIMetaData></CurrentURIMetaData>
                </u:SetAVTransportURI>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val playBody = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:Play xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <InstanceID>0</InstanceID>
                  <Speed>1</Speed>
                </u:Play>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        candidateEndpoints.forEach { endpoint ->
            val setOk = runCatching {
                val req = Request.Builder()
                    .url(endpoint)
                    .header("SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI\"")
                    .post(setUriBody.toRequestBody(xmlMedia))
                    .build()
                client.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (setOk) {
                runCatching {
                    val req = Request.Builder()
                        .url(endpoint)
                        .header("SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#Play\"")
                        .post(playBody.toRequestBody(xmlMedia))
                        .build()
                    client.newCall(req).execute().close()
                }
                return true
            }
        }
        return false
    }

    private fun ensureServerStarted(): Int? {
        httpd?.let { existing ->
            if (existing.isAlive && activePort > 0) return activePort
        }
        for (candidatePort in 8942..8955) {
            val started = runCatching {
                val srv = LocalCastHttpServer(candidatePort)
                srv.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                httpd = srv
                activePort = srv.listeningPort
                activePort
            }.getOrNull()
            if (started != null && started > 0) return started
        }
        return null
    }

    fun stop() {
        hostedEntry = null
        runCatching { httpd?.stop() }
        httpd = null
        activePort = 0
    }

    private data class UriMeta(
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long
    )

    private fun queryUriMetadata(uri: Uri): UriMeta {
        val resolver = context.contentResolver
        var name = "cast_media"
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (nIdx >= 0) name = c.getString(nIdx) ?: name
                        if (sIdx >= 0) size = c.getLong(sIdx)
                    }
                }
        }
        val mime = resolver.getType(uri) ?: guessMimeFromUrl(name)
        return UriMeta(name, mime, size)
    }

    private fun guessMimeFromUrl(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".mp4") || lower.endsWith(".m4v") -> "video/mp4"
            lower.endsWith(".mkv") -> "video/x-matroska"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".mp3") -> "audio/mpeg"
            lower.endsWith(".aac") || lower.endsWith(".m4a") -> "audio/mp4"
            lower.endsWith(".flac") -> "audio/flac"
            lower.contains(".m3u8") -> "application/x-mpegURL"
            else -> "*/*"
        }
    }

    private inner class LocalCastHttpServer(port: Int) : NanoHTTPD(port) {
        override fun serve(session: IHTTPSession): Response {
            val entry = hostedEntry
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "No active cast")
            val uriPath = session.uri.orEmpty()
            if (!uriPath.startsWith("/cast/${entry.token}/")) {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Invalid cast token")
            }

            val cr = context.contentResolver
            val rawStream = runCatching { cr.openInputStream(entry.uri) }.getOrNull()
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Cannot open media")

            val total = if (entry.sizeBytes > 0L) {
                entry.sizeBytes
            } else {
                runCatching {
                    cr.openAssetFileDescriptor(entry.uri, "r")?.use { it.length } ?: -1L
                }.getOrDefault(-1L)
            }

            val rangeHeader = session.headers["range"] ?: session.headers["Range"]
            if (rangeHeader != null && rangeHeader.startsWith("bytes=") && total > 0L) {
                val spec = rangeHeader.removePrefix("bytes=").split("-")
                val start = spec.getOrNull(0)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val end = spec.getOrNull(1)?.toLongOrNull()?.coerceAtMost(total - 1) ?: (total - 1)
                if (start <= end) {
                    var skipped = 0L
                    while (skipped < start) {
                        val s = rawStream.skip(start - skipped)
                        if (s <= 0) {
                            if (rawStream.read() == -1) break
                            skipped++
                        } else {
                            skipped += s
                        }
                    }
                    val len = (end - start + 1).coerceAtLeast(0L)
                    val bounded = BoundedInputStream(rawStream, len)
                    return newFixedLengthResponse(
                        Response.Status.PARTIAL_CONTENT,
                        entry.mimeType,
                        bounded,
                        len
                    ).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Range", "bytes $start-$end/$total")
                    }
                }
            }

            val resp = if (total > 0L) {
                newFixedLengthResponse(Response.Status.OK, entry.mimeType, rawStream, total)
            } else {
                newChunkedResponse(Response.Status.OK, entry.mimeType, rawStream)
            }
            return resp.apply {
                addHeader("Accept-Ranges", "bytes")
            }
        }
    }

    private class BoundedInputStream(
        private val delegate: InputStream,
        private var remaining: Long
    ) : FilterInputStream(delegate) {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = delegate.read()
            if (b != -1) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = delegate.read(b, off, toRead)
            if (n > 0) remaining -= n
            return n
        }
    }
}
