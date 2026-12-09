package com.example.feature.automation

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.core.ui.DsCard
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.data.local.AutomationDao
import com.example.data.local.AutomationEntity
import com.example.data.local.AutomationHistoryDao
import com.example.data.local.AutomationHistoryEntity
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import javax.inject.Inject

data class TriggerEventNotice(
    val source: String,
    val payload: String,
    val timestampMs: Long = System.currentTimeMillis()
)

object AutomationTriggerBus {
    private val _lastEvent = MutableStateFlow<TriggerEventNotice?>(null)
    val lastEvent: StateFlow<TriggerEventNotice?> = _lastEvent.asStateFlow()

    fun emit(source: String, payload: String) {
        _lastEvent.value = TriggerEventNotice(source, payload)
    }
}

class GeofenceTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val transition = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> "ENTER"
            Geofence.GEOFENCE_TRANSITION_EXIT -> "EXIT"
            else -> "EVENT"
        }
        val ids = event.triggeringGeofences?.joinToString(",") { it.requestId }.orEmpty()
        if (ids.isNotBlank()) {
            AutomationTriggerBus.emit("GEOFENCE", "$transition:$ids")
        }
    }
}

object GeofenceHelper {
    @SuppressLint("MissingPermission")
    fun registerGeofence(
        context: Context,
        id: String,
        lat: Double,
        lng: Double,
        radiusMeters: Float = 150f,
        onResult: (Boolean, String) -> Unit
    ) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            onResult(false, "Fine Location permission is required for Geofencing.")
            return
        }
        val client = LocationServices.getGeofencingClient(context)
        val geofence = Geofence.Builder()
            .setRequestId(id)
            .setCircularRegion(lat, lng, radiusMeters)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .build()
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()
        val intent = Intent(context, GeofenceTriggerReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        client.addGeofences(request, pendingIntent)
            .addOnSuccessListener { onResult(true, "Geofence '$id' registered (${radiusMeters.toInt()}m).") }
            .addOnFailureListener { ex -> onResult(false, "Geofence failed: ${ex.message}") }
    }
}

data class AdvancedTriggersUiState(
    val statusMessage: String = "Geofence, NFC, QR, Voice & JSON Backup ready.",
    val voicePhrase: String = "work mode",
    val isListeningVoice: Boolean = false,
    val lastRecognizedSpeech: String = "",
    val geofenceLabel: String = "Home",
    val geofenceLat: String = "37.4220",
    val geofenceLng: String = "-122.0841"
)

@HiltViewModel
class AutomationAdvancedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val automationDao: AutomationDao,
    private val historyDao: AutomationHistoryDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdvancedTriggersUiState())
    val uiState: StateFlow<AdvancedTriggersUiState> = _uiState.asStateFlow()

    val lastTriggerEvent: StateFlow<TriggerEventNotice?> = AutomationTriggerBus.lastEvent

    fun updateStatus(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun updateVoicePhrase(phrase: String) {
        _uiState.update { it.copy(voicePhrase = phrase) }
    }

    fun updateListening(listening: Boolean) {
        _uiState.update { it.copy(isListeningVoice = listening) }
    }

    fun onSpeechResult(spoken: String) {
        val target = _uiState.value.voicePhrase.trim().lowercase()
        val matched = target.isNotEmpty() && spoken.lowercase().contains(target)
        _uiState.update {
            it.copy(
                isListeningVoice = false,
                lastRecognizedSpeech = spoken,
                statusMessage = if (matched) {
                    "Voice command matched \"$target\" — automation triggered!"
                } else {
                    "Heard \"$spoken\" (waiting for \"$target\")."
                }
            )
        }
        if (matched) {
            recordTrigger("VOICE", spoken)
        }
    }

    fun updateGeofenceFields(label: String? = null, lat: String? = null, lng: String? = null) {
        _uiState.update {
            it.copy(
                geofenceLabel = label ?: it.geofenceLabel,
                geofenceLat = lat ?: it.geofenceLat,
                geofenceLng = lng ?: it.geofenceLng
            )
        }
    }

    fun registerCurrentGeofence() {
        val st = _uiState.value
        val lat = st.geofenceLat.toDoubleOrNull()
        val lng = st.geofenceLng.toDoubleOrNull()
        if (lat == null || lng == null) {
            updateStatus("Enter valid latitude and longitude values.")
            return
        }
        GeofenceHelper.registerGeofence(context, st.geofenceLabel.ifBlank { "Custom" }, lat, lng) { ok, msg ->
            updateStatus(msg)
            if (ok) recordTrigger("GEOFENCE_SET", "${st.geofenceLabel} ($lat,$lng)")
        }
    }

    fun onQrScanned(value: String) {
        AutomationTriggerBus.emit("QR", value)
        updateStatus("QR Trigger matched: $value")
        recordTrigger("QR", value)
    }

    fun exportRulesToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching {
                val rules = automationDao.getAll()
                val arr = JSONArray()
                rules.forEach { r ->
                    arr.put(
                        JSONObject().apply {
                            put("id", r.id)
                            put("name", r.name)
                            put("enabled", r.enabled)
                            put("templateId", r.templateId ?: JSONObject.NULL)
                            put("schemaVersion", r.schemaVersion)
                            put("triggersJson", r.triggersJson)
                            put("conditionsJson", r.conditionsJson)
                            put("actionsJson", r.actionsJson)
                        }
                    )
                }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(arr.toString(2).toByteArray(Charsets.UTF_8))
                } ?: error("Cannot open output file")
                "Exported ${rules.size} automation rules to JSON."
            }.getOrElse { "Export failed: ${it.message}" }
            withContext(Dispatchers.Main) { updateStatus(res) }
        }
    }

    fun importRulesFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Cannot read file")
                val arr = JSONArray(text)
                val imported = mutableListOf<AutomationEntity>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    imported += AutomationEntity(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = obj.optString("name", "Imported Rule"),
                        enabled = obj.optBoolean("enabled", true),
                        templateId = obj.optString("templateId").takeIf { it.isNotBlank() && it != "null" },
                        schemaVersion = obj.optInt("schemaVersion", 1),
                        triggersJson = obj.optString("triggersJson", "[]"),
                        conditionsJson = obj.optString("conditionsJson", "[]"),
                        actionsJson = obj.optString("actionsJson", "[]")
                    )
                }
                automationDao.upsertAll(imported)
                "Imported ${imported.size} automation rules from JSON."
            }.getOrElse { "Import failed: ${it.message}" }
            withContext(Dispatchers.Main) { updateStatus(res) }
        }
    }

    private fun recordTrigger(source: String, detail: String) {
        viewModelScope.launch(Dispatchers.IO) {
            historyDao.insert(
                AutomationHistoryEntity(
                    automationId = "trigger_${source.lowercase()}",
                    automationName = "$source Trigger",
                    result = "DONE",
                    reason = detail
                )
            )
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
fun AutomationAdvancedSection(
    viewModel: AutomationAdvancedViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lastEvent by viewModel.lastTriggerEvent.collectAsStateWithLifecycle()
    var showQrScanner by remember { mutableStateOf(false) }

    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.registerCurrentGeofence()
        else viewModel.updateStatus("Location permission denied for geofence.")
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showQrScanner = true
        else viewModel.updateStatus("Camera permission denied for QR trigger scanner.")
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) viewModel.updateStatus("Microphone permission denied for voice trigger.")
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportRulesToUri(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importRulesFromUri(uri)
    }

    val speechRecognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = viewModel.updateListening(true)
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() = viewModel.updateListening(false)
            override fun onError(error: Int) {
                viewModel.updateListening(false)
                viewModel.updateStatus("Speech recognizer error code: $error")
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val first = matches?.firstOrNull().orEmpty()
                viewModel.onSpeechResult(first)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {
            runCatching { speechRecognizer?.destroy() }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsSectionHeader("Advanced Triggers & Backup")

        DsCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(state.statusMessage, style = DsType.bodySmall, color = MaterialTheme.colorScheme.primary)
                lastEvent?.let { ev ->
                    Text(
                        "Last Trigger: [${ev.source}] ${ev.payload}",
                        style = DsType.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 1. Geofencing (Home / Work / Custom)
        DsCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Location Geofence Trigger", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.updateGeofenceFields(label = "Home") }) { Text("Home") }
                    OutlinedButton(onClick = { viewModel.updateGeofenceFields(label = "Work") }) { Text("Work") }
                    OutlinedButton(onClick = { viewModel.updateGeofenceFields(label = "Custom") }) { Text("Custom") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.geofenceLat,
                        onValueChange = { viewModel.updateGeofenceFields(lat = it) },
                        label = { Text("Lat") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = state.geofenceLng,
                        onValueChange = { viewModel.updateGeofenceFields(lng = it) },
                        label = { Text("Lng") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                            viewModel.registerCurrentGeofence()
                        } else {
                            locationPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    },
                    modifier = Modifier.testTag("automation_add_geofence_btn")
                ) {
                    Text("Activate '${state.geofenceLabel}' Geofence")
                }
            }
        }

        // 2. NFC & CameraX QR Trigger
        DsCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Nfc, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("NFC & QR Code Triggers", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "Tap any NFC tag to the back of your phone to fire NFC triggers automatically, or scan a trigger QR code with CameraX.",
                    style = DsType.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        if (showQrScanner) {
                            showQrScanner = false
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            showQrScanner = true
                        } else {
                            cameraPermLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.testTag("automation_qr_trigger_btn")
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(if (showQrScanner) "Close QR Scanner" else "Scan QR Trigger")
                }

                if (showQrScanner) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    ) {
                        val executor = remember { Executors.newSingleThreadExecutor() }
                        val scanner = remember { BarcodeScanning.getClient() }
                        AndroidView(
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                                providerFuture.addListener({
                                    val provider = providerFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.setSurfaceProvider(previewView.surfaceProvider)
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                    analysis.setAnalyzer(executor) { imageProxy ->
                                        val mediaImage = imageProxy.image
                                        if (mediaImage != null) {
                                            val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                                            scanner.process(input)
                                                .addOnSuccessListener { barcodes ->
                                                    val raw = barcodes.firstOrNull()?.rawValue
                                                    if (!raw.isNullOrBlank()) {
                                                        showQrScanner = false
                                                        viewModel.onQrScanned(raw)
                                                    }
                                                }
                                                .addOnCompleteListener { imageProxy.close() }
                                        } else {
                                            imageProxy.close()
                                        }
                                    }
                                    runCatching {
                                        provider.unbindAll()
                                        provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            analysis
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            }
                        )
                    }
                }
            }
        }

        // 3. Voice Command Trigger
        DsCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Voice Command Trigger", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                OutlinedTextField(
                    value = state.voicePhrase,
                    onValueChange = { viewModel.updateVoicePhrase(it) },
                    label = { Text("Trigger phrase (e.g., work mode)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (speechRecognizer != null) {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                            }
                            speechRecognizer.startListening(intent)
                        } else {
                            viewModel.updateStatus("Speech recognition is not available on this device.")
                        }
                    },
                    modifier = Modifier.testTag("automation_voice_listen_btn")
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(if (state.isListeningVoice) "Listening..." else "Listen for Voice Trigger")
                }
            }
        }

        // 4. SAF JSON Export / Import
        DsCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backup & Restore Rules (JSON)", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("droidhub-automations.json") },
                        modifier = Modifier.testTag("automation_export_json_btn")
                    ) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Export JSON")
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                        modifier = Modifier.testTag("automation_import_json_btn")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Import JSON")
                    }
                }
            }
        }
    }
}
