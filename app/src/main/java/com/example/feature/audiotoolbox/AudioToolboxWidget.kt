package com.example.feature.audiotoolbox

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.MainActivity
import com.example.feature.home.widget.WidgetPinOutcome
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AudioWidgetEntryPoint {
    fun deviceRepo(): AudioDeviceInfoRepository
    fun prefs(): AudioToolboxPrefs
}

class AudioToolboxGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(120.dp, 110.dp),
            DpSize(250.dp, 110.dp)
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ep = runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                AudioWidgetEntryPoint::class.java
            )
        }.getOrNull()

        val info = runCatching { ep?.deviceRepo()?.inspectConnectedDevice() }.getOrNull()
            ?: ConnectedAudioDeviceInfo()
        val sleepRemMs = AudioToolboxMonitorService.sleepTimerRemainingMs.value

        provideContent {
            GlanceTheme {
                AudioToolboxWidgetContent(
                    context = context,
                    info = info,
                    sleepRemainingMs = sleepRemMs
                )
            }
        }
    }
}

@Composable
private fun AudioToolboxWidgetContent(
    context: Context,
    info: ConnectedAudioDeviceInfo,
    sleepRemainingMs: Long
) {
    val size = LocalSize.current
    val isCompact = size.width < 200.dp

    val openHomeIntent = Intent(context, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_START_ROUTE, "tool/audio_toolbox")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    val openEqIntent = Intent(context, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_START_ROUTE, "tool/audio_toolbox?tab=2")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    val heroBg = ColorProvider(Color(0xFF2E49DC))
    val chipBg = ColorProvider(Color(0x33FFFFFF))
    val primaryText = ColorProvider(Color(0xFFFFFFFF))
    val secondaryText = ColorProvider(Color(0xFFDCE4FF))

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(heroBg)
            .clickable(actionStartActivity(openHomeIntent))
            .padding(14.dp)
    ) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Text(
                text = info.deviceName,
                style = TextStyle(
                    color = primaryText,
                    fontSize = if (isCompact) 14.sp else 16.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = info.connectionTypeLabel,
                style = TextStyle(color = secondaryText, fontSize = 11.sp),
                maxLines = 1
            )
            Spacer(GlanceModifier.height(8.dp))

            val headlineMetric = when {
                info.batteryIsReported && info.batteryPercent != null -> "${info.batteryPercent}%"
                info.isBluetoothConnected -> info.codec.codecName
                else -> "Not connected"
            }

            Text(
                text = headlineMetric,
                style = TextStyle(
                    color = primaryText,
                    fontSize = if (isCompact) 20.sp else 24.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )

            if (!isCompact) {
                Spacer(GlanceModifier.height(4.dp))
                val codecOrTimer = when {
                    sleepRemainingMs > 0L -> "Sleep timer: ${(sleepRemainingMs / 60_000L) + 1}m left"
                    info.isBluetoothConnected && info.codec.isReported -> "Codec: ${info.codec.summaryLabel}"
                    info.isBluetoothConnected -> "Battery: ${info.batteryDisplay}"
                    else -> "Tap to open Audio Toolbox"
                }
                Text(
                    text = codecOrTimer,
                    style = TextStyle(color = secondaryText, fontSize = 11.sp),
                    maxLines = 1
                )
            }

            Spacer(GlanceModifier.defaultWeight())

            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .cornerRadius(12.dp)
                        .background(chipBg)
                        .clickable(actionStartActivity(openHomeIntent))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Toolbox",
                        style = TextStyle(color = primaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                if (!isCompact) {
                    Spacer(GlanceModifier.width(8.dp))
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .cornerRadius(12.dp)
                            .background(chipBg)
                            .clickable(actionStartActivity(openEqIntent))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Equalizer",
                            style = TextStyle(color = primaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

class AudioToolboxWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AudioToolboxGlanceWidget()
}

object AudioToolboxWidgetUpdater {
    fun triggerImmediate(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { AudioToolboxGlanceWidget().updateAll(context.applicationContext) }
        }
    }

    fun requestPinWidget(context: Context): WidgetPinOutcome {
        val awm = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, AudioToolboxWidgetReceiver::class.java)
        val manual = "Long-press your home screen -> tap Widgets -> find A2Z DroidHub -> drag \"Audio Toolbox\" to your home screen."

        if (!awm.isRequestPinAppWidgetSupported) {
            return WidgetPinOutcome(
                pinnedRequestSent = false,
                message = "Launcher doesn't support 1-tap pinning.",
                manualSteps = manual
            )
        }

        val callbackIntent = Intent(context, AudioToolboxWidgetReceiver::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
        }
        val pi = PendingIntent.getBroadcast(
            context,
            9490,
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ok = runCatching { awm.requestPinAppWidget(provider, null, pi) }.getOrDefault(false)
        return if (ok) {
            triggerImmediate(context)
            WidgetPinOutcome(
                pinnedRequestSent = true,
                message = "Confirm the popup on your home screen to pin Audio Toolbox."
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
