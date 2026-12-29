package com.example.feature.tvremote

import com.example.feature.tvremote.bluetooth.BluetoothTvEngine
import com.example.feature.tvremote.ir.IrRemoteEngine
import com.example.feature.tvremote.wifi.WifiTvEngine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates Priority 1 (IR) → Priority 2 (Wi-Fi) → Priority 3 (Bluetooth HID)
 * transport selection and command routing.
 */
@Singleton
class TvRemoteCoordinator @Inject constructor(
    private val irEngine: IrRemoteEngine,
    private val wifiEngine: WifiTvEngine,
    private val bluetoothEngine: BluetoothTvEngine
) {
    fun pickBestCandidate(
        candidates: List<TvDeviceCandidate>,
        hasBuiltInIr: Boolean
    ): TvDeviceCandidate? {
        val eligible = candidates.filter { candidate ->
            when (candidate.transport) {
                TvTransport.IR -> hasBuiltInIr
                TvTransport.WIFI -> candidate.isVerifiedInteractive
                TvTransport.BLUETOOTH -> candidate.isVerifiedInteractive
            }
        }
        return eligible.minByOrNull { it.transport.priority }
            ?: candidates.minByOrNull { it.transport.priority }
    }

    suspend fun connect(
        profile: SavedTvProfile,
        savedToken: String?,
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult = when (profile.transport) {
        TvTransport.IR -> {
            val hw = irEngine.inspectHardware()
            if (hw.hasBuiltInIr) {
                onStateChanged(TvConnectionState.READY_IR, "IR ready for ${profile.brand.displayName}")
                TvCommandResult(true, "IR blaster ready (${profile.brand.displayName})")
            } else if (hw.externalUsbIrDevices.isNotEmpty()) {
                val msg = "USB-C IR dongle detected, requires vendor app/driver. Try Wi-Fi or Bluetooth."
                onStateChanged(TvConnectionState.UNSUPPORTED, msg)
                TvCommandResult(false, msg, isUnsupported = true)
            } else {
                val msg = "No built-in IR blaster detected. Use Wi-Fi or Bluetooth for Smart TVs."
                onStateChanged(TvConnectionState.UNSUPPORTED, msg)
                TvCommandResult(false, msg, isUnsupported = true)
            }
        }

        TvTransport.WIFI -> wifiEngine.connect(profile, savedToken, onStateChanged, onTokenIssued)
        TvTransport.BLUETOOTH -> bluetoothEngine.connect(profile, onStateChanged)
    }

    suspend fun sendCommand(profile: SavedTvProfile, command: TvCommand): TvCommandResult =
        when (profile.transport) {
            TvTransport.IR -> irEngine.transmit(profile.brand, command, profile.codeSetIndex)
            TvTransport.WIFI -> wifiEngine.sendCommand(command)
            TvTransport.BLUETOOTH -> bluetoothEngine.sendCommand(command)
        }

    suspend fun sendText(profile: SavedTvProfile, text: String): TvCommandResult =
        when (profile.transport) {
            TvTransport.IR -> TvCommandResult(false, "IR remotes do not support text typing.", isUnsupported = true)
            TvTransport.WIFI -> wifiEngine.sendText(text)
            TvTransport.BLUETOOTH -> bluetoothEngine.sendText(text)
        }

    suspend fun sendPointerMove(profile: SavedTvProfile, dx: Float, dy: Float): TvCommandResult =
        when (profile.transport) {
            TvTransport.IR -> TvCommandResult(false, "IR remotes do not support touchpad pointer.", isUnsupported = true)
            TvTransport.WIFI -> wifiEngine.sendPointerMove(dx, dy)
            TvTransport.BLUETOOTH -> bluetoothEngine.sendPointerMove(dx, dy)
        }

    suspend fun sendPointerClick(profile: SavedTvProfile): TvCommandResult =
        when (profile.transport) {
            TvTransport.IR -> irEngine.transmit(profile.brand, TvCommand.OK, profile.codeSetIndex)
            TvTransport.WIFI -> wifiEngine.sendPointerClick()
            TvTransport.BLUETOOTH -> bluetoothEngine.sendPointerClick()
        }

    suspend fun launchApp(profile: SavedTvProfile, app: TvQuickApp): TvCommandResult =
        when (profile.transport) {
            TvTransport.WIFI -> wifiEngine.launchApp(app)
            TvTransport.IR -> TvCommandResult(false, "App shortcuts require a Wi-Fi Smart TV connection.", isUnsupported = true)
            TvTransport.BLUETOOTH -> TvCommandResult(false, "App shortcuts work over Wi-Fi (Roku, Samsung, LG, Sony, Android TV).", isUnsupported = true)
        }

    suspend fun launchDeepLink(profile: SavedTvProfile, request: TvDeepLinkRequest): TvCommandResult =
        when (profile.transport) {
            TvTransport.WIFI -> wifiEngine.launchDeepLink(request)
            TvTransport.IR -> TvCommandResult(false, "Deep linking requires a Wi-Fi Smart TV connection.", isUnsupported = true)
            TvTransport.BLUETOOTH -> TvCommandResult(false, "Deep linking works over Wi-Fi (Samsung, LG, Roku, Sony, Android TV).", isUnsupported = true)
        }

    fun getVerifiedCertFingerprint(): String? = wifiEngine.getVerifiedCertFingerprint()

    suspend fun submitPairingPin(pin: String): TvCommandResult =
        wifiEngine.submitPairingPin(pin)

    fun capabilitiesFor(profile: SavedTvProfile?): TvCapabilities {
        if (profile == null) return TvCapabilities()
        return TvCapabilities(
            power = true,
            volume = true,
            channel = true,
            dpad = true,
            media = true,
            keypad = true,
            sourceInput = true,
            touchpad = profile.supportsTouchpad || profile.protocol.supportsTouchpad,
            textInput = profile.supportsText || profile.protocol.supportsText,
            voiceInput = profile.supportsText || profile.protocol.supportsText
        )
    }

    fun disconnectAll() {
        wifiEngine.disconnect()
        bluetoothEngine.disconnect()
    }
}
