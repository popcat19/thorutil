package dev.popcat19.thorutil.trackpad

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlin.math.abs

// Purpose: Convert gyroscope samples into relative aim movement while the overlay is attached.
internal class AimGyro(
    context: Context,
    private val rotation: Int,
    private val move: (dx: Float, dy: Float) -> Unit,
) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private var lastSample = 0L

    fun start() {
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE) ?: return
        sensors.registerListener(this, sensor, 10_000)
    }

    fun stop() {
        sensors.unregisterListener(this)
        reanchor()
    }

    fun reanchor() {
        lastSample = 0L
    }

    override fun onSensorChanged(event: SensorEvent) {
        val elapsed = event.timestamp - lastSample
        lastSample = event.timestamp
        if (elapsed !in 1..50_000_000L) return
        val (x, y) = event.values
        val (pitch, yaw) = when (rotation) {
            Surface.ROTATION_90 -> y to -x
            Surface.ROTATION_180 -> -x to -y
            Surface.ROTATION_270 -> -y to x
            else -> x to y
        }
        val seconds = elapsed * 1e-9f
        val dx = angularRate(yaw) * seconds
        val dy = angularRate(pitch) * seconds
        if (dx != 0f || dy != 0f) move(dx, dy)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun angularRate(value: Float): Float = if (abs(value) < 0.015f) 0f else value
}

internal class AimPosition {
    private var touch = AbsoluteAimMap.Fraction(0.5f, 0.5f)
    private var offset = AbsoluteAimMap.Fraction(0f, 0f)

    fun anchor(point: AbsoluteAimMap.Fraction): AbsoluteAimMap.Fraction {
        offset = AbsoluteAimMap.Fraction(0f, 0f)
        return follow(point)
    }

    fun rebase(point: AbsoluteAimMap.Fraction) {
        val current = nudge(0f, 0f)
        touch = bounded(point)
        offset = AbsoluteAimMap.Fraction(current.x - touch.x, current.y - touch.y)
    }

    fun follow(point: AbsoluteAimMap.Fraction): AbsoluteAimMap.Fraction {
        touch = bounded(point)
        return nudge(0f, 0f)
    }

    private fun bounded(point: AbsoluteAimMap.Fraction) =
        AbsoluteAimMap.Fraction(point.x.coerceIn(0f, 1f), point.y.coerceIn(0f, 1f))

    fun nudge(dx: Float, dy: Float): AbsoluteAimMap.Fraction {
        val x = (touch.x + offset.x + dx).coerceIn(0f, 1f)
        val y = (touch.y + offset.y + dy).coerceIn(0f, 1f)
        offset = AbsoluteAimMap.Fraction(x - touch.x, y - touch.y)
        return AbsoluteAimMap.Fraction(x, y)
    }
}
