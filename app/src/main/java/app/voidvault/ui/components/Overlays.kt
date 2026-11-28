package app.voidvault.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import kotlinx.coroutines.delay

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

/** White bar, black mono text, rises from the bottom (2.4s). */
@Composable
fun BoxScope.ToastHost(toaster: Toaster) {
    var visible by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(toaster.key) {
        val m = toaster.message ?: return@LaunchedEffect
        text = m
        visible = true
        delay(2400)
        visible = false
        toaster.clear()
    }
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 76.dp, start = Space.Gutter, end = Space.Gutter),
        enter = slideInVertically(tween(Motion.QUICK, easing = Motion.EaseOutQuint)) { it } + fadeIn(tween(Motion.QUICK)),
        exit = slideOutVertically(tween(Motion.QUICK)) { it / 2 } + fadeOut(tween(Motion.QUICK)),
    ) {
        Row(
            Modifier.fillMaxWidth().background(VoidColors.TextPrimary).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text.uppercase(), style = VoidType.Label, color = VoidColors.OnWhite, modifier = Modifier.weight(1f))
            Text("■", style = VoidType.Label, color = VoidColors.OnWhite)
        }
    }
}

// ------------------------------------------------------------------ sheet / dialog

/**
 * Bottom-anchored black panel with a 1px top hairline over a dimmed backdrop. Square corners.
 */
@Composable
fun VoidSheet(onDismiss: () -> Unit, label: String, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(VoidColors.Bg.copy(alpha = 0.72f))
                .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss),
        ) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(VoidColors.Bg)
                    .border(width = 1.dp, color = VoidColors.Line)
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = Space.Gutter, vertical = 24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoLabel(label, modifier = Modifier.weight(1f))
                    Text(
                        "ESC ×", style = VoidType.Label, color = VoidColors.TextTertiary,
                        modifier = Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss).padding(8.dp),
                    )
                }
                VSpace(20.dp)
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
                Box(Modifier.padding(end = 6.dp).background(VoidColors.LineStrong).padding(3.dp))
            }
            HSpace(8.dp)
            Text(title, style = VoidType.MonoBody, color = VoidColors.TextTertiary)
        }
        Hairline(color = VoidColors.AccentLow)
        Column(Modifier.padding(16.dp), content = content)
    }
}
