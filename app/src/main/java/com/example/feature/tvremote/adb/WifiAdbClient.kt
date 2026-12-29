package com.example.feature.tvremote.adb

import android.net.Network
import android.net.ssl.SSLSockets
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLSocket

/**
 * Pure-Kotlin Wi-Fi ADB client supporting:
 * 1) Classic TCP ADB (port 5555 - Fire TV, Xiaomi TV, Android TV, Google TV Network ADB)
 * 2) Android 11+ Wireless Debugging TLS connect (`_adb-tls-connect._tcp`)
 * 3) Android 11+ Wireless Debugging 6-digit pairing (`_adb-tls-pairing._tcp`)
 * 4) Multiplexed shell commands, remote key events, text input, and APK push + install via `sync:`
 * 5) Persistent TCP keepalive + heartbeat ping + transparent auto-reconnect to prevent idle drops.
 */
@Singleton
class WifiAdbClient @Inject constructor(
    private val keyManager: AdbKeyManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()
    private val connectMutex = Mutex()
    private val nextLocalId = AtomicInteger(1)
    private val streamChannels = ConcurrentHashMap<Int, Channel<AdbPacket>>()
    private val lastActivityMs = AtomicLong(0L)

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var dataIn: DataInputStream? = null

    @Volatile
    private var dataOut: DataOutputStream? = null

    @Volatile
    private var readerJob: Job? = null

    @Volatile
    private var heartbeatJob: Job? = null

    @Volatile
    private var reconnectJob: Job? = null

    @Volatile
    private var userDisconnected: Boolean = false

    private data class TargetEndpoint(
        val host: String,
        val port: Int,
        val useTls: Boolean,
        val wifiNetwork: Network?
    )

    @Volatile
    private var lastTarget: TargetEndpoint? = null

    @Volatile
    var connectedHost: String? = null
        private set

    @Volatile
    var connectedPort: Int = 0
        private set

    @Volatile
    var connectedBanner: String = ""
        private set

    @Volatile
    var isTlsSession: Boolean = false
        private set

    private val _connectionAliveFlow = MutableStateFlow(false)
    val connectionAliveFlow: StateFlow<Boolean> = _connectionAliveFlow.asStateFlow()

    private val _reconnectBannerFlow = MutableStateFlow<String?>(null)
    val reconnectBannerFlow: StateFlow<String?> = _reconnectBannerFlow.asStateFlow()

    val isConnected: Boolean
        get() = socket?.isConnected == true && socket?.isClosed == false

    fun getLocalRsaFingerprint(): String = keyManager.getAdbKeyFingerprintSha256()

    data class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    ) {
        val dataLength: Int get() = payload.size
    }

    data class AdbConnectResult(
        val success: Boolean,
        val message: String,
        val banner: String = "",
        val needsTlsPairing: Boolean = false,
        val awaitingTvPrompt: Boolean = false
    )

    suspend fun pairWithCode(
        host: String,
        pairingPort: Int,
        pairingCode: String,
        wifiNetwork: Network? = null
    ): AdbConnectResult = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext AdbConnectResult(
                success = false,
                message = "Wireless Debugging pairing requires Android 10+ on this phone. Turn on Network ADB (port 5555) on your TV instead."
            )
        }
        val cleanCode = pairingCode.trim()
        if (cleanCode.isEmpty()) {
            return@withContext AdbConnectResult(false, "Enter the 6-digit pairing code shown on your TV.")
        }

        var sslSock: SSLSocket? = null
        try {
            val sslCtx = keyManager.createTlsContext()
            val raw = (wifiNetwork?.socketFactory?.createSocket() ?: Socket()).apply {
                soTimeout = 15_000
                connect(InetSocketAddress(host, pairingPort), 5_000)
            }
            sslSock = (sslCtx.socketFactory.createSocket(raw, host, pairingPort, true) as SSLSocket).apply {
                val filtered = supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }
                enabledProtocols = if (filtered.isNotEmpty()) filtered.toTypedArray() else supportedProtocols
                startHandshake()
            }

            val exported = SSLSockets.exportKeyingMaterial(sslSock, "adb-label\u0000", null, 64)
                ?: return@withContext AdbConnectResult(false, "TLS session key export unavailable on this device.")

            val passwordBytes = cleanCode.toByteArray(Charsets.UTF_8) + exported
            val spake = AdbPairingCrypto.Spake2ClientSession(passwordBytes)

            val out = DataOutputStream(sslSock.outputStream)
            val input = DataInputStream(sslSock.inputStream)

            AdbPairingCrypto.writePairingPacket(out, AdbPairingCrypto.PACKET_TYPE_SPAKE2_MSG, spake.myMsg)
            val serverSpakePkt = AdbPairingCrypto.readPairingPacket(input)
            if (serverSpakePkt.type != AdbPairingCrypto.PACKET_TYPE_SPAKE2_MSG) {
                return@withContext AdbConnectResult(false, "TV rejected pairing handshake.")
            }

            val aesKey = spake.processServerMessage(serverSpakePkt.payload)
                ?: return@withContext AdbPairingCrypto.run {
                    AdbConnectResult(false, "Incorrect pairing code or invalid TV key exchange.")
                }

            val cipher = AdbPairingCrypto.PairingCipher(aesKey)
            val rsaPeerInfo = AdbPairingCrypto.buildPeerInfoRsaPayload(
                keyManager.getAdbPublicKeyPayload(label = "A2Z-DroidHub@android")
            )
            AdbPairingCrypto.writePairingPacket(out, AdbPairingCrypto.PACKET_TYPE_PEER_INFO, cipher.encrypt(rsaPeerInfo))

            val serverPeerPkt = AdbPairingCrypto.readPairingPacket(input)
            if (serverPeerPkt.type != AdbPairingCrypto.PACKET_TYPE_PEER_INFO) {
                return@withContext AdbConnectResult(false, "TV rejected pairing key.")
            }
            val decryptedPeer = runCatching { cipher.decrypt(serverPeerPkt.payload) }.getOrNull()
                ?: return@withContext AdbConnectResult(false, "Pairing code did not match. Check the 6-digit code on TV.")

            val peerType = decryptedPeer.firstOrNull()?.toInt() ?: -1
            if (peerType != AdbPairingCrypto.PEER_INFO_TYPE_RSA_PUB_KEY.toInt() &&
                peerType != AdbPairingCrypto.PEER_INFO_TYPE_DEVICE_GUID.toInt()
            ) {
                return@withContext AdbConnectResult(false, "Unexpected TV pairing response.")
            }

            AdbConnectResult(success = true, message = "Paired with TV over Wireless Debugging!")
        } catch (e: Exception) {
            AdbConnectResult(
                success = false,
                message = "Pairing failed: ${e.localizedMessage ?: "Check IP, pairing port, and 6-digit code"}"
            )
        } finally {
            runCatching { sslSock?.close() }
        }
    }

    suspend fun connect(
        host: String,
        port: Int,
        useTls: Boolean,
        wifiNetwork: Network? = null,
        waitForAuthMs: Long = 22_000L
    ): AdbConnectResult = withContext(Dispatchers.IO) {
        connectMutex.withLock {
            userDisconnected = false
            reconnectJob?.cancel()
            reconnectJob = null
            lastTarget = TargetEndpoint(host, port, useTls, wifiNetwork)
            connectInternal(host, port, useTls, wifiNetwork, waitForAuthMs)
        }
    }

    private suspend fun connectInternal(
        host: String,
        port: Int,
        useTls: Boolean,
        wifiNetwork: Network? = null,
        waitForAuthMs: Long = 22_000L
    ): AdbConnectResult {
        closeSocketOnly()
        try {
            val baseSock = (wifiNetwork?.socketFactory?.createSocket() ?: Socket()).apply {
                soTimeout = 25_000
                keepAlive = true
                tcpNoDelay = true
                connect(InetSocketAddress(host, port), 5_000)
            }
            val activeSock: Socket = if (useTls) {
                val sslCtx = keyManager.createTlsContext()
                (sslCtx.socketFactory.createSocket(baseSock, host, port, true) as SSLSocket).apply {
                    val filtered = supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }
                    enabledProtocols = if (filtered.isNotEmpty()) filtered.toTypedArray() else supportedProtocols
                    startHandshake()
                }
            } else {
                baseSock
            }

            val input = DataInputStream(activeSock.getInputStream())
            val out = DataOutputStream(activeSock.getOutputStream())

            socket = activeSock
            dataIn = input
            dataOut = out
            isTlsSession = useTls

            // Send CNXN
            writePacketRaw(out, buildCnxnPacket())

            var sentPubKey = false
            val deadline = System.currentTimeMillis() + waitForAuthMs
            var bannerResult: String? = null

            while (System.currentTimeMillis() < deadline) {
                val pkt = readPacketRaw(input)
                when (pkt.command) {
                    CMD_CNXN -> {
                        bannerResult = String(pkt.payload, Charsets.UTF_8).trimEnd('\u0000')
                        break
                    }
                    CMD_AUTH -> {
                        if (pkt.arg0 == AUTH_TOKEN) {
                            if (!sentPubKey) {
                                val sig = keyManager.signAuthToken(pkt.payload)
                                writePacketRaw(out, AdbPacket(CMD_AUTH, AUTH_SIGNATURE, 0, sig))
                                sentPubKey = true
                            } else {
                                // TV didn't know our RSA key yet -> send RSA public key & prompt TV dialog
                                val pub = keyManager.getAdbPublicKeyPayload()
                                writePacketRaw(out, AdbPacket(CMD_AUTH, AUTH_RSAPUBLICKEY, 0, pub))
                            }
                        }
                    }
                    else -> Unit
                }
            }

            if (bannerResult == null) {
                closeSocketOnly()
                _connectionAliveFlow.value = false
                return if (useTls) {
                    AdbConnectResult(
                        success = false,
                        message = "TV needs Wireless Debugging pairing first (enter the 6-digit pairing code shown on your TV).",
                        needsTlsPairing = true
                    )
                } else {
                    AdbConnectResult(
                        success = false,
                        message = "Approve the 'Allow Wi-Fi / USB debugging' popup on your TV screen, then tap Connect again.",
                        awaitingTvPrompt = true
                    )
                }
            }

            // CRITICAL: Clear read timeout after handshake so idle persistent socket NEVER drops every 30s!
            runCatching { activeSock.soTimeout = 0 }
            runCatching { activeSock.keepAlive = true }
            runCatching { activeSock.tcpNoDelay = true }

            connectedHost = host
            connectedPort = port
            connectedBanner = bannerResult
            lastActivityMs.set(System.currentTimeMillis())
            _connectionAliveFlow.value = true
            _reconnectBannerFlow.value = null

            startReaderLoop(activeSock, input)
            startHeartbeatLoop()

            return AdbConnectResult(
                success = true,
                message = "Connected to TV over Wi-Fi ADB (${parseModelFromBanner(bannerResult) ?: host})",
                banner = bannerResult
            )
        } catch (e: Exception) {
            closeSocketOnly()
            _connectionAliveFlow.value = false
            val msg = e.localizedMessage.orEmpty()
            val likelyTlsRejected = useTls && (
                msg.contains("handshake", ignoreCase = true) ||
                    msg.contains("closed", ignoreCase = true) ||
                    msg.contains("certificate", ignoreCase = true) ||
                    msg.contains("EOF", ignoreCase = true)
                )
            return AdbConnectResult(
                success = false,
                message = if (likelyTlsRejected) {
                    "TV Wireless Debugging isn't paired yet. Tap 'Pair with code' and enter the 6-digit TV code."
                } else {
                    "Could not reach TV on $host:$port (${msg.ifBlank { "check same Wi-Fi & Debugging on" }})"
                },
                needsTlsPairing = likelyTlsRejected
            )
        }
    }

    private fun startReaderLoop(ownedSocket: Socket, input: DataInputStream) {
        readerJob?.cancel()
        readerJob = scope.launch {
            var unexpectedDrop = false
            try {
                while (isActive) {
                    val pkt = readPacketRaw(input)
                    lastActivityMs.set(System.currentTimeMillis())
                    when (pkt.command) {
                        CMD_OKAY, CMD_WRTE, CMD_CLSE -> {
                            val localId = pkt.arg1
                            streamChannels[localId]?.trySend(pkt)
                        }
                    }
                }
            } catch (_: Throwable) {
                unexpectedDrop = !userDisconnected
            } finally {
                if (socket === ownedSocket) {
                    streamChannels.values.forEach { it.close() }
                    streamChannels.clear()
                    runCatching { ownedSocket.close() }
                    socket = null
                    dataIn = null
                    dataOut = null
                    _connectionAliveFlow.value = false
                    if (unexpectedDrop && lastTarget != null && !userDisconnected) {
                        triggerAutoReconnect()
                    }
                }
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && !userDisconnected) {
                delay(HEARTBEAT_INTERVAL_MS)
                if (userDisconnected || lastTarget == null) break
                val idleMs = System.currentTimeMillis() - lastActivityMs.get()
                if (isConnected && idleMs < HEARTBEAT_INTERVAL_MS - 2_000L) {
                    continue
                }
                if (!isConnected) {
                    val ok = ensureConnectedOrReconnect()
                    if (!ok) {
                        triggerAutoReconnect()
                    }
                    continue
                }
                // Lightweight keepalive shell command keeps TV adbd & Wi-Fi power-save awake
                val pingOk = runCatching {
                    executeShellOnce("echo 1", timeoutMs = 4_500L)
                }.isSuccess
                if (!pingOk && !userDisconnected) {
                    triggerAutoReconnect()
                }
            }
        }
    }

    private fun triggerAutoReconnect() {
        if (userDisconnected || lastTarget == null) return
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            for ((idx, waitMs) in RECONNECT_BACKOFF_MS.withIndex()) {
                if (userDisconnected || isConnected) {
                    _reconnectBannerFlow.value = null
                    return@launch
                }
                _reconnectBannerFlow.value = "Reconnecting TV over Wi-Fi (${idx + 1}/${RECONNECT_BACKOFF_MS.size})..."
                delay(waitMs)
                if (userDisconnected || isConnected) {
                    _reconnectBannerFlow.value = null
                    return@launch
                }
                val ep = lastTarget ?: return@launch
                val res = connectMutex.withLock {
                    if (isConnected) AdbConnectResult(true, "Connected")
                    else connectInternal(ep.host, ep.port, ep.useTls, ep.wifiNetwork, waitForAuthMs = 8_000L)
                }
                if (res.success) {
                    _reconnectBannerFlow.value = null
                    return@launch
                }
                if (res.needsTlsPairing || res.awaitingTvPrompt) {
                    _reconnectBannerFlow.value = res.message
                    return@launch
                }
            }
            if (!isConnected && !userDisconnected) {
                _reconnectBannerFlow.value = "TV standby or Wi-Fi hiccup — tap Reconnect."
            }
        }
    }

    private suspend fun ensureConnectedOrReconnect(): Boolean {
        if (isConnected) return true
        if (userDisconnected) return false
        val ep = lastTarget ?: return false
        return connectMutex.withLock {
            if (isConnected) return@withLock true
            if (userDisconnected) return@withLock false
            connectInternal(ep.host, ep.port, ep.useTls, ep.wifiNetwork, waitForAuthMs = 6_000L).success
        }
    }

    suspend fun runShell(command: String, timeoutMs: Long = 18_000L): Result<String> =
        withContext(Dispatchers.IO) {
            if (!ensureConnectedOrReconnect()) {
                return@withContext Result.failure(IllegalStateException("Not connected to TV via Wi-Fi ADB"))
            }
            val firstAttempt = runCatching { executeShellOnce(command, timeoutMs) }
            if (firstAttempt.isSuccess) return@withContext firstAttempt

            val err = firstAttempt.exceptionOrNull()
            if (err != null && isTransientSocketError(err) && !userDisconnected) {
                val recovered = connectMutex.withLock {
                    val ep = lastTarget
                    if (ep != null && !userDisconnected) {
                        connectInternal(ep.host, ep.port, ep.useTls, ep.wifiNetwork, waitForAuthMs = 6_000L).success
                    } else false
                }
                if (recovered) {
                    return@withContext runCatching { executeShellOnce(command, timeoutMs) }
                }
            }
            Result.failure(err ?: IllegalStateException("ADB shell command failed"))
        }

    private suspend fun executeShellOnce(command: String, timeoutMs: Long): String {
        val localId = nextLocalId.getAndIncrement()
        val ch = Channel<AdbPacket>(Channel.UNLIMITED)
        streamChannels[localId] = ch
        try {
            return withTimeout(timeoutMs) {
                val openPayload = "shell:$command\u0000".toByteArray(Charsets.UTF_8)
                sendPacket(AdbPacket(CMD_OPEN, localId, 0, openPayload))

                val first = ch.receive()
                if (first.command == CMD_CLSE) {
                    return@withTimeout ""
                }
                if (first.command != CMD_OKAY) {
                    throw IllegalStateException("TV refused ADB shell stream")
                }
                val remoteId = first.arg0
                val output = ByteArrayOutputStream()

                while (true) {
                    val pkt = ch.receiveCatching().getOrNull() ?: break
                    when (pkt.command) {
                        CMD_WRTE -> {
                            if (pkt.payload.isNotEmpty()) {
                                output.write(pkt.payload)
                            }
                            sendPacket(AdbPacket(CMD_OKAY, localId, remoteId, ByteArray(0)))
                        }
                        CMD_CLSE -> {
                            sendPacket(AdbPacket(CMD_CLSE, localId, remoteId, ByteArray(0)))
                            break
                        }
                    }
                }
                lastActivityMs.set(System.currentTimeMillis())
                String(output.toByteArray(), Charsets.UTF_8)
            }
        } finally {
            streamChannels.remove(localId)
            ch.close()
        }
    }

    suspend fun sendKeyEvent(keyCode: Int): Result<String> =
        runShell("input keyevent $keyCode", timeoutMs = 4_000L)

    suspend fun sendInputText(rawText: String): Result<String> {
        val escaped = rawText
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("'", "\\'")
            .replace(" ", "%s")
            .replace("&", "\\&")
            .replace(";", "\\;")
            .replace("(", "\\(")
            .replace(")", "\\)")
            .replace("<", "\\<")
            .replace(">", "\\>")
            .replace("|", "\\|")
            .replace("$", "\\$")
        return runShell("input text \"$escaped\"", timeoutMs = 6_000L)
    }

    suspend fun pushAndInstallApk(
        inputStream: InputStream,
        totalBytes: Long,
        remoteFileName: String,
        onProgress: (Float, String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(IllegalStateException("Connect to TV via Wi-Fi ADB first."))
        val safeName = remoteFileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
        val remotePath = "/data/local/tmp/$safeName"

        val pushRes = pushFile(inputStream, totalBytes, remotePath) { frac ->
            onProgress(frac * 0.78f, "Uploading APK to TV (${(frac * 100).toInt()}%)...")
        }
        if (pushRes.isFailure) {
            return@withContext Result.failure(pushRes.exceptionOrNull() ?: IllegalStateException("APK upload failed"))
        }

        onProgress(0.84f, "Installing APK on TV...")
        val installRes = try {
            runShell("pm install -r -d '$remotePath'", timeoutMs = 90_000L)
        } finally {
            runCatching { runShell("rm -f '$remotePath'", timeoutMs = 5_000L) }
        }
        val out = installRes.getOrElse { return@withContext Result.failure(it) }
        if (out.contains("Success", ignoreCase = true)) {
            onProgress(1f, "Installed on TV!")
            Result.success(out.trim())
        } else {
            Result.failure(IllegalStateException(out.trim().ifBlank { "TV package installer failed" }))
        }
    }

    suspend fun pushFile(
        inputStream: InputStream,
        totalBytes: Long,
        remotePath: String,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!ensureConnectedOrReconnect()) {
            return@withContext Result.failure(IllegalStateException("Not connected to TV via Wi-Fi ADB"))
        }
        val localId = nextLocalId.getAndIncrement()
        val ch = Channel<AdbPacket>(Channel.UNLIMITED)
        streamChannels[localId] = ch
        try {
            sendPacket(AdbPacket(CMD_OPEN, localId, 0, "sync:\u0000".toByteArray(Charsets.UTF_8)))
            val ready = withTimeout(10_000L) { ch.receive() }
            if (ready.command != CMD_OKAY) {
                throw IllegalStateException("TV refused ADB file transfer")
            }
            val remoteId = ready.arg0

            suspend fun sendSyncChunk(bytes: ByteArray) {
                var offset = 0
                while (offset < bytes.size) {
                    val sliceLen = minOf(MAX_SYNC_WRTE, bytes.size - offset)
                    val slice = bytes.copyOfRange(offset, offset + sliceLen)
                    sendPacket(AdbPacket(CMD_WRTE, localId, remoteId, slice))
                    val ack = withTimeout(15_000L) {
                        var pkt = ch.receive()
                        while (pkt.command != CMD_OKAY && pkt.command != CMD_CLSE) {
                            pkt = ch.receive()
                        }
                        pkt
                    }
                    if (ack.command == CMD_CLSE) throw EOFException("ADB sync stream closed")
                    offset += sliceLen
                }
            }

            // SEND header: "SEND" + le32(len(path+mode)) + "<remotePath>,0644"
            val spec = "$remotePath,420".toByteArray(Charsets.UTF_8) // 0644 decimal = 420
            val sendHdr = ByteBuffer.allocate(8 + spec.size).order(ByteOrder.LITTLE_ENDIAN)
                .put("SEND".toByteArray(Charsets.US_ASCII))
                .putInt(spec.size)
                .put(spec)
                .array()
            sendSyncChunk(sendHdr)

            val buf = ByteArray(64 * 1024)
            var sent = 0L
            while (true) {
                val n = inputStream.read(buf)
                if (n <= 0) break
                val dataHdr = ByteBuffer.allocate(8 + n).order(ByteOrder.LITTLE_ENDIAN)
                    .put("DATA".toByteArray(Charsets.US_ASCII))
                    .putInt(n)
                    .put(buf, 0, n)
                    .array()
                sendSyncChunk(dataHdr)
                sent += n
                if (totalBytes > 0L) {
                    onProgress((sent.toFloat() / totalBytes).coerceIn(0f, 1f))
                }
            }

            // DONE header: "DONE" + le32(mtime)
            val doneHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                .put("DONE".toByteArray(Charsets.US_ASCII))
                .putInt((System.currentTimeMillis() / 1000L).toInt())
                .array()
            sendSyncChunk(doneHdr)

            // Wait for sync reply ("OKAY" or "FAIL")
            val syncReply = ByteArrayOutputStream()
            while (syncReply.size() < 8) {
                val pkt = withTimeout(15_000L) { ch.receive() }
                if (pkt.command == CMD_WRTE) {
                    syncReply.write(pkt.payload)
                    sendPacket(AdbPacket(CMD_OKAY, localId, remoteId, ByteArray(0)))
                } else if (pkt.command == CMD_CLSE) {
                    break
                }
            }
            val replyBytes = syncReply.toByteArray()
            val statusTag = if (replyBytes.size >= 4) String(replyBytes, 0, 4, Charsets.US_ASCII) else ""
            sendPacket(AdbPacket(CMD_CLSE, localId, remoteId, ByteArray(0)))

            if (statusTag == "FAIL") {
                val reason = if (replyBytes.size > 8) String(replyBytes, 8, replyBytes.size - 8, Charsets.UTF_8) else "Sync failed"
                Result.failure(IllegalStateException(reason))
            } else {
                Result.success(Unit)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            streamChannels.remove(localId)
            ch.close()
        }
    }

    private fun sendPacket(packet: AdbPacket) {
        val out = dataOut ?: throw IllegalStateException("ADB stream closed")
        synchronized(writeLock) {
            writePacketRaw(out, packet)
            lastActivityMs.set(System.currentTimeMillis())
        }
    }

    private fun closeSocketOnly() {
        readerJob?.cancel()
        readerJob = null
        streamChannels.values.forEach { it.close() }
        streamChannels.clear()
        runCatching { dataIn?.close() }
        runCatching { dataOut?.close() }
        runCatching { socket?.close() }
        dataIn = null
        dataOut = null
        socket = null
    }

    fun disconnect() {
        userDisconnected = true
        heartbeatJob?.cancel()
        heartbeatJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        lastTarget = null
        closeSocketOnly()
        connectedHost = null
        connectedPort = 0
        connectedBanner = ""
        isTlsSession = false
        _connectionAliveFlow.value = false
        _reconnectBannerFlow.value = null
    }

    companion object {
        const val DEFAULT_ADB_PORT = 5555
        const val HEARTBEAT_INTERVAL_MS = 22_000L
        val RECONNECT_BACKOFF_MS: List<Long> = listOf(1200L, 2500L, 5000L, 9000L)
        private const val ADB_VERSION = 0x01000001
        private const val MAX_PAYLOAD = 256 * 1024
        private const val MAX_SYNC_WRTE = 64 * 1024

        fun isTransientSocketError(t: Throwable): Boolean =
            t is EOFException ||
                t is SocketException ||
                t is SocketTimeoutException ||
                t is IOException ||
                (t is IllegalStateException && (
                    t.message?.contains("closed", ignoreCase = true) == true ||
                        t.message?.contains("Not connected", ignoreCase = true) == true
                    ))

        const val CMD_AUTH = 0x48545541
        const val CMD_CNXN = 0x4e584e43
        const val CMD_OPEN = 0x4e45504f
        const val CMD_OKAY = 0x59414b4f
        const val CMD_CLSE = 0x45534c43
        const val CMD_WRTE = 0x45545257

        const val AUTH_TOKEN = 1
        const val AUTH_SIGNATURE = 2
        const val AUTH_RSAPUBLICKEY = 3

        fun buildCnxnPacket(): AdbPacket {
            val banner = "host::features=shell_v2,cmd,stat_v2,ls_v2,apex,abb,fixed_push_mkdir\u0000"
                .toByteArray(Charsets.UTF_8)
            return AdbPacket(CMD_CNXN, ADB_VERSION, MAX_PAYLOAD, banner)
        }

        fun serializePacket(packet: AdbPacket): ByteArray {
            var crc = 0
            for (b in packet.payload) {
                crc += (b.toInt() and 0xFF)
            }
            val buf = ByteBuffer.allocate(24 + packet.payload.size).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(packet.command)
            buf.putInt(packet.arg0)
            buf.putInt(packet.arg1)
            buf.putInt(packet.payload.size)
            buf.putInt(crc)
            buf.putInt(packet.command.inv())
            buf.put(packet.payload)
            return buf.array()
        }

        fun writePacketRaw(out: DataOutputStream, packet: AdbPacket) {
            out.write(serializePacket(packet))
            out.flush()
        }

        fun readPacketRaw(input: DataInputStream): AdbPacket {
            val hdr = ByteArray(24)
            input.readFully(hdr)
            val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
            val cmd = bb.int
            val arg0 = bb.int
            val arg1 = bb.int
            val len = bb.int
            bb.int // crc
            val magic = bb.int
            if (magic != cmd.inv()) {
                throw IllegalStateException("Corrupt ADB header magic")
            }
            if (len < 0 || len > 4 * 1024 * 1024) {
                throw IllegalStateException("Invalid ADB payload size: $len")
            }
            val payload = ByteArray(len)
            if (len > 0) input.readFully(payload)
            return AdbPacket(cmd, arg0, arg1, payload)
        }

        fun parseModelFromBanner(banner: String): String? {
            return Regex("""ro\.product\.model=([^;]+)""")
                .find(banner)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }
    }
}
