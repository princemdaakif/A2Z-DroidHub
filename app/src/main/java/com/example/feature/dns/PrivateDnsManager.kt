package com.example.feature.dns

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Immutable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class SystemPrivateDnsStatus(
    val modeRaw: String = "opportunistic",
    val hostname: String = "",
    val modeLabel: String = "Automatic"
) {
    val isHostnameActive: Boolean
        get() = modeRaw.equals("hostname", ignoreCase = true) && hostname.isNotBlank()
}

/**
 * Read-only Private DNS status reader, clipboard helper, DoT speed tester, and
 * system Network Settings launcher. Never uses WRITE_SECURE_SETTINGS or ADB.
 */
@Singleton
class PrivateDnsManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val hostnameRegex = Regex(
        "^(?=.{3,253}$)(?!-)[a-zA-Z0-9-]{1,63}(?<!-)(\\.[a-zA-Z0-9-]{1,63})+$"
    )

    fun readCurrentStatus(): SystemPrivateDnsStatus {
        val mode = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        }.getOrNull().orEmpty().ifBlank { "opportunistic" }

        val host = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        }.getOrNull().orEmpty().trim()

        val label = when (mode.lowercase()) {
            "hostname" -> "Private DNS provider"
            "off" -> "Off"
            "opportunistic" -> "Automatic"
            else -> mode.replaceFirstChar { it.uppercase() }
        }
        return SystemPrivateDnsStatus(modeRaw = mode, hostname = host, modeLabel = label)
    }

    fun isValidHostname(raw: String): Boolean = DnsPresets.isValidHostname(raw)

    fun copyHostnameToClipboard(hostname: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Private DNS hostname", hostname))
    }

    /**
     * Opens Android Network & Internet settings with safe fallback to main Settings.
     */
    fun openNetworkSettings() {
        val wirelessIntent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching {
            context.startActivity(wirelessIntent)
            true
        }.getOrDefault(false)

        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    /**
     * Measures DNS-over-TLS TCP handshake latency on port 853 (returns null if unreachable).
     */
    suspend fun measureDoTLatencyMs(hostname: String): Long? = withContext(Dispatchers.IO) {
        if (hostname.isBlank()) return@withContext null
        runCatching {
            val startNs = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(hostname, 853), 2500)
            }
            ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        }.getOrNull()
    }
}
