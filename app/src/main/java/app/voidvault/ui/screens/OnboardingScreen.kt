package app.voidvault.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import app.voidvault.generator.Strength
import app.voidvault.ui.Biometric
import app.voidvault.ui.components.IconAction
import app.voidvault.ui.components.VoidIcons
import app.voidvault.ui.components.DashedBadge
import app.voidvault.ui.components.DitherOrb
import app.voidvault.ui.components.LetterReveal
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.OutlineButton
import app.voidvault.ui.components.PrimaryButton
import app.voidvault.ui.components.TerminalPanel
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.VoidField
import app.voidvault.ui.components.enter
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import app.voidvault.vault.VaultManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(vm: VaultManager, onFinish: () -> Unit) {
    var step by remember { mutableIntStateOf(if (vm.isUnlocked) 3 else 0) }
    val scope = rememberCoroutineScope()
    var createError by remember { mutableStateOf<String?>(null) }
    Box(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = Space.Gutter),
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                (slideInHorizontally(tween(Motion.REVEAL, easing = Motion.EaseOutQuint)) { it / 6 } + fadeIn(tween(Motion.REVEAL))) togetherWith
                    fadeOut(tween(Motion.QUICK))
            },
            label = "onboarding",
        ) { s ->
            when (s) {
                0 -> Intro { step = 1 }
                1 -> CreatePassword(createError) { chars ->
                    createError = null
                    step = 2
                    scope.launch {
                        try { vm.create(chars) } catch (e: Exception) { createError = e.message ?: "Could not create vault"; step = 1 }
                        finally { chars.fill('\u0000') }
                    }
                }
                2 -> Forging(vm) { step = 3 }
                else -> EnableBiometric(vm, onFinish)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Intro(onNext: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("Void / 00", color = VoidColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            MonoLabel("Setup", color = VoidColors.TextTertiary)
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            DitherOrb(Modifier.fillMaxWidth().aspectRatio(1f), cell = 3.dp)
        }
        LetterReveal("Void.", style = VoidType.DisplayXL.copy(fontSize = VoidType.DisplayXL.fontSize * 1.4f), delayMs = 200)
        Text(
            "Every key, one place.",
            style = VoidType.Title.copy(fontWeight = FontWeight.Light, fontSize = VoidType.Title.fontSize * 1.3f),
            color = VoidColors.Accent,
            modifier = Modifier.enter(1, 400),
        )
        VSpace(16.dp)
        Text(
            "A password manager with nothing to leak. Your vault is sealed with Argon2id and AES-256 and never leaves this phone. No account, no cloud, no tracking.",
            style = VoidType.Body, color = VoidColors.TextSecondary,
            modifier = Modifier.enter(2, 400),
        )
        VSpace(20.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.enter(3, 400)) {
            DashedBadge("Local only")
            DashedBadge("Argon2id")
            DashedBadge("AES-256-GCM")
            DashedBadge("Zero tracking")
        }
        VSpace(28.dp)
        PrimaryButton("Begin", Modifier.fillMaxWidth().enter(4, 400), icon = VoidIcons.ArrowRight, onClick = onNext)
        VSpace(16.dp)
    }
}

@Composable
private fun CreatePassword(error: String?, onSubmit: (CharArray) -> Unit) {
    var pw by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    val strength = remember(pw) { if (pw.isEmpty()) null else Strength.estimate(pw) }
    val mismatch = confirm.isNotEmpty() && confirm != pw
    val ok = pw.length >= 10 && (strength?.score ?: 0) >= 3 && pw == confirm
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            MonoLabel("Void / 01", color = VoidColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            MonoLabel("Master password", color = VoidColors.TextTertiary)
        }
        VSpace(56.dp)
        Text("One key", style = VoidType.DisplayL, color = VoidColors.TextPrimary, modifier = Modifier.enter(0))
        Text("to rule them.", style = VoidType.DisplayL.copy(fontWeight = FontWeight.Light), color = VoidColors.Accent, modifier = Modifier.enter(1))
        VSpace(16.dp)
        Text(
            "This is the only thing that can open your vault. It is never stored and can't be recovered — so make it long. A phrase of 4–6 random words works beautifully.",
            style = VoidType.Body, color = VoidColors.TextSecondary, modifier = Modifier.enter(2),
        )
        VSpace(40.dp)
        VoidField(
            pw, { pw = it }, "Master password", secret = true, revealed = reveal,
            trailing = { IconAction(if (reveal) VoidIcons.EyeOff else VoidIcons.Eye, if (reveal) "Hide password" else "Reveal password") { reveal = !reveal } },
        )
        VSpace(14.dp)
        StrengthMeter(strength)
        VSpace(28.dp)
        VoidField(confirm, { confirm = it }, "Confirm", secret = true, revealed = reveal, imeAction = ImeAction.Done, error = if (mismatch) "Doesn't match" else null)
        VSpace(36.dp)
        if (error != null) { MonoLabel(error, color = VoidColors.Danger); VSpace(12.dp) }
        PrimaryButton("Create vault", Modifier.fillMaxWidth(), enabled = ok, icon = VoidIcons.Lock) {
            onSubmit(pw.toCharArray())
        }
        VSpace(12.dp)
        MonoLabel(
            if (pw.isNotEmpty() && pw.length < 10) "Minimum 10 characters" else "Needs a strength of strong or better",
            color = VoidColors.TextMuted,
        )
        VSpace(24.dp)
    }
}

/** Terminal log while Argon2id runs (the create() call finishes in the background). */
@Composable
private fun Forging(vm: VaultManager, onDone: () -> Unit) {
    val lines = remember { mutableStateListOf<String>() }
    val script = listOf(
        "$ void init --local",
        "› kdf      argon2id  m=64MiB t=3 p=1",
        "› salt     128-bit random",
        "› key      256-bit vault key from SecureRandom",
        "› wrap     AES-256-GCM, header authenticated",
        "› store    /data/…/vault.void  (app-private)",
        "› backup   disabled: vault never leaves device",
    )
    LaunchedEffect(Unit) {
        for (l in script) { lines += l; delay(260) }
        while (!vm.isUnlocked) delay(100)
        lines += "✓ vault sealed"
        delay(700)
        onDone()
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text("Forging", style = VoidType.DisplayL, color = VoidColors.TextPrimary)
        Text("your vault.", style = VoidType.DisplayL.copy(fontWeight = FontWeight.Light), color = VoidColors.Accent)
        VSpace(36.dp)
        TerminalPanel("init.sh", Modifier.fillMaxWidth()) {
            lines.forEachIndexed { i, l ->
                Text(
                    l, style = VoidType.MonoBody,
                    color = when {
                        l.startsWith("$") -> VoidColors.Accent
                        l.startsWith("✓") -> VoidColors.Accent
                        else -> VoidColors.TextSecondary
                    },
                    modifier = Modifier.enter(0).padding(vertical = 2.dp),
                )
            }
            Text("▍", style = VoidType.MonoBody, color = VoidColors.Accent)
        }
    }
}

@Composable
private fun EnableBiometric(vm: VaultManager, onFinish: () -> Unit) {
    val activity = LocalActivity.current as? FragmentActivity
    val available = activity?.let { Biometric.available(it) } ?: false
    var error by remember { mutableStateOf<String?>(null) }
    val haptics = rememberHaptics()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            MonoLabel("Void / 02", color = VoidColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            MonoLabel("Biometrics", color = VoidColors.TextTertiary)
        }
        Spacer(Modifier.weight(1f))
        Text("Touch", style = VoidType.DisplayXL, color = VoidColors.TextPrimary, modifier = Modifier.enter(0))
        Text("to open.", style = VoidType.DisplayXL.copy(fontWeight = FontWeight.Light), color = VoidColors.Accent, modifier = Modifier.enter(1))
        VSpace(16.dp)
        Text(
            "Your vault key gets wrapped by a hardware key in the Pixel's secure element. It only works after a strong fingerprint match, and it self-destructs if a new fingerprint is ever enrolled.",
            style = VoidType.Body, color = VoidColors.TextSecondary, modifier = Modifier.enter(2),
        )
        error?.let { VSpace(12.dp); MonoLabel(it, color = VoidColors.Danger) }
        VSpace(32.dp)
        PrimaryButton("Enable fingerprint", Modifier.fillMaxWidth(), enabled = available, icon = VoidIcons.Fingerprint) {
            val act = activity ?: return@PrimaryButton
            runCatching { vm.biometricEnrollCipher() }.onSuccess { cipher ->
                Biometric.prompt(
                    act, cipher, "Enable fingerprint unlock", negative = "Cancel",
                    onSuccess = { c -> runCatching { vm.enableBiometric(c) }.onSuccess { haptics.confirm(); onFinish() }.onFailure { error = "Vault locked · try again" } },
                    onError = { error = it },
                )
            }.onFailure { error = it.message }
        }
        VSpace(8.dp)
        OutlineButton(if (available) "Not now" else "No strong biometrics · continue", Modifier.fillMaxWidth(), onClick = onFinish)
        VSpace(16.dp)
    }
}
