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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.example.ui.theme.DroidHubTheme
import com.example.ui.theme.AppThemeMode
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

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
            var themeChoice by remember { mutableStateOf("SYSTEM") }
            var cornerStyle by remember { mutableStateOf("ROUNDED") }

            LaunchedEffect(appWidgetId) {
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val existing = withContext(Dispatchers.IO) {
                        database.widgetConfigDao().getByWidgetId(appWidgetId)
                    }
                    if (existing != null) {
                        refreshMin = existing.refreshMinutes
                        themeChoice = existing.themeMode
                        cornerStyle = existing.cornerStyle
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
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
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

                        CleanCard {
                            Text("Widget theme", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "SYSTEM" to "System (Material You)",
                                    "LIGHT" to "Light",
                                    "DARK" to "Dark",
                                    "TRANSPARENT" to "Transparent"
                                ).forEach { (key, label) ->
                                    FilterChip(
                                        selected = themeChoice == key,
                                        onClick = { themeChoice = key },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        CleanCard {
                            Text("Corner style", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "COMPACT" to "Compact",
                                    "ROUNDED" to "Rounded",
                                    "PILL" to "Extra Rounded"
                                ).forEach { (key, label) ->
                                    FilterChip(
                                        selected = cornerStyle == key,
                                        onClick = { cornerStyle = key },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                                            database.widgetConfigDao().upsert(
                                                WidgetConfigEntity(
                                                    appWidgetId = appWidgetId,
                                                    widgetTypeId = detectedWidgetTypeId,
                                                    refreshMinutes = refreshMin,
                                                    themeMode = themeChoice,
                                                    cornerStyle = cornerStyle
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
