package app.voidvault.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.voidvault.ui.theme.LocalHaptics
import app.voidvault.ui.theme.LocalReducedMotion
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ haptics

class Haptics(private val view: android.view.View, private val enabled: Boolean) {
    private fun fire(c: Int) { if (enabled) view.performHapticFeedback(c) }
    fun tick() = fire(HapticFeedbackConstants.CLOCK_TICK)
    fun tap() = fire(HapticFeedbackConstants.VIRTUAL_KEY)
    fun confirm() = fire(HapticFeedbackConstants.CONFIRM)
    fun reject() = fire(HapticFeedbackConstants.REJECT)
    fun heavy() = fire(HapticFeedbackConstants.LONG_PRESS)
    fun toggle(on: Boolean) = fire(if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    val enabled = LocalHaptics.current
    return remember(view, enabled) { Haptics(view, enabled) }
}

// ------------------------------------------------------------------ interaction primitives

/** Minimum touch target (Android guidance). */
val TouchTarget = 48.dp

/**
 * Press feedback that never moves surrounding layout: a 3% scale-down drawn in the graphics layer,
 * 120ms in, released on a gentle ease-out.
 */
fun Modifier.pressScale(source: InteractionSource, scale: Float = 0.97f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) scale else 1f, tween(if (pressed) Motion.INSTANT else Motion.QUICK, easing = Motion.EaseOutQuint), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}

// ------------------------------------------------------------------ type helpers

@Composable
fun MonoLabel(text: String, modifier: Modifier = Modifier, color: Color = VoidColors.TextTertiary, style: TextStyle = VoidType.Label) {
    Text(text.uppercase(), modifier = modifier, style = style, color = color, maxLines = 1)
}

/**
 * Oversized headline that steps its size down instead of wrapping or clipping at large font
 * scales and on narrow phones. Marked as a heading for screen readers.
 */
@Composable
fun DisplayText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = VoidColors.TextPrimary, minSize: Float = 26f) {
    BasicText(
        text = text,
        style = style.copy(color = color),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = minSize.sp, maxFontSize = style.fontSize, stepSize = 2.sp),
        modifier = modifier.semantics { heading() },
    )
}

@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = VoidColors.SurfaceLine) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))

// ------------------------------------------------------------------ buttons

/** Hairline that sweeps across a busy button (key derivation, saving). */
@Composable
private fun BusySweep(color: Color) {
    val t = rememberInfiniteTransition(label = "busy")
    val x by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = Motion.EaseInOut), RepeatMode.Restart), label = "x")
    Box(Modifier.fillMaxWidth().fillMaxHeight().drawBehind {
        val w = size.width * 0.28f
        val left = -w + (size.width + w) * x
        drawLine(color, Offset(left, size.height - 1.dp.toPx()), Offset(left + w, size.height - 1.dp.toPx()), 2.dp.toPx())
    })
}

/** Solid white block, black mono label. Inverts on press; optional leading icon and busy sweep. */
@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: ImageVector? = null,
    /** Forward-motion arrows read after the label; everything else leads. */
    iconEnd: Boolean = icon == VoidIcons.ArrowRight,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val active = enabled && !busy
    val bg by animateColorAsState(
        when { !enabled -> VoidColors.BgElevated; pressed -> VoidColors.Bg; else -> VoidColors.TextPrimary },
        tween(Motion.INSTANT), label = "bg",
    )
    val fg by animateColorAsState(
        when { !enabled -> VoidColors.TextMuted; pressed -> VoidColors.TextPrimary; else -> VoidColors.OnWhite },
        tween(Motion.INSTANT), label = "fg",
    )
    Box(
        modifier
            .heightIn(min = 52.dp)
            .pressScale(src)
            .background(bg)
            .border(1.dp, if (enabled) VoidColors.TextPrimary else VoidColors.Line)
            .clickable(src, indication = null, enabled = active, role = Role.Button) { haptics.tap(); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon != null && !iconEnd) Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            if (text.isNotEmpty()) Text(text.uppercase(), style = VoidType.LabelLarge, color = fg)
            if (icon != null && iconEnd) Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        }
        if (busy) BusySweep(VoidColors.Accent)
    }
}

/** 1px outline; fills on press. */
@Composable
fun OutlineButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = VoidColors.TextPrimary,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val bg by animateColorAsState(if (pressed) color else Color.Transparent, tween(Motion.INSTANT), label = "bg")
    val fg by animateColorAsState(if (pressed) VoidColors.OnWhite else if (enabled) color else VoidColors.TextMuted, tween(Motion.INSTANT), label = "fg")
    Box(
        modifier
            .heightIn(min = 52.dp)
            .pressScale(src)
            .background(bg)
            .border(1.dp, if (enabled) color else VoidColors.Line)
            .clickable(src, indication = null, enabled = enabled, role = Role.Button) { haptics.tap(); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            if (text.isNotEmpty()) Text(text.uppercase(), style = VoidType.LabelLarge, color = fg)
        }
    }
}

/**
 * Icon-only control: 48dp target, accessible name, press scale + a square highlight.
 * The visual glyph stays 20dp so rows remain quiet.
 */
@Composable
fun IconAction(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = VoidColors.TextSecondary,
    size: Dp = 20.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val bg by animateColorAsState(if (pressed) VoidColors.BgElevated else Color.Transparent, tween(Motion.INSTANT), label = "ib")
    Box(
        modifier
            .size(TouchTarget)
            .pressScale(src, 0.9f)
            .background(bg)
            .clickable(src, null, enabled = enabled, role = Role.Button, onClickLabel = contentDescription) { haptics.tap(); onClick() }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (enabled) tint else VoidColors.TextFaint, modifier = Modifier.size(size))
    }
}

/**
 * Copy control whose glyph morphs into a check for 1.4s after a successful copy, so feedback lives
 * exactly where the finger is.
 */
@Composable
fun CopyAction(label: String, modifier: Modifier = Modifier, onCopy: () -> Unit) {
    var copiedAt by remember { mutableIntStateOf(0) }
    val haptics = rememberHaptics()
    LaunchedEffect(copiedAt) { if (copiedAt > 0) { delay(1400); copiedAt = 0 } }
    val src = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(TouchTarget)
            .pressScale(src, 0.9f)
            .clickable(src, null, role = Role.Button, onClickLabel = "Copy $label") { haptics.heavy(); onCopy(); copiedAt++ }
            .semantics { contentDescription = if (copiedAt > 0) "$label copied" else "Copy $label" },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = copiedAt > 0,
            transitionSpec = { (scaleIn(tween(Motion.QUICK, easing = Motion.Overshoot), 0.6f) + fadeIn(tween(Motion.INSTANT))) togetherWith fadeOut(tween(Motion.INSTANT)) },
            label = "copy",
        ) { done ->
            Icon(
                if (done) VoidIcons.Check else VoidIcons.Copy, null,
                tint = if (done) VoidColors.Accent else VoidColors.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Mono uppercase action with a trailing icon; the underline draws in left→right on press. 48dp tall. */
@Composable
fun ArrowLink(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = VoidIcons.ArrowRight,
    color: Color = VoidColors.TextPrimary,
    underline: Boolean = true,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val progress by animateFloatAsState(if (pressed) 1f else 0f, tween(Motion.QUICK, easing = Motion.EaseOutQuint), label = "u")
    val nudge by animateFloatAsState(if (pressed) 1f else 0f, tween(Motion.QUICK, easing = Motion.EaseOutQuint), label = "n")
    val density = LocalDensity.current
    Box(
        modifier
            .heightIn(min = TouchTarget)
            .clickable(src, indication = null, role = Role.Button) { haptics.tap(); onClick() },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.drawBehind {
                if (underline) {
                    val y = size.height + 4.dp.toPx()
                    drawLine(color.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    drawLine(color, Offset(0f, y), Offset(size.width * progress, y), 1.dp.toPx())
                }
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text.uppercase(), style = VoidType.Label, color = color)
            if (icon != null) {
                Icon(icon, null, tint = color, modifier = Modifier.size(14.dp).graphicsLayer {
                    translationX = nudge * with(density) { 3.dp.toPx() }
                })
            }
        }
    }
}

/** Dashed 1px meta badge: `LOCAL ONLY`, `v1.0`. Informational, not interactive. */
@Composable
fun DashedBadge(text: String, modifier: Modifier = Modifier, color: Color = VoidColors.TextTertiary) {
    Box(
        modifier
            .drawBehind {
                drawRect(
                    color = VoidColors.ControlLine,
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
            }
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(text.uppercase(), style = VoidType.Label, color = color)
    }
}

/**
 * Mono filter chip. Visual box is 32dp; the touch target is 48dp. Inverted when selected; the count
 * (if any) only appears on the selected chip to keep the row calm.
 */
@Composable
fun Chip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    count: Int? = null,
    uppercase: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val src = remember { MutableInteractionSource() }
    val bg by animateColorAsState(if (selected) VoidColors.TextPrimary else Color.Transparent, tween(Motion.QUICK), label = "c")
    val fg by animateColorAsState(if (selected) VoidColors.OnWhite else VoidColors.TextSecondary, tween(Motion.QUICK), label = "f")
    val border by animateColorAsState(if (selected) VoidColors.TextPrimary else VoidColors.ControlLine, tween(Motion.QUICK), label = "b")
    Box(
        modifier
            .heightIn(min = TouchTarget)
            .clickable(src, null, role = Role.Tab) { haptics.tick(); onClick() }
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .pressScale(src, 0.95f)
                .height(32.dp)
                .background(bg)
                .border(1.dp, border)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(13.dp))
            if (text.isNotEmpty()) Text(if (uppercase) text.uppercase() else text, style = VoidType.Label, color = fg)
            if (count != null && selected) Text(count.toString().padStart(2, '0'), style = VoidType.Label, color = fg.copy(alpha = 0.6f))
        }
    }
}

/** Square toggle track. Purely visual — the enclosing row owns `toggleable` semantics. */
@Composable
fun Toggle(checked: Boolean, modifier: Modifier = Modifier) {
    val fill by animateFloatAsState(if (checked) 1f else 0f, tween(Motion.QUICK, easing = Motion.EaseOutQuint), label = "t")
    val border by animateColorAsState(if (checked) VoidColors.TextPrimary else VoidColors.ControlLine, tween(Motion.QUICK), label = "tb")
    val knob by animateColorAsState(if (checked) VoidColors.TextPrimary else VoidColors.TextTertiary, tween(Motion.QUICK), label = "tk")
    Box(modifier.size(width = 40.dp, height = 22.dp).border(1.dp, border)) {
        Box(
            Modifier
                .padding(3.dp)
                .size(16.dp)
                .align(Alignment.CenterStart)
                .drawBehind {
                    val travel = 40.dp.toPx() - 6.dp.toPx() - size.width
                    drawRect(knob, topLeft = Offset(travel * fill, 0f), size = size)
                },
        )
    }
}

// ------------------------------------------------------------------ inputs

/**
 * Hairline-underlined text field with a mono label above (or, with [showLabel] false, a leading
 * icon and the label kept for screen readers). Underline turns accent on focus, danger on error.
 */
@Composable
fun VoidField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    secret: Boolean = false,
    revealed: Boolean = false,
    mono: Boolean = false,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onIme: () -> Unit = {},
    showLabel: Boolean = true,
    leading: ImageVector? = null,
    error: String? = null,
    shake: Int = 0,
    trailing: (@Composable () -> Unit)? = null,
    style: TextStyle = if (mono || secret) VoidType.Secret.copy(fontSize = VoidType.BodyLarge.fontSize) else VoidType.BodyLarge,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val line by animateColorAsState(
        when { error != null -> VoidColors.Danger; focused -> VoidColors.Accent; else -> VoidColors.ControlLine },
        tween(Motion.QUICK), label = "l",
    )
    // Horizontal shake on [shake] increments (wrong password). Skipped under reduced motion.
    val reduced = LocalReducedMotion.current
    val offset = remember { Animatable(0f) }
    LaunchedEffect(shake) {
        if (shake == 0 || reduced) return@LaunchedEffect
        launch {
            for (x in listOf(10f, -8f, 6f, -4f, 2f, 0f)) offset.animateTo(x, tween(45, easing = LinearEasing))
        }
    }
    val density = LocalDensity.current
    Column(modifier.graphicsLayer { translationX = with(density) { offset.value.dp.toPx() } }) {
        if (showLabel) {
            MonoLabel(label, color = if (focused) VoidColors.TextSecondary else VoidColors.TextTertiary)
            VSpace(10.dp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = if (trailing != null) TouchTarget else 0.dp)) {
            if (leading != null) {
                Icon(leading, null, tint = if (focused) VoidColors.TextPrimary else VoidColors.TextTertiary, modifier = Modifier.size(18.dp))
                HSpace(12.dp)
            }
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = style, color = VoidColors.TextMuted, maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = style.copy(color = VoidColors.TextPrimary),
                    cursorBrush = SolidColor(VoidColors.Accent),
                    singleLine = singleLine,
                    interactionSource = src,
                    visualTransformation = if (secret && !revealed) PasswordVisualTransformation('•') else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (secret) KeyboardType.Password else keyboardType,
                        imeAction = imeAction,
                        autoCorrectEnabled = !(secret || mono),
                    ),
                    keyboardActions = KeyboardActions(onAny = { onIme() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = label
                            if (error != null) error(error)
                        },
                )
            }
            if (trailing != null) { HSpace(4.dp); trailing() }
        }
        VSpace(if (trailing != null) 4.dp else 12.dp)
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        if (error != null) {
            VSpace(8.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(VoidIcons.Alert, null, tint = VoidColors.Danger, modifier = Modifier.size(13.dp))
                HSpace(6.dp)
                MonoLabel(error, color = VoidColors.Danger)
            }
        }
    }
}

/** Top bar: back control (48dp, labelled) + mono breadcrumb on the left, actions on the right. */
@Composable
fun TopBar(left: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, right: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconAction(VoidIcons.ArrowLeft, "Back", tint = VoidColors.TextPrimary, modifier = Modifier.padding(end = 4.dp).graphicsLayer { translationX = -12.dp.toPx() }) { onBack() }
        }
        MonoLabel(left, color = VoidColors.TextTertiary, modifier = Modifier.weight(1f))
        right()
    }
}
