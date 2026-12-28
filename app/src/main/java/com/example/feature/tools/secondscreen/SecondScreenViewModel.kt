package com.example.feature.tools.secondscreen

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.tools.pcmonitor.PcMonitorAuthException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject

@HiltViewModel
class SecondScreenViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(SecondScreenUiState())
    val uiState: StateFlow<SecondScreenUiState> = _uiState.asStateFlow()

    private val _currentFrame = MutableStateFlow<Bitmap?>(null)
    val currentFrame: StateFlow<Bitmap?> = _currentFrame.asStateFlow()

    private var scanJob: Job? = null
    private var streamJob: Job? = null
    private var exportJob: Job? = null
    private var commandChannel: Channel<String>? = null

    fun scanNetwork() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            _uiState.update { it.copy(isDiscovering = true) }
            try {
                val hosts = SecondScreenClient.discoverHostsOnLan(
                    discoveryPort = SecondScreenUiState.DISCOVERY_PORT
                )
                _uiState.update { cur ->
                    val autoHost = if (cur.hostInput.isBlank() && hosts.isNotEmpty()) hosts.first().host else cur.hostInput
                    val autoPort = if (cur.hostInput.isBlank() && hosts.isNotEmpty()) hosts.first().port.toString() else cur.portInput
                    cur.copy(
                        isDiscovering = false,
                        discoveredHosts = hosts,
                        hostInput = autoHost,
                        portInput = autoPort
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isDiscovering = false) }
            }
        }
    }

    fun selectHost(host: DiscoveredScreenHost) {
        _uiState.update {
            it.copy(
                hostInput = host.host,
                portInput = host.port.toString(),
                errorMessage = null
            )
        }
    }

    fun updateHostInput(host: String) {
        _uiState.update { it.copy(hostInput = host.trim(), errorMessage = null) }
    }

    fun updatePortInput(port: String) {
        val clean = port.filter { it.isDigit() }.take(5)
        _uiState.update { it.copy(portInput = clean, errorMessage = null) }
    }

    fun updatePairingCode(input: String) {
        val digits = input.filter { it.isDigit() }.take(6)
        _uiState.update { it.copy(pairingCode = digits, errorMessage = null) }
    }

    fun setQuality(quality: SecondScreenQuality) {
        _uiState.update { it.copy(quality = quality) }
        if (_uiState.value.isConnected) {
            commandChannel?.trySend(SecondScreenClient.buildQualityCommandJson(quality))
        }
    }

    fun toggleInputMode() {
        _uiState.update {
            it.copy(
                inputMode = if (it.inputMode == SecondScreenInputMode.DIRECT_TOUCH) {
                    SecondScreenInputMode.TRACKPAD
                } else {
                    SecondScreenInputMode.DIRECT_TOUCH
                }
            )
        }
    }

    fun sendTouchAction(action: String, nx: Float, ny: Float, scrollDelta: Int = 0) {
        if (!_uiState.value.isConnected) return
        commandChannel?.trySend(SecondScreenClient.buildTouchCommandJson(action, nx, ny, scrollDelta))
    }

    fun exportHelperZip(uri: Uri) {
        if (exportJob?.isActive == true) return
        exportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExportingHelper = true,
                    exportProgress = 0f,
                    errorMessage = null,
                    infoMessage = null
                )
            }
            try {
                SecondScreenClient.exportHelperZip(context, uri) { p ->
                    _uiState.update { it.copy(exportProgress = p) }
                }
                _uiState.update {
                    it.copy(
                        isExportingHelper = false,
                        exportProgress = 1f,
                        infoMessage = "Helper saved. Unzip on Windows and run Start-Second-Screen.bat."
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(
                        isExportingHelper = false,
                        exportProgress = 0f,
                        infoMessage = "Helper export cancelled"
                    )
                }
                throw ce
            } catch (ioe: IOException) {
                _uiState.update {
                    it.copy(
                        isExportingHelper = false,
                        exportProgress = 0f,
                        errorMessage = "Could not save helper ZIP (check free space): ${ioe.message}"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExportingHelper = false,
                        exportProgress = 0f,
                        errorMessage = e.message ?: "Failed to save Windows helper"
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
    }

    fun connect() {
        val cur = _uiState.value
        val host = cur.hostInput.trim()
        if (host.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Pick your PC or enter its Wi-Fi / USB tether IP address") }
            return
        }
        val port = cur.portInput.toIntOrNull()
        if (port == null || port !in 1..65535) {
            _uiState.update { it.copy(errorMessage = "Enter a valid TCP port (default 48730)") }
            return
        }
        if (cur.pairingCode.length != 6) {
            _uiState.update { it.copy(errorMessage = "Enter the 6-digit pairing code shown on your PC") }
            return
        }

        disconnect()
        val channel = Channel<String>(capacity = 64)
        commandChannel = channel

        streamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    connectionState = SecondScreenConnectionState.CONNECTING,
                    errorMessage = null,
                    infoMessage = null
                )
            }
            try {
                SecondScreenClient.connectAndStream(
                    host = host,
                    port = port,
                    pairingCode = cur.pairingCode,
                    initialQuality = cur.quality,
                    commandChannel = channel,
                    onConnected = { info ->
                        _uiState.update { st ->
                            st.copy(
                                connectionState = SecondScreenConnectionState.CONNECTED,
                                sessionInfo = info
                            )
                        }
                    },
                    onFrame = { bmp, w, h, isExt, fps ->
                        _currentFrame.value = bmp
                        _uiState.update { st ->
                            val curInfo = st.sessionInfo
                            if (curInfo != null) {
                                st.copy(
                                    connectionState = SecondScreenConnectionState.CONNECTED,
                                    sessionInfo = curInfo.copy(
                                        width = w,
                                        height = h,
                                        isExtended = isExt,
                                        fps = fps
                                    )
                                )
                            } else st
                        }
                    }
                )
            } catch (ce: CancellationException) {
                resetDisconnected(error = null)
                throw ce
            } catch (authErr: PcMonitorAuthException) {
                resetDisconnected("${authErr.message}. Check the 6-digit code in the helper window.")
            } catch (_: UnknownHostException) {
                resetDisconnected("Unknown PC address \"$host\". Connect phone & PC to the same Wi-Fi or USB tether.")
            } catch (_: ConnectException) {
                resetDisconnected("Could not reach PC at $host:$port. Run Start-Second-Screen.bat and allow Private firewall.")
            } catch (_: NoRouteToHostException) {
                resetDisconnected("No route to $host. Check Wi-Fi or USB tethering.")
            } catch (_: SocketTimeoutException) {
                val wasConnected = _uiState.value.connectionState == SecondScreenConnectionState.CONNECTED
                resetDisconnected(
                    if (wasConnected) "Lost connection to PC (timed out)."
                    else "Connection timed out waiting for $host:$port. Check Windows Firewall."
                )
            } catch (_: EOFException) {
                resetDisconnected("PC helper closed the display stream.")
            } catch (sec: SecurityException) {
                resetDisconnected("Encrypted verification failed: ${sec.message}")
            } catch (e: Exception) {
                resetDisconnected(e.message ?: "Display stream disconnected")
            } finally {
                channel.close()
                if (commandChannel === channel) commandChannel = null
            }
        }
    }

    private fun resetDisconnected(error: String?) {
        _currentFrame.value = null
        _uiState.update {
            it.copy(
                connectionState = SecondScreenConnectionState.DISCONNECTED,
                sessionInfo = null,
                errorMessage = error
            )
        }
    }

    fun disconnect() {
        streamJob?.cancel()
        streamJob = null
        commandChannel?.close()
        commandChannel = null
        _currentFrame.value = null
        _uiState.update {
            it.copy(
                connectionState = SecondScreenConnectionState.DISCONNECTED,
                sessionInfo = null
            )
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    override fun onCleared() {
        scanJob?.cancel()
        disconnect()
        exportJob?.cancel()
        super.onCleared()
    }
}
