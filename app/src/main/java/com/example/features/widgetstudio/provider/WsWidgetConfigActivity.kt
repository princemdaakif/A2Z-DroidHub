package com.example.features.widgetstudio.provider

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.features.widgetstudio.data.WidgetDataCollector
import com.example.features.widgetstudio.data.WidgetStudioStore
import com.example.features.widgetstudio.model.WsLiveSnapshot
import com.example.features.widgetstudio.model.WsWidgetConfig
import com.example.features.widgetstudio.model.WsWidgetKind
import com.example.features.widgetstudio.ui.WsEditorControls
import com.example.features.widgetstudio.ui.WsLiveWidgetPreview
import com.example.features.widgetstudio.ui.WsPalette
import com.example.ui.theme.PoppinsFontFamily
import kotlinx.coroutines.launch

/**
 * Native APPWIDGET_CONFIGURE activity opened automatically when a user adds or reconfigures
 * any Widget Studio widget from the Android home screen launcher.
 */
class WsWidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        val kind = runCatching {
            val cls = Class.forName(info?.provider?.className.orEmpty())
            WsWidgetUpdater.kindForProvider(cls)
        }.getOrDefault(WsWidgetKind.DASHBOARD)

        val store = WidgetStudioStore(applicationContext)
        val collector = WidgetDataCollector(applicationContext)

        setContent {
            val scope = rememberCoroutineScope()
            var config by remember {
                mutableStateOf(
                    WsWidgetConfig(
                        id = "ws_bound_$appWidgetId",
                        title = kind.title,
                        kind = kind
                    )
                )
            }
            var snapshot by remember { mutableStateOf(WsLiveSnapshot()) }

            LaunchedEffect(Unit) {
                store.getWidgetConfig(appWidgetId)?.let { config = it }
                snapshot = collector.collect(includeWeather = config.enableWeatherLookup, store = store)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WsPalette.Background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Configure ${kind.title}",
                                color = WsPalette.TextPrimary,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = "Pick your style & fields, then save to your home screen.",
                                color = WsPalette.TextSecondary,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 12.sp
                            )
                        }
                        TextButton(onClick = { finish() }) {
                            Text("Cancel", color = WsPalette.TextSecondary, fontFamily = PoppinsFontFamily)
                        }
                    }

                    WsLiveWidgetPreview(config = config, snapshot = snapshot)

                    WsEditorControls(
                        config = config,
                        onConfigChange = { config = it }
                    )

                    Button(
                        onClick = {
                            scope.launch {
                                store.saveWidgetConfig(appWidgetId, config)
                                WsWidgetUpdater.updateSingleBlocking(applicationContext, appWidgetId, kind, config)
                                WsWidgetUpdateWorker.schedule(applicationContext, config.refreshMinutes)
                                val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                setResult(RESULT_OK, result)
                                finish()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WsPalette.Accent),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        Text(
                            text = "Apply Widget",
                            color = Color.White,
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}
