package app.voidvault.ui.components

import android.graphics.Paint
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import app.voidvault.ui.theme.VoidColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The vault core: a Fibonacci sphere of particles, lit by depth, slowly rotating and breathing.
 *
 * @param disperse 0..1 — particles fly outward and fade (unlock).
 * @param contract 0..1 — sphere tightens (charging before unlock / while deriving the key).
 * @param agitation 0..1 — jitter + tint toward danger (wrong password).
 * @param intro 0..1 — particles converge from a scattered cloud (first appearance).
 */
@Composable
fun ParticleSphere(
    modifier: Modifier = Modifier,
    count: Int = 2400,
    color: Color = VoidColors.Accent,
    radiusFraction: Float = 0.36f,
    disperse: Float = 0f,
    contract: Float = 0f,
    agitation: Float = 0f,
    intro: Float = 1f,
    interactive: Boolean = true,
) {
    val context = LocalContext.current
    val animScale = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
    val pts = remember(count) { fibonacciSphere(count) }
    val seeds = remember(count) { FloatArray(count) { hash(it * 12.9898f) } }
    val buffers = remember(count) { Array(BANDS) { FloatArray(count * 2) } }
    val counts = remember { IntArray(BANDS) }
    val paints = remember { Array(BANDS) { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } } }

    var time by remember { mutableFloatStateOf(0f) }
    var yaw by remember { mutableFloatStateOf(0f) }
    var pitch by remember { mutableFloatStateOf(0.38f) }
    var velYaw by remember { mutableFloatStateOf(0f) }
    var velPitch by remember { mutableFloatStateOf(0f) }
    var touch by remember { mutableStateOf<Offset?>(null) }
    var touchStrength by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animScale) {
        if (animScale == 0f) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else min((now - last) / 1e9f, 0.05f)
                last = now
                time += dt
                // 30s idle revolution, plus decaying fling velocity.
                yaw += dt * (2f * PI.toFloat() / 30f) + velYaw * dt
                pitch = (pitch + velPitch * dt).coerceIn(-1.2f, 1.2f)
                velYaw *= (1f - min(1f, dt * 2.2f))
                velPitch *= (1f - min(1f, dt * 2.2f))
                // drift pitch back to resting tilt
                pitch += (0.38f - pitch) * min(1f, dt * 0.6f)
                touchStrength += ((if (touch != null) 1f else 0f) - touchStrength) * min(1f, dt * 6f)
            }
        }
    }

    val gesture = if (interactive) Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragStart = { touch = it },
            onDragEnd = { touch = null },
            onDragCancel = { touch = null },
        ) { change, drag ->
            touch = change.position
            velYaw += drag.x * 0.012f
            velPitch += drag.y * 0.008f
        }
    } else Modifier

    Canvas(modifier.then(gesture)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseR = min(size.width, size.height) * radiusFraction
        val breathe = 1f + 0.018f * sin(time * 2f * PI.toFloat() / 5.2f)
        val r = baseR * breathe * (1f - 0.16f * contract)
        val cyaw = cos(yaw); val syaw = sin(yaw)
        val cp = cos(pitch); val sp = sin(pitch)
        val persp = 2.6f
        val t = touch
        val influence = baseR * 0.55f
        val danger = VoidColors.Danger
        val tint = lerpColor(color, danger, agitation)
        val density = density

        counts.fill(0)
        for (i in 0 until count) {
            val seed = seeds[i]
            val bx = pts[i * 3]; val by = pts[i * 3 + 1]; val bz = pts[i * 3 + 2]
            // rotate yaw (Y axis) then pitch (X axis)
            val x1 = bx * cyaw + bz * syaw
            val z1 = -bx * syaw + bz * cyaw
            val y2 = by * cp - z1 * sp
            val z2 = by * sp + z1 * cp

            val wobble = 1f + 0.012f * sin(time * 1.3f + seed * 40f)
            val fly = 1f + disperse * (0.7f + 2.4f * seed) * (0.6f + 0.4f * disperse)
            val introR = 1f + (1f - intro) * (1.8f + 3f * seed)
            var rr = r * wobble * fly * introR
            if (agitation > 0f) rr *= 1f + agitation * 0.05f * sin(time * 60f + seed * 90f)

            val scale = persp / (persp - z2)
            var sx = cx + x1 * rr * scale
            var sy = cy + y2 * rr * scale

            if (t != null || touchStrength > 0.01f) {
                val tx = t?.x ?: cx; val ty = t?.y ?: cy
                val dx = sx - tx; val dy = sy - ty
                val d = sqrt(dx * dx + dy * dy)
                if (d < influence && d > 0.001f) {
                    val push = (1f - d / influence).pow(2) * influence * 0.35f * touchStrength
                    sx += dx / d * push; sy += dy / d * push
                }
            }

            val depth = (z2 + 1f) / 2f // 0 back .. 1 front
            var a = (0.10f + 0.85f * depth.pow(1.6f)) * (1f - disperse) * intro.pow(0.5f)
            if (a <= 0.01f) continue
            a = a.coerceIn(0f, 1f)
            val band = min(BANDS - 1, (depth * BANDS).toInt())
            val buf = buffers[band]
            val n = counts[band]
            buf[n * 2] = sx; buf[n * 2 + 1] = sy
            counts[band] = n + 1
        }

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            for (b in 0 until BANDS) {
                val n = counts[b]
                if (n == 0) continue
                val depth = (b + 0.5f) / BANDS
                val alpha = ((0.10f + 0.85f * depth.pow(1.6f)) * (1f - disperse) * intro.pow(0.5f)).coerceIn(0f, 1f)
                paints[b].color = tint.copy(alpha = alpha).toArgb()
                paints[b].strokeWidth = (0.9f + 1.5f * depth) * density
                native.drawPoints(buffers[b], 0, n * 2, paints[b])
            }
        }
    }
}

private const val BANDS = 8

private fun fibonacciSphere(n: Int): FloatArray {
    val out = FloatArray(n * 3)
    val golden = PI.toFloat() * (3f - sqrt(5f))
    for (i in 0 until n) {
        val y = 1f - (i / (n - 1f)) * 2f
        val rad = sqrt(max(0f, 1f - y * y))
        val th = golden * i
        out[i * 3] = cos(th) * rad
        out[i * 3 + 1] = y
        out[i * 3 + 2] = sin(th) * rad
    }
    return out
}

private fun hash(x: Float): Float {
    val s = sin(x) * 43758.547f
    return s - kotlin.math.floor(s)
}

internal fun lerpColor(a: Color, b: Color, t: Float): Color {
    val k = t.coerceIn(0f, 1f)
    return Color(
        a.red + (b.red - a.red) * k,
        a.green + (b.green - a.green) * k,
        a.blue + (b.blue - a.blue) * k,
        a.alpha + (b.alpha - a.alpha) * k,
    )
}
