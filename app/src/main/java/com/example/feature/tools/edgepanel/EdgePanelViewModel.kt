package com.example.feature.tools.edgepanel

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ClipItem
import com.example.data.local.EdgePanelDao
import com.example.data.local.FavoriteContact
import com.example.data.local.PinnedApp
import com.example.feature.tools.system.EdgePanelService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

data class InstalledLaunchableApp(
    val packageName: String,
    val label: String
)

@HiltViewModel
class EdgePanelViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: EdgePanelPreferences,
    private val edgePanelDao: EdgePanelDao,
    private val floatingToolsManager: EdgeFloatingToolsManager
) : ViewModel() {

    val settings: StateFlow<EdgePanelSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EdgePanelSettings())

    val pinnedApps: StateFlow<List<PinnedApp>> = edgePanelDao.observePinnedApps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteContacts: StateFlow<List<FavoriteContact>> = edgePanelDao.observeFavoriteContacts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val clipItems: StateFlow<List<ClipItem>> = edgePanelDao.observeClipItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _installedApps = MutableStateFlow<List<InstalledLaunchableApp>>(emptyList())
    val installedApps: StateFlow<List<InstalledLaunchableApp>> = _installedApps.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        loadInstalledLaunchableApps()
    }

    fun loadInstalledLaunchableApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
            val apps = resolved
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                    InstalledLaunchableApp(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
            _installedApps.value = apps
        }
    }

    fun updateSettings(refreshOverlayIfRunning: Boolean = true, transform: (EdgePanelSettings) -> EdgePanelSettings) {
        viewModelScope.launch {
            preferences.update(transform)
            if (refreshOverlayIfRunning && EdgePanelService.isRunning.value && Settings.canDrawOverlays(context)) {
                EdgePanelService.start(context)
            }
        }
    }

    fun setServiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.update { it.copy(enabled = enabled, paused = false) }
            if (enabled) {
                if (Settings.canDrawOverlays(context)) {
                    EdgePanelService.start(context)
                } else {
                    _statusMessage.value = "Allow 'Display over other apps' first."
                }
            } else {
                EdgePanelService.stop(context)
            }
        }
    }

    fun togglePause() {
        if (!EdgePanelService.isRunning.value) return
        if (EdgePanelService.isPaused.value) {
            EdgePanelService.resume(context)
        } else {
            EdgePanelService.pause(context)
        }
    }

    fun togglePinApp(app: InstalledLaunchableApp) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = edgePanelDao.getPinnedApps()
            if (current.any { it.packageName == app.packageName }) {
                val updated = EdgePanelDomain.clampPinnedApps(current.filterNot { it.packageName == app.packageName })
                edgePanelDao.clearPinnedApps()
                edgePanelDao.upsertPinnedApps(updated)
            } else {
                if (current.size >= EdgePanelDomain.MAX_PINNED_APPS) {
                    _statusMessage.value = "Maximum ${EdgePanelDomain.MAX_PINNED_APPS} apps can be pinned."
                    return@launch
                }
                val updated = EdgePanelDomain.clampPinnedApps(
                    current + PinnedApp(packageName = app.packageName, label = app.label, sortOrder = current.size)
                )
                edgePanelDao.clearPinnedApps()
                edgePanelDao.upsertPinnedApps(updated)
            }
        }
    }

    fun movePinnedApp(index: Int, moveUp: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = edgePanelDao.getPinnedApps()
            val reordered = EdgePanelDomain.reorderPinnedApp(current, index, moveUp)
            edgePanelDao.clearPinnedApps()
            edgePanelDao.upsertPinnedApps(reordered)
        }
    }

    fun removePinnedApp(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = EdgePanelDomain.clampPinnedApps(
                edgePanelDao.getPinnedApps().filterNot { it.packageName == packageName }
            )
            edgePanelDao.clearPinnedApps()
            edgePanelDao.upsertPinnedApps(updated)
        }
    }

    fun addManualContact(name: String, phone: String, whatsapp: String) {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isBlank() || cleanPhone.isBlank()) {
            _statusMessage.value = "Enter both contact name and phone number."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val current = edgePanelDao.getFavoriteContacts()
            if (current.size >= EdgePanelDomain.MAX_FAVORITE_CONTACTS) {
                _statusMessage.value = "Maximum ${EdgePanelDomain.MAX_FAVORITE_CONTACTS} favorite contacts supported."
                return@launch
            }
            val contact = FavoriteContact(
                id = "${cleanPhone}_${System.currentTimeMillis()}",
                displayName = cleanName,
                phoneNumber = cleanPhone,
                whatsappNumber = whatsapp.trim().ifBlank { cleanPhone },
                sortOrder = current.size
            )
            val clamped = EdgePanelDomain.clampFavoriteContacts(current + contact)
            edgePanelDao.clearFavoriteContacts()
            edgePanelDao.upsertFavoriteContacts(clamped)
            _statusMessage.value = "Added $cleanName to Edge Panel Contacts"
        }
    }

    fun importPickedContactUri(contactUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val pair = runCatching {
                var name = ""
                var phone = ""
                context.contentResolver.query(contactUri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                        val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                        val contactId = if (idIdx >= 0) cursor.getString(idIdx) else null
                        if (nameIdx >= 0) name = cursor.getString(nameIdx).orEmpty()
                        if (!contactId.isNullOrBlank()) {
                            context.contentResolver.query(
                                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                null,
                                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                                arrayOf(contactId),
                                null
                            )?.use { pCur ->
                                if (pCur.moveToFirst()) {
                                    val numIdx = pCur.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                                    if (numIdx >= 0) phone = pCur.getString(numIdx).orEmpty()
                                }
                            }
                        }
                    }
                }
                name to phone
            }.getOrNull()

            if (pair == null || pair.second.isBlank()) {
                _statusMessage.value = "Selected contact has no phone number (or Contacts permission needed)."
                return@launch
            }
            addManualContact(pair.first.ifBlank { pair.second }, pair.second, pair.second)
        }
    }

    fun removeFavoriteContact(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = EdgePanelDomain.clampFavoriteContacts(
                edgePanelDao.getFavoriteContacts().filterNot { it.id == id }
            )
            edgePanelDao.clearFavoriteContacts()
            edgePanelDao.upsertFavoriteContacts(updated)
        }
    }

    fun testOpenFloatingTool(key: String) {
        if (!Settings.canDrawOverlays(context)) {
            _statusMessage.value = "Allow 'Display over other apps' to preview floating tools."
            return
        }
        floatingToolsManager.openToolWindow(key)
    }

    fun exportLayoutJson(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching {
                val cfg = preferences.getSnapshot()
                val apps = edgePanelDao.getPinnedApps()
                val contacts = edgePanelDao.getFavoriteContacts()
                val root = JSONObject().apply {
                    put("type", "A2Z_EDGE_PANEL_LAYOUT")
                    put("version", 1)
                    put("settings", preferences.exportToJsonObject(cfg))
                    put("pinnedApps", JSONArray().apply {
                        apps.forEach { a ->
                            put(JSONObject().apply {
                                put("packageName", a.packageName)
                                put("label", a.label)
                                put("sortOrder", a.sortOrder)
                            })
                        }
                    })
                    put("favoriteContacts", JSONArray().apply {
                        contacts.forEach { c ->
                            put(JSONObject().apply {
                                put("id", c.id)
                                put("displayName", c.displayName)
                                put("phoneNumber", c.phoneNumber)
                                put("whatsappNumber", c.whatsappNumber)
                                put("sortOrder", c.sortOrder)
                            })
                        }
                    })
                }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(root.toString(2).toByteArray(Charsets.UTF_8))
                } ?: error("Could not open file for export")
            }
            _statusMessage.value = res.fold(
                onSuccess = { "Edge Panel layout & pins exported as JSON" },
                onFailure = { "Export failed: ${it.message}" }
            )
        }
    }

    fun importLayoutJson(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?.takeIf { it.isNotBlank() } ?: error("Selected JSON file is empty")
                val root = JSONObject(raw)
                root.optJSONObject("settings")?.let { preferences.importFromJsonObject(it) }
                root.optJSONArray("pinnedApps")?.let { arr ->
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val pkg = o.optString("packageName")
                            if (pkg.isNotBlank()) add(PinnedApp(pkg, o.optString("label", pkg), o.optInt("sortOrder", i)))
                        }
                    }
                    edgePanelDao.clearPinnedApps()
                    edgePanelDao.upsertPinnedApps(EdgePanelDomain.clampPinnedApps(list))
                }
                root.optJSONArray("favoriteContacts")?.let { arr ->
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val id = o.optString("id")
                            if (id.isNotBlank()) {
                                add(
                                    FavoriteContact(
                                        id = id,
                                        displayName = o.optString("displayName"),
                                        phoneNumber = o.optString("phoneNumber"),
                                        whatsappNumber = o.optString("whatsappNumber"),
                                        sortOrder = o.optInt("sortOrder", i)
                                    )
                                )
                            }
                        }
                    }
                    edgePanelDao.clearFavoriteContacts()
                    edgePanelDao.upsertFavoriteContacts(EdgePanelDomain.clampFavoriteContacts(list))
                }
                withContext(Dispatchers.Main) {
                    if (EdgePanelService.isRunning.value && Settings.canDrawOverlays(context)) {
                        EdgePanelService.start(context)
                    }
                }
            }
            _statusMessage.value = res.fold(
                onSuccess = { "Edge Panel layout & pins restored" },
                onFailure = { "Restore failed: ${it.message}" }
            )
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }
}
