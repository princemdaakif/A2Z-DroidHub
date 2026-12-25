package com.example.feature.transfer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.SecretKey

/**
 * Pure-JVM AES-256-GCM streaming engine for A2Z DroidHub Transfer & Phone Clone.
 *
 * Key properties:
 * - Protocol v2 negotiates inline SHA-256 (zero double disk reads on sender & receiver)
 *   and authenticated multi-lane parallel file transfers (up to 3 concurrent TCP streams).
 * - Full backward compatibility with v1 peers that reply with plain "ACCEPT"/"DECLINE".
 * - Uses pure-Kotlin RFC-8259 JSON encoding/decoding (no Android stub dependency,
 *   100% interoperable with org.json.JSONObject on older peers).
 * - Cancel-mid-file and truncation safety: incomplete or SHA-mismatched files are never
 *   committed to the completed ledger or renamed out of ".part".
 * - Reuses one Cipher instance per stream thread and throttles progress callbacks (~80 ms)
 *   to eliminate GC spikes and excessive Compose recompositions.
 */
object TransferStreamEngine {
    const val PROTO_V2 = 2
    const val DEFAULT_CHUNK_SIZE = 1024 * 1024 // 1 MB
    const val MIN_CHUNK_SIZE = 256 * 1024      // 256 KB
    const val MAX_CHUNK_SIZE = 2 * 1024 * 1024 // 2 MB
    const val DEFAULT_PARALLEL_STREAMS = 3
    private const val PROGRESS_THROTTLE_MS = 80L

    private data class IndexedItem(val index: Int, val item: TransferItemDescriptor)

    suspend fun runSenderStream(
        socket: Socket,
        key: SecretKey,
        senderFriendlyName: String,
        deviceModel: String,
        appVersion: String,
        freeSpaceBytes: Long,
        mode: String,
        verificationPin: String,
        items: List<TransferItemDescriptor>,
        maxParallelStreams: Int = DEFAULT_PARALLEL_STREAMS,
        isPaused: AtomicBoolean,
        isCancelled: AtomicBoolean,
        completedLedger: ConcurrentHashMap<String, String>,
        workerSocketFactory: () -> Socket = { Socket() },
        onAwaitingApproval: () -> Unit = {},
        onTransferStarted: () -> Unit = {},
        onProgress: (LiveTransferProgress) -> Unit = {},
        onFileVerified: (relativePath: String, sizeBytes: Long, sha256: String) -> Unit = { _, _, _ -> }
    ): LiveTransferProgress = coroutineScope {
        val pending = items.filter { item ->
            val ledgerKey = "${item.relativePath}:${item.sizeBytes}"
            !completedLedger.containsKey(ledgerKey) && item.file.exists() && item.file.canRead()
        }
        val totalBytes = pending.sumOf { it.sizeBytes }.coerceAtLeast(1L)
        val sentBytes = AtomicLong(0L)
        val completedCount = AtomicInteger(0)
        val lastEmitMs = AtomicLong(0L)
        val doneFileNames = Collections.synchronizedList(mutableListOf<String>())
        val doneCategories = ConcurrentHashMap.newKeySet<String>()
        val remainingByCategory = ConcurrentHashMap<String, AtomicInteger>()
        pending.groupingBy { it.category }.eachCount().forEach { (cat, cnt) ->
            remainingByCategory[cat] = AtomicInteger(cnt)
        }
        val allFileNames = pending.map { it.file.name }
        val activeLaneCount = AtomicInteger(1)

        val remoteHost = socket.inetAddress?.hostAddress.orEmpty()

        socket.use { sock ->
            sock.tcpNoDelay = true
            sock.sendBufferSize = DEFAULT_CHUNK_SIZE
            sock.receiveBufferSize = DEFAULT_CHUNK_SIZE

            onAwaitingApproval()

            val ctrlCipher = TransferCrypto.newGcmCipher()
            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), DEFAULT_CHUNK_SIZE))
            val input = DataInputStream(BufferedInputStream(sock.getInputStream(), 16 * 1024))

            val offerJson = FlatJsonCodec.encode(
                linkedMapOf(
                    "proto" to PROTO_V2,
                    "streamSha" to true,
                    "parallel" to (pending.size > 1 && maxParallelStreams > 1),
                    "maxLanes" to maxParallelStreams.coerceIn(1, DEFAULT_PARALLEL_STREAMS),
                    "appVersion" to appVersion,
                    "senderName" to senderFriendlyName,
                    "deviceModel" to deviceModel,
                    "freeSpaceBytes" to freeSpaceBytes,
                    "fileCount" to pending.size,
                    "totalBytes" to totalBytes,
                    "mode" to mode,
                    "pin" to verificationPin
                )
            )
            val offerBytes = offerJson.toByteArray(Charsets.UTF_8)
            TransferCrypto.writeEncryptedFrameWithCipher(out, offerBytes, offerBytes.size, key, ctrlCipher)
            out.flush()

            // Receiver replies either JSON (v2) or plain "ACCEPT"/"DECLINE" (v1 fallback)
            val replyRaw = String(TransferCrypto.readEncryptedFrameWithCipher(input, key, ctrlCipher), Charsets.UTF_8).trim()
            val useV2: Boolean
            val workerPort: Int
            val laneToken: String
            if (replyRaw.startsWith("{")) {
                val replyObj = FlatJsonCodec.decode(replyRaw)
                if (replyObj["decision"] != "ACCEPT") {
                    throw IllegalStateException("DECLINED")
                }
                useV2 = (replyObj["proto"]?.toIntOrNull() ?: 1) >= PROTO_V2
                workerPort = replyObj["workerPort"]?.toIntOrNull() ?: 0
                laneToken = replyObj["laneToken"].orEmpty()
            } else {
                if (replyRaw != "ACCEPT") {
                    throw IllegalStateException("DECLINED")
                }
                useV2 = false
                workerPort = 0
                laneToken = ""
            }

            onTransferStarted()
            val startNs = System.nanoTime()

            fun emitProgress(
                currentFileName: String,
                currentCategory: String,
                isVerifying: Boolean = false,
                force: Boolean = false,
                queuedHint: List<String> = emptyList()
            ) {
                val nowMs = System.currentTimeMillis()
                if (!force) {
                    val prev = lastEmitMs.get()
                    if (nowMs - prev < PROGRESS_THROTTLE_MS) return
                    if (!lastEmitMs.compareAndSet(prev, nowMs)) return
                } else {
                    lastEmitMs.set(nowMs)
                }
                val curSent = sentBytes.get()
                val done = completedCount.get()
                val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                val mbps = (curSent / (1024.0 * 1024.0)) / elapsedSec
                val remBytes = (totalBytes - curSent).coerceAtLeast(0L)
                val eta = if (mbps > 0.05) ((remBytes / (1024.0 * 1024.0)) / mbps).toLong() else 0L
                val doneSnap = synchronized(doneFileNames) { doneFileNames.takeLast(16) }
                onProgress(
                    LiveTransferProgress(
                        transferredBytes = curSent,
                        totalBytes = totalBytes,
                        completedFiles = done,
                        totalFiles = pending.size,
                        speedMbps = mbps,
                        etaSeconds = eta,
                        currentFileName = currentFileName,
                        currentCategory = currentCategory,
                        verifiedOk = done,
                        isVerifying = isVerifying,
                        activeLanes = activeLaneCount.get(),
                        completedFileNames = doneSnap,
                        queuedFileNames = queuedHint,
                        completedCategories = doneCategories.toSet()
                    )
                )
            }

            if (!useV2) {
                // Legacy v1 single-socket path (header contains SHA-256)
                out.writeInt(pending.size)
                out.writeLong(totalBytes)
                out.flush()

                var adaptiveChunkSize = DEFAULT_CHUNK_SIZE
                var buf = ByteArray(adaptiveChunkSize)
                for ((itemIndex, item) in pending.withIndex()) {
                    if (isCancelled.get()) break
                    while (isPaused.get() && !isCancelled.get()) delay(200L)
                    if (isCancelled.get()) break

                    val sha = TransferCrypto.sha256File(item.file)
                    val headerBytes = "${item.relativePath}\n${item.category}\n${item.sizeBytes}\n$sha"
                        .toByteArray(Charsets.UTF_8)
                    TransferCrypto.writeEncryptedFrameWithCipher(out, headerBytes, headerBytes.size, key, ctrlCipher)
                    emitProgress(item.file.name, item.category, force = true, queuedHint = allFileNames.drop(itemIndex + 1).take(12))

                    var completedCleanly = true
                    FileInputStream(item.file).use { fis ->
                        var read: Int
                        while (fis.read(buf, 0, adaptiveChunkSize).also { read = it } != -1) {
                            if (isCancelled.get()) {
                                completedCleanly = false
                                break
                            }
                            while (isPaused.get() && !isCancelled.get()) delay(200L)
                            if (isCancelled.get()) {
                                completedCleanly = false
                                break
                            }
                            val chunkStartNs = System.nanoTime()
                            TransferCrypto.writeEncryptedFrameWithCipher(out, buf, read, key, ctrlCipher)
                            val chunkElapsedMs = ((System.nanoTime() - chunkStartNs) / 1_000_000L).coerceAtLeast(1L)
                            adaptiveChunkSize = nextAdaptiveChunkSize(adaptiveChunkSize, chunkElapsedMs)
                            if (buf.size < adaptiveChunkSize) buf = ByteArray(adaptiveChunkSize)
                            sentBytes.addAndGet(read.toLong())
                            emitProgress(item.file.name, item.category, queuedHint = allFileNames.drop(itemIndex + 1).take(12))
                        }
                    }
                    if (!completedCleanly || isCancelled.get()) break

                    TransferCrypto.writeEncryptedFrameWithCipher(out, ByteArray(0), 0, key, ctrlCipher)
                    out.flush()
                    completedLedger["${item.relativePath}:${item.sizeBytes}"] = sha
                    completedCount.incrementAndGet()
                    synchronized(doneFileNames) { doneFileNames += item.file.name }
                    val remCat = remainingByCategory[item.category]?.decrementAndGet() ?: 0
                    if (remCat <= 0) doneCategories += item.category
                    emitProgress(
                        currentFileName = item.file.name,
                        currentCategory = item.category,
                        isVerifying = completedCount.get() >= pending.size,
                        force = true,
                        queuedHint = allFileNames.drop(itemIndex + 1).take(12)
                    )
                    onFileVerified(item.relativePath, item.sizeBytes, sha)
                }
                runCatching { out.flush() }
            } else {
                // Protocol v2: inline SHA-256 + optional authenticated parallel worker lanes
                val targetLanes = if (workerPort > 0 && laneToken.isNotBlank() && pending.size > 1 && maxParallelStreams > 1 && remoteHost.isNotBlank()) {
                    minOf(maxParallelStreams.coerceIn(1, DEFAULT_PARALLEL_STREAMS), pending.size)
                } else {
                    1
                }
                out.writeInt(pending.size)
                out.writeLong(totalBytes)
                out.writeInt(targetLanes)
                out.flush()

                val queue = ConcurrentLinkedQueue<IndexedItem>()
                pending.forEachIndexed { idx, item -> queue.offer(IndexedItem(idx, item)) }

                suspend fun sendOnLane(laneOut: DataOutputStream, laneCipher: javax.crypto.Cipher) {
                    var adaptiveChunkSize = DEFAULT_CHUNK_SIZE
                    var buf = ByteArray(adaptiveChunkSize)
                    while (!isCancelled.get()) {
                        while (isPaused.get() && !isCancelled.get()) delay(200L)
                        if (isCancelled.get()) break
                        val next = queue.poll() ?: break
                        val item = next.item
                        val fileLength = item.file.length()

                        val headerBytes = FlatJsonCodec.encode(
                            linkedMapOf(
                                "type" to "FILE",
                                "idx" to next.index,
                                "rel" to item.relativePath,
                                "cat" to item.category,
                                "size" to fileLength
                            )
                        ).toByteArray(Charsets.UTF_8)
                        TransferCrypto.writeEncryptedFrameWithCipher(laneOut, headerBytes, headerBytes.size, key, laneCipher)
                        emitProgress(
                            currentFileName = item.file.name,
                            currentCategory = item.category,
                            force = true,
                            queuedHint = allFileNames.drop(next.index + 1).take(12)
                        )

                        val md = MessageDigest.getInstance("SHA-256")
                        var bytesSentForFile = 0L
                        var completedCleanly = true
                        FileInputStream(item.file).use { fis ->
                            var read: Int
                            while (fis.read(buf, 0, adaptiveChunkSize).also { read = it } != -1) {
                                if (isCancelled.get()) {
                                    completedCleanly = false
                                    break
                                }
                                while (isPaused.get() && !isCancelled.get()) delay(200L)
                                if (isCancelled.get()) {
                                    completedCleanly = false
                                    break
                                }
                                md.update(buf, 0, read)
                                val chunkStartNs = System.nanoTime()
                                TransferCrypto.writeEncryptedFrameWithCipher(laneOut, buf, read, key, laneCipher)
                                val chunkElapsedMs = ((System.nanoTime() - chunkStartNs) / 1_000_000L).coerceAtLeast(1L)
                                adaptiveChunkSize = nextAdaptiveChunkSize(adaptiveChunkSize, chunkElapsedMs)
                                if (buf.size < adaptiveChunkSize) buf = ByteArray(adaptiveChunkSize)
                                bytesSentForFile += read.toLong()
                                sentBytes.addAndGet(read.toLong())
                                emitProgress(
                                    currentFileName = item.file.name,
                                    currentCategory = item.category,
                                    force = (bytesSentForFile == read.toLong() && bytesSentForFile < fileLength),
                                    queuedHint = allFileNames.drop(next.index + 1).take(12)
                                )
                            }
                        }

                        // Empty EOF frame terminates file payload stream
                        runCatching {
                            TransferCrypto.writeEncryptedFrameWithCipher(laneOut, ByteArray(0), 0, key, laneCipher)
                        }

                        if (completedCleanly && !isCancelled.get() && bytesSentForFile == fileLength) {
                            val sha = TransferCrypto.sha256Hex(md)
                            val trailerBytes = FlatJsonCodec.encode(
                                linkedMapOf(
                                    "status" to "OK",
                                    "sha" to sha,
                                    "size" to bytesSentForFile
                                )
                            ).toByteArray(Charsets.UTF_8)
                            TransferCrypto.writeEncryptedFrameWithCipher(laneOut, trailerBytes, trailerBytes.size, key, laneCipher)
                            laneOut.flush()

                            completedLedger["${item.relativePath}:${item.sizeBytes}"] = sha
                            completedCount.incrementAndGet()
                            synchronized(doneFileNames) { doneFileNames += item.file.name }
                            val remCat = remainingByCategory[item.category]?.decrementAndGet() ?: 0
                            if (remCat <= 0) doneCategories += item.category
                            emitProgress(
                                currentFileName = item.file.name,
                                currentCategory = item.category,
                                isVerifying = completedCount.get() >= pending.size,
                                force = true,
                                queuedHint = allFileNames.drop(next.index + 1).take(12)
                            )
                            onFileVerified(item.relativePath, item.sizeBytes, sha)
                        } else {
                            val abortBytes = FlatJsonCodec.encode(
                                linkedMapOf("status" to "ABORT")
                            ).toByteArray(Charsets.UTF_8)
                            runCatching {
                                TransferCrypto.writeEncryptedFrameWithCipher(laneOut, abortBytes, abortBytes.size, key, laneCipher)
                                laneOut.flush()
                            }
                            break
                        }
                    }

                    if (!isCancelled.get()) {
                        val doneBytes = FlatJsonCodec.encode(
                            linkedMapOf("type" to "LANE_DONE")
                        ).toByteArray(Charsets.UTF_8)
                        runCatching {
                            TransferCrypto.writeEncryptedFrameWithCipher(laneOut, doneBytes, doneBytes.size, key, laneCipher)
                            laneOut.flush()
                        }
                    }
                }

                // Open extra parallel worker sockets before draining queue
                val extraSockets = mutableListOf<Socket>()
                if (targetLanes > 1) {
                    for (laneIdx in 1 until targetLanes) {
                        val opened = runCatching {
                            val ws = workerSocketFactory()
                            ws.tcpNoDelay = true
                            ws.connect(InetSocketAddress(remoteHost, workerPort), 4_000)
                            ws.soTimeout = 90_000
                            ws.sendBufferSize = DEFAULT_CHUNK_SIZE
                            ws.receiveBufferSize = DEFAULT_CHUNK_SIZE
                            ws
                        }.getOrNull()
                        if (opened != null) {
                            extraSockets += opened
                        }
                    }
                }
                activeLaneCount.set(1 + extraSockets.size)

                val jobs = mutableListOf(
                    async(Dispatchers.IO) { sendOnLane(out, ctrlCipher) }
                )
                extraSockets.forEach { ws ->
                    jobs += async(Dispatchers.IO) {
                        ws.use { wSock ->
                            val wCipher = TransferCrypto.newGcmCipher()
                            val wOut = DataOutputStream(BufferedOutputStream(wSock.getOutputStream(), DEFAULT_CHUNK_SIZE))
                            val tokenBytes = FlatJsonCodec.encode(
                                linkedMapOf("laneToken" to laneToken)
                            ).toByteArray(Charsets.UTF_8)
                            TransferCrypto.writeEncryptedFrameWithCipher(wOut, tokenBytes, tokenBytes.size, key, wCipher)
                            wOut.flush()
                            sendOnLane(wOut, wCipher)
                        }
                    }
                }
                jobs.awaitAll()
            }

            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            val finalDone = completedCount.get()
            val doneSnap = synchronized(doneFileNames) { doneFileNames.takeLast(16) }
            LiveTransferProgress(
                transferredBytes = sentBytes.get(),
                totalBytes = totalBytes,
                completedFiles = finalDone,
                totalFiles = pending.size,
                speedMbps = (sentBytes.get() / (1024.0 * 1024.0)) / elapsedSec,
                verifiedOk = finalDone,
                isVerifying = false,
                activeLanes = activeLaneCount.get(),
                completedFileNames = doneSnap,
                queuedFileNames = emptyList(),
                completedCategories = doneCategories.toSet()
            )
        }
    }

    suspend fun runReceiverStream(
        socket: Socket,
        key: SecretKey,
        defaultMode: String,
        saveDirResolver: (offerMode: String) -> File,
        saveFileResolver: (saveDir: File, relPath: String, category: String, mode: String) -> File,
        availableSpaceProvider: (File) -> Long,
        maxParallelStreams: Int = DEFAULT_PARALLEL_STREAMS,
        isPaused: AtomicBoolean,
        isCancelled: AtomicBoolean,
        completedLedger: ConcurrentHashMap<String, String>,
        onAwaitApproval: suspend (IncomingTransferOffer) -> Boolean,
        onTransferStarted: () -> Unit = {},
        onProgress: (LiveTransferProgress) -> Unit = {},
        onFileVerified: (relativePath: String, sizeBytes: Long, sha256: String) -> Unit = { _, _, _ -> }
    ): Triple<List<File>, LiveTransferProgress, String> = coroutineScope {
        val receivedFiles = Collections.synchronizedList(mutableListOf<File>())
        val recvBytes = AtomicLong(0L)
        val verifiedOk = AtomicInteger(0)
        val verifiedFail = AtomicInteger(0)
        val lastEmitMs = AtomicLong(0L)
        val doneFileNames = Collections.synchronizedList(mutableListOf<String>())
        val seenCategories = ConcurrentHashMap.newKeySet<String>()
        val activeLaneCount = AtomicInteger(1)

        socket.use { sock ->
            sock.tcpNoDelay = true
            sock.receiveBufferSize = DEFAULT_CHUNK_SIZE
            sock.sendBufferSize = DEFAULT_CHUNK_SIZE

            val ctrlCipher = TransferCrypto.newGcmCipher()
            val input = DataInputStream(BufferedInputStream(sock.getInputStream(), DEFAULT_CHUNK_SIZE))
            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), 16 * 1024))

            val offerRaw = String(TransferCrypto.readEncryptedFrameWithCipher(input, key, ctrlCipher), Charsets.UTF_8)
            val offerObj = FlatJsonCodec.decode(offerRaw)
            val senderSupportsV2 = (offerObj["proto"]?.toIntOrNull() ?: 1) >= PROTO_V2 &&
                offerObj["streamSha"] == "true"
            val senderWantsParallel = senderSupportsV2 &&
                offerObj["parallel"] == "true" &&
                maxParallelStreams > 1
            val offerMode = offerObj["mode"]?.takeIf { it.isNotBlank() } ?: defaultMode
            val offerBytes = offerObj["totalBytes"]?.toLongOrNull() ?: 0L
            val saveDir = saveDirResolver(offerMode)
            if (!saveDir.exists()) saveDir.mkdirs()

            val freeSpace = availableSpaceProvider(saveDir)
            val offer = IncomingTransferOffer(
                senderName = offerObj["senderName"]?.takeIf { it.isNotBlank() } ?: "Nearby phone",
                fileCount = offerObj["fileCount"]?.toIntOrNull() ?: 0,
                totalBytes = offerBytes,
                mode = offerMode,
                freeSpaceBytes = freeSpace,
                hasEnoughSpace = freeSpace > offerBytes + (32L * 1024 * 1024),
                verificationPin = offerObj["pin"].orEmpty()
            )

            val approved = onAwaitApproval(offer)
            var workerServer: ServerSocket? = null
            var laneToken = ""

            if (senderSupportsV2) {
                if (approved && senderWantsParallel) {
                    workerServer = runCatching {
                        ServerSocket().apply {
                            reuseAddress = true
                            bind(InetSocketAddress("0.0.0.0", 0))
                            soTimeout = 6_000
                        }
                    }.getOrNull()
                    if (workerServer != null) {
                        laneToken = TransferCrypto.generateLaneToken(16)
                    }
                }
                val replyBytes = FlatJsonCodec.encode(
                    linkedMapOf(
                        "decision" to if (approved) "ACCEPT" else "DECLINE",
                        "proto" to PROTO_V2,
                        "streamSha" to true,
                        "workerPort" to (workerServer?.localPort ?: 0),
                        "laneToken" to laneToken
                    )
                ).toByteArray(Charsets.UTF_8)
                TransferCrypto.writeEncryptedFrameWithCipher(out, replyBytes, replyBytes.size, key, ctrlCipher)
                out.flush()
            } else {
                val replyBytes = (if (approved) "ACCEPT" else "DECLINE").toByteArray(Charsets.UTF_8)
                TransferCrypto.writeEncryptedFrameWithCipher(out, replyBytes, replyBytes.size, key, ctrlCipher)
                out.flush()
            }

            if (!approved) {
                runCatching { workerServer?.close() }
                throw IllegalStateException("DECLINED_BY_ME")
            }

            onTransferStarted()
            val startNs = System.nanoTime()
            val fileCount = input.readInt()
            val totalBytes = input.readLong().coerceAtLeast(1L)

            fun emitProgress(
                currentFileName: String,
                currentCategory: String,
                isVerifying: Boolean = false,
                force: Boolean = false
            ) {
                val nowMs = System.currentTimeMillis()
                if (!force) {
                    val prev = lastEmitMs.get()
                    if (nowMs - prev < PROGRESS_THROTTLE_MS) return
                    if (!lastEmitMs.compareAndSet(prev, nowMs)) return
                } else {
                    lastEmitMs.set(nowMs)
                }
                val curRecv = recvBytes.get()
                val ok = verifiedOk.get()
                val fail = verifiedFail.get()
                val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                val mbps = (curRecv / (1024.0 * 1024.0)) / elapsedSec
                val remBytes = (totalBytes - curRecv).coerceAtLeast(0L)
                val eta = if (mbps > 0.05) ((remBytes / (1024.0 * 1024.0)) / mbps).toLong() else 0L
                val doneSnap = synchronized(doneFileNames) { doneFileNames.takeLast(16) }
                onProgress(
                    LiveTransferProgress(
                        transferredBytes = curRecv,
                        totalBytes = totalBytes,
                        completedFiles = ok,
                        totalFiles = fileCount,
                        speedMbps = mbps,
                        etaSeconds = eta,
                        currentFileName = currentFileName,
                        currentCategory = currentCategory,
                        verifiedOk = ok,
                        verificationFailed = fail,
                        isVerifying = isVerifying,
                        activeLanes = activeLaneCount.get(),
                        completedFileNames = doneSnap,
                        completedCategories = seenCategories.toSet()
                    )
                )
            }

            if (!senderSupportsV2) {
                // Legacy v1 single-socket receive (inline SHA-256 eliminates second disk read!)
                var lastCategory = ""
                for (idx in 0 until fileCount) {
                    if (isCancelled.get()) break
                    while (isPaused.get() && !isCancelled.get()) delay(200L)
                    if (isCancelled.get()) break

                    val headerBytes = TransferCrypto.readEncryptedFrameWithCipher(input, key, ctrlCipher)
                    val headerLines = String(headerBytes, Charsets.UTF_8).lines()
                    val relPath = headerLines.getOrNull(0)?.trimStart('/') ?: "file_$idx"
                    val category = headerLines.getOrNull(1) ?: "Files"
                    val expectedSize = headerLines.getOrNull(2)?.toLongOrNull() ?: -1L
                    val expectedSha = headerLines.getOrNull(3).orEmpty()
                    if (lastCategory.isNotBlank() && lastCategory != category) {
                        seenCategories += lastCategory
                    }
                    lastCategory = category

                    val outFile = saveFileResolver(saveDir, relPath, category, offerMode)
                    outFile.parentFile?.mkdirs()
                    val partFile = File(outFile.parentFile, "${outFile.name}.part")
                    val md = MessageDigest.getInstance("SHA-256")
                    var bytesWritten = 0L
                    var reachedEofCleanly = false

                    FileOutputStream(partFile).use { fos ->
                        while (true) {
                            if (isCancelled.get()) break
                            while (isPaused.get() && !isCancelled.get()) delay(200L)
                            if (isCancelled.get()) break
                            val chunk = TransferCrypto.readEncryptedFrameWithCipher(input, key, ctrlCipher)
                            if (chunk.isEmpty()) {
                                reachedEofCleanly = true
                                break
                            }
                            md.update(chunk)
                            fos.write(chunk)
                            bytesWritten += chunk.size.toLong()
                            recvBytes.addAndGet(chunk.size.toLong())
                            emitProgress(outFile.name, category)
                        }
                        fos.flush()
                    }

                    val actualSha = TransferCrypto.sha256Hex(md)
                    val sizeMatches = expectedSize < 0L || bytesWritten == expectedSize
                    val shaMatches = expectedSha.isBlank() || actualSha.equals(expectedSha, ignoreCase = true)
                    if (reachedEofCleanly && !isCancelled.get() && sizeMatches && shaMatches) {
                        commitPartFile(partFile, outFile)
                        verifiedOk.incrementAndGet()
                        receivedFiles += outFile
                        synchronized(doneFileNames) { doneFileNames += outFile.name }
                        completedLedger["$relPath:${outFile.length()}"] = actualSha
                        emitProgress(outFile.name, category, isVerifying = true, force = true)
                        onFileVerified(relPath, outFile.length(), actualSha)
                    } else {
                        runCatching { partFile.delete() }
                        if (!isCancelled.get()) verifiedFail.incrementAndGet()
                    }
                }
                if (lastCategory.isNotBlank()) seenCategories += lastCategory
            } else {
                // Protocol v2: inline SHA-256 + trailer validation + parallel worker sockets
                val targetLanes = input.readInt().coerceIn(1, maxParallelStreams.coerceIn(1, DEFAULT_PARALLEL_STREAMS))
                val remainingFiles = AtomicInteger(fileCount)
                val expectedPeerIp = sock.inetAddress?.hostAddress

                suspend fun receiveOnLane(laneInput: DataInputStream, laneCipher: javax.crypto.Cipher) {
                    var lastCategory = ""
                    while (!isCancelled.get()) {
                        while (isPaused.get() && !isCancelled.get()) delay(200L)
                        if (isCancelled.get()) break

                        val frameBytes = runCatching {
                            TransferCrypto.readEncryptedFrameWithCipher(laneInput, key, laneCipher)
                        }.getOrNull() ?: break
                        val headerObj = runCatching { FlatJsonCodec.decode(String(frameBytes, Charsets.UTF_8)) }.getOrNull() ?: break
                        val frameType = headerObj["type"].orEmpty()
                        if (frameType == "LANE_DONE") break
                        if (frameType != "FILE") continue

                        val relPath = headerObj["rel"]?.trimStart('/')?.takeIf { it.isNotBlank() } ?: "file_${System.currentTimeMillis()}"
                        val category = headerObj["cat"]?.takeIf { it.isNotBlank() } ?: "Files"
                        val expectedSize = headerObj["size"]?.toLongOrNull() ?: -1L
                        if (lastCategory.isNotBlank() && lastCategory != category) {
                            seenCategories += lastCategory
                        }
                        lastCategory = category

                        val outFile = saveFileResolver(saveDir, relPath, category, offerMode)
                        outFile.parentFile?.mkdirs()
                        val partFile = File(outFile.parentFile, "${outFile.name}.part")
                        val md = MessageDigest.getInstance("SHA-256")
                        var bytesWritten = 0L
                        var reachedEofCleanly = false

                        FileOutputStream(partFile).use { fos ->
                            while (true) {
                                if (isCancelled.get()) break
                                while (isPaused.get() && !isCancelled.get()) delay(200L)
                                if (isCancelled.get()) break
                                val chunk = TransferCrypto.readEncryptedFrameWithCipher(laneInput, key, laneCipher)
                                if (chunk.isEmpty()) {
                                    reachedEofCleanly = true
                                    break
                                }
                                md.update(chunk)
                                fos.write(chunk)
                                bytesWritten += chunk.size.toLong()
                                recvBytes.addAndGet(chunk.size.toLong())
                                emitProgress(outFile.name, category)
                            }
                            fos.flush()
                        }

                        if (!reachedEofCleanly || isCancelled.get()) {
                            runCatching { partFile.delete() }
                            break
                        }

                        emitProgress(outFile.name, category, isVerifying = true, force = true)
                        val trailerObj = runCatching {
                            val raw = TransferCrypto.readEncryptedFrameWithCipher(laneInput, key, laneCipher)
                            FlatJsonCodec.decode(String(raw, Charsets.UTF_8))
                        }.getOrNull()
                        val status = trailerObj?.get("status").orEmpty()
                        val expectedSha = trailerObj?.get("sha").orEmpty()
                        val trailerSize = trailerObj?.get("size")?.toLongOrNull() ?: expectedSize
                        val actualSha = TransferCrypto.sha256Hex(md)

                        val valid = status == "OK" &&
                            expectedSha.isNotBlank() &&
                            bytesWritten == expectedSize &&
                            bytesWritten == trailerSize &&
                            actualSha.equals(expectedSha, ignoreCase = true)

                        if (valid && !isCancelled.get()) {
                            commitPartFile(partFile, outFile)
                            verifiedOk.incrementAndGet()
                            receivedFiles += outFile
                            synchronized(doneFileNames) { doneFileNames += outFile.name }
                            completedLedger["$relPath:${outFile.length()}"] = actualSha
                            emitProgress(outFile.name, category, isVerifying = false, force = true)
                            onFileVerified(relPath, outFile.length(), actualSha)
                        } else {
                            runCatching { partFile.delete() }
                            if (status != "ABORT" && !isCancelled.get()) {
                                verifiedFail.incrementAndGet()
                            }
                        }
                        if (remainingFiles.decrementAndGet() <= 0) {
                            runCatching { workerServer?.close() }
                        }
                    }
                    if (lastCategory.isNotBlank()) seenCategories += lastCategory
                }

                try {
                    val laneJobs = mutableListOf(
                        launch(Dispatchers.IO) { receiveOnLane(input, ctrlCipher) }
                    )
                    val ws = workerServer
                    if (ws != null && targetLanes > 1 && laneToken.isNotBlank()) {
                        laneJobs += launch(Dispatchers.IO) {
                            val acceptedWorkers = mutableListOf<kotlinx.coroutines.Job>()
                            var acceptedCount = 0
                            while (acceptedCount < targetLanes - 1 && !isCancelled.get() && remainingFiles.get() > 0) {
                                val workerSock = try {
                                    ws.accept()
                                } catch (_: SocketTimeoutException) {
                                    break
                                } catch (_: Throwable) {
                                    break
                                }
                                if (expectedPeerIp != null && workerSock.inetAddress?.hostAddress != expectedPeerIp) {
                                    runCatching { workerSock.close() }
                                    continue
                                }
                                acceptedCount++
                                activeLaneCount.incrementAndGet()
                                acceptedWorkers += launch(Dispatchers.IO) {
                                    workerSock.use { wSock ->
                                        runCatching {
                                            wSock.tcpNoDelay = true
                                            wSock.soTimeout = 90_000
                                            wSock.receiveBufferSize = DEFAULT_CHUNK_SIZE
                                            val wCipher = TransferCrypto.newGcmCipher()
                                            val wIn = DataInputStream(BufferedInputStream(wSock.getInputStream(), DEFAULT_CHUNK_SIZE))
                                            val authRaw = String(TransferCrypto.readEncryptedFrameWithCipher(wIn, key, wCipher), Charsets.UTF_8)
                                            val authToken = FlatJsonCodec.decode(authRaw)["laneToken"].orEmpty()
                                            if (authToken == laneToken) {
                                                receiveOnLane(wIn, wCipher)
                                            }
                                        }
                                    }
                                }
                            }
                            acceptedWorkers.forEach { it.join() }
                        }
                    }
                    laneJobs.forEach { it.join() }
                } finally {
                    runCatching { workerServer?.close() }
                }
            }

            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            val ok = verifiedOk.get()
            val fail = verifiedFail.get()
            val doneSnap = synchronized(doneFileNames) { doneFileNames.takeLast(16) }
            val summary = LiveTransferProgress(
                transferredBytes = recvBytes.get(),
                totalBytes = totalBytes,
                completedFiles = ok,
                totalFiles = fileCount,
                speedMbps = (recvBytes.get() / (1024.0 * 1024.0)) / elapsedSec,
                verifiedOk = ok,
                verificationFailed = fail,
                isVerifying = false,
                activeLanes = activeLaneCount.get(),
                completedFileNames = doneSnap,
                completedCategories = seenCategories.toSet()
            )
            Triple(receivedFiles.toList(), summary, offerMode)
        }
    }

    private fun nextAdaptiveChunkSize(current: Int, elapsedMs: Long): Int = when {
        elapsedMs < 40L && current < MAX_CHUNK_SIZE -> (current * 2).coerceAtMost(MAX_CHUNK_SIZE)
        elapsedMs > 450L && current > MIN_CHUNK_SIZE -> (current / 2).coerceAtLeast(MIN_CHUNK_SIZE)
        else -> current
    }

    private fun commitPartFile(partFile: File, outFile: File) {
        if (outFile.exists()) outFile.delete()
        if (!partFile.renameTo(outFile)) {
            partFile.copyTo(outFile, overwrite = true)
            partFile.delete()
        }
    }
}

/**
 * Dependency-free RFC-8259 flat JSON object codec so TransferStreamEngine runs identically
 * on Android devices and pure JVM unit tests without org.json stub exceptions.
 */
internal object FlatJsonCodec {
    fun encode(fields: Map<String, Any>): String = buildString {
        append('{')
        var first = true
        for ((k, v) in fields) {
            if (!first) append(',')
            first = false
            append('"').append(escape(k)).append("\":")
            when (v) {
                is Number, is Boolean -> append(v.toString())
                else -> append('"').append(escape(v.toString())).append('"')
            }
        }
        append('}')
    }

    fun decode(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val s = raw.trim()
        if (s.length < 2 || s.first() != '{' || s.last() != '}') return out
        var i = 1
        val end = s.length - 1

        fun skipWs() {
            while (i < end && s[i].isWhitespace()) i++
        }

        fun readString(): String {
            skipWs()
            if (i >= end || s[i] != '"') return ""
            i++
            val sb = StringBuilder()
            while (i < end) {
                val c = s[i++]
                if (c == '\\' && i < end) {
                    when (val esc = s[i++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (i + 4 <= end) {
                                val hex = s.substring(i, i + 4)
                                sb.append(hex.toIntOrNull(16)?.toChar() ?: '?')
                                i += 4
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else if (c == '"') {
                    break
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        while (i < end) {
            skipWs()
            if (i >= end) break
            if (s[i] == ',') {
                i++
                continue
            }
            if (s[i] != '"') break
            val key = readString()
            skipWs()
            if (i >= end || s[i] != ':') break
            i++
            skipWs()
            if (i >= end) break
            val value = if (s[i] == '"') {
                readString()
            } else {
                val start = i
                while (i < end && s[i] != ',' && !s[i].isWhitespace()) i++
                s.substring(start, i)
            }
            out[key] = value
        }
        return out
    }

    private fun escape(input: String): String = buildString(input.length) {
        for (c in input) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) {
                    append("\\u%04x".format(c.code))
                } else {
                    append(c)
                }
            }
        }
    }
}
