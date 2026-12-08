package com.killersparrow1.clashtrackers.ui

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.killersparrow1.clashtrackers.widget.WinterVillageGate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay

/** True during the Winter Village period (re-checked every minute, so the effects switch off by themselves). */
@Composable
fun rememberWinterActive(): Boolean {
    val c = LocalContext.current
    var active by remember { mutableStateOf(WinterVillageGate.active(c)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            active = WinterVillageGate.active(c)
        }
    }
    return active
}

internal fun motionReduced(c: Context): Boolean {
    val scale = runCatching { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
    val saver = runCatching { (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode }.getOrDefault(false)
    return scale == 0f || saver
}

/** Where a finger last touched the screen, noted by the activity without taking the touch away from anything. */
object SnowTouch {
    @Volatile var x = 0f
    @Volatile var y = 0f
    @Volatile var down = false
}

private const val FLAKES = 34

/**
 * Gentle falling snowflakes over the whole app during Winter Village, like the snow in Telegram. Flakes drift sideways when
 * the phone is tilted and are pushed aside by a finger moving over them. It only draws: touches are read from the activity
 * and never taken, so scrolling and taps go straight through. About 30 frames a second, 34 flakes, running only while the
 * app is on screen, and not at all when animations are off or battery saver is on.
 */
@Composable
fun SnowfallOverlay() {
    if (!rememberWinterActive()) return
    val c = LocalContext.current
    if (motionReduced(c)) return
    val owner = LocalLifecycleOwner.current
    // x and phase in 0..1, y in 0..1 of the screen height; fall = screens per second; size in dp.
    val x = remember { FloatArray(FLAKES) { it * 0.6180339f % 1f } }
    val y = remember { FloatArray(FLAKES) { (it * 0.37f) % 1f } }
    val phase = remember { FloatArray(FLAKES) { (it * 0.211f) % 1f } }
    val fall = remember { FloatArray(FLAKES) { 0.05f + (it % 7) * 0.012f } }
    val size = remember { FloatArray(FLAKES) { 1.6f + (it % 5) * 0.7f } }
    var tick by remember { mutableLongStateOf(0L) }
    var width by remember { mutableStateOf(1f) }
    var height by remember { mutableStateOf(1f) }
    val density = c.resources.displayMetrics.density

    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Tilt: the sideways part of gravity, smoothed. Without the sensor the snow just falls straight.
            var tilt = 0f
            val sm = c.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) { tilt += ((-e.values[0] / 9.81f).coerceIn(-1f, 1f) - tilt) * 0.15f }
                override fun onAccuracyChanged(s: Sensor?, a: Int) {}
            }
            if (sensor != null) runCatching { sm?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI) }
            try {
                var last = 0L
                while (true) {
                    val now = withFrameNanos { it }
                    if (last == 0L) { last = now; continue }
                    val dt = (now - last) / 1_000_000_000f
                    if (dt < 0.032f) continue // about 30 fps is plenty for snow
                    last = now
                    val step = dt.coerceAtMost(0.1f)
                    val touching = SnowTouch.down
                    val tx = SnowTouch.x
                    val ty = SnowTouch.y
                    val reach = 64f * density
                    for (i in 0 until FLAKES) {
                        y[i] += fall[i] * step
                        phase[i] = (phase[i] + step * 0.12f) % 1f
                        // Tilting the phone blows the snow that way; larger flakes move a little more.
                        x[i] += tilt * (0.10f + size[i] * 0.02f) * step
                        if (touching) {
                            val dx = x[i] * width - tx
                            val dy = y[i] * height - ty
                            val dist = sqrt(dx * dx + dy * dy)
                            if (dist < reach && dist > 0.5f) {
                                val push = (1f - dist / reach) * 260f * density * step
                                x[i] += dx / dist * push / width
                                y[i] += dy / dist * push / height
                            }
                        }
                        if (x[i] < 0f) x[i] += 1f else if (x[i] > 1f) x[i] -= 1f
                        if (y[i] > 1.04f) { y[i] = -0.04f; x[i] = (x[i] + 0.37f) % 1f }
                        if (y[i] < -0.1f) y[i] = -0.04f
                    }
                    tick = now
                }
            } finally {
                if (sensor != null) runCatching { sm?.unregisterListener(listener) }
            }
        }
    }

    Canvas(Modifier.fillMaxSize().onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f); height = it.height.toFloat().coerceAtLeast(1f) }) {
        tick // reading it redraws the canvas every step
        val w = this.size.width
        val h = this.size.height
        val d = density
        for (i in 0 until FLAKES) {
            val sway = sin(phase[i] * 2f * PI.toFloat()) * 14f * d
            val r = size[i] * 1.5f * d
            val a = 0.55f + (i % 4) * 0.12f
            val cx = x[i] * w + sway
            val cy = y[i] * h
            val spin = phase[i] * 2f * PI.toFloat() * (if (i % 2 == 0) 1f else -1f)
            val stroke = (0.9f + size[i] * 0.12f) * d
            // Three crossing lines make the six arms; a faint blue under-stroke keeps the flake visible on light screens.
            for (k in 0 until 3) {
                val ang = spin + k * (PI.toFloat() / 3f)
                val ox = cos(ang) * r
                val oy = sin(ang) * r
                drawLine(Color(0x338CB4DC), Offset(cx - ox, cy - oy), Offset(cx + ox, cy + oy), stroke * 2f, StrokeCap.Round)
                drawLine(Color.White.copy(alpha = a), Offset(cx - ox, cy - oy), Offset(cx + ox, cy + oy), stroke, StrokeCap.Round)
            }
        }
    }
}
