package app.voidvault.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.voidvault.ui.theme.LocalReducedMotion
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import kotlinx.coroutines.launch

enum class PinState { IDLE, BUSY, ERROR, SUCCESS }

/**
 * One square per digit. Filled squares pop in; BUSY runs an accent wave while the key is derived;
 * ERROR turns them red and shakes ([shakeKey] increments); SUCCESS fills them accent.
 */
@Composable
fun PinDots(length: Int, filled: Int, state: PinState, shakeKey: Int, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val shake = remember { Animatable(0f) }
    LaunchedEffect(shakeKey) {
        if (shakeKey == 0 || reduced) return@LaunchedEffect
        launch { for (x in listOf(12f, -10f, 8f, -6f, 3f, 0f)) shake.animateTo(x, tween(45, easing = LinearEasing)) }
    }
    val wave = rememberInfiniteTransition(label = "wave")
    val phase by wave.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "p")
    val density = LocalDensity.current
    Row(
        modifier
            .graphicsLayer { translationX = with(density) { shake.value.dp.toPx() } }
            .semantics {
                contentDescription = when (state) {
                    PinState.BUSY -> "Checking PIN"
                    PinState.ERROR -> "Wrong PIN"
                    else -> "$filled of $length digits entered"
                }
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until length) {
            val on = i < filled
            val target = when {
                state == PinState.ERROR -> VoidColors.Danger
                state == PinState.SUCCESS -> VoidColors.Accent
                state == PinState.BUSY -> VoidColors.Accent
                on -> VoidColors.TextPrimary
                else -> Color.Transparent
            }
            val fill by animateColorAsState(target, tween(Motion.INSTANT), label = "f$i")
            val pop by animateFloatAsState(if (on) 1f else 0.6f, tween(Motion.QUICK, easing = Motion.Overshoot), label = "s$i")
            val busyLift = if (state == PinState.BUSY && !reduced) {
                val local = ((phase * length) - i).let { if (it < 0) it + length else it }
                (1f - (local / 1.5f)).coerceIn(0f, 1f)
            } else 0f
            Box(
                Modifier
                    .size(12.dp)
                    .graphicsLayer {
                        val sc = if (on || state != PinState.IDLE) pop else 1f
                        scaleX = sc; scaleY = sc
                        translationY = -busyLift * 6.dp.toPx()
                        alpha = if (state == PinState.BUSY) 0.45f + 0.55f * busyLift else 1f
                    }
                    .background(fill)
                    .border(1.dp, if (on || state != PinState.IDLE) fill else VoidColors.ControlLine),
            )
        }
    }
}

/**
 * 3×4 keypad. [leftKey] fills the bottom-left slot (e.g. fingerprint); bottom-right is backspace
 * (long-press clears). Keys are ≥64dp with press scale + highlight and a haptic tick.
 */
@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyHeight: Dp = 66.dp,
    leftKey: (@Composable RowScope.() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("123", "456", "789").forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { d -> DigitKey(d, enabled, keyHeight) { onDigit(d) } }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (leftKey != null) leftKey() else Box(Modifier.weight(1f).height(keyHeight))
            DigitKey('0', enabled, keyHeight) { onDigit('0') }
            PadKey(
                enabled = enabled, height = keyHeight, label = "Delete digit", longLabel = "Clear PIN",
                onClick = onBackspace, onLongClick = onClear,
            ) { tint -> Icon(VoidIcons.Backspace, null, tint = tint, modifier = Modifier.size(24.dp)) }
        }
    }
}

@Composable
private fun RowScope.DigitKey(d: Char, enabled: Boolean, height: Dp, onClick: () -> Unit) {
    PadKey(enabled = enabled, height = height, label = d.toString(), onClick = onClick) { tint ->
        Text(d.toString(), style = VoidType.DisplayL.copy(fontSize = 30.sp, fontWeight = FontWeight.Light, lineHeight = 34.sp), color = tint)
    }
}

/** A keypad slot with the shared press language; usable for custom left keys (fingerprint). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RowScope.PadKey(
    enabled: Boolean = true,
    height: Dp = 66.dp,
    label: String,
    longLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable (tint: Color) -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val bg by animateColorAsState(if (pressed) VoidColors.BgElevated else Color.Transparent, tween(Motion.INSTANT), label = "k")
    Box(
        Modifier
            .weight(1f)
            .height(height)
            .pressScale(src, 0.94f)
            .background(bg)
            .combinedClickable(
                interactionSource = src, indication = null, enabled = enabled, role = Role.Button,
                onClickLabel = label, onLongClickLabel = longLabel,
                onLongClick = onLongClick?.let { { haptics.heavy(); it() } },
                onClick = { haptics.tick(); onClick() },
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content(if (enabled) VoidColors.TextPrimary else VoidColors.TextMuted)
    }
}
