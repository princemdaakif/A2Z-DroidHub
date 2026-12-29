package com.example.feature.tools.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.data.local.DnsRuleDao
import com.example.data.local.PreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import javax.inject.Inject

/**
 * Local-only DNS filtering VpnService. Intercepts only virtual DNS resolver traffic (10.111.222.2),
 * checks domains against a bundled on-device open-source tracker/ad blocklist + user allowlist,
 * returns NXDOMAIN for blocked trackers and forwards allowed queries directly to 1.1.1.1.
 * Zero traffic goes to any DroidHub server. Zero cloud logging.
 */
@AndroidEntryPoint
class LocalAdBlockVpnService : VpnService() {

    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var dnsRuleDao: DnsRuleDao

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var vpnInterface: ParcelFileDescriptor? = null
    private var loopJob: Job? = null

    private val bundledBlocklist = setOf(
        "doubleclick.net",
        "googleadservices.com",
        "googlesyndication.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "app-measurement.com",
        "analytics.google.com",
        "graph.facebook.com",
        "pixel.facebook.com",
        "ads.facebook.com",
        "ad.doubleclick.net",
        "ads.youtube.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "ads-api.twitter.com",
        "bat.bing.com",
        "scorecardresearch.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "adnxs.com",
        "amazon-adsystem.com",
        "flurry.com",
        "branch.io",
        "adjust.com",
        "appsflyer.com",
        "mixpanel.com",
        "segment.io",
        "hotjar.com",
        "sentry.io",
        "unityads.unity3d.com",
        "applovin.com",
        "vungle.com",
        "ironsrc.com",
        "chartboost.com",
        "mopub.com",
        "inmobi.com"
    )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }

        createChannel()
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        startVpnTunnel()
        return START_STICKY
    }

    private fun startVpnTunnel() {
        isRunning.value = true
        loopJob?.cancel()
        loopJob = scope.launch {
            val settings = preferencesRepository.getSnapshot()
            val allowedDomains = dnsRuleDao.getAllowedDomains().map { it.lowercase() }.toSet()

            val builder = Builder()
                .setSession("A2Z DroidHub Local Filter")
                .addAddress("10.111.222.1", 32)
                .addDnsServer("10.111.222.2")
                .addRoute("10.111.222.2", 32)

            runCatching { builder.addDisallowedApplication(packageName) }
            settings.vpnExcludedPackages.forEach { pkg ->
                runCatching { builder.addDisallowedApplication(pkg) }
            }

            vpnInterface?.close()
            vpnInterface = builder.establish() ?: run {
                stopSelf()
                return@launch
            }

            val fd = vpnInterface!!.fileDescriptor
            val input = FileInputStream(fd)
            val output = FileOutputStream(fd)
            val packet = ByteArray(32767)

            while (isActive) {
                val len = runCatching { input.read(packet) }.getOrDefault(-1)
                if (len <= 0) break
                handleIpPacket(packet, len, output, allowedDomains)
            }
        }
    }

    private suspend fun handleIpPacket(
        raw: ByteArray,
        len: Int,
        tunOut: FileOutputStream,
        allowedDomains: Set<String>
    ) {
        if (len < 28) return
        val version = (raw[0].toInt() shr 4) and 0xF
        if (version != 4) return
        val ihl = (raw[0].toInt() and 0xF) * 4
        val protocol = raw[9].toInt() and 0xFF
        if (protocol != 17 || len < ihl + 8) return // UDP only

        val destPort = ((raw[ihl + 2].toInt() and 0xFF) shl 8) or (raw[ihl + 3].toInt() and 0xFF)
        if (destPort != 53) return

        val dnsOffset = ihl + 8
        val dnsLen = len - dnsOffset
        if (dnsLen < 12) return
        val dnsPayload = raw.copyOfRange(dnsOffset, len)
        val domain = parseDnsQuestionDomain(dnsPayload)?.lowercase().orEmpty()

        val responseDns: ByteArray = if (shouldBlock(domain, allowedDomains)) {
            preferencesRepository.incrementVpnBlockedCount(1L)
            buildNxDomainResponse(dnsPayload)
        } else {
            forwardDnsUpstream(dnsPayload) ?: return
        }

        val replyPacket = buildIpv4UdpReply(raw, ihl, responseDns)
        runCatching { tunOut.write(replyPacket) }
    }

    private fun shouldBlock(domain: String, allowed: Set<String>): Boolean {
        if (domain.isBlank()) return false
        if (allowed.any { domain == it || domain.endsWith(".$it") }) return false
        return bundledBlocklist.any { domain == it || domain.endsWith(".$it") }
    }

    private fun parseDnsQuestionDomain(dns: ByteArray): String? {
        var idx = 12
        val labels = mutableListOf<String>()
        while (idx < dns.size) {
            val count = dns[idx].toInt() and 0xFF
            if (count == 0) break
            if (idx + 1 + count > dns.size) return null
            labels += String(dns, idx + 1, count, Charsets.US_ASCII)
            idx += 1 + count
        }
        return if (labels.isEmpty()) null else labels.joinToString(".")
    }

    private fun buildNxDomainResponse(query: ByteArray): ByteArray {
        val resp = query.copyOf()
        // QR=1 (response), RCODE=3 (NXDOMAIN)
        resp[2] = (resp[2].toInt() or 0x80).toByte()
        resp[3] = ((resp[3].toInt() and 0xF0) or 0x03).toByte()
        return resp
    }

    private fun forwardDnsUpstream(query: ByteArray): ByteArray? = runCatching {
        DatagramSocket().use { socket ->
            protect(socket)
            socket.soTimeout = 2500
            val upstream = InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(query, query.size, upstream, 53))
            val buf = ByteArray(4096)
            val recv = DatagramPacket(buf, buf.size)
            socket.receive(recv)
            buf.copyOf(recv.length)
        }
    }.getOrNull()

    private fun buildIpv4UdpReply(req: ByteArray, ihl: Int, payload: ByteArray): ByteArray {
        val totalLen = 20 + 8 + payload.size
        val out = ByteArray(totalLen)
        out[0] = 0x45
        out[2] = ((totalLen shr 8) and 0xFF).toByte()
        out[3] = (totalLen and 0xFF).toByte()
        out[8] = 64 // TTL
        out[9] = 17 // UDP
        // Swap src and dst IPs
        System.arraycopy(req, 16, out, 12, 4)
        System.arraycopy(req, 12, out, 16, 4)
        // IPv4 header checksum
        val ipChecksum = computeChecksum(out, 0, 20)
        out[10] = ((ipChecksum shr 8) and 0xFF).toByte()
        out[11] = (ipChecksum and 0xFF).toByte()
        // Swap src and dst UDP ports
        out[20] = req[ihl + 2]
        out[21] = req[ihl + 3]
        out[22] = req[ihl]
        out[23] = req[ihl + 1]
        val udpLen = 8 + payload.size
        out[24] = ((udpLen shr 8) and 0xFF).toByte()
        out[25] = (udpLen and 0xFF).toByte()
        out[26] = 0
        out[27] = 0 // UDP checksum optional in IPv4
        System.arraycopy(payload, 0, out, 28, payload.size)
        return out
    }

    private fun computeChecksum(buf: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        while (i < offset + length - 1) {
            val word = ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        while ((sum shr 16) != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun stopVpn() {
        isRunning.value = false
        loopJob?.cancel()
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
        stopSelf()
    }

    override fun onDestroy() {
        isRunning.value = false
        loopJob?.cancel()
        runCatching { vpnInterface?.close() }
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "Local Ad & Tracker Blocker",
            importance = NotificationManager.IMPORTANCE_LOW
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Local Ad & Tracker Blocker active")
            .setContentText("Filtering DNS locally on-device · No cloud logging")
            .setOngoing(true)
            .build()

    companion object {
        val isRunning = kotlinx.coroutines.flow.MutableStateFlow(false)
        private const val CHANNEL_ID = "a2z_local_vpn_channel"
        private const val NOTIF_ID = 7205
        private const val ACTION_STOP = "com.example.vpn.STOP"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, LocalAdBlockVpnService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, LocalAdBlockVpnService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}
