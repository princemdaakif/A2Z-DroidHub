package com.example.feature.tools.pcmonitor

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
class PcMonitorViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(PcMonitorUiState())
    val uiState: StateFlow<PcMonitorUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var streamJob: Job? = null
    private var exportJob: Job? = null

    fun scanNetwork() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            _uiState.update { it.copy(isDiscovering = true) }
            try {
                val found = PcMonitorClient.discoverPcsOnLan(
                    discoveryPort = PcMonitorUiState.DISCOVERY_PORT
                )
                _uiState.update { cur ->
                    val autoHost = if (cur.hostInput.isBlank() && found.isNotEmpty()) found.first().host else cur.hostInput
                    val autoPort = if (cur.hostInput.isBlank() && found.isNotEmpty()) found.first().port.toString() else cur.portInput
                    cur.copy(
                        isDiscovering = false,
                        discoveredPcs = found,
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

    fun selectDiscoveredPc(pc: DiscoveredPc) {
        _uiState.update {
            it.copy(
                hostInput = pc.host,
                portInput = pc.port.toString(),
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
                PcMonitorClient.exportWindowsHelperZip(context, uri) { p ->
                    _uiState.update { it.copy(exportProgress = p) }
                }
                _uiState.update {
                    it.copy(
                        isExportingHelper = false,
                        exportProgress = 1f,
                        infoMessage = "Helper saved. Extract the ZIP on your Windows PC and run Start-PC-Monitor.bat."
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
                        errorMessage = "Could not save helper ZIP (check free space or folder access): ${ioe.message}"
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
        val current = _uiState.value
        val host = current.hostInput.trim()
        if (host.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Pick your PC from the list or enter its local IP address") }
            return
        }
        val port = current.portInput.toIntOrNull()
        if (port == null || port !in 1..65535) {
            _uiState.update { it.copy(errorMessage = "Enter a valid TCP port (default 48720)") }
            return
        }
        if (current.pairingCode.length != 6) {
            _uiState.update { it.copy(errorMessage = "Enter the 6-digit pairing code shown on your PC") }
            return
        }

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    connectionState = PcMonitorConnectionState.CONNECTING,
                    errorMessage = null,
                    infoMessage = null
                )
            }
            try {
                PcMonitorClient.connectAndStream(
                    host = host,
                    port = port,
                    pairingCode = current.pairingCode,
                    onConnected = { confirmedPcName ->
                        _uiState.update { st ->
                            st.copy(
                                connectionState = PcMonitorConnectionState.CONNECTED,
                                snapshot = st.snapshot ?: PcTelemetrySnapshot(pcName = confirmedPcName)
                            )
                        }
                    },
                    onSnapshot = { snap ->
                        _uiState.update { st ->
                            st.copy(
                                connectionState = PcMonitorConnectionState.CONNECTED,
                                snapshot = snap
                            )
                        }
                    }
                )
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null
                    )
                }
                throw ce
            } catch (authErr: PcMonitorAuthException) {
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null,
                        errorMessage = "${authErr.message}. Check the 6-digit code in the helper window."
                    )
                }
            } catch (_: UnknownHostException) {
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null,
                        errorMessage = "Unknown PC address \"$host\". Make sure phone and PC are on the same Wi-Fi or USB tether."
                    )
                }
            } catch (_: ConnectException) {
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null,
                        errorMessage = "Could not reach PC at $host:$port. Start Start-PC-Monitor.bat and allow Windows Firewall on Private network."
                    )
                }
            } catch (_: NoRouteToHostException) {
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null,
                        errorMessage = "No route to $host. Connect both devices to the same Wi-Fi or USB tether."
                    )
                }
            } catch (_: SocketTimeoutException) {
                val wasConnected = _uiState.value.connectionState == PcMonitorConnectionState.CONNECTED
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null,
                        errorMessage = if (wasConnected) {
                            "Lost connection to PC (timed out). Check Wi-Fi and the helper window."
                        } else {
                            "Connection timed out waiting for $host:$port. Check Windows Firewall."
                        }
                    )
                }
            } catch (_: EOFException) {
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null,
                        errorMessage = "PC helper closed the connection."
                    )
                }
            } catch (sec: SecurityException) {
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null,
                        errorMessage = "Encrypted verification failed: ${sec.message}"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        connectionState = PcMonitorConnectionState.DISCONNECTED,
                        snapshot = null,
                        errorMessage = e.message ?: "Connection lost"
                    )
                }
            }
        }
    }

    fun disconnect() {
        streamJob?.cancel()
        streamJob = null
        _uiState.update {
            it.copy(
                connectionState = PcMonitorConnectionState.DISCONNECTED,
                snapshot = null
            )
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    override fun onCleared() {
        scanJob?.cancel()
        streamJob?.cancel()
        exportJob?.cancel()
        super.onCleared()
    }
}
