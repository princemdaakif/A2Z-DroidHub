package com.example

import com.example.feature.dashboard.ToolRegistry
import com.example.feature.dashboard.ToolSearchSynonyms
import com.example.feature.transfer.NearbyTransferPeer
import com.example.feature.transfer.PeerRadarStateHelper
import com.example.feature.transfer.TransferAutoFlowHelper
import com.example.feature.transfer.TransferCrypto
import com.example.feature.transfer.TransferFlowType
import com.example.feature.transfer.TransferItemDescriptor
import com.example.feature.transfer.TransferPairingPayload
import com.example.feature.transfer.TransferStage
import com.example.feature.transfer.TransferStreamEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

class TransferAndDashboardUpgradeTest {

    @Test
    fun pairingPayloadRejectsMalformedAndAcceptsValid() {
        val valid = TransferPairingPayload(
            host = "192.168.1.42",
            port = 49158,
            base64Key = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            pinCode6 = "4821",
            transport = "SAME_WIFI"
        )
        val parsed = TransferPairingPayload.parse(valid.toQrString())
        assertNotNull(parsed)
        assertEquals("192.168.1.42", parsed?.host)
        assertEquals(49158, parsed?.port)
        assertEquals("4821", parsed?.pinCode6)

        assertNull(TransferPairingPayload.parse("DROIDHUB_TX|192.168.1.42|0|key|1234|SAME_WIFI"))
        assertNull(TransferPairingPayload.parse("DROIDHUB_TX|192.168.1.42|70000|key|1234|SAME_WIFI"))
        assertNull(TransferPairingPayload.parse("DROIDHUB_TX||49158|key|1234|SAME_WIFI"))
        assertNull(TransferPairingPayload.parse("DROIDHUB_TX|192.168.1.42|49158||1234|SAME_WIFI"))
        assertNull(TransferPairingPayload.parse("NOT_DROIDHUB|192.168.1.42|49158|key|1234|SAME_WIFI"))
    }

    @Test
    fun peerRadarDeduplicatesPrunesStaleAndRemovesLost() {
        val baseTime = 100_000L
        val p1 = NearbyTransferPeer(
            id = "ip1_RECEIVER_1111",
            friendlyName = "Pixel 8",
            role = "RECEIVER",
            hostIp = "192.168.1.10",
            port = 49158,
            mode = "FILE_TRANSFER",
            pinCode6 = "1111",
            base64Key = "k1",
            lastSeenMs = baseTime
        )
        val p1UpdatedByPin = p1.copy(
            id = "ip1_new_id",
            friendlyName = "Pixel 8 Pro",
            hostIp = "192.168.1.11",
            lastSeenMs = baseTime + 2_000L
        )
        val p2 = NearbyTransferPeer(
            id = "ip2_RECEIVER_2222",
            friendlyName = "Galaxy S24",
            role = "RECEIVER",
            hostIp = "192.168.1.20",
            port = 49158,
            mode = "FILE_TRANSFER",
            pinCode6 = "2222",
            base64Key = "k2",
            lastSeenMs = baseTime + 1_000L
        )

        var list = PeerRadarStateHelper.upsert(emptyList(), p1, nowMs = baseTime)
        list = PeerRadarStateHelper.upsert(list, p2, nowMs = baseTime + 1_000L)
        list = PeerRadarStateHelper.upsert(list, p1UpdatedByPin, nowMs = baseTime + 2_000L)
        assertEquals(2, list.size)
        assertEquals("Pixel 8 Pro", list.first().friendlyName)

        // Remove lost peer by NSD id
        list = PeerRadarStateHelper.removeById(list, p2.id)
        assertEquals(1, list.size)

        // Prune after stale timeout (>10s)
        val pruned = PeerRadarStateHelper.pruneStale(list, nowMs = baseTime + 15_000L)
        assertTrue(pruned.isEmpty())
    }

    @Test
    fun smartSearchExpandsSynonymsAndBoostsPinnedAndRecent() {
        val airdropMatches = ToolRegistry.allTools
            .filter { it.searchScore("airdrop") > 0 }
            .map { it.id }
        assertTrue("airdrop synonym should match transfer tools", "transfer_hub" in airdropMatches || "quick_share" in airdropMatches)

        val adblockMatches = ToolRegistry.allTools
            .filter { it.searchScore("adblock") > 0 }
            .map { it.id }
        assertTrue("adblock synonym should match DNS/blocker tools", "private_dns" in adblockMatches || "local_vpn_blocker" in adblockMatches)
        assertTrue(ToolSearchSynonyms.expand("airdrop").contains("transfer"))

        val entry = ToolRegistry.findById("quick_share")!!
        val baseScore = entry.searchScore("share")
        val boostedScore = entry.searchScore("share", isPinned = true, isFavorite = true, recentRankIndex = 0)
        assertTrue("Pinned + favorite + recent should outrank base score", boostedScore > baseScore)
    }

    @Test
    fun parallelV2LoopbackTransferPreservesIntegrityWithInlineSha256() = runBlocking(Dispatchers.IO) {
        withTimeout(15_000L) {
            val srcDir = Files.createTempDirectory("tx_src_v2").toFile()
            val dstDir = Files.createTempDirectory("tx_dst_v2").toFile()
            try {
                val rng = Random(42)
                val descriptors = (1..4).map { idx ->
                    val f = File(srcDir, "payload_$idx.bin")
                    f.writeBytes(rng.nextBytes(64 * 1024 + idx * 1337))
                    TransferItemDescriptor(relativePath = f.name, category = "Files", file = f)
                }
                val expectedHashes = descriptors.associate { it.file.name to TransferCrypto.sha256File(it.file) }

                val key = TransferCrypto.generateAes256Key()
                val senderLedger = ConcurrentHashMap<String, String>()
                val receiverLedger = ConcurrentHashMap<String, String>()
                val paused = AtomicBoolean(false)
                val cancelled = AtomicBoolean(false)

                ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
                    server.soTimeout = 10_000
                    val recvJob = async(Dispatchers.IO) {
                        val accepted = server.accept()
                        TransferStreamEngine.runReceiverStream(
                            socket = accepted,
                            key = key,
                            defaultMode = "FILE_TRANSFER",
                            saveDirResolver = { dstDir },
                            saveFileResolver = { base, rel, _, _ -> File(base, rel) },
                            availableSpaceProvider = { 10L * 1024 * 1024 * 1024 },
                            maxParallelStreams = 3,
                            isPaused = paused,
                            isCancelled = cancelled,
                            completedLedger = receiverLedger,
                            onAwaitApproval = { true }
                        )
                    }

                    val client = Socket().apply {
                        connect(InetSocketAddress("127.0.0.1", server.localPort), 5_000)
                        soTimeout = 10_000
                    }
                    val sendSummary = TransferStreamEngine.runSenderStream(
                        socket = client,
                        key = key,
                        senderFriendlyName = "SenderTest",
                        deviceModel = "UnitTest",
                        appVersion = "1.0",
                        freeSpaceBytes = 10L * 1024 * 1024 * 1024,
                        mode = "FILE_TRANSFER",
                        verificationPin = "1234",
                        items = descriptors,
                        maxParallelStreams = 3,
                        isPaused = paused,
                        isCancelled = cancelled,
                        completedLedger = senderLedger
                    )

                    val (receivedFiles, recvSummary, _) = recvJob.await()
                    assertEquals(4, sendSummary.completedFiles)
                    assertEquals(4, recvSummary.verifiedOk)
                    assertEquals(0, recvSummary.verificationFailed)
                    assertEquals(4, receivedFiles.size)
                    assertTrue("Expected parallel worker lanes >= 2, got ${recvSummary.activeLanes}", recvSummary.activeLanes >= 2)

                    expectedHashes.forEach { (name, expSha) ->
                        val actualFile = File(dstDir, name)
                        assertTrue("$name should exist", actualFile.exists())
                        assertEquals(expSha, TransferCrypto.sha256File(actualFile))
                    }
                }
            } finally {
                srcDir.deleteRecursively()
                dstDir.deleteRecursively()
            }
        }
    }

    @Test
    fun cancelMidFileDoesNotCommitLedgerOrCorruptedPartFile() = runBlocking(Dispatchers.IO) {
        withTimeout(15_000L) {
            val srcDir = Files.createTempDirectory("tx_src_cancel").toFile()
            val dstDir = Files.createTempDirectory("tx_dst_cancel").toFile()
            try {
                val largeFile = File(srcDir, "big.bin").apply {
                    writeBytes(ByteArray(2 * 1024 * 1024) { it.toByte() })
                }
                val item = TransferItemDescriptor(relativePath = "big.bin", category = "Files", file = largeFile)
                val key = TransferCrypto.generateAes256Key()
                val senderLedger = ConcurrentHashMap<String, String>()
                val receiverLedger = ConcurrentHashMap<String, String>()
                val paused = AtomicBoolean(false)
                val cancelled = AtomicBoolean(false)

                ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
                    server.soTimeout = 10_000
                    val recvJob = async(Dispatchers.IO) {
                        val accepted = server.accept()
                        TransferStreamEngine.runReceiverStream(
                            socket = accepted,
                            key = key,
                            defaultMode = "FILE_TRANSFER",
                            saveDirResolver = { dstDir },
                            saveFileResolver = { base, rel, _, _ -> File(base, rel) },
                            availableSpaceProvider = { 10L * 1024 * 1024 * 1024 },
                            maxParallelStreams = 1,
                            isPaused = paused,
                            isCancelled = cancelled,
                            completedLedger = receiverLedger,
                            onAwaitApproval = { true },
                            onProgress = { prog ->
                                if (prog.transferredBytes > 0L) cancelled.set(true)
                            }
                        )
                    }

                    val client = Socket().apply {
                        connect(InetSocketAddress("127.0.0.1", server.localPort), 5_000)
                        soTimeout = 10_000
                    }
                    val sendSummary = TransferStreamEngine.runSenderStream(
                        socket = client,
                        key = key,
                        senderFriendlyName = "SenderCancel",
                        deviceModel = "UnitTest",
                        appVersion = "1.0",
                        freeSpaceBytes = 10L * 1024 * 1024 * 1024,
                        mode = "FILE_TRANSFER",
                        verificationPin = "9999",
                        items = listOf(item),
                        maxParallelStreams = 1,
                        isPaused = paused,
                        isCancelled = cancelled,
                        completedLedger = senderLedger,
                        onProgress = { prog ->
                            if (prog.transferredBytes > 0L) cancelled.set(true)
                        }
                    )
                    val (receivedFiles, recvSummary, _) = recvJob.await()

                    assertEquals(0, sendSummary.completedFiles)
                    assertTrue(senderLedger.isEmpty())
                    assertEquals(0, recvSummary.verifiedOk)
                    assertTrue(receivedFiles.isEmpty())
                    assertFalse("Truncated target file must not be created", File(dstDir, "big.bin").exists())
                    assertFalse("Incomplete .part file must be deleted", File(dstDir, "big.bin.part").exists())
                }
            } finally {
                srcDir.deleteRecursively()
                dstDir.deleteRecursively()
            }
        }
    }

    @Test
    fun v1LegacyPeerAcceptReplyStaysCompatible() = runBlocking(Dispatchers.IO) {
        withTimeout(15_000L) {
            val srcDir = Files.createTempDirectory("tx_src_v1").toFile()
            try {
                val f = File(srcDir, "hello.txt").apply { writeText("DroidHub v1 compat payload") }
                val expectedSha = TransferCrypto.sha256File(f)
                val key = TransferCrypto.generateAes256Key()
                val senderLedger = ConcurrentHashMap<String, String>()

                ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
                    server.soTimeout = 10_000
                    val legacyPeer = async(Dispatchers.IO) {
                        server.accept().use { sock ->
                            sock.soTimeout = 10_000
                            val input = DataInputStream(BufferedInputStream(sock.getInputStream()))
                            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
                            // Read offer
                            TransferCrypto.readEncryptedFrame(input, key)
                            // Reply legacy plain ACCEPT
                            val accept = "ACCEPT".toByteArray(Charsets.UTF_8)
                            TransferCrypto.writeEncryptedFrame(out, accept, accept.size, key)
                            out.flush()
                            val fileCount = input.readInt()
                            assertEquals(1, fileCount)
                            input.readLong() // totalBytes
                            val header = String(TransferCrypto.readEncryptedFrame(input, key), Charsets.UTF_8).lines()
                            assertEquals("hello.txt", header[0])
                            assertEquals(expectedSha, header[3])
                            val received = mutableListOf<Byte>()
                            while (true) {
                                val chunk = TransferCrypto.readEncryptedFrame(input, key)
                                if (chunk.isEmpty()) break
                                chunk.forEach { received += it }
                            }
                            String(received.toByteArray(), Charsets.UTF_8)
                        }
                    }

                    val client = Socket().apply {
                        connect(InetSocketAddress("127.0.0.1", server.localPort), 5_000)
                        soTimeout = 10_000
                    }
                    val summary = TransferStreamEngine.runSenderStream(
                        socket = client,
                        key = key,
                        senderFriendlyName = "SenderV2",
                        deviceModel = "UnitTest",
                        appVersion = "1.0",
                        freeSpaceBytes = 1024L * 1024 * 1024,
                        mode = "FILE_TRANSFER",
                        verificationPin = "5678",
                        items = listOf(TransferItemDescriptor("hello.txt", "Files", f)),
                        isPaused = AtomicBoolean(false),
                        isCancelled = AtomicBoolean(false),
                        completedLedger = senderLedger
                    )
                    assertEquals("DroidHub v1 compat payload", legacyPeer.await())
                    assertEquals(1, summary.completedFiles)
                }
            } finally {
                srcDir.deleteRecursively()
            }
        }
    }

    @Test
    fun autoFlowAllowsScanWithoutRouterWifiAndHonorsLocationRequirement() {
        assertTrue(
            TransferAutoFlowHelper.computeConnectionReady(
                permissionsGranted = true,
                locationRequired = false,
                locationOn = false
            )
        )
        assertFalse(
            TransferAutoFlowHelper.computeConnectionReady(
                permissionsGranted = false,
                locationRequired = false,
                locationOn = true
            )
        )
        assertFalse(
            TransferAutoFlowHelper.computeConnectionReady(
                permissionsGranted = true,
                locationRequired = true,
                locationOn = false
            )
        )
        assertTrue(
            TransferAutoFlowHelper.computeConnectionReady(
                permissionsGranted = true,
                locationRequired = true,
                locationOn = true
            )
        )
    }

    @Test
    fun autoApproveIncomingAppliesOnlyToExplicitReceiveOrCloneNewWithSpace() {
        assertTrue(
            TransferAutoFlowHelper.shouldAutoApproveIncoming(
                activeFlow = TransferFlowType.RECEIVE,
                activeStage = TransferStage.Discovering,
                hasEnoughSpace = true
            )
        )
        assertTrue(
            TransferAutoFlowHelper.shouldAutoApproveIncoming(
                activeFlow = TransferFlowType.CLONE_NEW,
                activeStage = TransferStage.Connecting,
                hasEnoughSpace = true
            )
        )
        assertFalse(
            TransferAutoFlowHelper.shouldAutoApproveIncoming(
                activeFlow = TransferFlowType.CLONE_NEW,
                activeStage = TransferStage.Discovering,
                hasEnoughSpace = false
            )
        )
        assertFalse(
            TransferAutoFlowHelper.shouldAutoApproveIncoming(
                activeFlow = TransferFlowType.HOME,
                activeStage = TransferStage.Discovering,
                hasEnoughSpace = true
            )
        )
        assertFalse(
            TransferAutoFlowHelper.shouldAutoApproveIncoming(
                activeFlow = TransferFlowType.SEND,
                activeStage = TransferStage.Discovering,
                hasEnoughSpace = true
            )
        )
    }

    @Test
    fun peerRadarDeduplicatesAcrossTransportsPreferringWifiAndPreservesNearbyCluster() {
        val baseTime = 200_000L
        val nearbyPeer = NearbyTransferPeer(
            id = "nearby_ep1",
            friendlyName = "Pixel 9",
            role = "RECEIVER",
            hostIp = "nearby://ep1",
            port = 0,
            mode = "PHONE_CLONE",
            pinCode6 = "4321",
            base64Key = "",
            transport = "NEARBY_CLUSTER",
            lastSeenMs = baseTime
        )
        val sameWifiPeer = NearbyTransferPeer(
            id = "wifi_4321",
            friendlyName = "Pixel 9",
            role = "RECEIVER",
            hostIp = "192.168.1.50",
            port = 49158,
            mode = "PHONE_CLONE",
            pinCode6 = "4321",
            base64Key = "k_wifi",
            transport = "SAME_WIFI",
            lastSeenMs = baseTime + 1_000L
        )

        // Nearby cluster appears first, then faster SAME_WIFI arrives with same pinCode6 + role -> prefers SAME_WIFI
        var list = PeerRadarStateHelper.upsert(emptyList(), nearbyPeer, nowMs = baseTime)
        assertTrue(TransferAutoFlowHelper.isNearbyClusterPeer(list.single()))

        list = PeerRadarStateHelper.upsert(list, sameWifiPeer, nowMs = baseTime + 1_000L)
        assertEquals(1, list.size)
        assertEquals("SAME_WIFI", list.single().transport)
        assertEquals("Fast Wi-Fi", TransferAutoFlowHelper.friendlyTransportBadge(list.single().transport))
        assertEquals("Clone", TransferAutoFlowHelper.nearbyPeerActionLabel(list.single().role, isClone = true))

        // If NEARBY_CLUSTER re-emits within sticky window, SAME_WIFI stays preferred
        list = PeerRadarStateHelper.upsert(list, nearbyPeer, nowMs = baseTime + 2_000L)
        assertEquals("SAME_WIFI", list.single().transport)

        // Standalone NEARBY_CLUSTER peer survives stale pruning past 12s until explicit onEndpointLost
        var nearbyOnly = PeerRadarStateHelper.upsert(emptyList(), nearbyPeer, nowMs = baseTime)
        nearbyOnly = PeerRadarStateHelper.pruneStale(nearbyOnly, nowMs = baseTime + 30_000L)
        assertEquals(1, nearbyOnly.size)
        nearbyOnly = PeerRadarStateHelper.removeById(nearbyOnly, nearbyPeer.id)
        assertTrue(nearbyOnly.isEmpty())
    }
}
