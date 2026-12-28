package com.example.feature.tools.pchid

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * ViewModel for the Bluetooth PC Keyboard & Mouse tool.
 * Privacy guarantee: never logs, stores, or inspects typed characters or text.
 * Safety guarantee: releases every held key, modifier, and mouse button on leave or disconnect.
 */
@HiltViewModel
class PcHidViewModel @Inject constructor(
    @ApplicationContext context: Context
) : ViewModel() {

    private val prefsRepo = PcHidPreferencesRepository(context)
    private val hasGyroscope: Boolean =
        (context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
            ?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

    private val _uiState = MutableStateFlow(
        PcHidUiState(
            hasGyroscope = hasGyroscope,
            settings = prefsRepo.loadSettings(),
            customButtons = prefsRepo.loadCustomButtons()
        )
    )
    val uiState: StateFlow<PcHidUiState> = _uiState.asStateFlow()

    private var autoConnectAttempted = false
    private var startedOnce = false

    private val controller: BluetoothHidController = BluetoothHidController(
        context = context,
        onNumLockChanged = { numLock ->
            _uiState.update { it.copy(numLockState = numLock) }
        },
        onStateChanged = { status, detail, computers, otherDevices, connected, suggestRepairHelp ->
            var shouldTryAutoConnectAddress: String? = null
            _uiState.update { prev ->
                val disconnectedNow = prev.connectedAddress != null && connected == null
                val updatedSettings = if (connected != null && prev.settings.lastConnectedAddress != connected.address) {
                    val nextSettings = prev.settings.copy(lastConnectedAddress = connected.address)
                    prefsRepo.saveSettings(nextSettings)
                    nextSettings
                } else {
                    prev.settings
                }

                if (!autoConnectAttempted &&
                    status == HidSupportStatus.SUPPORTED &&
                    connected == null &&
                    updatedSettings.autoConnect &&
                    updatedSettings.lastConnectedAddress.isNotBlank()
                ) {
                    val target = (computers + otherDevices).firstOrNull {
                        it.address == updatedSettings.lastConnectedAddress && !it.isConnecting
                    }
                    if (target != null) {
                        autoConnectAttempted = true
                        shouldTryAutoConnectAddress = target.address
                    }
                }

                if (disconnectedNow) {
                    clearInputTracking()
                }

                prev.copy(
                    supportStatus = status,
                    statusDetail = detail,
                    pairedComputers = computers,
                    otherPairedDevices = otherDevices,
                    connectedAddress = connected?.address,
                    connectedName = connected?.name,
                    activeModifiers = if (disconnectedNow) 0 else prev.activeModifiers,
                    numLockState = if (connected == null) null else prev.numLockState,
                    subScreenStack = if (disconnectedNow) emptyList() else prev.subScreenStack,
                    isSendingText = if (disconnectedNow) false else prev.isSendingText,
                    presentationTimerRunning = if (disconnectedNow) false else prev.presentationTimerRunning,
                    settings = updatedSettings,
                    localDeviceName = controller.localPhoneName(),
                    showRepairHelp = if (connected != null) false else (prev.showRepairHelp || suggestRepairHelp),
                    errorMessage = if (suggestRepairHelp && detail.isNotBlank()) detail else prev.errorMessage
                )
            }
            if (disconnectedNowCleanupNeeded(connected)) {
                textSendJob?.cancel()
                timerJob?.cancel()
            }
            shouldTryAutoConnectAddress?.let { addr ->
                controller.connect(addr)
            }
        }
    )

    private val heldKeys = linkedSetOf<Int>()
    private var heldModifierBits = 0
    private var latchedModifierBits = 0
    private var heldMouseButtons = 0

    private var mouseRemainderX = 0f
    private var mouseRemainderY = 0f
    private var scrollRemainder = 0f

    private var textSendJob: Job? = null
    private var timerJob: Job? = null

    private fun disconnectedNowCleanupNeeded(connected: PairedPcInfo?): Boolean =
        connected == null && (textSendJob?.isActive == true || timerJob?.isActive == true)

    private fun clearInputTracking() {
        heldKeys.clear()
        heldModifierBits = 0
        latchedModifierBits = 0
        heldMouseButtons = 0
        mouseRemainderX = 0f
        mouseRemainderY = 0f
        scrollRemainder = 0f
    }

    fun ensureStarted() {
        if (!startedOnce) {
            startedOnce = true
        }
        _uiState.update { it.copy(localDeviceName = controller.localPhoneName()) }
        controller.start()
    }

    fun hasConnectPermission(): Boolean = controller.hasConnectPermission()
    fun hasAdvertisePermission(): Boolean = controller.hasAdvertisePermission()

    fun refreshDevices() {
        _uiState.update { it.copy(localDeviceName = controller.localPhoneName()) }
        controller.start()
        controller.refreshPairedComputers()
    }

    fun selectTab(tab: HidControlTab) {
        releaseAllInputs()
        _uiState.update { it.copy(activeTab = tab, subScreenStack = emptyList()) }
    }

    fun openSubScreen(screen: PcHidSubScreen) {
        if (screen == PcHidSubScreen.AIR_MOUSE && !hasGyroscope) return
        releaseAllInputs()
        _uiState.update { state ->
            if (state.subScreenStack.lastOrNull() == screen) {
                state
            } else {
                state.copy(subScreenStack = state.subScreenStack + screen)
            }
        }
    }

    fun navigateSubScreenBack(): Boolean {
        val current = _uiState.value.subScreenStack
        if (current.isEmpty()) return false
        releaseAllInputs()
        _uiState.update { it.copy(subScreenStack = it.subScreenStack.dropLast(1)) }
        return true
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

    fun showInfo(message: String) {
        _uiState.update { it.copy(infoMessage = message) }
    }

    fun connectTo(pc: PairedPcInfo) {
        if (!_uiState.value.isHidReady) {
            _uiState.update { it.copy(errorMessage = _uiState.value.statusDetail.ifBlank { "Bluetooth HID is not ready." }) }
            return
        }
        autoConnectAttempted = true
        val started = controller.connect(pc.address)
        if (!started) {
            _uiState.update {
                it.copy(
                    showRepairHelp = true,
                    errorMessage = "Couldn't connect to ${pc.name}. Tap Pair new PC if needed."
                )
            }
        }
    }

    fun disconnect() {
        autoConnectAttempted = true
        releaseAllInputs()
        stopPresentationTimer()
        _uiState.update { it.copy(subScreenStack = emptyList()) }
        controller.disconnect()
    }

    // -------------------------------------------------------------------------
    // Keyboard & multi-touch modifier controls
    // -------------------------------------------------------------------------

    fun toggleModifier(mask: Int) {
        if (!_uiState.value.isConnected) return
        latchedModifierBits = latchedModifierBits xor mask
        val combined = heldModifierBits or latchedModifierBits
        _uiState.update { it.copy(activeModifiers = combined) }
        controller.sendKeyboardReport(combined, heldKeys)
    }

    fun setHeldModifier(mask: Int, pressed: Boolean) {
        if (!_uiState.value.isConnected) return
        heldModifierBits = if (pressed) {
            heldModifierBits or mask
        } else {
            heldModifierBits and mask.inv()
        }
        val combined = heldModifierBits or latchedModifierBits
        _uiState.update { it.copy(activeModifiers = combined) }
        controller.sendKeyboardReport(combined, heldKeys)
    }

    fun pressKey(usageCode: Int) {
        if (!_uiState.value.isConnected || usageCode !in 1..0x65) return
        heldKeys.add(usageCode)
        val combined = heldModifierBits or latchedModifierBits
        controller.sendKeyboardReport(combined, heldKeys)
    }

    fun releaseKey(usageCode: Int) {
        if (!_uiState.value.isConnected) return
        val removed = heldKeys.remove(usageCode)
        if (removed && heldKeys.isEmpty() && latchedModifierBits != 0) {
            latchedModifierBits = 0
            _uiState.update { it.copy(activeModifiers = heldModifierBits) }
        }
        controller.sendKeyboardReport(heldModifierBits or latchedModifierBits, heldKeys)
    }

    fun tapKey(usageCode: Int, extraModifier: Int = 0) {
        if (!_uiState.value.isConnected || usageCode <= 0) return
        val mods = heldModifierBits or latchedModifierBits or extraModifier
        if (latchedModifierBits != 0) {
            latchedModifierBits = 0
            _uiState.update { it.copy(activeModifiers = heldModifierBits) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendKeyboardReport(mods, heldKeys + usageCode)
            delay(KEY_TAP_MS)
            controller.sendKeyboardReport(heldModifierBits or latchedModifierBits, heldKeys)
        }
    }

    fun tapShortcut(modifiers: Int, usageCode: Int) {
        if (!_uiState.value.isConnected || usageCode <= 0) return
        latchedModifierBits = 0
        _uiState.update { it.copy(activeModifiers = heldModifierBits) }
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendKeyboardReport(modifiers, listOf(usageCode))
            delay(SHORTCUT_HOLD_MS)
            controller.sendKeyboardReport(heldModifierBits, heldKeys)
        }
    }

    /** Sends an ordered Windows sleep sequence (Win+X -> U -> S) after user confirmation. */
    fun triggerSleepSequence() {
        if (!_uiState.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendKeyboardReport(
                HidReportDescriptor.MOD_LEFT_GUI,
                listOf(HidReportDescriptor.usageForLetter('X'))
            )
            delay(65L)
            controller.sendKeyboardReport(0, emptyList())
            delay(260L)
            controller.sendKeyboardReport(0, listOf(HidReportDescriptor.usageForLetter('U')))
            delay(45L)
            controller.sendKeyboardReport(0, emptyList())
            delay(180L)
            controller.sendKeyboardReport(0, listOf(HidReportDescriptor.usageForLetter('S')))
            delay(45L)
            controller.sendKeyboardReport(0, emptyList())
        }
    }

    // -------------------------------------------------------------------------
    // Send text (US layout, never logged or saved)
    // -------------------------------------------------------------------------

    fun sendUsText(text: String) {
        if (!_uiState.value.isConnected || text.isEmpty()) return
        textSendJob?.cancel()
        val appendEnter = _uiState.value.settings.pressEnterAfterSending
        textSendJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSendingText = true) }
            var sentCount = 0
            var skippedCount = 0
            try {
                for (ch in text) {
                    if (!isActive || !_uiState.value.isConnected) break
                    if (ch == '\r') continue
                    val mapped = HidReportDescriptor.mapUsCharToHid(ch)
                    if (mapped == null) {
                        skippedCount++
                        continue
                    }
                    val (mod, usage) = mapped
                    controller.sendKeyboardReport(mod, listOf(usage))
                    delay(TEXT_KEY_DOWN_MS)
                    controller.sendKeyboardReport(0, emptyList())
                    delay(TEXT_KEY_GAP_MS)
                    sentCount++
                }
                if (isActive && _uiState.value.isConnected && appendEnter && (sentCount > 0 || skippedCount > 0)) {
                    controller.sendKeyboardReport(0, listOf(HidReportDescriptor.KEY_ENTER))
                    delay(TEXT_KEY_DOWN_MS)
                    controller.sendKeyboardReport(0, emptyList())
                }
                if (isActive && skippedCount > 0) {
                    _uiState.update {
                        it.copy(
                            infoMessage = "Typed $sentCount characters. Skipped $skippedCount non-US character(s)."
                        )
                    }
                }
            } finally {
                controller.sendKeyboardReport(0, emptyList())
                _uiState.update { it.copy(isSendingText = false) }
            }
        }
    }

    fun cancelSendingText() {
        textSendJob?.cancel()
        textSendJob = null
        controller.sendKeyboardReport(0, emptyList())
        _uiState.update { it.copy(isSendingText = false) }
    }

    // -------------------------------------------------------------------------
    // Mouse, trackpad, scroll & air mouse
    // -------------------------------------------------------------------------

    fun moveMouseScaled(rawDeltaX: Float, rawDeltaY: Float) {
        if (!_uiState.value.isConnected) return
        val speed = _uiState.value.settings.pointerSpeed
        val totalX = rawDeltaX * speed + mouseRemainderX
        val totalY = rawDeltaY * speed + mouseRemainderY
        val dx = totalX.roundToInt().coerceIn(-127, 127)
        val dy = totalY.roundToInt().coerceIn(-127, 127)
        mouseRemainderX = (totalX - dx).coerceIn(-1f, 1f)
        mouseRemainderY = (totalY - dy).coerceIn(-1f, 1f)
        if (dx != 0 || dy != 0) {
            controller.sendMouseReport(heldMouseButtons, dx, dy, 0)
        }
    }

    fun moveMouse(dx: Int, dy: Int) {
        if (!_uiState.value.isConnected) return
        if (dx == 0 && dy == 0) return
        controller.sendMouseReport(heldMouseButtons, dx, dy, 0)
    }

    fun resetMotionAccumulators() {
        mouseRemainderX = 0f
        mouseRemainderY = 0f
        scrollRemainder = 0f
    }

    fun scrollMouseSmooth(rawDeltaY: Float) {
        if (!_uiState.value.isConnected) return
        val settings = _uiState.value.settings
        val sign = if (settings.naturalScrolling) 1f else -1f
        val scaled = (rawDeltaY / 28f) * settings.scrollSpeed * sign + scrollRemainder
        val wheel = scaled.roundToInt().coerceIn(-127, 127)
        scrollRemainder = (scaled - wheel).coerceIn(-1f, 1f)
        if (wheel != 0) {
            controller.sendMouseReport(heldMouseButtons, 0, 0, wheel)
        }
    }

    fun scrollMouse(wheelDelta: Int) {
        if (!_uiState.value.isConnected || wheelDelta == 0) return
        controller.sendMouseReport(heldMouseButtons, 0, 0, wheelDelta)
    }

    fun zoomWheel(wheelStep: Int) {
        if (!_uiState.value.isConnected || wheelStep == 0) return
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendKeyboardReport(HidReportDescriptor.MOD_LEFT_CTRL, emptyList())
            delay(8L)
            controller.sendMouseReport(heldMouseButtons, 0, 0, wheelStep)
            delay(18L)
            controller.sendKeyboardReport(heldModifierBits or latchedModifierBits, heldKeys)
        }
    }

    fun clickMouse(buttonMask: Int) {
        if (!_uiState.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendMouseReport(heldMouseButtons or buttonMask, 0, 0, 0)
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

    // -------------------------------------------------------------------------
    // Media & Presentation timer
    // -------------------------------------------------------------------------

    fun tapMedia(usageCode: Int) {
        if (!_uiState.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            controller.sendConsumerReport(usageCode)
            delay(MEDIA_TAP_MS)
            controller.sendConsumerReport(0)
        }
    }

    fun togglePresentationTimer() {
        if (_uiState.value.presentationTimerRunning) {
            timerJob?.cancel()
            timerJob = null
            _uiState.update { it.copy(presentationTimerRunning = false) }
        } else {
            timerJob?.cancel()
            _uiState.update { it.copy(presentationTimerRunning = true) }
            timerJob = viewModelScope.launch {
                while (isActive) {
                    delay(1_000L)
                    _uiState.update { it.copy(presentationTimerSeconds = it.presentationTimerSeconds + 1L) }
                }
            }
        }
    }

    fun resetPresentationTimer() {
        timerJob?.cancel()
        timerJob = null
        _uiState.update { it.copy(presentationTimerSeconds = 0L, presentationTimerRunning = false) }
    }

    fun stopPresentationTimer() {
        timerJob?.cancel()
        timerJob = null
        _uiState.update { it.copy(presentationTimerRunning = false) }
    }

    // -------------------------------------------------------------------------
    // My buttons & Settings
    // -------------------------------------------------------------------------

    fun addOrUpdateCustomButton(button: CustomHidButton) {
        _uiState.update { prev ->
            val exists = prev.customButtons.any { it.id == button.id }
            val updated = if (exists) {
                prev.customButtons.map { if (it.id == button.id) button else it }
            } else {
                prev.customButtons + button
            }
            prefsRepo.saveCustomButtons(updated)
            prev.copy(customButtons = updated)
        }
    }

    fun deleteCustomButton(id: String) {
        _uiState.update { prev ->
            val updated = prev.customButtons.filterNot { it.id == id }
            prefsRepo.saveCustomButtons(updated)
            prev.copy(customButtons = updated)
        }
    }

    fun triggerCustomButton(button: CustomHidButton) {
        if (!_uiState.value.isConnected) return
        if (button.consumerUsage != 0) {
            tapMedia(button.consumerUsage)
        } else if (button.keyUsage != 0) {
            tapShortcut(button.modifiers, button.keyUsage)
        }
    }

    fun updateSettings(transform: (PcHidSettings) -> PcHidSettings) {
        _uiState.update { prev ->
            val next = transform(prev.settings)
            prefsRepo.saveSettings(next)
            prev.copy(settings = next)
        }
    }

    /** Immediately releases every key, modifier, mouse button, and media button. */
    fun releaseAllInputs() {
        textSendJob?.cancel()
        textSendJob = null
        clearInputTracking()
        _uiState.update { it.copy(activeModifiers = 0, isSendingText = false) }
        controller.releaseAllInputs()
    }

    override fun onCleared() {
        stopPresentationTimer()
        releaseAllInputs()
        controller.shutdown()
        super.onCleared()
    }

    companion object {
        private const val KEY_TAP_MS = 18L
        private const val SHORTCUT_HOLD_MS = 32L
        private const val MOUSE_CLICK_MS = 22L
        private const val MEDIA_TAP_MS = 32L
        private const val TEXT_KEY_DOWN_MS = 12L
        private const val TEXT_KEY_GAP_MS = 10L
    }
}
