package com.example.features.widgetstudio.ui

import android.app.Application
import android.appwidget.AppWidgetManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.features.widgetstudio.data.WidgetDataCollector
import com.example.features.widgetstudio.data.WidgetStudioStore
import com.example.features.widgetstudio.model.WsDesignStyle
import com.example.features.widgetstudio.model.WsStudioUiState
import com.example.features.widgetstudio.model.WsWidgetConfig
import com.example.features.widgetstudio.model.WsWidgetKind
import com.example.features.widgetstudio.provider.WsWidgetUpdateWorker
import com.example.features.widgetstudio.provider.WsWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WidgetStudioViewModel(app: Application) : AndroidViewModel(app) {

    private val store = WidgetStudioStore(app)
    private val collector = WidgetDataCollector(app)

    private val _uiState = MutableStateFlow(
        WsStudioUiState(
            pinSupported = runCatching {
                AppWidgetManager.getInstance(app).isRequestPinAppWidgetSupported
            }.getOrDefault(false)
        )
    )
    val uiState: StateFlow<WsStudioUiState> = _uiState.asStateFlow()

    init {
        refreshSnapshot()
        observeStore()
    }

    private fun observeStore() {
        viewModelScope.launch {
            store.savedTemplatesFlow.collect { list ->
                _uiState.update { it.copy(savedDesigns = list) }
            }
        }
        viewModelScope.launch {
            store.boundWidgetsFlow.collect { bound ->
                _uiState.update { it.copy(pinnedWidgetIds = bound) }
            }
        }
        viewModelScope.launch {
            store.torchOnFlow.collect { torch ->
                _uiState.update { it.copy(torchOn = torch) }
            }
        }
    }

    fun selectTab(tab: Int) {
        _uiState.update { it.copy(activeTab = tab, feedbackMessage = null) }
    }

    fun selectCategory(kind: WsWidgetKind?) {
        _uiState.update { it.copy(selectedCategory = kind) }
    }

    fun openInEditor(kind: WsWidgetKind, style: WsDesignStyle = WsDesignStyle.COLOR_OS) {
        _uiState.update {
            it.copy(
                editorConfig = WsWidgetConfig(
                    id = "ws_tpl_${System.currentTimeMillis()}",
                    title = "${kind.title} · ${style.displayName}",
                    kind = kind,
                    style = style,
                    size = kind.defaultSize,
                    font = style.defaultFont,
                    cornerRadiusDp = style.defaultCornerDp,
                    enabledFields = kind.defaultFields,
                    tapRoute = kind.defaultRoute
                ),
                activeTab = 1,
                feedbackMessage = null
            )
        }
    }

    fun editExistingConfig(config: WsWidgetConfig) {
        _uiState.update { it.copy(editorConfig = config, activeTab = 1, feedbackMessage = null) }
    }

    fun updateEditorConfig(config: WsWidgetConfig) {
        val weatherChanged = config.enableWeatherLookup != _uiState.value.editorConfig.enableWeatherLookup
        _uiState.update { it.copy(editorConfig = config) }
        if (weatherChanged) refreshSnapshot()
    }

    fun refreshSnapshot() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            val snap = collector.collect(
                includeWeather = _uiState.value.editorConfig.enableWeatherLookup,
                store = store
            )
            _uiState.update { it.copy(liveSnapshot = snap, isRefreshing = false) }
        }
    }

    fun saveEditorDesign(favorite: Boolean = false) {
        viewModelScope.launch {
            val cfg = _uiState.value.editorConfig.copy(
                id = _uiState.value.editorConfig.id.ifBlank { "ws_tpl_${System.currentTimeMillis()}" },
                isFavorite = favorite || _uiState.value.editorConfig.isFavorite
            )
            store.upsertTemplate(cfg)
            _uiState.update {
                it.copy(
                    editorConfig = cfg,
                    feedbackMessage = if (favorite) "Saved to Favorites!" else "Design saved to My Widgets."
                )
            }
        }
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch { store.toggleFavoriteTemplate(id) }
    }

    fun renameTemplate(id: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            store.renameTemplate(id, clean)
            _uiState.update { state ->
                state.copy(
                    editorConfig = if (state.editorConfig.id == id) state.editorConfig.copy(title = clean) else state.editorConfig,
                    feedbackMessage = "Renamed preset to \"$clean\"."
                )
            }
        }
    }

    fun duplicateTemplate(source: WsWidgetConfig) {
        viewModelScope.launch {
            val copy = store.duplicateTemplate(source)
            _uiState.update { it.copy(feedbackMessage = "Duplicated as \"${copy.title}\".") }
        }
    }

    fun deleteTemplate(id: String) {
        viewModelScope.launch {
            store.deleteTemplate(id)
            _uiState.update { it.copy(feedbackMessage = "Design removed.") }
        }
    }

    fun addEditorWidgetToHomeScreen() {
        val cfg = _uiState.value.editorConfig
        viewModelScope.launch {
            store.upsertTemplate(cfg)
            val requested = WsWidgetUpdater.requestPin(getApplication(), cfg)
            WsWidgetUpdateWorker.schedule(getApplication(), cfg.refreshMinutes)
            _uiState.update {
                it.copy(
                    feedbackMessage = if (requested) {
                        "Confirm the home-screen prompt to place your widget!"
                    } else {
                        "Launcher doesn't support 1-tap pin. Long-press your home screen → Widgets → Widget Studio."
                    }
                )
            }
        }
    }

    fun pinSavedWidget(cfg: WsWidgetConfig) {
        val requested = WsWidgetUpdater.requestPin(getApplication(), cfg)
        WsWidgetUpdateWorker.schedule(getApplication(), cfg.refreshMinutes)
        _uiState.update {
            it.copy(
                feedbackMessage = if (requested) {
                    "Confirm the home-screen prompt to place ${cfg.title}."
                } else {
                    "Long-press your home screen → Widgets → Widget Studio."
                }
            )
        }
    }

    fun refreshAllHomeWidgets() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            WsWidgetUpdater.refreshAllInstalledWidgets(getApplication())
            val snap = collector.collect(
                includeWeather = _uiState.value.editorConfig.enableWeatherLookup,
                store = store
            )
            _uiState.update {
                it.copy(
                    isRefreshing = false,
                    liveSnapshot = snap,
                    feedbackMessage = "Refreshed all active home-screen widgets."
                )
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }
}
