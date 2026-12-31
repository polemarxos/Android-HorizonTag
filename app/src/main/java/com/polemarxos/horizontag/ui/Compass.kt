package com.polemarxos.horizontag.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the phone points. [r] turns screen directions (x right, y up, z towards you) into the world (x east, y magnetic north, z up). */
class Compass(ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(SensorManager::class.java)
    private val sensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    val available get() = sensor != null
    val r = FloatArray(9).also { pose(it, 0.0, 0.0) }
    private val raw = FloatArray(9); private val turned = FloatArray(9)
    private var first = true
    var rotation = Surface.ROTATION_0
        set(v) { if (field != v) { field = v; first = true } }
    var tick by mutableIntStateOf(0); private set
    var weak by mutableStateOf(false); private set
    /** Looking around with the finger instead of the sensors: heading and tilt. */
    var free by mutableStateOf(false); private set
    private var freeAz = 0.0; private var freeAlt = 0.0

    fun start() { first = true; sensor?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } }
    fun stop() { sm?.unregisterListener(this) }

    override fun onSensorChanged(e: SensorEvent) {
        if (free) return
        SensorManager.getRotationMatrixFromVector(raw, e.values)
        val (ax, ay) = when (rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(raw, ax, ay, turned)
        // Steady when still, quick when you turn
        var move = 0f
        for (i in 0 until 9) move = maxOf(move, abs(turned[i] - r[i]))
        val k = if (first) 1f else (0.05f + move * 4f).coerceAtMost(0.6f)
        first = false
        for (i in 0 until 9) r[i] += (turned[i] - r[i]) * k
        tidy()
        tick++
    }

    /** Keeps the three directions at right angles after smoothing. */
    private fun tidy() {
        fun col(c: Int) = floatArrayOf(r[c], r[3 + c], r[6 + c])
        fun norm(v: FloatArray) { val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).coerceAtLeast(1e-6f); for (i in 0..2) v[i] /= l }
        val x = col(0); norm(x); val y = col(1); val d = x[0] * y[0] + x[1] * y[1] + x[2] * y[2]
        for (i in 0..2) y[i] -= d * x[i]
        norm(y)
        val z = floatArrayOf(x[1] * y[2] - x[2] * y[1], x[2] * y[0] - x[0] * y[2], x[0] * y[1] - x[1] * y[0])
        for (i in 0..2) { r[i * 3] = x[i]; r[i * 3 + 1] = y[i]; r[i * 3 + 2] = z[i] }
    }

    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) { weak = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW }

    fun azimuth() = (Math.toDegrees(atan2(-r[2].toDouble(), -r[5].toDouble())) + 360) % 360
    fun altitude() = Math.toDegrees(asin(-r[8].toDouble().coerceIn(-1.0, 1.0)))

    fun pan(dAz: Double, dAlt: Double) {
        if (!free) { freeAz = azimuth(); freeAlt = altitude(); free = true }
        point(freeAz + dAz, freeAlt + dAlt)
    }
    fun point(az: Double, alt: Double) { free = true; freeAz = (az + 360) % 360; freeAlt = alt.coerceIn(-35.0, 45.0); pose(r, freeAz, freeAlt); tick++ }
    fun follow() { free = false; first = true }

    companion object {
        /** Phone upright, camera towards [az] and raised by [alt]. */
        fun pose(r: FloatArray, az: Double, alt: Double) {
            val a = Math.toRadians(az); val p = Math.toRadians(alt)
            val z = floatArrayOf((-sin(a) * cos(p)).toFloat(), (-cos(a) * cos(p)).toFloat(), (-sin(p)).toFloat())
            val y = floatArrayOf((-sin(a) * sin(p)).toFloat(), (-cos(a) * sin(p)).toFloat(), cos(p).toFloat())
            val x = floatArrayOf(y[1] * z[2] - y[2] * z[1], y[2] * z[0] - y[0] * z[2], y[0] * z[1] - y[1] * z[0])
            for (i in 0 until 3) { r[i * 3] = x[i]; r[i * 3 + 1] = y[i]; r[i * 3 + 2] = z[i] }
        }
    }
}
