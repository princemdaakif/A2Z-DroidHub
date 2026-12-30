package com.example.feature.tools.game_controller_suite

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlin.math.abs

/**
 * Isolated gyroscope aiming engine using DisplayManager rotation remapping and drift deadband smoothing.
 */
class GameGyroSensorEngine(
    private val context: Context,
    private val onGyroDelta: (dx: Float, dy: Float) -> Unit
) : SensorEventListener {

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gyroSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private var active = false
    private var sensitivity = 1.2f
    private var smoothedX = 0f
    private var smoothedY = 0f

    val isAvailable: Boolean
        get() = gyroSensor != null

    fun setActive(enabled: Boolean, sensitivityMultiplier: Float) {
        sensitivity = sensitivityMultiplier.coerceIn(0.2f, 3.0f)
        if (enabled == active) return
        active = enabled
        val mgr = sensorManager ?: return
        val sensor = gyroSensor ?: return
        if (enabled) {
            smoothedX = 0f
            smoothedY = 0f
            runCatching {
                mgr.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
            }
        } else {
            runCatching { mgr.unregisterListener(this) }
        }
    }

    fun release() {
        if (active) {
            active = false
            runCatching { sensorManager?.unregisterListener(this) }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!active || event == null || event.sensor.type != Sensor.TYPE_GYROSCOPE) return
        val rx = event.values.getOrNull(0) ?: 0f
        val ry = event.values.getOrNull(1) ?: 0f
        val rz = event.values.getOrNull(2) ?: 0f

        val rotation = runCatching {
            context.getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        }.getOrDefault(Surface.ROTATION_0)

        // Map angular rate to screen aim axes accounting for current display orientation
        val (yawRate, pitchRate) = when (rotation) {
            Surface.ROTATION_90 -> -rx to ry
            Surface.ROTATION_270 -> rx to -ry
            Surface.ROTATION_180 -> -rz to -rx
            else -> -rz to rx
        }

        // Drift deadband & low-pass smoothing
        val deadband = 0.025f
        val cleanX = if (abs(yawRate) < deadband) 0f else yawRate
        val cleanY = if (abs(pitchRate) < deadband) 0f else pitchRate

        smoothedX = smoothedX * 0.35f + cleanX * 0.65f
        smoothedY = smoothedY * 0.35f + cleanY * 0.65f

        val scaledX = (smoothedX * sensitivity * 0.45f).coerceIn(-1f, 1f)
        val scaledY = (smoothedY * sensitivity * 0.45f).coerceIn(-1f, 1f)
        if (abs(scaledX) > 0.01f || abs(scaledY) > 0.01f) {
            onGyroDelta(scaledX, scaledY)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
