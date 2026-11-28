package app.voidvault.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.voidvault.generator.GenOptions
import app.voidvault.generator.Generator
import app.voidvault.generator.PassphraseOptions
import app.voidvault.generator.Strength
import app.voidvault.generator.Wordlist
import app.voidvault.ui.Session
import app.voidvault.ui.components.Chip
import app.voidvault.ui.components.DrumPicker
import app.voidvault.ui.components.Hairline
import app.voidvault.ui.components.LocalToaster
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.OutlineButton
import app.voidvault.ui.components.PrimaryButton
import app.voidvault.ui.components.ScrambleText
import app.voidvault.ui.components.TerminalPanel
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.enter
import app.voidvault.ui.components.DisplayText
import app.voidvault.ui.components.VoidIcons
import androidx.compose.foundation.layout.size
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import app.voidvault.voidApp
import app.voidvault.vault.VaultManager

private enum class Mode(val label: String) { RANDOM("Random"), WORDS("Words"), PIN("PIN") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeneratorScreen(vm: VaultManager) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val haptics = rememberHaptics()
    val words = remember { Wordlist.get(context) }

    var mode by rememberSaveable { mutableStateOf(Mode.RANDOM) }
    var length by rememberSaveable { mutableIntStateOf(24) }
    var wordCount by rememberSaveable { mutableIntStateOf(5) }
    var pinLength by rememberSaveable { mutableIntStateOf(6) }
    var upper by rememberSaveable { mutableStateOf(true) }
    var lower by rememberSaveable { mutableStateOf(true) }
    var digits by rememberSaveable { mutableStateOf(true) }
    var symbols by rememberSaveable { mutableStateOf(true) }
    var ambiguous by rememberSaveable { mutableStateOf(false) }
    var separator by rememberSaveable { mutableStateOf("-") }
    var capitalize by rememberSaveable { mutableStateOf(true) }
    var withNumber by rememberSaveable { mutableStateOf(true) }
    var nonce by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1400); copied = false } }

    val opts = GenOptions(length, upper, lower, digits, symbols, ambiguous)
    val popts = PassphraseOptions(wordCount, separator, capitalize, withNumber)
    val value = remember(mode, opts, popts, pinLength, nonce) {
        when (mode) {
            Mode.RANDOM -> Generator.password(opts)
            Mode.WORDS -> Generator.passphrase(words, popts)
            Mode.PIN -> Generator.pin(pinLength)
        }
    }
    val entropy = when (mode) {
        Mode.RANDOM -> Generator.passwordEntropy(opts)
        Mode.WORDS -> Generator.passphraseEntropy(words.size, popts)
        Mode.PIN -> pinLength * 3.3219
    }
    val strength = remember(value) { Strength.estimate(value) }
    var revealCycle by remember { mutableIntStateOf(0) }
    LaunchedEffect(value) { revealCycle++ }

    val command = buildAnnotatedString {
        withStyle(SpanStyle(color = VoidColors.Accent)) { append("$ ") }
        withStyle(SpanStyle(color = VoidColors.TextPrimary)) { append("void gen") }
        withStyle(SpanStyle(color = VoidColors.TextTertiary)) {
            when (mode) {
                Mode.RANDOM -> {
                    append(" --len $length")
                    if (upper) append(" -A"); if (lower) append(" -a"); if (digits) append(" -0"); if (symbols) append(" -!")
                    if (ambiguous) append(" --no-ambiguous")
                }
                Mode.WORDS -> {
                    append(" --words $wordCount --sep '${separator}'")
                    if (capitalize) append(" --caps"); if (withNumber) append(" --num")
                }
                Mode.PIN -> append(" --pin $pinLength")
            }
        }
    }

    fun copy() {
        haptics.heavy()
        val clear = vm.settings.current.clipboardClearSeconds
        context.voidApp.clipboard.copy("Generated", value, clearAfterSeconds = clear)
        Session.generated.remove(value)
        Session.generated.add(0, value)
        while (Session.generated.size > 8) Session.generated.removeAt(Session.generated.lastIndex)
        toaster.show(if (clear > 0) "Copied · clears in ${clear}s" else "Copied")
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.Gutter)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            MonoLabel("Void / generator", color = VoidColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            MonoLabel("SecureRandom", color = VoidColors.TextTertiary)
        }
        VSpace(40.dp)
        DisplayText("Generate", VoidType.DisplayXL, modifier = Modifier.enter(0))
        VSpace(24.dp)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.enter(1)) {
            Mode.entries.forEach { m -> Chip(m.label, mode == m) { mode = m } }
        }
        VSpace(20.dp)

        TerminalPanel("generator.sh", Modifier.fillMaxWidth().enter(2)) {
            Text(command, style = VoidType.MonoBody)
            VSpace(14.dp)
            Column(
                Modifier
                    .heightIn(min = 64.dp)
                    .clickable(remember { MutableInteractionSource() }, null) { nonce++; haptics.tick() },
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text("› ", style = VoidType.Secret, color = VoidColors.TextMuted)
                    androidx.compose.runtime.key(revealCycle) {
                        ScrambleText(
                            value, revealed = true, style = VoidType.Secret, maxLines = 4,
                            glyphs = if (mode == Mode.PIN) "0123456789" else Generator.charset(opts),
                            onTick = { haptics.tick() },
                        )
                    }
                    Caret()
                }
            }
            VSpace(14.dp)
            Text(
                "# ${entropy.toInt()} bits entropy · ${strength.crackTime} to crack",
                style = VoidType.MonoBody, color = VoidColors.TextTertiary,
            )
        }
        VSpace(14.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton("Regenerate", Modifier.weight(1f), icon = VoidIcons.Refresh) { nonce++; haptics.tick() }
            PrimaryButton(if (copied) "Copied" else "Copy", Modifier.weight(1f), icon = if (copied) VoidIcons.Check else VoidIcons.Copy) { copy(); copied = true }
        }

        VSpace(36.dp)
        Hairline()
        VSpace(16.dp)
        MonoLabel(
            when (mode) { Mode.RANDOM -> "Length"; Mode.WORDS -> "Words"; Mode.PIN -> "Digits" },
        )
        VSpace(8.dp)
        when (mode) {
            Mode.RANDOM -> DrumPicker(length, 8..64, { length = it })
            Mode.WORDS -> DrumPicker(wordCount, 3..12, { wordCount = it })
            Mode.PIN -> DrumPicker(pinLength, 4..12, { pinLength = it })
        }
        VSpace(16.dp)
        Hairline()
        VSpace(16.dp)
        MonoLabel("Flags")
        VSpace(12.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (mode) {
                Mode.RANDOM -> {
                    Chip("ABC", upper, uppercase = false) { if (!(upper && !lower && !digits && !symbols)) upper = !upper }
                    Chip("abc", lower, uppercase = false) { if (!(lower && !upper && !digits && !symbols)) lower = !lower }
                    Chip("123", digits) { if (!(digits && !upper && !lower && !symbols)) digits = !digits }
                    Chip("!@#", symbols) { if (!(symbols && !upper && !lower && !digits)) symbols = !symbols }
                    Chip("Unambiguous", ambiguous) { ambiguous = !ambiguous }
                }
                Mode.WORDS -> {
                    Chip("Caps", capitalize) { capitalize = !capitalize }
                    Chip("+Number", withNumber) { withNumber = !withNumber }
                    listOf("-", ".", " ", "_").forEach { s ->
                        Chip("sep '${if (s == " ") "␣" else s}'", separator == s) { separator = s }
                    }
                }
                Mode.PIN -> Text("Digits only. Fine for devices, never for accounts.", style = VoidType.BodySmall, color = VoidColors.TextTertiary)
            }
        }

        if (Session.generated.isNotEmpty()) {
            VSpace(36.dp)
            Hairline()
            VSpace(16.dp)
            MonoLabel("Copied this session · memory only")
            VSpace(8.dp)
            Session.generated.forEachIndexed { i, g ->
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Copy") { context.voidApp.clipboard.copy("Generated", g, clearAfterSeconds = vm.settings.current.clipboardClearSeconds); toaster.show("Copied"); haptics.heavy() }
                        .heightIn(min = 48.dp).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonoLabel((i + 1).toString().padStart(2, '0'), color = VoidColors.TextMuted, modifier = Modifier.width(34.dp))
                    Text(g.take(4) + "•".repeat((g.length - 4).coerceIn(0, 24)), style = VoidType.MonoBody, color = VoidColors.TextSecondary, maxLines = 1, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Icon(VoidIcons.Copy, "Copy", tint = VoidColors.TextTertiary, modifier = Modifier.size(16.dp))
                }
                Hairline()
            }
        }
        VSpace(40.dp)
    }
}

@Composable
private fun Caret() {
    val t = rememberInfiniteTransition(label = "caret")
    val a by t.animateFloat(1f, 0f, infiniteRepeatable(tween(1000, easing = { if (it < 0.5f) 0f else 1f }), RepeatMode.Restart), label = "a")
    Text("▍", style = VoidType.Secret, color = VoidColors.Accent, modifier = Modifier.graphicsLayer { alpha = a })
}

@Suppress("unused") private val unusedEasing = LinearEasing
