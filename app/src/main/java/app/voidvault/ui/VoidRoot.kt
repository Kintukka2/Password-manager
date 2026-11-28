package app.voidvault.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voidvault.ui.components.Hairline
import app.voidvault.ui.components.LocalToaster
import app.voidvault.ui.components.Toaster
import app.voidvault.ui.components.ToastHost
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.screens.DetailScreen
import app.voidvault.ui.screens.EditScreen
import app.voidvault.ui.screens.GeneratorScreen
import app.voidvault.ui.screens.HealthKind
import app.voidvault.ui.screens.HealthListScreen
import app.voidvault.ui.screens.HealthScreen
import app.voidvault.ui.screens.HomeScreen
import app.voidvault.ui.screens.LockScreen
import app.voidvault.ui.screens.OnboardingScreen
import app.voidvault.ui.screens.SettingsScreen
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidTheme
import app.voidvault.ui.theme.VoidType
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultManager
import app.voidvault.vault.VaultState

sealed interface Route {
    val depth: Int get() = 1
    data object Vault : Route { override val depth = 0 }
    data object Generator : Route { override val depth = 0 }
    data object Health : Route { override val depth = 0 }
    data object Settings : Route { override val depth = 0 }
    data class Detail(val id: String) : Route
    data class Edit(val id: String?, val type: ItemType = ItemType.LOGIN) : Route { override val depth = 2 }
    data class HealthList(val kind: HealthKind) : Route
}

private val tabs = listOf(Route.Vault to "Vault", Route.Generator to "Generate", Route.Health to "Health", Route.Settings to "Settings")

class Navigator {
    val stack = mutableStateListOf<Route>(Route.Vault)
    var forward by mutableStateOf(true)
        private set
    val current: Route get() = stack.last()

    fun push(r: Route) { forward = true; stack.add(r) }
    fun pop(): Boolean {
        if (stack.size <= 1) return false
        forward = false; stack.removeAt(stack.lastIndex); return true
    }
    fun tab(r: Route) {
        if (stack.size == 1 && stack[0] == r) return
        forward = tabs.indexOfFirst { it.first == r } >= tabs.indexOfFirst { it.first == stack[0] }
        stack.clear(); stack.add(r)
    }
    fun replaceTop(r: Route) { forward = true; stack[stack.lastIndex] = r }
}

@Composable
fun VoidRoot(vm: VaultManager, initialStack: List<Route> = listOf(Route.Vault)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val prefs by vm.settings.prefs.collectAsStateWithLifecycle()
    val toaster = remember { Toaster() }

    VoidTheme(haptics = prefs.haptics) {
        CompositionLocalProvider(LocalToaster provides toaster) {
            Box(Modifier.fillMaxSize().background(VoidColors.Bg)) {
                var onboarding by rememberSaveable { mutableStateOf(state is VaultState.Empty) }
                if (state is VaultState.Empty) onboarding = true

                // Lock overlay stays composed during its exit animation so the sphere can disperse.
                var lockVisible by remember { mutableStateOf(state !is VaultState.Unlocked) }
                LaunchedEffect(state) { if (state !is VaultState.Unlocked) { lockVisible = true; Session.clear() } }

                when {
                    onboarding -> OnboardingScreen(vm, onFinish = { onboarding = false; lockVisible = false })
                    else -> {
                        if (state is VaultState.Unlocked) MainShell(vm, initialStack)
                        if (lockVisible) {
                            LockScreen(
                                vm = vm,
                                unlocked = state is VaultState.Unlocked,
                                onExitFinished = { lockVisible = false },
                            )
                        }
                    }
                }
                ToastHost(toaster)
            }
        }
    }
}

@Composable
private fun MainShell(vm: VaultManager, initialStack: List<Route>) {
    val nav = remember { Navigator().apply { stack.clear(); stack.addAll(initialStack) } }
    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = nav.current,
                transitionSpec = { routeTransition(initialState, targetState, nav.forward) },
                label = "route",
            ) { route ->
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    when (route) {
                        Route.Vault -> HomeScreen(vm, nav)
                        Route.Generator -> GeneratorScreen(vm)
                        Route.Health -> HealthScreen(vm, nav)
                        Route.Settings -> SettingsScreen(vm, nav)
                        is Route.Detail -> DetailScreen(vm, nav, route.id)
                        is Route.Edit -> EditScreen(vm, nav, route.id, route.type)
                        is Route.HealthList -> HealthListScreen(vm, nav, route.kind)
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = nav.current.depth == 0,
            enter = slideInVertically(tween(Motion.QUICK, easing = Motion.EaseOutQuint)) { it } + fadeIn(),
            exit = slideOutVertically(tween(Motion.QUICK)) { it } + fadeOut(),
        ) {
            BottomBar(nav)
        }
    }
}

private fun routeTransition(from: Route, to: Route, forward: Boolean): ContentTransform {
    val tabSwitch = from.depth == 0 && to.depth == 0
    val dur = if (tabSwitch) Motion.QUICK + 80 else 420
    val shift = if (tabSwitch) 12 else 6 // fraction denominators: smaller = further
    return if (forward) {
        (slideInHorizontally(tween(dur, easing = Motion.EaseOutQuint)) { it / shift } + fadeIn(tween(dur))) togetherWith
            (slideOutHorizontally(tween(dur, easing = Motion.EaseOutQuint)) { -it / (shift * 2) } + fadeOut(tween(dur / 2)))
    } else {
        (slideInHorizontally(tween(dur, easing = Motion.EaseOutQuint)) { -it / (shift * 2) } + fadeIn(tween(dur))) togetherWith
            (slideOutHorizontally(tween(dur, easing = Motion.EaseOutQuint)) { it / shift } + fadeOut(tween(dur / 2)))
    }
}

/** Launcher-style text tabs with index numerals and a sliding accent underline. */
@Composable
private fun BottomBar(nav: Navigator) {
    val haptics = rememberHaptics()
    val selected = tabs.indexOfFirst { it.first == nav.stack.first() }.coerceAtLeast(0)
    Column(Modifier.fillMaxWidth().background(VoidColors.Bg).navigationBarsPadding()) {
        Hairline()
        BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp)) {
            val w = maxWidth / tabs.size
            val x by animateDpAsState(w * selected, tween(Motion.REVEAL, easing = Motion.EaseOutExpo), label = "x")
            Row(Modifier.fillMaxSize()) {
                tabs.forEachIndexed { i, (route, label) ->
                    val on = i == selected
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .selectable(selected = on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = androidx.compose.ui.semantics.Role.Tab) { haptics.tick(); nav.tab(route) }
                            .padding(top = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "0${i + 1}", style = VoidType.Label,
                            color = if (on) VoidColors.Accent else VoidColors.TextFaint,
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                        val labelColor by androidx.compose.animation.animateColorAsState(if (on) VoidColors.TextPrimary else VoidColors.TextTertiary, tween(Motion.QUICK), label = "tab")
                        androidx.compose.foundation.text.BasicText(
                            label.uppercase(),
                            style = VoidType.LabelLarge.copy(color = labelColor),
                            maxLines = 1,
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = VoidType.LabelLarge.fontSize, stepSize = 0.5.sp),
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp),
                        )
                    }
                }
            }
            Box(
                Modifier
                    .offset(x = x + w * 0.3f)
                    .width(w * 0.4f)
                    .height(1.dp)
                    .background(VoidColors.Accent),
            )
        }
    }
}
