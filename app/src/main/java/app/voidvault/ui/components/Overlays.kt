package app.voidvault.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.voidvault.ui.theme.LocalReducedMotion
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ toast

@Stable
class Toaster {
    var message by mutableStateOf<String?>(null)
        private set
    private var serial by mutableStateOf(0)
    internal val key get() = serial

    fun show(text: String) { message = text; serial++ }
    internal fun clear() { message = null }
}

val LocalToaster = staticCompositionLocalOf { Toaster() }

/** Runs a vault operation; a lock mid-way or an I/O failure becomes a toast instead of a crash. */
suspend fun Toaster.guard(block: suspend () -> Unit): Boolean = try {
    block(); true
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: app.voidvault.vault.VaultLockedException) {
    show("Vault locked"); false
} catch (e: Exception) {
    show(e.message?.take(60) ?: "Something went wrong"); false
}

/**
 * White bar, black mono text, rises from the bottom. A hairline drains across it while visible;
 * tapping dismisses early. Announced politely to screen readers.
 */
@Composable
fun BoxScope.ToastHost(toaster: Toaster) {
    var visible by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val drain = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(toaster.key) {
        val m = toaster.message ?: return@LaunchedEffect
        text = m
        visible = true
        drain.snapTo(1f)
        drain.animateTo(0f, tween(2600, easing = androidx.compose.animation.core.LinearEasing))
        visible = false
        toaster.clear()
    }
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 76.dp, start = Space.Gutter, end = Space.Gutter),
        enter = slideInVertically(tween(Motion.QUICK + 80, easing = Motion.EaseOutQuint)) { it } + fadeIn(tween(Motion.QUICK)),
        exit = slideOutVertically(tween(Motion.QUICK)) { it / 2 } + fadeOut(tween(Motion.INSTANT)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(VoidColors.TextPrimary)
                .clickable(remember { MutableInteractionSource() }, null) { visible = false }
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(VoidIcons.Check, null, tint = VoidColors.OnWhite, modifier = Modifier.size(16.dp))
                HSpace(12.dp)
                Text(text.uppercase(), style = VoidType.Label, color = VoidColors.OnWhite, modifier = Modifier.weight(1f))
            }
            Box(Modifier.fillMaxWidth(drain.value).height(2.dp).background(VoidColors.OnWhite.copy(alpha = 0.35f)))
        }
    }
}

// ------------------------------------------------------------------ sheet / dialog

/**
 * Bottom-anchored black panel with a grab handle, over a dimmed backdrop. Slides up on open; drag it
 * down (or tap the backdrop / close) to dismiss. Square corners.
 */
@Composable
fun VoidSheet(onDismiss: () -> Unit, label: String, content: @Composable ColumnScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    val enter = remember { androidx.compose.animation.core.Animatable(if (reduced) 0f else 1f) }
    val drag = remember { androidx.compose.animation.core.Animatable(0f) }
    var panelHeight by remember { mutableStateOf(1) }
    LaunchedEffect(Unit) { enter.animateTo(0f, tween(Motion.REVEAL - 200, easing = Motion.EaseOutQuint)) }
    fun close() {
        scope.launch {
            if (!reduced) drag.animateTo(panelHeight.toFloat(), tween(Motion.QUICK, easing = Motion.EaseInOut))
            onDismiss()
        }
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val travel = (enter.value * panelHeight + drag.value).coerceAtLeast(0f)
        val shown = 1f - (travel / panelHeight.coerceAtLeast(1)).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxSize()
                .background(VoidColors.Bg.copy(alpha = 0.78f * shown))
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = ::close),
        ) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { panelHeight = it.height }
                    .graphicsLayer { translationY = travel }
                    .background(VoidColors.Bg)
                    .border(width = 1.dp, color = VoidColors.Line)
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { d -> scope.launch { drag.snapTo((drag.value + d).coerceAtLeast(0f)) } },
                        onDragStopped = { v ->
                            if (drag.value > panelHeight * 0.28f || v > 1800f) close()
                            else drag.animateTo(0f, tween(Motion.QUICK, easing = Motion.EaseOutQuint))
                        },
                    )
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = Space.Gutter, end = Space.Gutter, bottom = 24.dp),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 36.dp, height = 3.dp).background(VoidColors.ControlLine))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoLabel(label, modifier = Modifier.weight(1f))
                    IconAction(VoidIcons.Close, "Close", tint = VoidColors.TextTertiary, modifier = Modifier.graphicsLayer { translationX = 12.dp.toPx() }) { close() }
                }
                VSpace(12.dp)
                content()
            }
        }
    }
}

/** Confirmation sheet with a destructive or primary action. */
@Composable
fun ConfirmSheet(
    label: String,
    title: String,
    body: String,
    confirm: String,
    danger: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    VoidSheet(onDismiss, label) {
        Text(title, style = VoidType.Headline, color = VoidColors.TextPrimary)
        VSpace(12.dp)
        Text(body, style = VoidType.Body, color = VoidColors.TextSecondary)
        VSpace(28.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton("Cancel", Modifier.weight(1f), onClick = onDismiss)
            if (danger) OutlineButton(confirm, Modifier.weight(1f), color = VoidColors.Danger, onClick = onConfirm)
            else PrimaryButton(confirm, Modifier.weight(1f), onClick = onConfirm)
        }
    }
}

/** Terminal window panel (sharelocal / Temporal config window). */
@Composable
fun TerminalPanel(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.background(VoidColors.BgRaised).border(1.dp, VoidColors.AccentLow)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(3) {
                Box(Modifier.padding(end = 6.dp).size(6.dp).background(VoidColors.ControlLine))
            }
            HSpace(8.dp)
            Text(title, style = VoidType.MonoBody, color = VoidColors.TextTertiary)
        }
        Hairline(color = VoidColors.AccentLow)
        Column(Modifier.padding(16.dp), content = content)
    }
}
