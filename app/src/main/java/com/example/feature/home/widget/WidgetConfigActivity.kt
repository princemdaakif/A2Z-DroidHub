package com.example.feature.home.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.work.WorkManager
import com.example.core.ui.CleanCard
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.WidgetConfigEntity
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DroidHubTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class WidgetConfigActivity : ComponentActivity() {

    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var database: AppDatabase
    @Inject lateinit var workManager: WorkManager

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        setResult(RESULT_CANCELED)

        val providerInfo = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        } else null
        val detectedWidgetTypeId = WidgetRegistry.findIdByReceiverName(providerInfo?.provider?.className)
        val widgetDef = WidgetRegistry.findById(detectedWidgetTypeId)

        setContent {
            val scope = rememberCoroutineScope()
            var refreshMin by remember { mutableIntStateOf(30) }
            var themeChoice by remember { mutableStateOf("DARK") }
            var stylePreset by remember { mutableStateOf("SOLID") }
            var transparencyPct by remember { mutableIntStateOf(35) }
            var textColorMode by remember { mutableStateOf("AUTO") }
            var cornerRadiusDp by remember { mutableIntStateOf(20) }

            LaunchedEffect(appWidgetId) {
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val existing = withContext(Dispatchers.IO) {
                        database.widgetConfigDao().getByWidgetId(appWidgetId)
                    }
                    if (existing != null) {
                        refreshMin = existing.refreshMinutes
                        themeChoice = existing.themeMode
                        stylePreset = existing.stylePreset
                        transparencyPct = existing.transparencyPct
                        textColorMode = existing.textColorMode
                        cornerRadiusDp = existing.cornerRadiusDp
                    } else {
                        val prefs = getSharedPreferences("widget_style_defaults", MODE_PRIVATE)
                        stylePreset = prefs.getString("preset_$detectedWidgetTypeId", "SOLID") ?: "SOLID"
                        transparencyPct = prefs.getInt("alpha_$detectedWidgetTypeId", 35)
                        textColorMode = prefs.getString("text_$detectedWidgetTypeId", "AUTO") ?: "AUTO"
                        cornerRadiusDp = prefs.getInt("radius_$detectedWidgetTypeId", 20)
                        refreshMin = prefs.getInt("refresh_$detectedWidgetTypeId", 30)
                    }
                }
            }

            DroidHubTheme {
                Scaffold(
                    topBar = {
                        CenterAlignedTopAppBar(title = { Text("Configure ${widgetDef.name}") })
                    }
                ) { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .consumeWindowInsets(padding)
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CleanCard {
                            Text("Widget style (v2.0)", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "TRANSPARENT" to "Transparent",
                                    "GLASS" to "Glass",
                                    "SOLID" to "Solid",
                                    "OUTLINE" to "Outline",
                                    "DYNAMIC" to "Dynamic color"
                                ).forEach { (key, label) ->
                                    FilterChip(
                                        selected = stylePreset == key,
                                        onClick = { stylePreset = key },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            if (stylePreset == "TRANSPARENT") {
                                Spacer(Modifier.height(8.dp))
                                Text("Transparency: $transparencyPct%", style = MaterialTheme.typography.bodySmall)
                                Slider(
                                    value = transparencyPct.toFloat(),
                                    onValueChange = { transparencyPct = it.roundToInt().coerceIn(0, 100) },
                                    valueRange = 0f..100f
                                )
                            }
                        }

                        CleanCard {
                            Text("Surface & text contrast", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("DARK" to "Dark surface", "LIGHT" to "Light surface", "SYSTEM" to "System")
                                    .forEach { (key, label) ->
                                        FilterChip(
                                            selected = themeChoice == key,
                                            onClick = { themeChoice = key },
                                            label = { Text(label) }
                                        )
                                    }
                            }
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("AUTO" to "Text: Auto", "LIGHT" to "Text: Light", "DARK" to "Text: Dark")
                                    .forEach { (key, label) ->
                                        FilterChip(
                                            selected = textColorMode == key,
                                            onClick = { textColorMode = key },
                                            label = { Text(label) }
                                        )
                                    }
                            }
                        }

                        CleanCard {
                            Text("Corner radius (${cornerRadiusDp}dp)", style = MaterialTheme.typography.titleMedium)
                            Slider(
                                value = cornerRadiusDp.toFloat(),
                                onValueChange = { cornerRadiusDp = it.roundToInt().coerceIn(8, 28) },
                                valueRange = 8f..28f
                            )
                        }

                        CleanCard {
                            Text("Refresh interval", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour").forEach { (mins, label) ->
                                    FilterChip(
                                        selected = refreshMin == mins,
                                        onClick = { refreshMin = mins },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    val cornerStyle = when {
                                        cornerRadiusDp <= 12 -> "COMPACT"
                                        cornerRadiusDp >= 24 -> "PILL"
                                        else -> "ROUNDED"
                                    }
                                    withContext(Dispatchers.IO) {
                                        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                                            database.widgetConfigDao().upsert(
                                                WidgetConfigEntity(
                                                    appWidgetId = appWidgetId,
                                                    widgetTypeId = detectedWidgetTypeId,
                                                    refreshMinutes = refreshMin,
                                                    themeMode = themeChoice,
                                                    cornerStyle = cornerStyle,
                                                    stylePreset = stylePreset,
                                                    transparencyPct = transparencyPct,
                                                    textColorMode = textColorMode,
                                                    cornerRadiusDp = cornerRadiusDp
                                                )
                                            )
                                        }
                                        val mappedTheme = when (themeChoice) {
                                            "LIGHT" -> AppThemeMode.LIGHT
                                            "DARK" -> AppThemeMode.DARK
                                            else -> AppThemeMode.SYSTEM
                                        }
                                        preferencesRepository.setWidgetConfig(refreshMin, mappedTheme)
                                    }
                                    WidgetRefreshWorker.schedule(workManager, refreshMin)
                                    WidgetRefreshWorker.updateAllWidgets(applicationContext)

                                    val resultValue = Intent().putExtra(
                                        AppWidgetManager.EXTRA_APPWIDGET_ID,
                                        appWidgetId
                                    )
                                    setResult(RESULT_OK, resultValue)
                                    finish()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save widget")
                        }
                    }
                }
            }
        }
    }
}
