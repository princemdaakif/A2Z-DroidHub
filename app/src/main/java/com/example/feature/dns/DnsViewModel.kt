package com.example.feature.dns

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class DnsGuideSheetState(
    val providerName: String,
    val hostname: String,
    val copiedCount: Int = 1
)

@Immutable
data class DnsUiState(
    val currentStatus: SystemPrivateDnsStatus = SystemPrivateDnsStatus(),
    val presets: List<DnsPreset> = DnsPresets.all,
    val latencyMs: Map<String, Long?> = emptyMap(),
    val isTestingSpeed: Boolean = false,
    val sortedBySpeed: Boolean = false,
    val customHostname: String = "",
    val customError: String? = null,
    val nextDnsConfigId: String = "",
    val activeGuideSheet: DnsGuideSheetState? = null,
    val snackbarMessage: String? = null
)

@HiltViewModel
class DnsViewModel @Inject constructor(
    private val dnsManager: PrivateDnsManager,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DnsUiState())
    val uiState: StateFlow<DnsUiState> = _uiState.asStateFlow()

    init {
        refreshStatus()
        viewModelScope.launch {
            val prefs = preferencesRepository.getSnapshot()
            _uiState.update {
                it.copy(
                    customHostname = prefs.customDnsHostname,
                    nextDnsConfigId = prefs.nextDnsId
                )
            }
        }
    }

    fun refreshStatus() {
        val status = dnsManager.readCurrentStatus()
        _uiState.update { it.copy(currentStatus = status) }
    }

    fun onNextDnsIdChanged(raw: String) {
        val sanitized = raw.trim().filter { it.isLetterOrDigit() || it == '-' }.take(24)
        _uiState.update { it.copy(nextDnsConfigId = sanitized) }
        viewModelScope.launch { preferencesRepository.setNextDnsId(sanitized) }
    }

    fun onCustomHostnameChanged(raw: String) {
        _uiState.update { it.copy(customHostname = raw, customError = null) }
    }

    fun resolveEffectiveHostname(preset: DnsPreset): String {
        return if (preset.requiresConfigId) {
            val id = _uiState.value.nextDnsConfigId.trim()
            if (id.isNotBlank()) "$id.dns.nextdns.io" else preset.hostname
        } else {
            preset.hostname
        }
    }

    fun isProviderActive(preset: DnsPreset): Boolean {
        val status = _uiState.value.currentStatus
        if (!status.isHostnameActive) return false
        val activeHost = status.hostname.lowercase()
        val effective = resolveEffectiveHostname(preset).lowercase()
        return if (preset.requiresConfigId) {
            activeHost == effective || activeHost.endsWith(".dns.nextdns.io")
        } else {
            activeHost == effective
        }
    }

    fun selectProvider(preset: DnsPreset) {
        val hostname = resolveEffectiveHostname(preset)
        dnsManager.copyHostnameToClipboard(hostname)
        _uiState.update {
            it.copy(
                activeGuideSheet = DnsGuideSheetState(
                    providerName = preset.name,
                    hostname = hostname
                ),
                snackbarMessage = "Copied $hostname"
            )
        }
    }

    fun selectCustomHostname() {
        val candidate = _uiState.value.customHostname.trim().lowercase()
        if (!dnsManager.isValidHostname(candidate)) {
            _uiState.update {
                it.copy(customError = "Enter a valid DNS-over-TLS hostname (e.g. dns.example.com)")
            }
            return
        }
        viewModelScope.launch { preferencesRepository.setCustomDnsHostname(candidate) }
        dnsManager.copyHostnameToClipboard(candidate)
        _uiState.update {
            it.copy(
                customError = null,
                activeGuideSheet = DnsGuideSheetState(
                    providerName = "Custom Private DNS",
                    hostname = candidate
                ),
                snackbarMessage = "Copied $candidate"
            )
        }
    }

    fun copyGuideHostnameAgain() {
        val sheet = _uiState.value.activeGuideSheet ?: return
        dnsManager.copyHostnameToClipboard(sheet.hostname)
        _uiState.update {
            it.copy(
                activeGuideSheet = sheet.copy(copiedCount = sheet.copiedCount + 1),
                snackbarMessage = "Copied ${sheet.hostname}"
            )
        }
    }

    fun openNetworkSettings() {
        dnsManager.openNetworkSettings()
    }

    fun dismissGuideSheet() {
        _uiState.update { it.copy(activeGuideSheet = null) }
        refreshStatus()
    }

    fun runSpeedTest() {
        if (_uiState.value.isTestingSpeed) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingSpeed = true) }
            val results = DnsPresets.all.map { preset ->
                val host = resolveEffectiveHostname(preset)
                async { preset.id to dnsManager.measureDoTLatencyMs(host) }
            }.awaitAll().toMap()

            val sorted = DnsPresets.all.sortedBy { results[it.id] ?: Long.MAX_VALUE }
            _uiState.update {
                it.copy(
                    presets = sorted,
                    latencyMs = results,
                    isTestingSpeed = false,
                    sortedBySpeed = true,
                    snackbarMessage = "Sorted by fastest DNS-over-TLS response"
                )
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
