package app.voidvault.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import app.voidvault.ui.theme.LocalHaptics
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType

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

// ------------------------------------------------------------------ type helpers

@Composable
fun MonoLabel(text: String, modifier: Modifier = Modifier, color: Color = VoidColors.TextTertiary, style: TextStyle = VoidType.Label) {
    Text(text.uppercase(), modifier = modifier, style = style, color = color, maxLines = 1)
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

/** Solid white block, black mono label. Inverts on press (120ms). */
@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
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
            .height(52.dp)
            .background(bg)
            .border(1.dp, if (enabled) VoidColors.TextPrimary else VoidColors.Line)
            .clickable(src, indication = null, enabled = enabled, role = Role.Button) { haptics.tap(); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = VoidType.LabelLarge, color = fg)
    }
}

/** 1px white outline; fills on press. */
@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = VoidColors.TextPrimary, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val bg by animateColorAsState(if (pressed) color else Color.Transparent, tween(Motion.INSTANT), label = "bg")
    val fg by animateColorAsState(if (pressed) VoidColors.OnWhite else if (enabled) color else VoidColors.TextMuted, tween(Motion.INSTANT), label = "fg")
    Box(
        modifier
            .height(52.dp)
            .background(bg)
            .border(1.dp, if (enabled) color else VoidColors.Line)
            .clickable(src, indication = null, enabled = enabled, role = Role.Button) { haptics.tap(); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = VoidType.LabelLarge, color = fg)
    }
}

/** Mono uppercase action with a trailing glyph; the underline draws in left→right on press. */
@Composable
fun ArrowLink(
    text: String,
    modifier: Modifier = Modifier,
    glyph: String = "→",
    color: Color = VoidColors.TextPrimary,
    underline: Boolean = true,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val progress by animateFloatAsState(if (pressed) 1f else 0f, tween(Motion.QUICK, easing = Motion.EaseOutQuint), label = "u")
    Row(
        modifier
            .clickable(src, indication = null, role = Role.Button) { haptics.tap(); onClick() }
            .padding(vertical = 10.dp)
            .drawBehind {
                if (underline) {
                    val y = size.height - 2.dp.toPx()
                    drawLine(color.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    drawLine(color, Offset(0f, y), Offset(size.width * progress, y), 1.dp.toPx())
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(text.uppercase(), style = VoidType.Label, color = color)
        Text(glyph, style = VoidType.Label, color = color)
    }
}

/** Dashed 1px meta badge: `LOCAL ONLY`, `v1.0`. */
@Composable
fun DashedBadge(text: String, modifier: Modifier = Modifier, color: Color = VoidColors.TextTertiary) {
    Box(
        modifier
            .drawBehind {
                drawRect(
                    color = VoidColors.LineStrong,
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
            }
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(text.uppercase(), style = VoidType.Label, color = color)
    }
}

/** Mono filter chip: inverted when selected. */
@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, count: Int? = null, uppercase: Boolean = true, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val bg by animateColorAsState(if (selected) VoidColors.TextPrimary else Color.Transparent, tween(Motion.QUICK), label = "c")
    val fg by animateColorAsState(if (selected) VoidColors.OnWhite else VoidColors.TextTertiary, tween(Motion.QUICK), label = "f")
    Row(
        modifier
            .background(bg)
            .border(BorderStroke(1.dp, if (selected) VoidColors.TextPrimary else VoidColors.Line))
            .clickable(remember { MutableInteractionSource() }, null) { haptics.tick(); onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (uppercase) text.uppercase() else text, style = VoidType.Label, color = fg)
        if (count != null) {
            Text("  ${count.toString().padStart(2, '0')}", style = VoidType.Label, color = fg.copy(alpha = 0.55f))
        }
    }
}

/** Square mono toggle: `[■]` / `[ ]`. */
@Composable
fun Toggle(checked: Boolean, modifier: Modifier = Modifier) {
    val fill by animateFloatAsState(if (checked) 1f else 0f, tween(Motion.QUICK, easing = Motion.EaseOutQuint), label = "t")
    Box(
        modifier.size(width = 40.dp, height = 22.dp).border(1.dp, if (checked) VoidColors.TextPrimary else VoidColors.LineStrong),
    ) {
        Box(
            Modifier
                .padding(3.dp)
                .size(16.dp)
                .align(Alignment.CenterStart)
                .drawBehind {
                    val travel = 40.dp.toPx() - 6.dp.toPx() - size.width
                    drawRect(
                        if (checked) VoidColors.TextPrimary else VoidColors.TextMuted,
                        topLeft = Offset(travel * fill, 0f), size = size,
                    )
                },
        )
    }
}

// ------------------------------------------------------------------ inputs

/**
 * Hairline-underlined text field with a mono label above. The underline turns accent on focus.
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
    trailing: (@Composable () -> Unit)? = null,
    style: TextStyle = if (mono || secret) VoidType.Secret.copy(fontSize = VoidType.BodyLarge.fontSize) else VoidType.BodyLarge,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val line by animateColorAsState(if (focused) VoidColors.Accent else VoidColors.Line, tween(Motion.QUICK), label = "l")
    Column(modifier) {
        MonoLabel(label, color = if (focused) VoidColors.TextSecondary else VoidColors.TextTertiary)
        VSpace(10.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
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
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailing != null) { HSpace(12.dp); trailing() }
        }
        VSpace(12.dp)
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
    }
}

/** Top bar: mono breadcrumb on the left, actions on the right. */
@Composable
fun TopBar(left: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, right: @Composable () -> Unit = {}) {
    val haptics = rememberHaptics()
    Row(
        modifier.fillMaxWidth().height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Text(
                "←", style = VoidType.LabelLarge, color = VoidColors.TextPrimary,
                modifier = Modifier
                    .clickable(remember { MutableInteractionSource() }, null) { haptics.tap(); onBack() }
                    .padding(end = 16.dp, top = 12.dp, bottom = 12.dp),
            )
        }
        MonoLabel(left, color = VoidColors.TextTertiary, modifier = Modifier.weight(1f))
        right()
    }
}
