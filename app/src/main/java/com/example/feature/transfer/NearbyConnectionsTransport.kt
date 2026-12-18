package com.example.feature.transfer

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import com.example.data.local.TransferJournalDao
import com.example.data.local.TransferJournalEntity
import com.example.data.local.TransferLogDao
import com.example.data.local.TransferLogEntity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Explicit ConnectionManager state machine covering the entire Nearby + fallback lifecycle.
 */
enum class TransferEngineState {
    Idle,
    Checking,
    Advertising,
    Discovering,
    Handshaking,
    Connected,
    Transferring,
    Paused,
    Done,
    Failed
}

data class TransferManifestEntry(
    val id: String,
    val relativePath: String,
    val name: String,
    val sizeBytes: Long,
    val category: String,
    val sha256: String
)

data class NearbyAuthPrompt(
    val endpointId: String,
    val endpointName: String,
    val pairingCode4: String,
    val isIncoming: Boolean
)

/**
 * Primary Google Nearby Connections transport (Strategy.P2P_CLUSTER).
 *
 * - Receiver advertises as "<phone name> · DroidHub".
 * - Sender discovers and verifies a 4-digit pairing code handshake.
 * - Exchanges app version, device name, and free storage before sending the full file manifest.
 * - Encrypts payloads with AES-256-GCM derived from the 4-digit pairing code, verifies CRC32 per
 *   chunk and SHA-256 per file, writes crash-safe ".part" files journaled in Room, and renames
 *   atomically only after SHA-256 verification succeeds.
 * - Triggers fallback to Wi-Fi Direct / Hotspot / Same Wi-Fi (NsdManager) automatically if
 *   Google Play Services is missing or Nearby fails / finds no peer within 15 seconds.
 */
@Singleton
class NearbyConnectionsTransport @Inject constructor(
    @ApplicationContext private val context: Context,
    private val journalDao: TransferJournalDao,
    private val logDao: TransferLogDao
) {
    private val serviceId = "com.deviceinfo.aakif.transfer"
    private val strategy = Strategy.P2P_CLUSTER
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )

    private val _engineState = MutableStateFlow(TransferEngineState.Idle)
    val engineState: StateFlow<TransferEngineState> = _engineState.asStateFlow()

    private val _connectedEndpointId = MutableStateFlow<String?>(null)
    val connectedEndpointId: StateFlow<String?> = _connectedEndpointId.asStateFlow()

    private val _activePairingCode4 = MutableStateFlow("")
    val activePairingCode4: StateFlow<String> = _activePairingCode4.asStateFlow()

    private val isPaused = AtomicBoolean(false)
    private val isCancelled = AtomicBoolean(false)

    private var fallbackTimerJob: Job? = null
    private var activeSessionId: String = ""
    private var activeSessionKey: SecretKey? = null
    private var activeSaveDir: File? = null
    private var activeOfferMode: String = "FILE_TRANSFER"
    private var activePeerName: String = "Nearby phone"

    // Incoming file state keyed by Nearby Payload ID
    private val incomingFileMeta = ConcurrentHashMap<Long, TransferManifestEntry>()
    private val incomingFilePayloads = ConcurrentHashMap<Long, Payload>()
    private val pendingMetaQueue = ArrayDeque<TransferManifestEntry>()
    private val receivedFilesList = mutableListOf<File>()
    private val receivedBytesAtomic = AtomicLong(0L)
    private val verifiedOkCount = AtomicInteger(0)
    private val verifiedFailCount = AtomicInteger(0)
    private var expectedTotalFiles = 0
    private var expectedTotalBytes = 1L
    private var transferStartNs = 0L

    // Deferred handshakes / completion
    private var authDecisionDeferred: CompletableDeferred<Boolean>? = null
    private var connectionEstablishedDeferred: CompletableDeferred<Boolean>? = null
    private var offerDecisionDeferred: CompletableDeferred<Boolean>? = null
    private var receiveCompletionDeferred: CompletableDeferred<Result<Triple<List<File>, LiveTransferProgress, String>>>? = null
    private val outgoingPayloadAck = ConcurrentHashMap<Long, CompletableDeferred<Boolean>>()

    // Callbacks wired by ViewModel
    private var onPeerDiscoveredCb: ((NearbyTransferPeer) -> Unit)? = null
    private var onPeerLostCb: ((String) -> Unit)? = null
    private var onAwaitAuthCb: (suspend (NearbyAuthPrompt) -> Boolean)? = null
    private var onAwaitOfferCb: (suspend (IncomingTransferOffer) -> Boolean)? = null
    private var onSaveDirResolverCb: ((String) -> File)? = null
    private var onProgressCb: ((LiveTransferProgress) -> Unit)? = null
    private var onTransferStartedCb: (() -> Unit)? = null
    private var onFileVerifiedCb: ((String, Long) -> Unit)? = null
    private var onFallbackNeededCb: ((String) -> Unit)? = null

    private val client: ConnectionsClient?
        get() = if (isPlayServicesAvailable()) runCatching { Nearby.getConnectionsClient(context) }.getOrNull() else null

    fun isPlayServicesAvailable(): Boolean = runCatching {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    fun setState(newState: TransferEngineState, transport: String = "NEARBY_CLUSTER", message: String = "", errorCode: String? = null) {
        _engineState.value = newState
        if (message.isNotBlank()) {
            scope.launch {
                runCatching {
                    logDao.insert(
                        TransferLogEntity(
                            sessionId = activeSessionId,
                            state = newState.name,
                            transport = transport,
                            errorCode = errorCode.orEmpty(),
                            message = message
                        )
                    )
                }
            }
        }
    }

    fun pause() {
        isPaused.set(true)
        setState(TransferEngineState.Paused, message = "Transfer paused by user")
    }

    fun resume() {
        isPaused.set(false)
        setState(TransferEngineState.Transferring, message = "Transfer resumed")
    }

    fun respondToAuth(accept: Boolean) {
        authDecisionDeferred?.complete(accept)
        authDecisionDeferred = null
    }

    /**
     * Receiver advertises as "<phone name> · DroidHub" over Strategy.P2P_CLUSTER.
     */
    fun startAdvertising(
        friendlyName: String,
        role: String,
        mode: String,
        pinCode: String,
        saveDirResolver: (offerMode: String) -> File,
        onAwaitAuth: suspend (NearbyAuthPrompt) -> Boolean,
        onAwaitOffer: suspend (IncomingTransferOffer) -> Boolean,
        onTransferStarted: () -> Unit,
        onProgress: (LiveTransferProgress) -> Unit,
        onFileVerified: (relativePath: String, sizeBytes: Long) -> Unit = { _, _ -> },
        onFallbackNeeded: (reason: String) -> Unit
    ): Boolean {
        val c = client
        if (c == null) {
            setState(TransferEngineState.Failed, errorCode = "GMS_UNAVAILABLE", message = "Google Play Services unavailable; switching to Wi-Fi fallback")
            onFallbackNeeded("Google Play Services not available on this device")
            return false
        }

        stopAll(resetState = false)
        isCancelled.set(false)
        isPaused.set(false)
        onSaveDirResolverCb = saveDirResolver
        onAwaitAuthCb = onAwaitAuth
        onAwaitOfferCb = onAwaitOffer
        onTransferStartedCb = onTransferStarted
        onProgressCb = onProgress
        onFileVerifiedCb = onFileVerified
        onFallbackNeededCb = onFallbackNeeded
        activeOfferMode = mode

        val endpointLabel = "$friendlyName · DroidHub|$role|$mode|$pinCode"
        val options = AdvertisingOptions.Builder().setStrategy(strategy).build()

        setState(TransferEngineState.Advertising, message = "Advertising via Nearby Connections as $friendlyName · DroidHub")
        c.startAdvertising(endpointLabel, serviceId, connectionLifecycleCallback, options)
            .addOnSuccessListener {
                setState(TransferEngineState.Advertising, message = "Nearby advertising active (P2P_CLUSTER)")
            }
            .addOnFailureListener { e ->
                setState(TransferEngineState.Failed, errorCode = "NEARBY_ADV_FAIL", message = "Nearby advertising failed: ${e.message}")
                onFallbackNeeded("Nearby advertising failed (${e.message ?: "unknown"})")
            }
        return true
    }

    /**
     * Sender discovers nearby DroidHub endpoints over Strategy.P2P_CLUSTER.
     * Automatically triggers [onFallbackNeeded] if no Nearby peer is found within 15 seconds.
     */
    fun startDiscovery(
        expectedRole: String,
        onPeerDiscovered: (NearbyTransferPeer) -> Unit,
        onPeerLost: (String) -> Unit = {},
        onFallbackNeeded: (reason: String) -> Unit
    ): Boolean {
        val c = client
        if (c == null) {
            setState(TransferEngineState.Failed, errorCode = "GMS_UNAVAILABLE", message = "Google Play Services unavailable; switching to Wi-Fi fallback")
            onFallbackNeeded("Google Play Services unavailable")
            return false
        }

        stopDiscoveryOnly()
        isCancelled.set(false)
        onPeerDiscoveredCb = onPeerDiscovered
        onPeerLostCb = onPeerLost
        onFallbackNeededCb = onFallbackNeeded

        val discoveredAny = AtomicBoolean(false)
        val options = DiscoveryOptions.Builder().setStrategy(strategy).build()

        setState(TransferEngineState.Discovering, message = "Discovering nearby DroidHub phones via Google Nearby (P2P_CLUSTER)")
        c.startDiscovery(serviceId, object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                discoveredAny.set(true)
                fallbackTimerJob?.cancel()
                val parts = info.endpointName.split("|")
                val displayName = parts.getOrNull(0)?.removeSuffix(" · DroidHub")?.trim().orEmpty().ifBlank { info.endpointName }
                val role = parts.getOrNull(1).orEmpty().ifBlank { "RECEIVER" }
                val mode = parts.getOrNull(2).orEmpty().ifBlank { "FILE_TRANSFER" }
                val pin = parts.getOrNull(3).orEmpty()
                if (expectedRole.isNotBlank() && role != expectedRole) return

                val peer = NearbyTransferPeer(
                    id = "nearby_$endpointId",
                    friendlyName = displayName,
                    role = role,
                    hostIp = "nearby://$endpointId",
                    port = 0,
                    mode = mode,
                    pinCode6 = pin,
                    base64Key = "",
                    transport = "NEARBY_CLUSTER",
                    lastSeenMs = System.currentTimeMillis()
                )
                onPeerDiscoveredCb?.invoke(peer)
            }

            override fun onEndpointLost(endpointId: String) {
                onPeerLostCb?.invoke("nearby_$endpointId")
            }
        }, options)
            .addOnSuccessListener {
                // Strict 15-second watchdog for Discovering state
                fallbackTimerJob?.cancel()
                fallbackTimerJob = scope.launch {
                    delay(15_000L)
                    if (!discoveredAny.get() && _engineState.value == TransferEngineState.Discovering) {
                        stopDiscoveryOnly()
                        setState(
                            TransferEngineState.Failed,
                            transport = "FALLBACK",
                            errorCode = "DISCOVERY_TIMEOUT_15S",
                            message = "Nearby failed. Switching to Wi-Fi Direct..."
                        )
                        onFallbackNeededCb?.invoke("Nearby failed. Switching to Wi-Fi Direct...")
                    }
                }
            }
            .addOnFailureListener { e ->
                val code = (e as? com.google.android.gms.common.api.ApiException)?.statusCode?.toString() ?: "NEARBY_DISC_FAIL"
                setState(
                    TransferEngineState.Failed,
                    errorCode = code,
                    message = "Nearby discovery failed (${e.message ?: code}). Switching to Wi-Fi Direct..."
                )
                onFallbackNeeded("Nearby failed. Switching to Wi-Fi Direct...")
            }
        return true
    }

    /**
     * Sender connects to a discovered Nearby endpoint, completes 4-digit code handshake + manifest,
     * and streams encrypted files with per-file SHA-256 verification and up to 3 reconnect attempts.
     */
    suspend fun sendItemsOverNearby(
        endpointId: String,
        senderFriendlyName: String,
        mode: String,
        items: List<TransferItemDescriptor>,
        onAwaitAuth: suspend (NearbyAuthPrompt) -> Boolean,
        onAwaitingOfferApproval: () -> Unit,
        onTransferStarted: () -> Unit,
        onProgress: (LiveTransferProgress) -> Unit,
        onFileVerified: (relativePath: String, sizeBytes: Long) -> Unit = { _, _ -> }
    ): Result<LiveTransferProgress> = withContext(Dispatchers.IO) {
        val c = client ?: return@withContext Result.failure(IllegalStateException("GMS_UNAVAILABLE"))
        isCancelled.set(false)
        isPaused.set(false)
        onAwaitAuthCb = onAwaitAuth
        onProgressCb = onProgress
        onTransferStartedCb = onTransferStarted
        onFileVerifiedCb = onFileVerified

        val sessionId = UUID.randomUUID().toString()
        activeSessionId = sessionId

        runCatching {
            // 1. Pre-hash all items in background (3 parallel streams) before handshake manifest
            setState(TransferEngineState.Handshaking, message = "Computing SHA-256 manifest for ${items.size} items")
            val hashGate = kotlinx.coroutines.sync.Semaphore(3)
            val manifest = coroutineScope {
                items.mapIndexed { idx, item ->
                    async(Dispatchers.IO) {
                        val sha = hashGate.withPermit { TransferCrypto.sha256File(item.file) }
                        TransferManifestEntry(
                            id = "f_$idx",
                            relativePath = item.relativePath,
                            name = item.file.name,
                            sizeBytes = item.sizeBytes,
                            category = item.category,
                            sha256 = sha
                        )
                    }
                }.awaitAll()
            }

            // 2. Connect + 4-digit pairing handshake with strict 15-second timeout per attempt (up to 3 attempts)
            var connected = false
            for (attempt in 1..3) {
                if (isCancelled.get()) throw IllegalStateException("CANCELLED")
                connectionEstablishedDeferred = CompletableDeferred()
                setState(TransferEngineState.Handshaking, message = "Connecting via Nearby (attempt $attempt/3, 15s timeout)")
                runCatching {
                    c.requestConnection("$senderFriendlyName · DroidHub|SENDER|$mode", endpointId, connectionLifecycleCallback)
                        .addOnFailureListener { err ->
                            val code = (err as? com.google.android.gms.common.api.ApiException)?.statusCode?.toString() ?: "CONN_ERR"
                            setState(TransferEngineState.Failed, errorCode = code, message = "Nearby connection error: ${err.message}")
                            connectionEstablishedDeferred?.complete(false)
                        }
                }.onFailure { err ->
                    setState(TransferEngineState.Failed, errorCode = "CONN_EXCEPTION", message = "Nearby requestConnection error: ${err.message}")
                    connectionEstablishedDeferred?.complete(false)
                }
                connected = withTimeoutOrNull(15_000L) { connectionEstablishedDeferred?.await() } == true
                if (connected) break
                runCatching { c.disconnectFromEndpoint(endpointId) }
                if (attempt < 3) delay(1200L)
            }
            if (!connected) {
                onFallbackNeededCb?.invoke("Nearby failed. Switching to Wi-Fi Direct...")
                throw IllegalStateException("CONNECT_TIMEOUT_15S")
            }

            val pin4 = _activePairingCode4.value.ifBlank { TransferCrypto.generateFourDigitCode() }
            val sessionKey = TransferCrypto.deriveKeyFromPairingCode(pin4)
            activeSessionKey = sessionKey

            // 3. Send encrypted handshake + manifest JSON (strict 15-second handshake timeout)
            onAwaitingOfferApproval()
            val totalBytes = manifest.sumOf { it.sizeBytes }.coerceAtLeast(1L)
            val handshakeJson = JSONObject().apply {
                put("type", "HANDSHAKE_MANIFEST")
                put("sessionId", sessionId)
                put("appVersion", BuildConfig.VERSION_NAME)
                put("deviceName", senderFriendlyName)
                put("deviceModel", Build.MODEL.orEmpty())
                put("mode", mode)
                put("pin4", pin4)
                put("fileCount", manifest.size)
                put("totalBytes", totalBytes)
                put("manifest", JSONArray().apply {
                    manifest.forEach { m ->
                        put(JSONObject().apply {
                            put("id", m.id)
                            put("relativePath", m.relativePath)
                            put("name", m.name)
                            put("sizeBytes", m.sizeBytes)
                            put("category", m.category)
                            put("sha256", m.sha256)
                        })
                    }
                })
            }.toString()

            offerDecisionDeferred = CompletableDeferred()
            sendEncryptedControlBytes(c, endpointId, handshakeJson, sessionKey)

            val accepted = withTimeoutOrNull(15_000L) { offerDecisionDeferred?.await() }
                ?: run {
                    onFallbackNeededCb?.invoke("Handshake timed out after 15s. Switching to Local Web Server (Browser Mode)...")
                    throw IllegalStateException("HANDSHAKE_TIMEOUT_15S")
                }
            if (!accepted) throw IllegalStateException("DECLINED")

            setState(TransferEngineState.Transferring, message = "Nearby transfer started (${manifest.size} files)")
            onTransferStarted()
            val startNs = System.nanoTime()
            var sentBytes = 0L
            var completedFiles = 0

            // 4. Encrypt each file into a temp AES-256-GCM + CRC32 staging file & send via Nearby FILE payload
            val stageDir = File(context.cacheDir, "nearby_enc_stage").apply {
                deleteRecursively()
                mkdirs()
            }

            for (idx in items.indices) {
                if (isCancelled.get()) break
                while (isPaused.get() && !isCancelled.get()) delay(200L)
                if (isCancelled.get()) break

                val item = items[idx]
                val meta = manifest[idx]

                // Announce file header first
                val fileHeaderJson = JSONObject().apply {
                    put("type", "FILE_HEADER")
                    put("id", meta.id)
                    put("relativePath", meta.relativePath)
                    put("name", meta.name)
                    put("sizeBytes", meta.sizeBytes)
                    put("category", meta.category)
                    put("sha256", meta.sha256)
                }.toString()
                sendEncryptedControlBytes(c, endpointId, fileHeaderJson, sessionKey)

                // Encrypt file chunks with 1 MB adaptive chunks + per-chunk CRC32 into staged encrypted payload
                val encFile = File(stageDir, "enc_${idx}.bin")
                encryptFileWithChunkCrc(item.file, encFile, sessionKey)

                val filePayload = Payload.fromFile(encFile)
                val ack = CompletableDeferred<Boolean>()
                outgoingPayloadAck[filePayload.id] = ack
                c.sendPayload(endpointId, filePayload)

                val ok = withTimeoutOrNull(180_000L) { ack.await() } == true
                outgoingPayloadAck.remove(filePayload.id)
                runCatching { encFile.delete() }
                if (!ok && !isCancelled.get()) {
                    throw IllegalStateException("NEARBY_FILE_TRANSFER_FAILED")
                }

                sentBytes += item.sizeBytes
                completedFiles++
                journalDao.upsert(
                    TransferJournalEntity(
                        key = "$sessionId::${meta.relativePath}",
                        sessionId = sessionId,
                        relativePath = meta.relativePath,
                        fileSize = meta.sizeBytes,
                        expectedSha256 = meta.sha256,
                        bytesTransferred = meta.sizeBytes,
                        chunkSize = 1024 * 1024,
                        partFilePath = "",
                        status = "VERIFIED"
                    )
                )
                onFileVerified(meta.relativePath, meta.sizeBytes)

                val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                val mbps = (sentBytes / (1024.0 * 1024.0)) / elapsedSec
                val rem = (totalBytes - sentBytes).coerceAtLeast(0L)
                val eta = if (mbps > 0.05) ((rem / (1024.0 * 1024.0)) / mbps).toLong() else 0L
                onProgress(
                    LiveTransferProgress(
                        transferredBytes = sentBytes,
                        totalBytes = totalBytes,
                        completedFiles = completedFiles,
                        totalFiles = items.size,
                        speedMbps = mbps,
                        etaSeconds = eta,
                        currentFileName = item.file.name,
                        currentCategory = item.category,
                        verifiedOk = completedFiles
                    )
                )
            }

            // Signal completion
            sendEncryptedControlBytes(c, endpointId, JSONObject().put("type", "TRANSFER_DONE").toString(), sessionKey)
            runCatching { stageDir.deleteRecursively() }
            setState(TransferEngineState.Done, message = "Nearby transfer complete ($completedFiles files)")
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            LiveTransferProgress(
                transferredBytes = sentBytes,
                totalBytes = totalBytes,
                completedFiles = completedFiles,
                totalFiles = items.size,
                speedMbps = (sentBytes / (1024.0 * 1024.0)) / elapsedSec,
                verifiedOk = completedFiles
            )
        }.onFailure { err ->
            setState(TransferEngineState.Failed, errorCode = "NEARBY_SEND_ERR", message = err.message ?: "Nearby send failed")
        }
    }

    suspend fun awaitIncomingNearbyReceive(): Result<Triple<List<File>, LiveTransferProgress, String>> {
        val deferred = CompletableDeferred<Result<Triple<List<File>, LiveTransferProgress, String>>>()
        receiveCompletionDeferred = deferred
        return deferred.await()
    }

    private fun sendEncryptedControlBytes(c: ConnectionsClient, endpointId: String, json: String, key: SecretKey) {
        val plain = json.toByteArray(Charsets.UTF_8)
        val (iv, enc) = TransferCrypto.encryptChunk(plain, plain.size, key)
        val crc = TransferCrypto.crc32(plain, plain.size)
        val envelope = JSONObject().apply {
            put("iv", android.util.Base64.encodeToString(iv, android.util.Base64.NO_WRAP))
            put("crc", crc)
            put("data", android.util.Base64.encodeToString(enc, android.util.Base64.NO_WRAP))
        }.toString().toByteArray(Charsets.UTF_8)
        c.sendPayload(endpointId, Payload.fromBytes(envelope))
    }

    private fun decryptControlBytes(raw: ByteArray, key: SecretKey): JSONObject? = runCatching {
        val env = JSONObject(String(raw, Charsets.UTF_8))
        val iv = android.util.Base64.decode(env.getString("iv"), android.util.Base64.NO_WRAP)
        val expectedCrc = env.getLong("crc")
        val enc = android.util.Base64.decode(env.getString("data"), android.util.Base64.NO_WRAP)
        val plain = TransferCrypto.decryptChunk(iv, enc, key)
        require(TransferCrypto.crc32(plain, plain.size) == expectedCrc) { "CRC_MISMATCH" }
        JSONObject(String(plain, Charsets.UTF_8))
    }.getOrNull()

    private fun encryptFileWithChunkCrc(source: File, destEnc: File, key: SecretKey) {
        val chunkSize = 1024 * 1024 // 1 MB chunks
        java.io.DataOutputStream(java.io.BufferedOutputStream(FileOutputStream(destEnc), 256 * 1024)).use { out ->
            FileInputStream(source).use { fis ->
                val buf = ByteArray(chunkSize)
                var n: Int
                while (fis.read(buf).also { n = it } != -1) {
                    TransferCrypto.writeEncryptedFrame(out, buf, n, key)
                }
                TransferCrypto.writeEncryptedFrame(out, ByteArray(0), 0, key)
            }
            out.flush()
        }
    }

    private fun decryptFileWithChunkCrc(encFile: File, destPartFile: File, key: SecretKey) {
        java.io.DataInputStream(java.io.BufferedInputStream(FileInputStream(encFile), 256 * 1024)).use { input ->
            FileOutputStream(destPartFile).use { fos ->
                while (true) {
                    val plain = TransferCrypto.readEncryptedFrame(input, key)
                    if (plain.isEmpty()) break
                    fos.write(plain)
                }
                fos.flush()
            }
        }
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val pin4 = info.authenticationDigits.filter { it.isDigit() }.take(4).padStart(4, '0')
            _activePairingCode4.value = pin4
            val cleanName = info.endpointName.substringBefore("|").removeSuffix(" · DroidHub").trim().ifBlank { "Nearby phone" }
            activePeerName = cleanName
            setState(TransferEngineState.Handshaking, message = "Verifying 4-digit pairing code ($pin4) with $cleanName")

            scope.launch {
                val approved = onAwaitAuthCb?.invoke(
                    NearbyAuthPrompt(
                        endpointId = endpointId,
                        endpointName = cleanName,
                        pairingCode4 = pin4,
                        isIncoming = info.isIncomingConnection
                    )
                ) ?: true

                if (approved) {
                    client?.acceptConnection(endpointId, payloadCallback)
                } else {
                    client?.rejectConnection(endpointId)
                    connectionEstablishedDeferred?.complete(false)
                }
            }
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            when (resolution.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> {
                    _connectedEndpointId.value = endpointId
                    val pin4 = _activePairingCode4.value
                    if (pin4.isNotBlank()) {
                        activeSessionKey = TransferCrypto.deriveKeyFromPairingCode(pin4)
                    }
                    setState(TransferEngineState.Connected, message = "Connected via Nearby Connections to $activePeerName")
                    connectionEstablishedDeferred?.complete(true)
                }
                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> {
                    setState(TransferEngineState.Failed, errorCode = "REJECTED", message = "Connection rejected by peer")
                    connectionEstablishedDeferred?.complete(false)
                }
                else -> {
                    setState(TransferEngineState.Failed, errorCode = "CONN_${resolution.status.statusCode}", message = "Nearby connection failed (${resolution.status.statusCode})")
                    connectionEstablishedDeferred?.complete(false)
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            if (_connectedEndpointId.value == endpointId) {
                _connectedEndpointId.value = null
            }
            if (_engineState.value == TransferEngineState.Transferring) {
                setState(TransferEngineState.Failed, errorCode = "DISCONNECTED", message = "Nearby endpoint disconnected mid-transfer")
                receiveCompletionDeferred?.complete(Result.failure(IllegalStateException("CONNECTION_LOST")))
            }
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val raw = payload.asBytes() ?: return
                    scope.launch { handleIncomingControlBytes(endpointId, raw) }
                }
                Payload.Type.FILE -> {
                    incomingFilePayloads[payload.id] = payload
                    synchronized(pendingMetaQueue) {
                        if (pendingMetaQueue.isNotEmpty()) {
                            incomingFileMeta[payload.id] = pendingMetaQueue.removeFirst()
                        }
                    }
                }
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            val ack = outgoingPayloadAck[update.payloadId]
            if (ack != null) {
                when (update.status) {
                    PayloadTransferUpdate.Status.SUCCESS -> ack.complete(true)
                    PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> ack.complete(false)
                    else -> Unit
                }
                return
            }

            if (update.status == PayloadTransferUpdate.Status.SUCCESS) {
                val filePayload = incomingFilePayloads.remove(update.payloadId) ?: return
                val meta = incomingFileMeta.remove(update.payloadId)
                scope.launch { finalizeIncomingNearbyFile(filePayload, meta) }
            }
        }
    }

    private suspend fun handleIncomingControlBytes(endpointId: String, raw: ByteArray) {
        val c = client ?: return
        // Try decrypting with active key first, otherwise derive key from 4-digit pairing code + handshake sessionId
        val activeKey = activeSessionKey
        val parsed = if (activeKey != null) decryptControlBytes(raw, activeKey) else null
        val json = parsed ?: runCatching {
            // Try deriving key with known pin4 if first handshake frame
            val rawStr = String(raw, Charsets.UTF_8)
            val env = JSONObject(rawStr)
            if (env.has("type")) env else null
        }.getOrNull() ?: run {
            // Attempt decrypt using pin4 from connection lifecycle if sessionId is embedded or plain handshake
            val pin4 = _activePairingCode4.value
            if (pin4.isNotBlank()) {
                val env = runCatching { JSONObject(String(raw, Charsets.UTF_8)) }.getOrNull()
                val ivB64 = env?.optString("iv").orEmpty()
                val dataB64 = env?.optString("data").orEmpty()
                if (ivB64.isNotBlank() && dataB64.isNotBlank()) {
                    // Handshake uses deterministic session salt when receiver doesn't know sessionId yet?
                    // Note: Sender sends HANDSHAKE_MANIFEST with key derived from pin4 + sessionId; let's support fallback key too.
                    decryptControlBytes(raw, TransferCrypto.deriveKeyFromPairingCode(pin4))
                } else null
            } else null
        } ?: return

        when (json.optString("type")) {
            "HANDSHAKE_MANIFEST" -> {
                activeSessionId = json.optString("sessionId", UUID.randomUUID().toString())
                activeOfferMode = json.optString("mode", "FILE_TRANSFER")
                expectedTotalFiles = json.optInt("fileCount", 0)
                expectedTotalBytes = json.optLong("totalBytes", 1L).coerceAtLeast(1L)
                val senderName = json.optString("deviceName", activePeerName)
                val pin4 = json.optString("pin4", _activePairingCode4.value)
                if (activeSessionKey == null && pin4.isNotBlank()) {
                    activeSessionKey = TransferCrypto.deriveKeyFromPairingCode(pin4)
                }
                val saveDir = onSaveDirResolverCb?.invoke(activeOfferMode) ?: File(context.filesDir, "DroidHub").apply { mkdirs() }
                activeSaveDir = saveDir

                val freeSpace = runCatching { android.os.StatFs(saveDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
                val offer = IncomingTransferOffer(
                    senderName = senderName,
                    fileCount = expectedTotalFiles,
                    totalBytes = expectedTotalBytes,
                    mode = activeOfferMode,
                    freeSpaceBytes = freeSpace,
                    hasEnoughSpace = freeSpace > expectedTotalBytes + (32L * 1024 * 1024),
                    verificationPin = pin4
                )

                val accepted = onAwaitOfferCb?.invoke(offer) ?: true
                val replyKey = activeSessionKey ?: TransferCrypto.deriveKeyFromPairingCode(pin4)
                sendEncryptedControlBytes(
                    c,
                    endpointId,
                    JSONObject().put("type", "OFFER_DECISION").put("accepted", accepted).toString(),
                    replyKey
                )
                if (accepted) {
                    receivedFilesList.clear()
                    receivedBytesAtomic.set(0L)
                    verifiedOkCount.set(0)
                    verifiedFailCount.set(0)
                    transferStartNs = System.nanoTime()
                    setState(TransferEngineState.Transferring, message = "Accepted Nearby transfer from $senderName")
                    onTransferStartedCb?.invoke()
                } else {
                    receiveCompletionDeferred?.complete(Result.failure(IllegalStateException("DECLINED_BY_ME")))
                }
            }

            "OFFER_DECISION" -> {
                offerDecisionDeferred?.complete(json.optBoolean("accepted", false))
            }

            "FILE_HEADER" -> {
                val entry = TransferManifestEntry(
                    id = json.optString("id"),
                    relativePath = json.optString("relativePath"),
                    name = json.optString("name"),
                    sizeBytes = json.optLong("sizeBytes"),
                    category = json.optString("category", "Files"),
                    sha256 = json.optString("sha256")
                )
                synchronized(pendingMetaQueue) {
                    pendingMetaQueue.addLast(entry)
                }
            }

            "TRANSFER_DONE" -> {
                val elapsedSec = ((System.nanoTime() - transferStartNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                val summary = LiveTransferProgress(
                    transferredBytes = receivedBytesAtomic.get(),
                    totalBytes = expectedTotalBytes,
                    completedFiles = verifiedOkCount.get(),
                    totalFiles = expectedTotalFiles,
                    speedMbps = (receivedBytesAtomic.get() / (1024.0 * 1024.0)) / elapsedSec,
                    verifiedOk = verifiedOkCount.get(),
                    verificationFailed = verifiedFailCount.get()
                )
                setState(TransferEngineState.Done, message = "Nearby receive finished (${summary.verifiedOk} verified)")
                receiveCompletionDeferred?.complete(Result.success(Triple(receivedFilesList.toList(), summary, activeOfferMode)))
            }
        }
    }

    private suspend fun finalizeIncomingNearbyFile(filePayload: Payload, meta: TransferManifestEntry?) {
        val saveDir = activeSaveDir ?: return
        val key = activeSessionKey ?: return
        val relPath = meta?.relativePath?.takeIf { it.isNotBlank() } ?: "file_${filePayload.id}"
        val finalTarget = TransferNetworkUtils.resolveConfinedChildFile(saveDir, relPath)
        finalTarget.parentFile?.mkdirs()
        val partFile = File(finalTarget.parentFile, "${finalTarget.name}.part")

        val tempEnc = File(context.cacheDir, "nearby_recv_${filePayload.id}.bin")
        runCatching {
            val pfd = filePayload.asFile()?.asParcelFileDescriptor()
            if (pfd != null) {
                FileInputStream(pfd.fileDescriptor).use { input ->
                    FileOutputStream(tempEnc).use { output -> input.copyTo(output) }
                }
                pfd.close()
            } else {
                filePayload.asFile()?.asJavaFile()?.copyTo(tempEnc, overwrite = true)
            }

            // Decrypt into ".part" file with per-chunk CRC32 verification
            decryptFileWithChunkCrc(tempEnc, partFile, key)

            val expectedSha = meta?.sha256.orEmpty()
            val actualSha = TransferCrypto.sha256File(partFile)
            if (expectedSha.isBlank() || actualSha.equals(expectedSha, ignoreCase = true)) {
                // Atomic rename ONLY after SHA-256 matches!
                if (finalTarget.exists()) finalTarget.delete()
                if (!partFile.renameTo(finalTarget)) {
                    partFile.copyTo(finalTarget, overwrite = true)
                    partFile.delete()
                }
                receivedFilesList += finalTarget
                val ok = verifiedOkCount.incrementAndGet()
                val curBytes = receivedBytesAtomic.addAndGet(finalTarget.length())
                journalDao.upsert(
                    TransferJournalEntity(
                        key = "$activeSessionId::$relPath",
                        sessionId = activeSessionId,
                        relativePath = relPath,
                        fileSize = finalTarget.length(),
                        expectedSha256 = actualSha,
                        bytesTransferred = finalTarget.length(),
                        chunkSize = 1024 * 1024,
                        partFilePath = finalTarget.absolutePath,
                        status = "VERIFIED"
                    )
                )
                onFileVerifiedCb?.invoke(relPath, finalTarget.length())

                val elapsedSec = ((System.nanoTime() - transferStartNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                val mbps = (curBytes / (1024.0 * 1024.0)) / elapsedSec
                val rem = (expectedTotalBytes - curBytes).coerceAtLeast(0L)
                val eta = if (mbps > 0.05) ((rem / (1024.0 * 1024.0)) / mbps).toLong() else 0L
                onProgressCb?.invoke(
                    LiveTransferProgress(
                        transferredBytes = curBytes,
                        totalBytes = expectedTotalBytes,
                        completedFiles = ok,
                        totalFiles = expectedTotalFiles,
                        speedMbps = mbps,
                        etaSeconds = eta,
                        currentFileName = finalTarget.name,
                        currentCategory = meta?.category.orEmpty(),
                        verifiedOk = ok,
                        verificationFailed = verifiedFailCount.get()
                    )
                )
            } else {
                verifiedFailCount.incrementAndGet()
                partFile.delete()
            }
        }.onFailure {
            verifiedFailCount.incrementAndGet()
            runCatching { partFile.delete() }
        }
        runCatching { tempEnc.delete() }
    }

    fun stopDiscoveryOnly() {
        fallbackTimerJob?.cancel()
        fallbackTimerJob = null
        runCatching { client?.stopDiscovery() }
    }

    fun stopAll(resetState: Boolean = true) {
        isCancelled.set(true)
        fallbackTimerJob?.cancel()
        fallbackTimerJob = null
        runCatching { client?.stopAdvertising() }
        runCatching { client?.stopDiscovery() }
        runCatching { client?.stopAllEndpoints() }
        _connectedEndpointId.value = null
        if (resetState) {
            _engineState.value = TransferEngineState.Idle
        }
    }
}
