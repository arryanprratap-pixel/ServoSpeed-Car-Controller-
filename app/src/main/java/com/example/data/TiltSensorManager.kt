package com.example.data

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Reads accelerometer gravity tilt using DisplayManager rotation remapping
 * to steer left (-1), straight (0), or right (+1).
 */
class TiltSensorManager(
    context: Context,
    private val onTiltChanged: (direction: Int, angleDeg: Float) -> Unit,
) : SensorEventListener {

    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var active = false
    private var sensitivity: Float = 0.55f // Higher = smaller tilt triggers turn
    private var filteredRoll = 0f

    val isAvailable: Boolean get() = accelerometer != null

    fun setSensitivity(value: Float) {
        sensitivity = value.coerceIn(0.2f, 1.0f)
    }

    fun start() {
        if (active || accelerometer == null) return
        sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        active = true
    }

    fun stop() {
        if (!active) return
        sensorManager?.unregisterListener(this)
        active = false
        filteredRoll = 0f
        onTiltChanged(0, 0f)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        // Remap horizontal steering axis depending on landscape/portrait rotation
        val lateralAxis = when (rotation) {
            Surface.ROTATION_90 -> -y
            Surface.ROTATION_270 -> y
            Surface.ROTATION_180 -> x
            else -> -x
        }

        val rawAngle = Math.toDegrees(atan2(lateralAxis.toDouble(), abs(z).toDouble() + 2.0)).toFloat()
        filteredRoll = filteredRoll * 0.72f + rawAngle * 0.28f

        // Deadzone shrinks as sensitivity increases (range ~18° at low, ~6° at high)
        val deadzone = 20f - (sensitivity * 14f)
        val dir = when {
            filteredRoll < -deadzone -> -1
            filteredRoll > deadzone -> 1
            else -> 0
        }
        onTiltChanged(dir, filteredRoll.coerceIn(-45f, 45f))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
