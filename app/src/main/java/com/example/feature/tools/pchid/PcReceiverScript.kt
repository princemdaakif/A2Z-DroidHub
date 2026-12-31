package com.example.feature.tools.pchid

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.net.Inet4Address

/**
 * Shared protocol constants, packet encoders, and private-LAN validation
 * for the ultra-low-latency Wi-Fi / Hotspot / USB PC Controller.
 */
object LanProtocol {
    const val DEFAULT_TCP_PORT: Int = 45887
    const val DEFAULT_UDP_PORT: Int = 45888
    const val DEFAULT_DISCOVERY_PORT: Int = 45889
    const val MAX_SWARM_DEVICES: Int = 5
    const val DISCOVER_REQUEST: String = "DROIDHUB_PC_DISCOVER"
    const val DISCOVER_REPLY_PREFIX: String = "DROIDHUB_PC_HOST|"
    const val SWARM_PREFIX: String = "SWARM|"
    const val SYNC_PREFIX: String = "SYNC|"

    fun isAllowedPrivateHost(rawHost: String): Boolean {
        val host = rawHost.trim()
        if (host.isEmpty()) return false
        val parts = host.split(".")
        if (parts.size != 4) return false
        val octets = IntArray(4)
        for (i in 0..3) {
            val v = parts[i].toIntOrNull() ?: return false
            if (v !in 0..255) return false
            octets[i] = v
        }
        val a = octets[0]
        val b = octets[1]
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 169 && b == 254) ||
            a == 127
    }

    fun formatDiscoveryReply(name: String, tcpPort: Int, udpPort: Int): String =
        "$DISCOVER_REPLY_PREFIX$name|$tcpPort|$udpPort"

    fun parseDiscoveryReply(payload: String, senderHost: String): LanPcInfo? {
        val trimmed = payload.trim()
        if (!trimmed.startsWith(DISCOVER_REPLY_PREFIX)) return null
        if (!isAllowedPrivateHost(senderHost)) return null
        val fields = trimmed.removePrefix(DISCOVER_REPLY_PREFIX).split("|")
        val name = fields.getOrNull(0)?.trim()?.takeIf { it.isNotBlank() } ?: senderHost
        val tcp = fields.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: DEFAULT_TCP_PORT
        val udp = fields.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: DEFAULT_UDP_PORT
        return LanPcInfo(name = name, host = senderHost, tcpPort = tcp, udpPort = udp)
    }

    fun formatMouseDatagram(token: String, buttons: Int, dx: Int, dy: Int, wheel: Int): ByteArray {
        val safeToken = token.filter { it.isLetterOrDigit() }.take(24)
        val line = "M|$safeToken|${buttons and 0x07}|${dx.coerceIn(-127, 127)}|${dy.coerceIn(-127, 127)}|${wheel.coerceIn(-127, 127)}"
        return line.toByteArray(Charsets.US_ASCII)
    }

    fun formatKeyboardLine(modifiers: Int, keyUsages: Collection<Int>): String {
        val safeKeys = keyUsages.filter { it in 1..0x65 }.take(6).joinToString(",")
        return "K|${modifiers and 0xFF}|$safeKeys"
    }

    fun formatConsumerLine(usageCode: Int): String =
        "C|${usageCode.coerceIn(0, 0x03FF)}"

    fun sanitizeSwarmLabel(raw: String): String =
        raw.replace(Regex("[|~;\\r\\n]"), " ").trim().take(24)

    fun formatSwarmPause(id: String, paused: Boolean): String =
        "SWARM_PAUSE|${id.filter { it.isLetterOrDigit() }.take(16)}|${if (paused) "1" else "0"}"

    fun formatSwarmPauseAll(paused: Boolean): String =
        "SWARM_PAUSE_ALL|${if (paused) "1" else "0"}"

    fun formatSwarmKick(id: String): String =
        "SWARM_KICK|${id.filter { it.isLetterOrDigit() }.take(16)}"

    fun formatSwarmSyncPulse(label: String): String =
        "SWARM_SYNC_PULSE|${sanitizeSwarmLabel(label)}"

    fun parseSwarmSnapshot(line: String): Pair<Int, List<SwarmDeviceInfo>>? {
        val trimmed = line.trim()
        if (!trimmed.startsWith(SWARM_PREFIX)) return null
        val sections = trimmed.split("|", limit = 3)
        if (sections.size < 3) return null
        val maxSlots = sections[1].toIntOrNull()?.coerceIn(1, 16) ?: MAX_SWARM_DEVICES
        val body = sections[2].trim()
        if (body.isEmpty()) return maxSlots to emptyList()
        val devices = body.split(";").mapNotNull { chunk ->
            val p = chunk.split("~")
            if (p.size < 8) return@mapNotNull null
            val id = p[0].trim()
            if (id.isEmpty()) return@mapNotNull null
            val name = p[1].trim().ifBlank { "Android phone" }
            val ip = p[2].trim().ifBlank { "local" }
            val paused = p[3].trim() == "1"
            val events = p[4].trim().toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val rtt = p[5].trim().toIntOrNull()?.takeIf { it >= 0 }
            val ageSec = p[6].trim().toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val isSelf = p[7].trim() == "1"
            SwarmDeviceInfo(
                id = id,
                name = name,
                ip = ip,
                isPaused = paused,
                eventCount = events,
                latencyMs = rtt,
                connectedSeconds = ageSec,
                isSelf = isSelf
            )
        }.sortedWith(compareByDescending<SwarmDeviceInfo> { it.isSelf }.thenBy { it.name.lowercase() })
        return maxSlots to devices
    }

    fun parseSyncEvent(line: String): SwarmSyncEvent? {
        val trimmed = line.trim()
        if (!trimmed.startsWith(SYNC_PREFIX)) return null
        val p = trimmed.split("|")
        if (p.size < 4) return null
        val label = p[1].trim().ifBlank { "Sync" }
        val from = p[2].trim().ifBlank { "Phone" }
        val ts = p[3].trim().toLongOrNull() ?: System.currentTimeMillis()
        return SwarmSyncEvent(label = label, fromDevice = from, timestampMs = ts)
    }

    fun computeBroadcastAddress(ip: Inet4Address, prefixLength: Short): String? {
        if (prefixLength !in 1..30) return null
        val raw = ip.address
        val ipInt = ((raw[0].toInt() and 0xFF) shl 24) or
            ((raw[1].toInt() and 0xFF) shl 16) or
            ((raw[2].toInt() and 0xFF) shl 8) or
            (raw[3].toInt() and 0xFF)
        val mask = (-1) shl (32 - prefixLength)
        val broadcast = ipInt or mask.inv()
        return "${(broadcast ushr 24) and 0xFF}.${(broadcast ushr 16) and 0xFF}.${(broadcast ushr 8) and 0xFF}.${broadcast and 0xFF}"
    }
}

/**
 * Loads the bundled Windows receiver PowerShell script from res/raw and wraps it in a
 * double-clickable Start_DroidHub_PC.cmd launcher (zero install, no ExecutionPolicy issues).
 */
object PcReceiverScript {
    const val LAUNCHER_FILENAME: String = "Start_DroidHub_PC.cmd"

    fun loadPowerShellScript(
        context: Context,
        tcpPort: Int = LanProtocol.DEFAULT_TCP_PORT,
        udpPort: Int = LanProtocol.DEFAULT_UDP_PORT,
        discoveryPort: Int = LanProtocol.DEFAULT_DISCOVERY_PORT
    ): String {
        val raw = context.resources.openRawResource(R.raw.droidhub_pc_receiver)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return raw
            .replace("__TCP_PORT__", tcpPort.toString())
            .replace("__UDP_PORT__", udpPort.toString())
            .replace("__DISC_PORT__", discoveryPort.toString())
    }

    fun buildCmdLauncher(psScript: String): String {
        val header = listOf(
            "@echo off",
            "title A2Z DroidHub Ultra-Fast PC Receiver",
            "echo Starting A2Z DroidHub PC Receiver...",
            "echo If Windows Firewall asks, click Allow for Private networks.",
            """more +7 "%~f0" > "%TEMP%\droidhub_pc_receiver.ps1"""",
            """powershell -NoProfile -ExecutionPolicy Bypass -File "%TEMP%\droidhub_pc_receiver.ps1"""",
            "pause & exit /b"
        ).joinToString("\r\n")
        val body = psScript.replace("\r\n", "\n").replace("\n", "\r\n")
        return "$header\r\n$body\r\n"
    }

    fun buildShareIntent(context: Context): Intent? = runCatching {
        val ps = loadPowerShellScript(context)
        val file = File(context.cacheDir, LAUNCHER_FILENAME)
        file.writeText(buildCmdLauncher(ps), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, LAUNCHER_FILENAME)
            putExtra(
                Intent.EXTRA_TEXT,
                "Save $LAUNCHER_FILENAME on your Windows PC and double-click it to connect 5+ phones at ultra speed."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }.getOrNull()
}

data class PcQrPairingPayload(
    val host: String,
    val pin: String,
    val tcpPort: Int = LanProtocol.DEFAULT_TCP_PORT,
    val udpPort: Int = LanProtocol.DEFAULT_UDP_PORT,
    val name: String = ""
)

object PcQrCodec {
    fun buildPairingUri(
        host: String,
        pin: String,
        tcpPort: Int = LanProtocol.DEFAULT_TCP_PORT,
        udpPort: Int = LanProtocol.DEFAULT_UDP_PORT,
        name: String = ""
    ): String {
        val builder = Uri.Builder()
            .scheme("a2zpc")
            .authority("connect")
            .appendQueryParameter("host", host.trim())
            .appendQueryParameter("pin", pin.trim())
            .appendQueryParameter("tcp", tcpPort.toString())
            .appendQueryParameter("udp", udpPort.toString())
        if (name.isNotBlank()) {
            builder.appendQueryParameter("name", name.trim())
        }
        return builder.build().toString()
    }

    fun parsePairingPayload(raw: String): PcQrPairingPayload? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("a2zpc://", ignoreCase = true) || trimmed.startsWith("a2zgame://", ignoreCase = true)) {
            return runCatching {
                val uri = Uri.parse(trimmed)
                val host = (uri.getQueryParameter("host") ?: uri.getQueryParameter("pc")).orEmpty().trim()
                if (!LanProtocol.isAllowedPrivateHost(host)) return null
                val pin = uri.getQueryParameter("pin").orEmpty().filter { it.isDigit() }.take(6)
                val tcp = uri.getQueryParameter("tcp")?.toIntOrNull()?.takeIf { it in 1024..65535 }
                    ?: LanProtocol.DEFAULT_TCP_PORT
                val udp = uri.getQueryParameter("udp")?.toIntOrNull()?.takeIf { it in 1024..65535 }
                    ?: LanProtocol.DEFAULT_UDP_PORT
                val name = (uri.getQueryParameter("name") ?: uri.getQueryParameter("room")).orEmpty().trim()
                PcQrPairingPayload(host = host, pin = pin, tcpPort = tcp, udpPort = udp, name = name)
            }.getOrNull()
        }
        // Fallback: ip:pin or ip:port:pin
        val parts = trimmed.split(":")
        val hostCandidate = parts.getOrNull(0)?.trim().orEmpty()
        if (LanProtocol.isAllowedPrivateHost(hostCandidate)) {
            val second = parts.getOrNull(1)?.trim().orEmpty()
            val third = parts.getOrNull(2)?.trim().orEmpty()
            if (third.length >= 4 && third.all { it.isDigit() }) {
                val tcp = second.toIntOrNull()?.takeIf { it in 1024..65535 } ?: LanProtocol.DEFAULT_TCP_PORT
                return PcQrPairingPayload(host = hostCandidate, pin = third.take(6), tcpPort = tcp)
            }
            if (second.length in 4..6 && second.all { it.isDigit() }) {
                return PcQrPairingPayload(host = hostCandidate, pin = second)
            }
        }
        return null
    }
}
