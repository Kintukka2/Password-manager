package app.voidvault.ui.components

import android.graphics.RuntimeShader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import app.voidvault.ui.theme.LocalReducedMotion
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ------------------------------------------------------------------ scramble ("decrypt") text

private const val GLYPHS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*+=?<>/\\|{}[]~"

/**
 * Shows [text] masked; when [revealed] flips true each character cycles through random glyphs and
 * settles left→right (25ms stagger). Flipping back re-scrambles into dots. Mono font keeps width fixed.
 */
@Composable
fun ScrambleText(
    text: String,
    revealed: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = VoidType.Secret,
    color: Color = VoidColors.TextPrimary,
    mask: Char = '•',
    glyphs: String = GLYPHS,
    maxLines: Int = 3,
    onTick: (() -> Unit)? = null,
) {
    val progress = remember { Animatable(if (revealed) 1f else 0f) }
    var frame by remember { mutableIntStateOf(0) }
    val n = text.length.coerceAtLeast(1)
    val total = 300 + n * 25
    val reduced = LocalReducedMotion.current

    LaunchedEffect(revealed, text) {
        if (reduced) { progress.snapTo(if (revealed) 1f else 0f); return@LaunchedEffect }
        launch {
            progress.animateTo(if (revealed) 1f else 0f, tween(if (revealed) total else total / 2, easing = LinearEasing))
        }
        // glyph churn ~25 fps while animating
        while (progress.isRunning || frame == 0) {
            frame++
            delay(40)
            if (!progress.isRunning) break
        }
    }

    var lastSettled by remember { mutableIntStateOf(-1) }
    val p = progress.value
    val shown = buildString {
        val rnd = Random(frame * 31 + text.hashCode())
        for (i in text.indices) {
            // character i settles when p passes its threshold
            val settleAt = (300f + i * 25f) / total
            val startAt = (i * 25f) / total * 0.5f
            when {
                p >= settleAt -> append(text[i])
                p > startAt -> append(glyphs[rnd.nextInt(glyphs.length)])
                else -> append(mask)
            }
        }
    }
    val settled = (0 until text.length).count { p >= (300f + it * 25f) / total }
    if (onTick != null && revealed && settled != lastSettled) {
        if (settled % 2 == 0 && settled > 0) onTick()
        lastSettled = settled
    }
    Text(shown, modifier = modifier, style = style, color = color, maxLines = maxLines)
}

// ------------------------------------------------------------------ ring timer

/** Hairline ring with an accent arc that drains clockwise from 12 o'clock. */
@Composable
fun RingTimer(
    progress: Float,
    modifier: Modifier = Modifier,
    track: Color = VoidColors.LineStrong,
    color: Color = VoidColors.Accent,
    stroke: Dp = 1.5.dp,
    dotted: Boolean = false,
) {
    Canvas(modifier) {
        val s = stroke.toPx()
        val inset = s
        val d = min(size.width, size.height) - inset * 2
        val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
        if (dotted) {
            val dots = 96
            val r = d / 2
            val c = Offset(size.width / 2, size.height / 2)
            for (i in 0 until dots) {
                val f = i / dots.toFloat()
                val ang = -PI / 2 + f * 2 * PI
                val on = f <= progress
                drawCircle(
                    if (on) color else track, radius = if (on) s * 0.9f else s * 0.6f,
                    center = Offset(c.x + (r * cos(ang)).toFloat(), c.y + (r * sin(ang)).toFloat()),
                )
            }
        } else {
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(1.dp.toPx()))
            drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Butt))
        }
    }
}

// ------------------------------------------------------------------ AGSL: 1-bit ordered dither orb

private const val DITHER_SRC = """
uniform float2 res;
uniform float time;
uniform float cell;
uniform float spin;
layout(color) uniform half4 ink;

float bayer2(float2 a) { a = floor(a); return fract(dot(a, float2(0.5, a.y * 0.75))); }
float bayer4(float2 a) { return bayer2(0.5 * a) * 0.25 + bayer2(a); }
float bayer8(float2 a) { return bayer4(0.5 * a) * 0.25 + bayer2(a); }

half4 main(float2 frag) {
    float2 p = floor(frag / cell) * cell + cell * 0.5;
    float2 uv = (p - res * 0.5) / min(res.x, res.y);
    float R = 0.36;
    float d = length(uv);
    float lum = 0.0;
    if (d < R) {
        float z = sqrt(R * R - d * d);
        float3 n = normalize(float3(uv, z));
        float a = time * 0.35 + spin;
        float3 l = normalize(float3(cos(a) * 0.8, -0.55, sin(a) * 0.6 + 0.6));
        lum = clamp(dot(n, l), 0.0, 1.0);
        // latitude bands, like a planet / event horizon
        float lat = asin(clamp(n.y, -1.0, 1.0));
        lum *= 0.82 + 0.18 * sin(lat * 18.0 + time * 0.6);
        lum = pow(lum, 1.25);
    } else {
        // faint accretion ring
        float ring = exp(-pow((d - R * 1.32) * 38.0, 2.0)) * 0.55;
        float ang = atan(uv.y, uv.x);
        ring *= 0.6 + 0.4 * sin(ang * 3.0 - time * 0.8);
        lum = ring;
    }
    float t = bayer8(frag / cell);
    return lum > max(t, 0.06) ? ink : half4(0.0);
}
"""

/** AGSL needs hardware rendering; host-side renderers (Robolectric previews) fall back to CPU. */
val shadersSupported: Boolean = android.os.Build.FINGERPRINT != "robolectric"

/** Pixel-art dithered orb with a rotating light (xmcp-style). API 33+ (AGSL). */
@Composable
fun DitherOrb(modifier: Modifier = Modifier, cell: Dp = 3.dp, ink: Color = VoidColors.TextPrimary, spin: Float = 0f) {
    if (!shadersSupported) { DitherOrbCpu(modifier, cell, ink, spin); return }
    val shader = remember { RuntimeShader(DITHER_SRC) }
    var time by remember { mutableFloatStateOf(1.6f) }
    val reduced = LocalReducedMotion.current
    LaunchedEffect(reduced) {
        if (reduced) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1e9f }
    }
    val cellPx = with(LocalDensity.current) { cell.toPx() }
    Box(
        modifier.drawWithCache {
            val brush = ShaderBrush(shader)
            onDrawBehind {
                shader.setFloatUniform("res", size.width, size.height)
                shader.setFloatUniform("time", time)
                shader.setFloatUniform("cell", cellPx)
                shader.setFloatUniform("spin", spin)
                shader.setColorUniform("ink", ink.toArgb())
                drawRect(brush)
            }
        },
    )
}

// ------------------------------------------------------------------ AGSL: film grain overlay

private const val GRAIN_SRC = """
uniform float time;
uniform float amount;
float h(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }
half4 main(float2 frag) {
    float n = h(floor(frag) + floor(time * 24.0));
    return half4(half3(1.0), n * amount);
}
"""

/** Subtle animated film grain over the content (very low alpha). */
fun Modifier.grain(amount: Float = 0.045f): Modifier = if (!shadersSupported) this else composed {
    val shader = remember { RuntimeShader(GRAIN_SRC) }
    var time by remember { mutableFloatStateOf(0f) }
    val reduced = LocalReducedMotion.current
    LaunchedEffect(reduced) {
        if (reduced) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1e9f }
    }
    drawWithCache {
        val brush = ShaderBrush(shader)
        onDrawWithContent {
            drawContent()
            shader.setFloatUniform("time", time)
            shader.setFloatUniform("amount", amount)
            drawRect(brush, blendMode = BlendMode.SrcOver)
        }
    }
}

// ------------------------------------------------------------------ per-letter reveal

/** Letters rise + rotate in with a 40ms stagger (La Petite Jumelle). For short single-line words. */
@Composable
fun LetterReveal(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = VoidType.DisplayXL,
    color: Color = VoidColors.TextPrimary,
    delayMs: Int = 0,
    key: Any = text,
) {
    val reduced = LocalReducedMotion.current
    val anims = remember(key) { text.map { Animatable(if (reduced) 1f else 0f) } }
    LaunchedEffect(key) {
        if (reduced) return@LaunchedEffect
        delay(delayMs.toLong())
        anims.forEachIndexed { i, a ->
            launch {
                delay(i * 40L)
                a.animateTo(1f, tween(Motion.REVEAL, easing = Motion.EaseOutExpo))
            }
        }
    }
    val risePx = with(LocalDensity.current) { 40.dp.toPx() }
    Row(modifier.wordSemantics(text)) {
        text.forEachIndexed { i, ch ->
            val v = anims[i].value
            Text(
                ch.toString(), style = style, color = color,
                modifier = Modifier.graphicsLayer {
                    alpha = v
                    translationY = (1f - v) * risePx
                    rotationZ = (1f - v) * 8f
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f)
                },
            )
        }
    }
}

/** Fade + 14dp rise on first composition, staggered by [index] (Temporal entrance). */
fun Modifier.enter(index: Int = 0, baseDelay: Int = 0): Modifier = composed {
    val reduced = LocalReducedMotion.current
    val a = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        delay((baseDelay + min(index, 7) * Motion.STAGGER).toLong())
        a.animateTo(1f, tween(Motion.REVEAL, easing = Motion.EaseOutQuint))
    }
    val rise = with(LocalDensity.current) { 14.dp.toPx() }
    graphicsLayer { alpha = a.value; translationY = (1f - a.value) * rise }
}

// ------------------------------------------------------------------ live status dot

@Composable
fun PulseDot(modifier: Modifier = Modifier, color: Color = VoidColors.Accent) {
    val t = rememberInfiniteTransition(label = "pulse")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Canvas(modifier.size(14.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        drawCircle(color.copy(alpha = (1f - p) * 0.5f), radius = 3.dp.toPx() + p * 4.dp.toPx(), center = c, style = Stroke(1.dp.toPx()))
        drawCircle(color, radius = 3.dp.toPx(), center = c)
    }
}

// ------------------------------------------------------------------ drum picker

/**
 * Horizontal snapping number drum (Mercuryo stats carousel): the centred value is large and white,
 * neighbours shrink and fade.
 */
@Composable
fun DrumPicker(
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemWidth: Dp = 64.dp,
) {
    val values = remember(range) { range.toList() }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (value - range.first).coerceIn(0, values.lastIndex))
    val fling = rememberSnapFlingBehavior(state)
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val itemPx = with(density) { itemWidth.toPx() }

    val centered by remember {
        derivedStateOf { (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0).coerceIn(0, values.lastIndex) }
    }
    LaunchedEffect(state) {
        snapshotFlow { centered }.distinctUntilChanged().collect {
            haptics.tick()
            onValueChange(values[it])
        }
    }
    LaunchedEffect(value) {
        val idx = (value - range.first).coerceIn(0, values.lastIndex)
        if (idx != centered && !state.isScrollInProgress) state.scrollToItem(idx)
    }

    BoxWithConstraints(modifier.fillMaxWidth().height(72.dp)) {
        val side = (maxWidth - itemWidth) / 2
        LazyRow(
            state = state,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = side),
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(values) { i, v ->
                Box(
                    Modifier.width(itemWidth).height(72.dp).graphicsLayer {
                        val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
                        val center = (state.layoutInfo.viewportStartOffset + state.layoutInfo.viewportEndOffset) / 2f
                        val dist = if (info != null) abs(info.offset + info.size / 2f - center) / itemPx else 3f
                        val k = (1f - dist / 3f).coerceIn(0f, 1f)
                        alpha = 0.15f + 0.85f * k * k
                        scaleX = 0.55f + 0.45f * k; scaleY = scaleX
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(v.toString().padStart(2, '0'), style = VoidType.SecretXL, color = VoidColors.TextPrimary)
                }
            }
        }
        // centre hairline brackets
        Canvas(Modifier.align(Alignment.Center).width(itemWidth).height(72.dp)) {
            val w = 1.dp.toPx(); val l = 8.dp.toPx()
            val c = VoidColors.Accent
            drawLine(c, Offset(0f, 0f), Offset(l, 0f), w); drawLine(c, Offset(0f, 0f), Offset(0f, l), w)
            drawLine(c, Offset(size.width, 0f), Offset(size.width - l, 0f), w); drawLine(c, Offset(size.width, 0f), Offset(size.width, l), w)
            drawLine(c, Offset(0f, size.height), Offset(l, size.height), w); drawLine(c, Offset(0f, size.height), Offset(0f, size.height - l), w)
            drawLine(c, Offset(size.width, size.height), Offset(size.width - l, size.height), w); drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - l), w)
        }
    }
}


// CPU port of DITHER_SRC (static frame), used where RuntimeShader can't run.
@Composable
private fun DitherOrbCpu(modifier: Modifier, cell: Dp, ink: Color, spin: Float) {
    val cellPx = with(LocalDensity.current) { cell.toPx() }
    Canvas(modifier) {
        val cols = (size.width / cellPx).toInt().coerceAtLeast(1)
        val rows = (size.height / cellPx).toInt().coerceAtLeast(1)
        val m = min(size.width, size.height)
        fun bayer2(x: Float, y: Float): Float {
            val ax = kotlin.math.floor(x); val ay = kotlin.math.floor(y)
            val v = ax * 0.5f + ay * ay * 0.75f
            return v - kotlin.math.floor(v)
        }
        fun bayer4(x: Float, y: Float) = bayer2(0.5f * x, 0.5f * y) * 0.25f + bayer2(x, y)
        fun bayer8(x: Float, y: Float) = bayer4(0.5f * x, 0.5f * y) * 0.25f + bayer2(x, y)
        val a = spin + 1.2f
        val lx0 = cos(a) * 0.8f; val ly0 = -0.55f; val lz0 = sin(a) * 0.6f + 0.6f
        val ll = kotlin.math.sqrt(lx0 * lx0 + ly0 * ly0 + lz0 * lz0)
        val lx = lx0 / ll; val ly = ly0 / ll; val lz = lz0 / ll
        val r = 0.36f
        for (j in 0 until rows) for (i in 0 until cols) {
            val px = i * cellPx + cellPx / 2; val py = j * cellPx + cellPx / 2
            val ux = (px - size.width / 2) / m; val uy = (py - size.height / 2) / m
            val d = kotlin.math.sqrt(ux * ux + uy * uy)
            var lum: Float
            if (d < r) {
                val z = kotlin.math.sqrt(r * r - d * d)
                val nl = kotlin.math.sqrt(ux * ux + uy * uy + z * z)
                val nx = ux / nl; val ny = uy / nl; val nz = z / nl
                lum = (nx * lx + ny * ly + nz * lz).coerceIn(0f, 1f)
                val lat = kotlin.math.asin(ny.coerceIn(-1f, 1f))
                lum *= 0.82f + 0.18f * sin(lat * 18f)
                lum = Math.pow(lum.toDouble(), 1.25).toFloat()
            } else {
                val k = (d - r * 1.32f) * 38f
                lum = kotlin.math.exp(-(k * k)) * 0.55f * (0.6f + 0.4f * sin(kotlin.math.atan2(uy, ux) * 3f))
            }
            if (lum > maxOf(bayer8(px / cellPx, py / cellPx), 0.06f)) {
                drawRect(ink, Offset(i * cellPx, j * cellPx), Size(cellPx, cellPx))
            }
        }
    }
}


/** Letter-by-letter rows read as one word (and one heading) to screen readers. */
private fun Modifier.wordSemantics(text: String): Modifier = clearAndSetSemantics {
    contentDescription = text
    heading()
}
