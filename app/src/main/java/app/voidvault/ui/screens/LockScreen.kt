package app.voidvault.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import app.voidvault.ui.Biometric
import app.voidvault.ui.components.OutlineButton
import app.voidvault.ui.components.VoidIcons
import app.voidvault.ui.components.DashedBadge
import app.voidvault.ui.components.LetterReveal
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.ParticleSphere
import app.voidvault.ui.components.PrimaryButton
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.VoidField
import app.voidvault.ui.components.grain
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import app.voidvault.vault.VaultManager
import app.voidvault.vault.WrongPasswordException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun LockScreen(vm: VaultManager, unlocked: Boolean, onExitFinished: () -> Unit) {
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var shake by remember { mutableStateOf(0) }

    val intro = remember { Animatable(0f) }
    val contract = remember { Animatable(0f) }
    val disperse = remember { Animatable(0f) }
    val agitation = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(Unit) { intro.animateTo(1f, tween(1600, easing = Motion.EaseOutExpo)) }

    // Exit choreography: contract → disperse → fade, then remove the overlay.
    LaunchedEffect(unlocked) {
        if (!unlocked) return@LaunchedEffect
        haptics.confirm()
        launch { contract.animateTo(1f, tween(160)) }
        delay(140)
        launch { disperse.animateTo(1f, tween(Motion.REVEAL, easing = Motion.EaseOutExpo)) }
        delay(260)
        fade.animateTo(0f, tween(460, easing = Motion.EaseOutQuint))
        onExitFinished()
    }

    fun fail(msg: String) {
        error = msg
        shake++
        haptics.reject()
        scope.launch {
            agitation.snapTo(1f)
            agitation.animateTo(0f, tween(900, easing = Motion.EaseOutQuint))
        }
    }

    fun unlockWithPassword() {
        if (password.isEmpty() || busy) return
        busy = true; error = null
        scope.launch {
            val charge = launch { contract.animateTo(0.7f, tween(600, easing = Motion.EaseInOut)) }
            try {
                val chars = password.toCharArray()
                vm.unlock(chars)
                chars.fill('\u0000')
                password = ""
            } catch (e: WrongPasswordException) {
                vm.recordFailedAttempt()
                charge.cancel()
                contract.animateTo(0f, tween(300))
                fail("Wrong master password")
            } catch (e: Exception) {
                charge.cancel()
                contract.animateTo(0f, tween(300))
                fail(e.message ?: "Could not open vault")
            } finally {
                busy = false
            }
        }
    }

    fun tryBiometric() {
        val act = activity ?: return
        val cipher = vm.biometricUnlockCipher() ?: return
        Biometric.prompt(
            act, cipher, title = "Unlock Void", subtitle = "Touch the sensor",
            onSuccess = { c ->
                scope.launch {
                    try { vm.unlockWithBiometric(c) } catch (e: Exception) { fail("Fingerprint key rejected") }
                }
            },
            onError = { fail(it) },
        )
    }

    val bioReady = vm.settings.current.biometricEnabled && vm.settings.bioBlob != null
    LaunchedEffect(Unit) {
        delay(450)
        if (!unlocked && bioReady) tryBiometric()
    }

    val clock by produceState(LocalTime.now()) {
        while (true) { value = LocalTime.now(); delay(15_000) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(VoidColors.Bg)
            .grain(0.03f),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = Space.Gutter),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                MonoLabel("Void", color = VoidColors.TextPrimary)
                Spacer(Modifier.padding(start = 10.dp))
                DashedBadge("v1.1 · local")
                Spacer(Modifier.weight(1f))
                MonoLabel(clock.format(DateTimeFormatter.ofPattern("HH:mm")), color = VoidColors.TextTertiary)
            }

            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                ParticleSphere(
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    intro = intro.value,
                    contract = contract.value,
                    disperse = disperse.value,
                    agitation = agitation.value,
                )
                Column(
                    Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = 1f - disperse.value },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(VoidIcons.Lock, null, tint = if (busy) VoidColors.Accent else VoidColors.TextTertiary, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(8.dp))
                        MonoLabel(if (busy) "Deriving key · argon2id" else "Vault sealed", color = if (busy) VoidColors.Accent else VoidColors.TextTertiary)
                    }
                }
            }

            Column(Modifier.graphicsLayer { alpha = 1f - disperse.value; translationY = disperse.value * 40f }) {
                LetterReveal("Locked.", style = VoidType.DisplayXL, delayMs = 250)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Nothing to see here.",
                    style = VoidType.DisplayL.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Light, fontSize = VoidType.Title.fontSize * 1.45f),
                    color = VoidColors.Accent,
                )
                VSpace(32.dp)
                VoidField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    label = "Master password",
                    placeholder = "••••••••••••",
                    secret = true,
                    imeAction = ImeAction.Go,
                    onIme = { unlockWithPassword() },
                    error = error,
                    shake = shake,
                )
                VSpace(20.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        if (busy) "Unlocking" else "Unlock",
                        Modifier.weight(1f),
                        enabled = password.isNotEmpty(),
                        busy = busy,
                        icon = if (busy) null else VoidIcons.ArrowRight,
                    ) { unlockWithPassword() }
                    if (bioReady) {
                        OutlineButton("", Modifier.width(52.dp).semantics { contentDescription = "Unlock with fingerprint" }, icon = VoidIcons.Fingerprint) { tryBiometric() }
                    }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val fails = vm.settings.current.failedAttempts
                    if (fails > 0) MonoLabel("$fails failed attempt${if (fails == 1) "" else "s"} since last unlock", color = VoidColors.TextMuted)
                }
            }
        }
    }
}
