package com.example.feature.home.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
     * When unsupported by third-party or OEM launchers, returns clear manual placement instructions.
     */
    fun requestPin(
        context: Context,
        definition: WidgetDefinition,
        stylePreset: WidgetConfigEntity? = null
    ): WidgetPinOutcome {
        val awm = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, definition.receiverClass)
        val manual = "Long-press an empty spot on your home screen -> tap Widgets -> find A2Z DroidHub -> drag \"${definition.name}\" to your screen."

        if (!awm.isRequestPinAppWidgetSupported) {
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
