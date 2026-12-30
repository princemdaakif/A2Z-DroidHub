package com.example.feature.tools.pchid

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BtLogEntry(
    val category: String,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class BtDiagnosticsSnapshot(
    val androidRelease: String,
    val sdkInt: Int,
    val brand: String,
    val model: String,
    val hidSupported: Boolean,
    val appRegistered: Boolean,
    val discoverableActive: Boolean
)

enum class BtPairingStep(val index: Int, val label: String) {
    IDLE(0, "Ready to pair"),
    DISCOVERABLE(1, "Make phone discoverable (5 min)"),
    WAITING_PC(2, "On your PC: Settings > Bluetooth & devices > Add device > Bluetooth > choose this phone"),
    PAIRING_REQUEST(3, "Confirm pairing request & watch bond state"),
    CONNECTING_HID(4, "Connecting keyboard & mouse profile"),
    TESTING_KEY(5, "Sending test key to confirm"),
    CONNECTED(6, "Connected & verified"),
    FAILED(7, "Pairing failed")
}

/**
 * Pure-Kotlin helpers for Bluetooth HID pairing diagnostics, log formatting,
 * and failure/fallback decisions so unit tests can exercise every branch without hardware.
 */
object BluetoothPairingFormatter {

    // Standard Android BluetoothDevice.PAIRING_VARIANT_* integer constants
    private const val VARIANT_PIN = 0
    private const val VARIANT_PASSKEY = 1
    private const val VARIANT_PASSKEY_CONFIRMATION = 2
    private const val VARIANT_CONSENT = 3
    private const val VARIANT_DISPLAY_PASSKEY = 4
    private const val VARIANT_DISPLAY_PIN = 5
    private const val VARIANT_OOB_CONSENT = 6
    private const val VARIANT_PIN_16_DIGITS = 7

    fun formatPairingVariant(variant: Int): String = when (variant) {
        VARIANT_PIN -> "PIN"
        VARIANT_PASSKEY -> "PASSKEY"
        VARIANT_PASSKEY_CONFIRMATION -> "PASSKEY_CONFIRMATION (numeric match)"
        VARIANT_CONSENT -> "CONSENT"
        VARIANT_DISPLAY_PASSKEY -> "DISPLAY_PASSKEY"
        VARIANT_DISPLAY_PIN -> "DISPLAY_PIN"
        VARIANT_OOB_CONSENT -> "OOB_CONSENT"
        VARIANT_PIN_16_DIGITS -> "PIN_16_DIGITS"
        else -> "UNKNOWN($variant)"
    }

    fun formatBondState(state: Int): String = when (state) {
        10 -> "BOND_NONE"
        11 -> "BOND_BONDING"
        12 -> "BOND_BONDED"
        else -> "BOND_STATE($state)"
    }

    fun formatHidConnectionState(state: Int): String = when (state) {
        0 -> "DISCONNECTED"
        1 -> "CONNECTING"
        2 -> "CONNECTED"
        3 -> "DISCONNECTING"
        else -> "STATE($state)"
    }

    fun shouldSuggestWifiUltra(failureCount: Int, hidSupported: Boolean): Boolean {
        return !hidSupported || failureCount >= 2
    }

    fun isExternalSettingsPairing(inAppPairingActive: Boolean, bondState: Int): Boolean {
        return !inAppPairingActive && bondState == 11 // BOND_BONDING
    }

    fun formatLogs(entries: List<BtLogEntry>, diag: BtDiagnosticsSnapshot?): String {
        val sb = StringBuilder()
        if (diag != null) {
            sb.appendLine("=== Diagnostics ===")
            sb.appendLine("Android: ${diag.androidRelease} (SDK ${diag.sdkInt})")
            sb.appendLine("Phone: ${diag.brand} ${diag.model}".trim())
            sb.appendLine("HID Supported: ${if (diag.hidSupported) "Yes" else "No"}")
            sb.appendLine("HID App Registered: ${if (diag.appRegistered) "Yes" else "No"}")
            sb.appendLine("Discoverable: ${if (diag.discoverableActive) "Active" else "Off"}")
            sb.appendLine()
        }
        sb.appendLine("=== Bluetooth Log ===")
        if (entries.isEmpty()) {
            sb.append("No events logged yet.")
        } else {
            val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
            entries.forEach { e ->
                sb.appendLine("[${fmt.format(Date(e.timestampMs))}] [${e.category}] ${e.message}")
            }
        }
        return sb.toString().trimEnd()
    }
}
