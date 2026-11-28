package app.voidvault.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.voidvault.R

object VoidColors {
    val Bg = Color(0xFF000000)
    val BgRaised = Color(0xFF0A0A0A)
    val BgElevated = Color(0xFF121212)
    val SurfaceLine = Color(0xFF1F1F1F)
    val Line = Color(0xFF2A2A2A)
    val LineStrong = Color(0xFF3A3A3A)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB8B8B8)
    val TextTertiary = Color(0xFF8C8C8C)
    /** 4.9:1 on black — the floor for any text that carries meaning. */
    val TextMuted = Color(0xFF7A7A7A)
    /** Purely decorative numerals/ornaments only (never information). */
    val TextFaint = Color(0xFF4A4A4A)
    /** Boundaries of interactive controls (chips, toggles, input underlines): ≥3:1 non-text contrast. */
    val ControlLine = Color(0xFF5E5E5E)
    val OnWhite = Color(0xFF0A0A0A)
    val Accent = Color(0xFF6EF0DC)
    val AccentDim = Color(0xFF60D2C1)
    val AccentLow = Color(0x2E6EF0DC)
    val Danger = Color(0xFFFF5A4F)
    val Warn = Color(0xFFE8C66A)
}

val Display = FontFamily(
    Font(R.font.display_light, FontWeight.Light),
    Font(R.font.display_regular, FontWeight.Normal),
    Font(R.font.display_medium, FontWeight.Medium),
    Font(R.font.display_semibold, FontWeight.SemiBold),
)

val Mono = FontFamily(
    Font(R.font.mono_regular, FontWeight.Normal),
    Font(R.font.mono_medium, FontWeight.Medium),
)

private val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

object VoidType {
    val DisplayXL = TextStyle(fontFamily = Display, fontSize = 64.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.045).em, lineHeight = 59.sp, lineHeightStyle = tight)
    val DisplayL = TextStyle(fontFamily = Display, fontSize = 48.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.04).em, lineHeight = 46.sp, lineHeightStyle = tight)
    val Headline = TextStyle(fontFamily = Display, fontSize = 32.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.03).em, lineHeight = 34.sp)
    val Title = TextStyle(fontFamily = Display, fontSize = 22.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.015).em, lineHeight = 26.sp)
    val BodyLarge = TextStyle(fontFamily = Display, fontSize = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.01).em, lineHeight = 26.sp)
    val Body = TextStyle(fontFamily = Display, fontSize = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.005).em, lineHeight = 24.sp)
    val BodySmall = TextStyle(fontFamily = Display, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp)
    val Label = TextStyle(fontFamily = Mono, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.12.em, lineHeight = 14.sp)
    val LabelLarge = TextStyle(fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.08.em, lineHeight = 16.sp)
    val MonoBody = TextStyle(fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 19.sp)
    val Secret = TextStyle(fontFamily = Mono, fontSize = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.02.em, lineHeight = 30.sp)
    val SecretXL = TextStyle(fontFamily = Mono, fontSize = 40.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.04.em, lineHeight = 44.sp)
}

object Motion {
    val EaseOutQuint = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EaseInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
    val EaseOutExpo = CubicBezierEasing(0.19f, 1f, 0.22f, 1f)
    val Overshoot = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
    const val INSTANT = 120
    const val QUICK = 220
    const val REVEAL = 720
    const val HERO = 950
    const val STAGGER = 60
}

object Space {
    val Gutter = 20.dp
    val RowPad = 18.dp
    val Section = 48.dp
}

/** Whether haptic feedback is enabled (user preference). */
val LocalHaptics = staticCompositionLocalOf { true }

/** True when the system "Remove animations" setting is on: decorative motion stops, reveals snap. */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun VoidTheme(haptics: Boolean = true, content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val reducedMotion = androidx.compose.runtime.remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val scheme = darkColorScheme(
        primary = VoidColors.TextPrimary,
        onPrimary = VoidColors.OnWhite,
        secondary = VoidColors.Accent,
        background = VoidColors.Bg,
        onBackground = VoidColors.TextPrimary,
        surface = VoidColors.Bg,
        onSurface = VoidColors.TextPrimary,
        surfaceVariant = VoidColors.BgRaised,
        onSurfaceVariant = VoidColors.TextSecondary,
        outline = VoidColors.Line,
        error = VoidColors.Danger,
    )
    val square = RoundedCornerShape(0.dp)
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(square, square, square, square, square),
    ) {
        CompositionLocalProvider(
            LocalHaptics provides haptics,
            LocalReducedMotion provides reducedMotion,
            LocalTextSelectionColors provides TextSelectionColors(VoidColors.Accent, VoidColors.AccentLow),
            content = content,
        )
    }
}
