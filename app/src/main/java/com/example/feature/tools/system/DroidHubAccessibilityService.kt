package com.example.feature.tools.system

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.example.feature.tools.screentranslate.ScreenTranslateOverlayController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional AccessibilityService used ONLY for user-triggered global actions
 * from the Floating Assistive Button and Smart Screenshot.
 */
class DroidHubAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        runCatching { ScreenTranslateOverlayController.onServiceConnected(this) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        runCatching { ScreenTranslateOverlayController.onAccessibilityEvent(this, event) }
    }

    override fun onInterrupt() {
        runCatching { ScreenTranslateOverlayController.onServiceInterrupted(this) }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        runCatching { ScreenTranslateOverlayController.onServiceDestroyed(this) }
        if (instance === this) instance = null
        _isConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        runCatching { ScreenTranslateOverlayController.onServiceDestroyed(this) }
        if (instance === this) instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    companion object {
        @Volatile private var instance: DroidHubAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun getActiveInstance(): DroidHubAccessibilityService? = instance

        fun isRunning(context: android.content.Context? = null): Boolean {
            if (instance != null || _isConnected.value) return true
            if (context == null) return false
            return runCatching {
                val enabled = android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ).orEmpty()
                enabled.contains(context.packageName, ignoreCase = true) &&
                    enabled.contains(DroidHubAccessibilityService::class.java.simpleName, ignoreCase = true)
            }.getOrDefault(false)
        }

        fun performGlobal(action: Int): Boolean {
            val svc = instance ?: return false
            return runCatching { svc.performGlobalAction(action) }.getOrDefault(false)
        }
    }
}
