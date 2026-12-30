package com.example.feature.home.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.WidgetConfigEntity

/**
 * Result of attempting to pin a Glance widget to the user's home screen.
 */
data class WidgetPinOutcome(
    val pinnedRequestSent: Boolean,
    val message: String,
    val manualSteps: String? = null
)

object WidgetPinHelper {

    /**
     * Requests the home screen launcher to pin [definition] using [AppWidgetManager.requestPinAppWidget].
     * Safely guards API 26+ pinning calls for Android 6-7 (API 23-25) and returns clear manual steps.
     */
    fun requestPin(
        context: Context,
        definition: WidgetDefinition,
        stylePreset: WidgetConfigEntity? = null
    ): WidgetPinOutcome {
        val manual = "Long-press an empty spot on your home screen -> tap Widgets -> find A2Z DroidHub -> drag \"${definition.name}\" to your screen."
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return WidgetPinOutcome(
                pinnedRequestSent = false,
                message = "Automatic pinning requires Android 8.0 or newer.",
                manualSteps = manual
            )
        }
        val awm = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, definition.receiverClass)

        val supportsPin = runCatching { awm.isRequestPinAppWidgetSupported }.getOrDefault(false)
        if (!supportsPin) {
            return WidgetPinOutcome(
                pinnedRequestSent = false,
                message = "Your launcher doesn't allow automatic widget pinning.",
                manualSteps = manual
            )
        }

        val callbackIntent = Intent(context, WidgetRefreshWorker::class.java)
        val successPending = PendingIntent.getBroadcast(
            context,
            definition.id.hashCode(),
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ok = runCatching {
            awm.requestPinAppWidget(provider, null, successPending)
        }.getOrDefault(false)

        return if (ok) {
            stylePreset?.let {
                context.getSharedPreferences("widget_style_defaults", Context.MODE_PRIVATE)
                    .edit()
                    .putString("preset_${definition.id}", it.stylePreset)
                    .putInt("alpha_${definition.id}", it.transparencyPct)
                    .putString("text_${definition.id}", it.textColorMode)
                    .putInt("radius_${definition.id}", it.cornerRadiusDp)
                    .putInt("refresh_${definition.id}", it.refreshMinutes)
                    .apply()
            }
            WidgetPinOutcome(
                pinnedRequestSent = true,
                message = "Confirm the popup on your launcher to add \"${definition.name}\"."
            )
        } else {
            WidgetPinOutcome(
                pinnedRequestSent = false,
                message = "Launcher declined automatic pinning.",
                manualSteps = manual
            )
        }
    }
}
