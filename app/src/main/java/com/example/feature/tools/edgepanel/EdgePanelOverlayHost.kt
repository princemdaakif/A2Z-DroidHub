package com.example.feature.tools.edgepanel

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.local.ClipItem
import com.example.data.local.EdgePanelDao
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * 100% offline Edge Panel overlay host with NO Accessibility service.
 * - Attaches ONE slim handle view while active & unpaused.
 * - Attaches panelView ONLY while open and detaches cleanly on close/pause/stop.
 * - 5 tabs: Apps (20 pinned), Contacts (8 favs), Tools, Clipboard (30 items + focus capture), Quick Settings.
 */
@Singleton
class EdgePanelOverlayHost @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: EdgePanelPreferences,
    private val edgePanelDao: EdgePanelDao,
    private val floatingToolsManager: EdgeFloatingToolsManager
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )

    private var wm: WindowManager? = null
    private var handleView: View? = null
    private var panelView: View? = null
    private var torchEnabled = false
    private val appIconCache = android.util.LruCache<String, android.graphics.drawable.Drawable>(48)

    private val fullscreenMonitor = object : Runnable {
        override fun run() {
            scope.launch {
                val cfg = preferences.getSnapshot()
                if (!cfg.enabled || cfg.paused) return@launch
                val shouldHide = cfg.autoHideInFullscreen && isLikelyFullscreenGameOrVideo()
                withContext(Dispatchers.Main) {
                    handleView?.visibility = if (shouldHide) View.GONE else View.VISIBLE
                }
            }
            mainHandler.postDelayed(this, 2500L)
        }
    }

    private data class PanelPalette(
        val bgColor: Int,
        val cardColor: Int,
        val accentColor: Int,
        val primaryText: Int,
        val secondaryText: Int,
        val strokeColor: Int
    )

    fun attachOrRefreshHandle() {
        mainHandler.post {
            wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            detachPanelOnly()
            detachHandleOnly()
            mainHandler.removeCallbacks(fullscreenMonitor)

            if (!Settings.canDrawOverlays(context)) return@post
            scope.launch {
                val cfg = preferences.getSnapshot()
                if (!cfg.enabled || cfg.paused) return@launch
                withContext(Dispatchers.Main) {
                    createAndAttachHandle(cfg)
                    if (cfg.autoHideInFullscreen) {
                        mainHandler.postDelayed(fullscreenMonitor, 2500L)
                    }
                }
            }
        }
    }

    fun closePanel() {
        mainHandler.post { detachPanelOnly() }
    }

    fun detachAll() {
        mainHandler.post {
            mainHandler.removeCallbacks(fullscreenMonitor)
            detachPanelOnly()
            detachHandleOnly()
            floatingToolsManager.closeAll()
        }
    }

    private fun detachHandleOnly() {
        handleView?.let { runCatching { wm?.removeView(it) } }
        handleView = null
    }

    private fun detachPanelOnly() {
        panelView?.let { runCatching { wm?.removeView(it) } }
        panelView = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createAndAttachHandle(cfg: EdgePanelSettings) {
        val windowManager = wm ?: return
        val density = context.resources.displayMetrics.density
        val palette = resolvePalette(cfg)

        val containerWidthPx = ((cfg.handleWidthDp + 10) * density).toInt()
        val heightPx = (cfg.handleHeightDp * density).toInt()

        val pill = View(context).apply {
            background = GradientDrawable().apply {
                setColor(palette.accentColor)
                alpha = (cfg.handleOpacity * 255).toInt().coerceIn(60, 255)
                cornerRadius = 12f * density
            }
        }
        val container = FrameLayout(context).apply {
            addView(
                pill,
                FrameLayout.LayoutParams(
                    (cfg.handleWidthDp * density).toInt(),
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    if (cfg.handleSide == EdgeHandleSide.LEFT) Gravity.START else Gravity.END
                )
            )
        }

        val isLeft = cfg.handleSide == EdgeHandleSide.LEFT
        val params = WindowManager.LayoutParams(
            containerWidthPx,
            heightPx,
            com.example.core.compat.AndroidCompatHelpers.overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (isLeft) Gravity.START else Gravity.END) or Gravity.TOP
            y = (context.resources.displayMetrics.heightPixels * (cfg.handleVerticalPct / 100f)).toInt()
        }

        var downX = 0f; var downY = 0f; var triggered = false
        container.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY; triggered = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val inward = if (isLeft) dx > 14 * density else dx < -14 * density
                    if (!triggered && inward) {
                        triggered = true
                        if (cfg.hapticsEnabled) triggerHaptic()
                        openPanel()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!triggered && abs(ev.rawX - downX) < 12 * density && abs(ev.rawY - downY) < 12 * density) {
                        if (cfg.hapticsEnabled) triggerHaptic()
                        openPanel()
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(container, params)
            handleView = container
        }
    }

    private fun openPanel() {
        if (panelView != null) { detachPanelOnly(); return }
        scope.launch {
            val cfg = preferences.getSnapshot()
            withContext(Dispatchers.Main) { attachPanelView(cfg) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachPanelView(cfg: EdgePanelSettings) {
        val windowManager = wm ?: return
        if (panelView != null) return
        val density = context.resources.displayMetrics.density
        val palette = resolvePalette(cfg)

        val backdrop = FrameLayout(context).apply {
            setBackgroundColor(Color.argb(if (cfg.blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 80 else 120, 0, 0, 0))
            setOnClickListener { detachPanelOnly() }
        }

        val panelCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = GradientDrawable().apply {
                setColor(palette.bgColor)
                cornerRadius = cfg.cornerRadiusDp * density
                setStroke((1 * density).toInt(), palette.strokeColor)
            }
            setPadding((12 * density).toInt(), (12 * density).toInt(), (12 * density).toInt(), (12 * density).toInt())
        }

        panelCard.viewTreeObserver.addOnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) panelCard.post { captureCurrentClipboard(showToast = false) }
        }

        var activeTab = cfg.lastActiveTabIndex.coerceIn(0, 4)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = "Edge Panel"; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.primaryText)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = "⚙ Studio"; textSize = 12f; setTextColor(palette.accentColor)
                setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
                setOnClickListener { detachPanelOnly(); openAppRoute("tool/edge_panel") }
            })
            addView(TextView(context).apply {
                text = "✕"; textSize = 15f; setTextColor(palette.secondaryText)
                setPadding((8 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
                setOnClickListener { detachPanelOnly() }
            })
        }
        panelCard.addView(header)

        val tabs = listOf("Apps", "Contacts", "Tools", "Clip", "Quick")
        val tabBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
        }
        val contentHost = FrameLayout(context)
        val tabButtons = mutableListOf<TextView>()

        fun renderTab() {
            tabButtons.forEachIndexed { idx, tv ->
                val sel = idx == activeTab
                tv.setTextColor(if (sel) Color.WHITE else palette.secondaryText)
                tv.background = GradientDrawable().apply {
                    setColor(if (sel) palette.accentColor else palette.cardColor); cornerRadius = 10f * density
                }
            }
            contentHost.removeAllViews()
            when (activeTab) {
                0 -> populateAppsTab(contentHost, cfg, palette, density)
                1 -> populateContactsTab(contentHost, palette, density)
                2 -> populateToolsTab(contentHost, palette, density)
                3 -> populateClipboardTab(contentHost, palette, density)
                4 -> populateQuickSettingsTab(contentHost, palette, density)
            }
        }

        tabs.forEachIndexed { idx, title ->
            val tv = TextView(context).apply {
                text = title; textSize = 11.5f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                setPadding((4 * density).toInt(), (7 * density).toInt(), (4 * density).toInt(), (7 * density).toInt())
                setOnClickListener {
                    activeTab = idx
                    scope.launch { preferences.update { it.copy(lastActiveTabIndex = idx) } }
                    renderTab()
                }
            }
            tabButtons += tv
            tabBar.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins((2 * density).toInt(), 0, (2 * density).toInt(), 0)
            })
        }

        panelCard.addView(tabBar)
        panelCard.addView(contentHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val isLeft = cfg.handleSide == EdgeHandleSide.LEFT
        val cardLp = FrameLayout.LayoutParams(
            (cfg.panelWidthDp * density).toInt(),
            (context.resources.displayMetrics.heightPixels * 0.72f).toInt(),
            (if (isLeft) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
        ).apply { setMargins((12 * density).toInt(), 0, (12 * density).toInt(), 0) }
        backdrop.addView(panelCard, cardLp)

        val windowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            com.example.core.compat.AndroidCompatHelpers.overlayWindowType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                if (cfg.blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) WindowManager.LayoutParams.FLAG_BLUR_BEHIND else 0,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (cfg.blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) blurBehindRadius = 28
        }

        renderTab()
        runCatching { windowManager.addView(backdrop, windowParams); panelView = backdrop }
    }

    private fun populateAppsTab(host: FrameLayout, cfg: EdgePanelSettings, palette: PanelPalette, density: Float) {
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(container)
        host.addView(scroll)

        scope.launch {
            val apps = edgePanelDao.getPinnedApps().take(EdgePanelDomain.MAX_PINNED_APPS)
            withContext(Dispatchers.Main) {
                container.removeAllViews()
                if (apps.isEmpty()) {
                    container.addView(emptyActionNotice("No pinned apps yet. Add up to 20 favorite apps in Edge Panel Studio.", "Pick Apps", palette, density) {
                        detachPanelOnly(); openAppRoute("tool/edge_panel")
                    })
                    return@withContext
                }
                val grid = GridLayout(context).apply { columnCount = 3 }
                val iconPx = (cfg.iconSizeDp * density).toInt()
                apps.forEach { app ->
                    val cell = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                        setPadding((4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt())
                        setOnClickListener {
                            detachPanelOnly()
                            val launch = context.packageManager.getLaunchIntentForPackage(app.packageName)
                            if (launch != null) {
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(launch) }
                            } else {
                                Toast.makeText(context, "App not installed", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    val cachedIcon = appIconCache.get(app.packageName)
                        ?: runCatching { context.packageManager.getApplicationIcon(app.packageName) }.getOrNull()?.also {
                            appIconCache.put(app.packageName, it)
                        }
                    cachedIcon?.let { icon ->
                        cell.addView(ImageView(context).apply { setImageDrawable(icon); scaleType = ImageView.ScaleType.FIT_CENTER }, LinearLayout.LayoutParams(iconPx, iconPx))
                    }
                    cell.addView(TextView(context).apply {
                        text = app.label; textSize = 11f; setTextColor(palette.primaryText); gravity = Gravity.CENTER
                        maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, (4 * density).toInt(), 0, 0)
                    })
                    grid.addView(cell, GridLayout.LayoutParams().apply { width = 0; columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f) })
                }
                container.addView(grid)
            }
        }
    }

    private fun populateContactsTab(host: FrameLayout, palette: PanelPalette, density: Float) {
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(container)
        host.addView(scroll)

        scope.launch {
            val contacts = edgePanelDao.getFavoriteContacts().take(EdgePanelDomain.MAX_FAVORITE_CONTACTS)
            withContext(Dispatchers.Main) {
                container.removeAllViews()
                if (contacts.isEmpty()) {
                    container.addView(emptyActionNotice("Add up to 8 favorite contacts. Tap calls, long-press opens WhatsApp.", "Add Contacts", palette, density) {
                        detachPanelOnly(); openAppRoute("tool/edge_panel")
                    })
                    return@withContext
                }
                container.addView(TextView(context).apply {
                    text = "Tap to call · Long-press for WhatsApp"; textSize = 11f; setTextColor(palette.secondaryText)
                    setPadding(0, 0, 0, (6 * density).toInt())
                })
                contacts.forEach { contact ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding((10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
                        background = GradientDrawable().apply { setColor(palette.cardColor); cornerRadius = 12f * density }
                        setOnClickListener { detachPanelOnly(); callContact(contact.phoneNumber) }
                        setOnLongClickListener { detachPanelOnly(); openWhatsApp(contact.whatsappNumber.ifBlank { contact.phoneNumber }); true }
                    }
                    row.addView(TextView(context).apply {
                        text = contact.displayName.take(1).uppercase().ifBlank { "?" }; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE); gravity = Gravity.CENTER
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(palette.accentColor) }
                    }, LinearLayout.LayoutParams((36 * density).toInt(), (36 * density).toInt()))
                    row.addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL; setPadding((10 * density).toInt(), 0, 0, 0)
                        addView(TextView(context).apply {
                            text = contact.displayName; textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD
                            setTextColor(palette.primaryText); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                        })
                        addView(TextView(context).apply {
                            text = contact.phoneNumber; textSize = 11.5f; setTextColor(palette.secondaryText); maxLines = 1
                        })
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(TextView(context).apply { text = "📞"; textSize = 15f })
                    container.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(0, 0, 0, (6 * density).toInt())
                    })
                }
            }
        }
    }

    private fun populateToolsTab(host: FrameLayout, palette: PanelPalette, density: Float) {
        val scroll = ScrollView(context)
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col); host.addView(scroll)

        listOf(
            Triple("calculator", "Calculator", "Floating window · drag, minimize & resize"),
            Triple("notes", "Quick Notes", "Room-backed floating notes window"),
            Triple("timer", "Countdown Timer", "1m / 3m / 5m floating timer"),
            Triple("stopwatch", "Stopwatch", "Floating timer with live laps"),
            Triple("converter", "Unit Converter", "Length, weight, temp & data converter")
        ).forEach { (key, title, desc) ->
            col.addView(actionRowCard(title, desc, "Open", palette, density) {
                detachPanelOnly(); floatingToolsManager.openToolWindow(key)
            })
        }
        col.addView(actionRowCard(
            title = if (torchEnabled) "Flashlight (ON)" else "Flashlight (OFF)",
            subtitle = "Toggle rear camera torch LED",
            actionLabel = if (torchEnabled) "Off" else "On",
            palette = palette, density = density
        ) { toggleTorch(); detachPanelOnly() })
        col.addView(actionRowCard("QR & Barcode Scanner", "Open offline ML Kit scanner", "Scan", palette, density) {
            detachPanelOnly(); openAppRoute("tool/qr_scanner")
        })
    }

    private fun populateClipboardTab(host: FrameLayout, palette: PanelPalette, density: Float) {
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        var searchQuery = ""
        val infoNote = TextView(context).apply {
            text = "Android 10+ blocks silent background clipboard access. Tap 'Save current clipboard' or focus this panel to capture."
            textSize = 10.5f; setTextColor(palette.secondaryText)
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
            background = GradientDrawable().apply { setColor(palette.cardColor); cornerRadius = 8f * density }
        }
        val listLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        fun reloadClips() {
            scope.launch {
                val all = edgePanelDao.getClipItems()
                val q = searchQuery.trim().lowercase()
                val shown = if (q.isEmpty()) all else all.filter { it.content.lowercase().contains(q) }
                withContext(Dispatchers.Main) {
                    listLayout.removeAllViews()
                    if (shown.isEmpty()) {
                        listLayout.addView(TextView(context).apply {
                            text = if (q.isEmpty()) "No saved clips yet (up to 30 kept)." else "No matching clipboard entries."
                            textSize = 12f; setTextColor(palette.secondaryText); setPadding(0, (10 * density).toInt(), 0, 0)
                        })
                        return@withContext
                    }
                    shown.forEach { item ->
                        val row = LinearLayout(context).apply {
                            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                            setPadding((8 * density).toInt(), (6 * density).toInt(), (6 * density).toInt(), (6 * density).toInt())
                            background = GradientDrawable().apply { setColor(palette.cardColor); cornerRadius = 10f * density }
                            setOnClickListener {
                                (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                                    ?.setPrimaryClip(ClipData.newPlainText("EdgeClip", item.content))
                                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                            }
                        }
                        row.addView(TextView(context).apply {
                            text = item.content; textSize = 12f; setTextColor(palette.primaryText)
                            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        row.addView(TextView(context).apply {
                            text = if (item.pinned) "📌" else "📍"; textSize = 13f
                            setPadding((6 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
                            setOnClickListener { scope.launch { edgePanelDao.setClipPinned(item.id, !item.pinned); reloadClips() } }
                        })
                        row.addView(TextView(context).apply {
                            text = "✕"; textSize = 12f; setTextColor(palette.secondaryText)
                            setPadding((6 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
                            setOnClickListener { scope.launch { edgePanelDao.deleteClipItem(item.id); reloadClips() } }
                        })
                        listLayout.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            setMargins(0, 0, 0, (5 * density).toInt())
                        })
                    }
                }
            }
        }

        val saveBtn = Button(context).apply {
            text = "Save current clipboard"; textSize = 12f; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(palette.accentColor); cornerRadius = 10f * density }
            setOnClickListener { captureCurrentClipboard(showToast = true) { reloadClips() } }
        }
        val searchEt = EditText(context).apply {
            hint = "Search clips..."; setTextColor(palette.primaryText); setHintTextColor(palette.secondaryText); textSize = 12.5f; setSingleLine(true)
            background = GradientDrawable().apply { setColor(palette.cardColor); cornerRadius = 8f * density }
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { searchQuery = s?.toString().orEmpty(); reloadClips() }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        root.addView(infoNote)
        root.addView(View(context), LinearLayout.LayoutParams(1, (5 * density).toInt()))
        root.addView(saveBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (36 * density).toInt()))
        root.addView(View(context), LinearLayout.LayoutParams(1, (5 * density).toInt()))
        root.addView(searchEt)
        root.addView(View(context), LinearLayout.LayoutParams(1, (6 * density).toInt()))
        root.addView(ScrollView(context).apply { addView(listLayout) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        host.addView(root)
        reloadClips()
    }

    private fun populateQuickSettingsTab(host: FrameLayout, palette: PanelPalette, density: Float) {
        val scroll = ScrollView(context)
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col); host.addView(scroll)

        listOf(
            Triple("Internet & Mobile Data Panel", "System Wi-Fi & mobile data sheet", Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
            Triple("Wi-Fi Panel", "Quickly switch Wi-Fi networks", Settings.Panel.ACTION_WIFI),
            Triple("Volume Panel", "Media, Ring, Call & Alarm sliders", Settings.Panel.ACTION_VOLUME),
            Triple("NFC Panel", "Toggle Android NFC adapter", Settings.Panel.ACTION_NFC)
        ).forEach { (title, sub, action) ->
            col.addView(actionRowCard(title, sub, "Panel", palette, density) {
                detachPanelOnly()
                runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            })
        }
        col.addView(actionRowCard("Bluetooth Settings", "Open Android Bluetooth device picker", "Open", palette, density) {
            detachPanelOnly()
            runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })

        if (ShizukuManager.refreshStatus(context) == ShizukuStatus.READY) {
            col.addView(TextView(context).apply {
                text = "Pro Direct Toggles (Shizuku Ready)"; textSize = 12f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(palette.accentColor); setPadding(0, (8 * density).toInt(), 0, (4 * density).toInt())
            })
            listOf(
                Triple("Wi-Fi On", "svc wifi enable", "svc wifi enable"),
                Triple("Mobile Data On", "svc data enable", "svc data enable"),
                Triple("Bluetooth On", "cmd bluetooth_manager enable", "cmd bluetooth_manager enable"),
                Triple("Battery Saver On", "settings put global low_power 1", "settings put global low_power 1")
            ).forEach { (title, sub, cmd) ->
                col.addView(actionRowCard(title, sub, "Run", palette, density) {
                    scope.launch {
                        val res = ShizukuManager.runLoggedShellCommand(context, "Edge Panel Quick Settings", cmd)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, if (res.isSuccess) "$title applied" else "Shell error", Toast.LENGTH_SHORT).show()
                        }
                    }
                })
            }
        }
    }

    private fun actionRowCard(title: String, subtitle: String, actionLabel: String, palette: PanelPalette, density: Float, onClick: () -> Unit): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
            background = GradientDrawable().apply { setColor(palette.cardColor); cornerRadius = 12f * density }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, (6 * density).toInt())
            }
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply { text = title; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.primaryText); maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                addView(TextView(context).apply { text = subtitle; textSize = 11f; setTextColor(palette.secondaryText); maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(context).apply {
                text = actionLabel; textSize = 11f; setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(palette.accentColor); cornerRadius = 8f * density }
                setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
                setOnClickListener { onClick() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (32 * density).toInt()))
        }
    }

    private fun emptyActionNotice(message: String, buttonText: String, palette: PanelPalette, density: Float, onClick: () -> Unit): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding((12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt(), (12 * density).toInt())
            background = GradientDrawable().apply { setColor(palette.cardColor); cornerRadius = 14f * density }
            addView(TextView(context).apply { text = message; textSize = 12.5f; setTextColor(palette.secondaryText); setPadding(0, 0, 0, (10 * density).toInt()) })
            addView(Button(context).apply {
                text = buttonText; setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(palette.accentColor); cornerRadius = 10f * density }
                setOnClickListener { onClick() }
            })
        }
    }

    private fun captureCurrentClipboard(showToast: Boolean, onSaved: (() -> Unit)? = null) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty() else ""
        if (text.isBlank()) {
            if (showToast) Toast.makeText(context, "Clipboard is empty or restricted by Android", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            edgePanelDao.deleteClipByContent(text)
            edgePanelDao.insertClipItem(ClipItem(content = text, timestampMs = System.currentTimeMillis()))
            edgePanelDao.trimClipItemsTo30()
            withContext(Dispatchers.Main) {
                if (showToast) Toast.makeText(context, "Saved to Edge Clipboard", Toast.LENGTH_SHORT).show()
                onSaved?.invoke()
            }
        }
    }

    private fun callContact(rawNumber: String) {
        val number = rawNumber.trim()
        if (number.isBlank()) return
        val canCallDirectly = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (canCallDirectly) Intent.ACTION_CALL else Intent.ACTION_DIAL
        runCatching { context.startActivity(Intent(action, Uri.parse("tel:${Uri.encode(number)}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun openWhatsApp(rawNumber: String) {
        val digits = EdgePanelDomain.normalizePhoneDigits(rawNumber)
        if (digits.isBlank()) { Toast.makeText(context, "No valid phone number for WhatsApp", Toast.LENGTH_SHORT).show(); return }
        val uri = Uri.parse("https://wa.me/$digits")
        val wa = Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.whatsapp"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        if (!runCatching { context.startActivity(wa); true }.getOrDefault(false)) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private fun toggleTorch() {
        runCatching {
            val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val id = camMgr.cameraIdList.firstOrNull { camMgr.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return
            torchEnabled = !torchEnabled
            camMgr.setTorchMode(id, torchEnabled)
        }
    }

    private fun openAppRoute(route: String) {
        runCatching {
            context.startActivity(Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_ROUTE, route)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
        }
    }

    private fun triggerHaptic() {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun isLikelyFullscreenGameOrVideo(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isInteractive == false) return false
        if (context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) return false
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val hasUsage = runCatching {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION") appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
        if (!hasUsage) return false
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return false
        val now = System.currentTimeMillis()
        val topPkg = runCatching { usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 120_000L, now) }.getOrNull().orEmpty()
            .maxByOrNull { it.lastTimeUsed }?.packageName.orEmpty()
        return topPkg.isNotBlank() && topPkg != context.packageName && !topPkg.contains("launcher")
    }

    private fun resolvePalette(cfg: EdgePanelSettings): PanelPalette = when (cfg.theme) {
        EdgePanelTheme.LIGHT -> PanelPalette(Color.parseColor("#F5F8FAFC"), Color.parseColor("#FFE2E8F0"), Color.parseColor("#FF0F766E"), Color.parseColor("#FF0F172A"), Color.parseColor("#FF475569"), Color.parseColor("#330F172A"))
        EdgePanelTheme.DARK -> PanelPalette(Color.parseColor("#EC181F2A"), Color.parseColor("#FF242D3D"), Color.parseColor("#FF14B8A6"), Color.WHITE, Color.parseColor("#FFCBD5E1"), Color.parseColor("#33FFFFFF"))
        EdgePanelTheme.MATERIAL_YOU -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val accent = runCatching { context.getColor(android.R.color.system_accent1_600) }.getOrDefault(Color.parseColor("#FF0F766E"))
            val bg = runCatching { context.getColor(android.R.color.system_neutral1_900) }.getOrDefault(Color.parseColor("#F0111827"))
            val card = runCatching { context.getColor(android.R.color.system_neutral1_800) }.getOrDefault(Color.parseColor("#FF1F2937"))
            PanelPalette((bg and 0x00FFFFFF) or (0xEE shl 24), card, accent, Color.WHITE, Color.parseColor("#FFD1D5DB"), Color.parseColor("#33FFFFFF"))
        } else {
            PanelPalette(Color.parseColor("#EC181F2A"), Color.parseColor("#FF242D3D"), Color.parseColor("#FF14B8A6"), Color.WHITE, Color.parseColor("#FFCBD5E1"), Color.parseColor("#33FFFFFF"))
        }
        EdgePanelTheme.AMOLED -> PanelPalette(Color.parseColor("#F5000000"), Color.parseColor("#FF121417"), Color.parseColor("#FF14B8A6"), Color.WHITE, Color.parseColor("#FF94A3B8"), Color.parseColor("#33FFFFFF"))
    }
}
