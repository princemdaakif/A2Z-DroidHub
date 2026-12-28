package com.example.feature.tools.secondscreen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.feature.tools.pcmonitor.PcMonitorAuthException
import com.example.feature.tools.pcmonitor.PcMonitorClient
import com.example.feature.tools.pcmonitor.PcMonitorCrypto
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DecodedVideoFramePacket(
    val width: Int,
    val height: Int,
    val isExtended: Boolean,
    val jpegBytes: ByteArray
)

data class NormalizedTouchPoint(
    val nx: Float,
    val ny: Float
)

object SecondScreenClient {

    const val DISCOVERY_PROBE = "A2Z_DROIDHUB_SCREEN_DISCOVER"
    private const val DISCOVERY_REPLY_PREFIX = "A2Z_SCREEN_HERE|"
    private const val MAX_FRAME_BYTES = 1_048_576
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val SOCKET_READ_TIMEOUT_MS = 12_000

    private val moshi: Moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    private val helperAssets = listOf(
        "second_screen_helper/DroidHubSecondScreen.ps1" to "DroidHubSecondScreen.ps1",
        "second_screen_helper/Start-Second-Screen.bat" to "Start-Second-Screen.bat",
        "second_screen_helper/Install-Virtual-Display-Driver.bat" to "Install-Virtual-Display-Driver.bat",
        "second_screen_helper/README.txt" to "README.txt"
    )

    fun parseDiscoveryReply(
        rawReply: String,
        senderHost: String,
        nowMs: Long = System.currentTimeMillis()
    ): DiscoveredScreenHost? {
        if (!rawReply.startsWith(DISCOVERY_REPLY_PREFIX)) return null
        val parts = rawReply.split('|')
        if (parts.size < 3) return null
        val pcName = parts[1].trim().ifEmpty { senderHost }
        val port = parts[2].trim().toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        val displayCount = parts.getOrNull(3)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val host = senderHost.trim()
        if (host.isEmpty()) return null
        return DiscoveredScreenHost(
            name = pcName,
            host = host,
            port = port,
            displayCount = displayCount,
            lastSeenMs = nowMs
        )
    }

    fun buildAuthJson(
        clientNonce: ByteArray,
        authTag: ByteArray,
        encryptedKeys: ByteArray,
        quality: SecondScreenQuality
    ): String {
        val encoder = Base64.getEncoder()
        val payload = linkedMapOf<String, Any?>(
            "clientNonce" to encoder.encodeToString(clientNonce),
            "authTag" to encoder.encodeToString(authTag),
            "encKeys" to encoder.encodeToString(encryptedKeys),
            "quality" to quality.name
        )
        return mapAdapter.toJson(payload)
    }

    fun buildTouchCommandJson(
        action: String,
        nx: Float,
        ny: Float,
        scrollDelta: Int = 0
    ): String {
        val payload = linkedMapOf<String, Any?>(
            "cmd" to "touch",
            "action" to action,
            "nx" to nx.coerceIn(0f, 1f).toDouble(),
            "ny" to ny.coerceIn(0f, 1f).toDouble(),
            "scrollDelta" to scrollDelta
        )
        return mapAdapter.toJson(payload)
    }

    fun buildQualityCommandJson(quality: SecondScreenQuality): String {
        return mapAdapter.toJson(
            linkedMapOf<String, Any?>(
                "cmd" to "quality",
                "quality" to quality.name
            )
        )
    }

    /**
     * Parses decrypted PC -> Phone binary packet:
     * `[type=0x01 (1B)][width (2B BE)][height (2B BE)][isExtended (1B)][jpegBytes...]`
     */
    fun parseVideoFramePayload(plainBytes: ByteArray): DecodedVideoFramePacket? {
        if (plainBytes.size <= 6) return null
        val type = plainBytes[0].toInt() and 0xFF
        if (type != 1) return null
        val width = ((plainBytes[1].toInt() and 0xFF) shl 8) or (plainBytes[2].toInt() and 0xFF)
        val height = ((plainBytes[3].toInt() and 0xFF) shl 8) or (plainBytes[4].toInt() and 0xFF)
        val isExtended = plainBytes[5].toInt() != 0
        val jpegBytes = plainBytes.copyOfRange(6, plainBytes.size)
        return DecodedVideoFramePacket(
            width = width,
            height = height,
            isExtended = isExtended,
            jpegBytes = jpegBytes
        )
    }

    /**
     * Maps pointer coordinates `(pointerX, pointerY)` inside a container of `(boxW, boxH)` displaying
     * a `ContentScale.Fit` frame of `(frameW, frameH)` to normalized PC display coords `[0f..1f]`.
     */
    fun mapTouchToNormalizedDisplayCoords(
        pointerX: Float,
        pointerY: Float,
        boxW: Float,
        boxH: Float,
        frameW: Int,
        frameH: Int
    ): NormalizedTouchPoint {
        if (boxW <= 0f || boxH <= 0f || frameW <= 0 || frameH <= 0) {
            return NormalizedTouchPoint(0.5f, 0.5f)
        }
        val boxAspect = boxW / boxH
        val frameAspect = frameW.toFloat() / frameH.toFloat()
        val drawnW: Float
        val drawnH: Float
        if (boxAspect > frameAspect) {
            drawnH = boxH
            drawnW = boxH * frameAspect
        } else {
            drawnW = boxW
            drawnH = boxW / frameAspect
        }
        val offsetX = (boxW - drawnW) * 0.5f
        val offsetY = (boxH - drawnH) * 0.5f
        val nx = ((pointerX - offsetX) / drawnW).coerceIn(0f, 1f)
        val ny = ((pointerY - offsetY) / drawnH).coerceIn(0f, 1f)
        return NormalizedTouchPoint(nx = nx, ny = ny)
    }

    suspend fun discoverHostsOnLan(
        discoveryPort: Int = SecondScreenUiState.DISCOVERY_PORT,
        timeoutMs: Long = 1600L
    ): List<DiscoveredScreenHost> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, DiscoveredScreenHost>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 350
            }
            val probeBytes = DISCOVERY_PROBE.toByteArray(Charsets.UTF_8)
            val targets = collectBroadcastTargets()
            for (addr in targets) {
                currentCoroutineContext().ensureActive()
                runCatching {
                    socket.send(DatagramPacket(probeBytes, probeBytes.size, addr, discoveryPort))
                }
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            val recvBuf = ByteArray(1024)
            while (System.currentTimeMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                val packet = DatagramPacket(recvBuf, recvBuf.size)
                try {
                    socket.receive(packet)
                    val msg = String(packet.data, packet.offset, packet.length, Charsets.UTF_8).trim()
                    val ip = packet.address?.hostAddress.orEmpty()
                    val parsed = parseDiscoveryReply(msg, ip)
                    if (parsed != null) {
                        found["${parsed.host}:${parsed.port}"] = parsed
                    }
                } catch (_: SocketTimeoutException) {
                    // Continue scanning until deadline
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Wi-Fi or local interface unavailable
        } finally {
            runCatching { socket?.close() }
        }
        found.values.sortedBy { it.name.lowercase() }
    }

    private fun collectBroadcastTargets(): List<InetAddress> {
        val set = linkedSetOf<InetAddress>()
        runCatching { set.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (ifAddr in iface.interfaceAddresses) {
                    val bcast = ifAddr.broadcast
                    if (bcast is Inet4Address) {
                        set.add(bcast)
                    }
                }
            }
        }
        return set.toList()
    }

    suspend fun exportHelperZip(
        context: Context,
        destinationUri: Uri,
        onProgress: (Float) -> Unit
    ) = withContext(Dispatchers.IO) {
        onProgress(0.05f)
        val rawStream = context.contentResolver.openOutputStream(destinationUri)
            ?: throw IOException("Could not open selected location for writing")
        ZipOutputStream(BufferedOutputStream(rawStream)).use { zip ->
            val total = helperAssets.size.toFloat()
            helperAssets.forEachIndexed { idx, (assetPath, zipName) ->
                currentCoroutineContext().ensureActive()
                context.assets.open(assetPath).use { input ->
                    zip.putNextEntry(ZipEntry(zipName))
                    val buffer = ByteArray(8192)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        zip.write(buffer, 0, read)
                    }
                    zip.closeEntry()
                }
                onProgress(((idx + 1) / total).coerceIn(0f, 1f))
            }
            zip.flush()
        }
    }

    suspend fun connectAndStream(
        host: String,
        port: Int,
        pairingCode: String,
        initialQuality: SecondScreenQuality,
        commandChannel: Channel<String>,
        onConnected: (SecondScreenSessionInfo) -> Unit,
        onFrame: (Bitmap, Int, Int, Boolean, Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host.trim(), port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = SOCKET_READ_TIMEOUT_MS
            socket.tcpNoDelay = true

            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            // 1. Read hello packet
            val helloBytes = readLengthFrame(input)
            val hello = PcMonitorClient.parseHelloJson(String(helloBytes, Charsets.UTF_8))

            // 2. Send RSA-OAEP session keys + pairing proof + selected quality
            val sessionKeys = PcMonitorCrypto.generateSessionKeys()
            val clientNonce = PcMonitorCrypto.generateNonce(16)
            val pubKey = PcMonitorCrypto.rsaPublicKeyFromModulusExponent(hello.modulus, hello.exponent)
            val authTag = PcMonitorCrypto.computeAuthProof(
                pairingCode = pairingCode,
                serverNonce = hello.serverNonce,
                clientNonce = clientNonce,
                rsaModulus = hello.modulus,
                rsaExponent = hello.exponent
            )
            val encKeys = PcMonitorCrypto.encryptSessionKeysWithRsaOaep(pubKey, sessionKeys)
            val authJson = buildAuthJson(clientNonce, authTag, encKeys, initialQuality)
            writeLengthFrame(output, authJson.toByteArray(Charsets.UTF_8))

            // 3. Receive ACK or plaintext error
            val firstReply = readLengthFrame(input)
            val maybeText = runCatching { String(firstReply, Charsets.UTF_8) }.getOrNull()
            if (maybeText != null && maybeText.trimStart().startsWith("{")) {
                val errMap = runCatching { mapAdapter.fromJson(maybeText) }.getOrNull()
                if (errMap != null && errMap["status"] == "error") {
                    val msg = (errMap["message"] as? String).orEmpty().ifEmpty { "Wrong pairing code" }
                    throw PcMonitorAuthException(msg)
                }
            }

            val ackPlain = PcMonitorCrypto.decryptFrame(sessionKeys, 0L, firstReply)
            val ackMap = mapAdapter.fromJson(String(ackPlain, Charsets.UTF_8))
                ?: throw IOException("Invalid handshake acknowledgement")
            if (ackMap["status"] != "ok") {
                throw IOException("PC rejected the connection")
            }

            val info = SecondScreenSessionInfo(
                pcName = (ackMap["pcName"] as? String)?.trim().orEmpty().ifEmpty { hello.pcName },
                displayName = (ackMap["activeDisplayName"] as? String).orEmpty(),
                displayCount = (ackMap["displayCount"] as? Number)?.toInt() ?: 1,
                width = (ackMap["displayWidth"] as? Number)?.toInt() ?: 0,
                height = (ackMap["displayHeight"] as? Number)?.toInt() ?: 0,
                isExtended = (ackMap["isExtended"] as? Boolean) ?: false,
                fps = 0
            )
            onConnected(info)

            // Spawn background writer sending encrypted touch/scroll/quality packets
            val writerJob = CoroutineScope(currentCoroutineContext()).launch(Dispatchers.IO) {
                var clientSeq = 0L
                for (cmdJson in commandChannel) {
                    val encrypted = PcMonitorCrypto.encryptFrame(
                        keys = sessionKeys,
                        seq = clientSeq,
                        plaintext = cmdJson.toByteArray(Charsets.UTF_8)
                    )
                    clientSeq++
                    writeLengthFrame(output, encrypted)
                }
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
            }

            var serverSeq = 1L
            var fpsCounter = 0
            var lastFpsMark = System.currentTimeMillis()
            var measuredFps = 0
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val encFrame = readLengthFrame(input)
                    val plain = PcMonitorCrypto.decryptFrame(sessionKeys, serverSeq, encFrame)
                    serverSeq++

                    val pkt = parseVideoFramePayload(plain) ?: continue
                    val bmp = BitmapFactory.decodeByteArray(pkt.jpegBytes, 0, pkt.jpegBytes.size, decodeOpts)
                    if (bmp != null) {
                        fpsCounter++
                        val now = System.currentTimeMillis()
                        if (now - lastFpsMark >= 1000L) {
                            measuredFps = fpsCounter
                            fpsCounter = 0
                            lastFpsMark = now
                        }
                        onFrame(bmp, pkt.width, pkt.height, pkt.isExtended, measuredFps)
                    }
                }
            } finally {
                writerJob.cancel()
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readLengthFrame(input: DataInputStream): ByteArray {
        val len = input.readInt()
        if (len <= 0 || len > MAX_FRAME_BYTES) {
            throw IOException("Invalid frame size: $len")
        }
        val payload = ByteArray(len)
        input.readFully(payload)
        return payload
    }

    private fun writeLengthFrame(output: DataOutputStream, payload: ByteArray) {
        synchronized(output) {
            output.writeInt(payload.size)
            output.write(payload)
            output.flush()
        }
    }
}
