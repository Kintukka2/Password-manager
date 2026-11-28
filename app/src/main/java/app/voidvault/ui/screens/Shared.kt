package app.voidvault.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.voidvault.generator.StrengthResult
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import java.util.concurrent.TimeUnit

fun strengthColor(score: Int): Color = when (score) {
    0, 1 -> VoidColors.Danger
    2 -> VoidColors.Warn
    3 -> VoidColors.TextPrimary
    else -> VoidColors.Accent
}

/** Five hairline segments, label, entropy and crack time. */
@Composable
fun StrengthMeter(result: StrengthResult?, modifier: Modifier = Modifier) {
    val score = result?.score ?: -1
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0..4) {
                val on = i <= score
                val c by animateColorAsState(if (on) strengthColor(score) else VoidColors.Line, tween(Motion.QUICK), label = "s$i")
                val h by animateFloatAsState(if (on) 1f else 0.34f, tween(Motion.QUICK, easing = Motion.EaseOutQuint), label = "h$i")
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(h).background(c))
                }
            }
        }
        VSpace(10.dp)
        Row(Modifier.fillMaxWidth()) {
            MonoLabel(result?.label ?: "—", color = if (result == null) VoidColors.TextMuted else strengthColor(score))
            Box(Modifier.weight(1f))
            if (result != null) {
                MonoLabel("${result.entropyBits.toInt()} bits · ${result.crackTime}", color = VoidColors.TextTertiary)
            }
        }
        val warn = result?.warning
        if (warn != null) {
            VSpace(6.dp)
            Text(warn, style = VoidType.BodySmall, color = VoidColors.TextTertiary)
        }
    }
}

/** "4 months ago" style relative time. */
fun relativeTime(ms: Long, now: Long = System.currentTimeMillis()): String {
    if (ms <= 0) return "never"
    val d = now - ms
    val days = TimeUnit.MILLISECONDS.toDays(d)
    return when {
        d < TimeUnit.MINUTES.toMillis(1) -> "just now"
        d < TimeUnit.HOURS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toMinutes(d)} min ago"
        d < TimeUnit.DAYS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toHours(d)} h ago"
        days < 30 -> "$days day${if (days == 1L) "" else "s"} ago"
        days < 365 -> "${days / 30} month${if (days / 30 == 1L) "" else "s"} ago"
        else -> "${days / 365} year${if (days / 365 == 1L) "" else "s"} ago"
    }
}

/** Square monogram tile: first letter in mono on a hairline frame. */
@Composable
fun Monogram(title: String, modifier: Modifier = Modifier, size: Int = 40, accent: Boolean = false) {
    val letter = title.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "·"
    Box(
        modifier
            .size(size.dp)
            .background(if (accent) VoidColors.Accent else VoidColors.BgRaised)
            .padding(1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = VoidType.LabelLarge.copy(fontSize = VoidType.LabelLarge.fontSize * (size / 40f)), color = if (accent) VoidColors.OnWhite else VoidColors.TextPrimary)
    }
}
