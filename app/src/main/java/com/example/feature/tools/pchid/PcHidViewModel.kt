package com.example.feature.tools.pchid

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Bluetooth PC Keyboard & Mouse tool.
 * Strictly avoids logging typed characters or key events.
 */
@HiltViewModel
class PcHidViewModel @Inject constructor(
    @ApplicationContext context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(PcHidUiState())
    val uiState: StateFlow<PcHidUiState> = _uiState.asStateFlow()

    private val controller = BluetoothHidController(context) { status, detail, computers, otherDevices, connected, suggestRepairHelp ->
        _uiState.update { prev ->
            val disconnectedNow = prev.connectedAddress != null && connected == null
            prev.copy(
                supportStatus = status,
                statusDetail = detail,
                pairedComputers = computers,
                otherPairedDevices = otherDevices,
                connectedAddress = connected?.address,
                connectedName = connected?.name,
                activeModifiers = if (disconnectedNow) 0 else prev.activeModifiers,
                showRepairHelp = if (connected != null) false else (prev.showRepairHelp || suggestRepairHelp),
                errorMessage = if (suggestRepairHelp && detail.isNotBlank()) detail else prev.errorMessage
            )
        }
    }

    private val heldKeys = linkedSetOf<Int>()
    private var heldMouseButtons = 0

    fun ensureStarted() {
        controller.start()
    }

    fun hasConnectPermission(): Boolean = controller.hasConnectPermission()
    fun hasAdvertisePermission(): Boolean = controller.hasAdvertisePermission()

    fun refreshDevices() {
        controller.start()
        controller.refreshPairedComputers()
    }

    fun selectTab(tab: HidControlTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggleOtherDevices() {
        _uiState.update { it.copy(showOtherDevices = !it.showOtherDevices) }
    }

    fun toggleRepairHelp() {
        _uiState.update { it.copy(showRepairHelp = !it.showRepairHelp) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun connectTo(pc: PairedPcInfo) {
        if (!_uiState.value.isHidReady) {
            _uiState.update { it.copy(errorMessage = _uiState.value.statusDetail.ifBlank { "Bluetooth HID is not ready." }) }
            return
        }
        val started = controller.connect(pc.address)
        if (!started) {
            _uiState.update {
                it.copy(
                    showRepairHelp = true,
                    errorMessage = "Could not connect to ${pc.name}. If it shows a Phone icon on PC, remove it on Windows and re-pair from this screen."
                )
            }
        }
    }

    fun disconnect() {
        releaseAllInputs()
        controller.disconnect()
    }

    fun toggleModifier(mask: Int) {
        if (!_uiState.value.isConnected) return
        val next = _uiState.value.activeModifiers xor mask
        _uiState.update { it.copy(activeModifiers = next) }
        controller.sendKeyboardReport(next, heldKeys)
    }

    fun tapKey(usageCode: Int, extraModifier: Int = 0) {
        if (!_uiState.value.isConnected || usageCode <= 0) return
        val mods = _uiState.value.activeModifiers or extraModifier
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendKeyboardReport(mods, listOf(usageCode))
            delay(KEY_TAP_MS)
            controller.sendKeyboardReport(0, emptyList())
        }
        if (_uiState.value.activeModifiers != 0) {
            _uiState.update { it.copy(activeModifiers = 0) }
        }
    }

    fun moveMouse(dx: Int, dy: Int) {
        if (!_uiState.value.isConnected) return
        if (dx == 0 && dy == 0) return
        controller.sendMouseReport(heldMouseButtons, dx, dy, 0)
    }

    fun scrollMouse(wheelDelta: Int) {
        if (!_uiState.value.isConnected || wheelDelta == 0) return
        controller.sendMouseReport(heldMouseButtons, 0, 0, wheelDelta)
    }

    fun clickMouse(buttonMask: Int) {
        if (!_uiState.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendMouseReport(buttonMask, 0, 0, 0)
            delay(MOUSE_CLICK_MS)
            controller.sendMouseReport(heldMouseButtons, 0, 0, 0)
        }
    }

    fun setMouseButton(buttonMask: Int, pressed: Boolean) {
        if (!_uiState.value.isConnected) return
        heldMouseButtons = if (pressed) {
            heldMouseButtons or buttonMask
        } else {
            heldMouseButtons and buttonMask.inv()
        }
        controller.sendMouseReport(heldMouseButtons, 0, 0, 0)
    }

    fun tapMedia(usageCode: Int) {
        if (!_uiState.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendConsumerReport(usageCode)
            delay(MEDIA_TAP_MS)
            controller.sendConsumerReport(0)
        }
    }

    /** Immediately releases every key, modifier, mouse button, and media button. */
    fun releaseAllInputs() {
        heldKeys.clear()
        heldMouseButtons = 0
        _uiState.update { it.copy(activeModifiers = 0) }
        controller.releaseAllInputs()
    }

    override fun onCleared() {
        releaseAllInputs()
        controller.shutdown()
        super.onCleared()
    }

    companion object {
        private const val KEY_TAP_MS = 18L
        private const val MOUSE_CLICK_MS = 24L
        private const val MEDIA_TAP_MS = 35L
    }
}
