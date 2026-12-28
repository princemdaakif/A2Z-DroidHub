package com.example.feature.tools.pcmonitor

import android.content.Context
import android.net.Uri
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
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

class PcMonitorAuthException(message: String) : IOException(message)

data class PcHelloPacket(
    val pcName: String,
    val modulus: ByteArray,
    val exponent: ByteArray,
    val serverNonce: ByteArray
)

object PcMonitorClient {

    const val DISCOVERY_PROBE = "A2Z_DROIDHUB_PCMON_DISCOVER"
    private const val DISCOVERY_REPLY_PREFIX = "A2Z_PCMON_HERE|"
    private const val MAX_FRAME_BYTES = 131_072
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val SOCKET_READ_TIMEOUT_MS = 10_000

    private val moshi: Moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    private val helperAssets = listOf(
        "windows_helper/DroidHubPcMonitor.ps1" to "DroidHubPcMonitor.ps1",
        "windows_helper/Start-PC-Monitor.bat" to "Start-PC-Monitor.bat",
        "windows_helper/README.txt" to "README.txt"
    )

    fun parseDiscoveryReply(
        rawReply: String,
        senderHost: String,
        nowMs: Long = System.currentTimeMillis()
    ): DiscoveredPc? {
        if (!rawReply.startsWith(DISCOVERY_REPLY_PREFIX)) return null
        val parts = rawReply.split('|')
        if (parts.size < 3) return null
        val pcName = parts[1].trim().ifEmpty { senderHost }
        val port = parts[2].trim().toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        val host = senderHost.trim()
        if (host.isEmpty()) return null
        return DiscoveredPc(
            name = pcName,
            host = host,
            port = port,
            lastSeenMs = nowMs
        )
    }

    fun parseHelloJson(jsonText: String): PcHelloPacket {
        val map = mapAdapter.fromJson(jsonText)
            ?: throw IOException("Invalid handshake hello from PC")
        val pcName = (map["pcName"] as? String)?.trim().orEmpty().ifEmpty { "Windows PC" }
        val modB64 = (map["modulus"] as? String)
            ?: throw IOException("Missing RSA modulus from PC")
        val expB64 = (map["exponent"] as? String)
            ?: throw IOException("Missing RSA exponent from PC")
        val nonceB64 = (map["serverNonce"] as? String)
            ?: throw IOException("Missing nonce from PC")

        val decoder = Base64.getDecoder()
        return PcHelloPacket(
            pcName = pcName,
            modulus = decoder.decode(modB64),
            exponent = decoder.decode(expB64),
            serverNonce = decoder.decode(nonceB64)
        )
    }

    fun buildAuthJson(
        clientNonce: ByteArray,
        authTag: ByteArray,
        encryptedKeys: ByteArray
    ): String {
        val encoder = Base64.getEncoder()
        val payload = linkedMapOf<String, Any?>(
            "clientNonce" to encoder.encodeToString(clientNonce),
            "authTag" to encoder.encodeToString(authTag),
            "encKeys" to encoder.encodeToString(encryptedKeys)
        )
        return mapAdapter.toJson(payload)
    }

    fun parseTelemetryJson(
        jsonText: String,
        nowMs: Long = System.currentTimeMillis()
    ): PcTelemetrySnapshot {
        val map = mapAdapter.fromJson(jsonText)
            ?: throw IOException("Malformed telemetry payload")
        val pcName = (map["pcName"] as? String)?.trim().orEmpty().ifEmpty { "Windows PC" }
        val cpuPct = ((map["cpuPercent"] as? Number)?.toInt() ?: 0).coerceIn(0, 100)
        val ramPct = ((map["ramPercent"] as? Number)?.toInt() ?: 0).coerceIn(0, 100)
        val ramDetail = (map["ramDetail"] as? String).orEmpty()
        val tempC = (map["cpuTempCelsius"] as? Number)?.toInt()
        val tempNote = (map["cpuTempNote"] as? String)?.takeIf { it.isNotBlank() }
        val diskPct = ((map["diskUsedPercent"] as? Number)?.toInt() ?: 0).coerceIn(0, 100)
        val diskDetail = (map["diskDetail"] as? String).orEmpty()
        val netDown = ((map["netDownMBps"] as? Number)?.toDouble() ?: 0.0).coerceAtLeast(0.0)
        val netUp = ((map["netUpMBps"] as? Number)?.toDouble() ?: 0.0).coerceAtLeast(0.0)

        return PcTelemetrySnapshot(
            pcName = pcName,
            cpuPercent = cpuPct,
            ramPercent = ramPct,
            ramDetail = ramDetail,
            cpuTempCelsius = tempC,
            cpuTempNote = tempNote,
            diskUsedPercent = diskPct,
            diskDetail = diskDetail,
            netDownMBps = netDown,
            netUpMBps = netUp,
            updatedAtMs = nowMs
        )
    }

    suspend fun discoverPcsOnLan(
        discoveryPort: Int = PcMonitorUiState.DISCOVERY_PORT,
        timeoutMs: Long = 1600L
    ): List<DiscoveredPc> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, DiscoveredPc>()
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
                    // Continue waiting until overall scan deadline.
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Network interfaces or Wi-Fi may be unavailable; return any replies collected so far.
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

    suspend fun exportWindowsHelperZip(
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
                    val entry = ZipEntry(zipName)
                    zip.putNextEntry(entry)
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
        onConnected: (String) -> Unit,
        onSnapshot: (PcTelemetrySnapshot) -> Unit
    ) = withContext(Dispatchers.IO) {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host.trim(), port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = SOCKET_READ_TIMEOUT_MS
            socket.tcpNoDelay = true

            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            // 1. Receive server hello + RSA public key + serverNonce
            val helloBytes = readLengthFrame(input)
            val hello = parseHelloJson(String(helloBytes, Charsets.UTF_8))

            // 2. Generate ephemeral 256-bit AES + HMAC keys & clientNonce, prove pairing code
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
            val authJson = buildAuthJson(clientNonce, authTag, encKeys)
            writeLengthFrame(output, authJson.toByteArray(Charsets.UTF_8))

            // 3. Receive ACK (seq=0) or plaintext error on wrong pairing code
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
            val confirmedName = (ackMap["pcName"] as? String)?.trim().orEmpty().ifEmpty { hello.pcName }
            onConnected(confirmedName)

            // 4. Stream encrypted telemetry snapshots starting at seq = 1
            var seq = 1L
            while (true) {
                currentCoroutineContext().ensureActive()
                val encFrame = readLengthFrame(input)
                val plainBytes = PcMonitorCrypto.decryptFrame(sessionKeys, seq, encFrame)
                seq++
                val snapshot = parseTelemetryJson(String(plainBytes, Charsets.UTF_8))
                onSnapshot(snapshot)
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
        output.writeInt(payload.size)
        output.write(payload)
        output.flush()
    }
}
