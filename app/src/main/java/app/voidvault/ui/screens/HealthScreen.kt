package app.voidvault.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voidvault.audit.HealthAnalyzer
import app.voidvault.audit.HealthReport
import app.voidvault.audit.PwnedPasswords
import app.voidvault.ui.Navigator
import app.voidvault.ui.Route
import app.voidvault.ui.components.ArrowLink
import app.voidvault.ui.components.guard
import app.voidvault.ui.components.OutlineButton
import app.voidvault.ui.components.VoidIcons
import androidx.compose.foundation.layout.heightIn
import app.voidvault.ui.components.Hairline
import app.voidvault.ui.components.LocalToaster
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.RingTimer
import app.voidvault.ui.components.TopBar
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.enter
import app.voidvault.ui.components.DisplayText
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import app.voidvault.vault.VaultManager
import app.voidvault.vault.VaultState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HealthKind(val label: String, val blurb: String) {
    BREACHED("Breached", "Seen in public data breaches. Change these first."),
    REUSED("Reused", "One leak unlocks every account sharing the password."),
    WEAK("Weak", "Guessable in seconds to hours by an offline attacker."),
    OLD("Old", "Unchanged for over a year."),
    NO2FA("No 2FA", "These sites support one-time codes. Add one for a second lock."),
}

private fun HealthReport.items(kind: HealthKind): List<VaultItem> = when (kind) {
    HealthKind.BREACHED -> breached
    HealthKind.REUSED -> reused.flatten()
    HealthKind.WEAK -> weak
    HealthKind.OLD -> old
    HealthKind.NO2FA -> missing2fa
}

@Composable
private fun rememberReport(vm: VaultManager): HealthReport? {
    val state by vm.state.collectAsStateWithLifecycle()
    val items = (state as? VaultState.Unlocked)?.vault?.items ?: emptyList()
    return remember(items) {
        val breaches = items.mapNotNull { i -> i.breachCount?.let { i.id to it } }.toMap()
        HealthAnalyzer.analyze(items, breaches)
    }
}

@Composable
fun HealthScreen(vm: VaultManager, nav: Navigator) {
    val report = rememberReport(vm)
    val vaultState by vm.state.collectAsStateWithLifecycle()
    val lastScanAt = (vaultState as? VaultState.Unlocked)?.vault?.lastBreachScanAt ?: 0L
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val haptics = rememberHaptics()
    var scanning by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    val shown = remember { Animatable(0f) }
    LaunchedEffect(report?.score) {
        val target = report?.score?.toFloat() ?: return@LaunchedEffect
        shown.animateTo(target, tween(Motion.HERO + 400, easing = Motion.EaseOutExpo))
    }
    val score = shown.value.toInt()

    fun scan() {
        val items = vm.vault?.items ?: return
        scanning = true; progress = 0f
        scope.launch {
            try {
                val result = PwnedPasswords.scan(items) { done, total -> progress = if (total == 0) 1f else done / total.toFloat() }
                if (!toaster.guard { vm.recordBreachScan(result) }) return@launch
                val hits = result.count { it.value > 0 }
                haptics.confirm()
                toaster.show(if (hits == 0) "No breached passwords found" else "$hits breached password${if (hits == 1) "" else "s"} found")
            } catch (e: Exception) {
                haptics.reject()
                toaster.show("Scan failed · offline?")
            } finally {
                scanning = false
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.Gutter)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            MonoLabel("Void / health", color = VoidColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            MonoLabel("${report?.totalLogins ?: 0} logins audited", color = VoidColors.TextTertiary)
        }
        VSpace(40.dp)
        DisplayText("Health", VoidType.DisplayXL, modifier = Modifier.enter(0))
        VSpace(24.dp)

        // Score: oversized numeral inside a 96-dot ring
        Box(Modifier.fillMaxWidth().height(260.dp).enter(1), contentAlignment = Alignment.Center) {
            RingTimer(
                shown.value / 100f, Modifier.size(250.dp), dotted = true, stroke = 2.dp,
                color = when { score >= 80 -> VoidColors.Accent; score >= 50 -> VoidColors.Warn; else -> VoidColors.Danger },
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    score.toString(),
                    style = VoidType.DisplayXL.copy(fontSize = 112.sp, lineHeight = 104.sp, fontWeight = FontWeight.Light),
                    color = VoidColors.TextPrimary,
                )
                MonoLabel("/ 100", color = VoidColors.TextTertiary)
            }
        }
        VSpace(8.dp)
        Text(
            when {
                report == null -> ""
                report.totalLogins == 0 -> "Nothing to audit yet."
                lastScanAt == 0L && score >= 90 -> "Looks good. Run a breach scan to be sure."
                score >= 90 -> "Airtight."
                score >= 75 -> "Solid, with loose ends."
                score >= 50 -> "Needs attention."
                else -> "Act now."
            },
            style = VoidType.Title, color = VoidColors.TextSecondary,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        VSpace(36.dp)

        val r = report
        HealthKind.entries.forEachIndexed { i, kind ->
            val n = when {
                r == null -> 0
                kind == HealthKind.REUSED -> r.reused.sumOf { it.size }
                else -> r.items(kind).size
            }
            val unknown = kind == HealthKind.BREACHED && lastScanAt == 0L
            Hairline()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = n > 0, onClickLabel = "Show ${kind.label.lowercase()} items") { haptics.tap(); nav.push(Route.HealthList(kind)) }
                    .heightIn(min = 64.dp)
                    .padding(vertical = 12.dp)
                    .enter(2 + i),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(kind.label, style = VoidType.BodyLarge, color = if (n > 0 || unknown) VoidColors.TextPrimary else VoidColors.TextTertiary, modifier = Modifier.weight(1f))
                val bad = kind == HealthKind.BREACHED || kind == HealthKind.REUSED
                when {
                    unknown -> MonoLabel("Not scanned", color = VoidColors.TextMuted)
                    n == 0 -> androidx.compose.material3.Icon(VoidIcons.Check, "None", tint = VoidColors.Accent, modifier = Modifier.size(18.dp))
                    else -> {
                        Text(n.toString().padStart(2, '0'), style = VoidType.SecretXL.copy(fontSize = 28.sp), color = if (bad) VoidColors.Danger else VoidColors.TextPrimary)
                        Spacer(Modifier.width(8.dp))
                        androidx.compose.material3.Icon(VoidIcons.ChevronRight, null, tint = VoidColors.TextTertiary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Hairline()
        VSpace(32.dp)

        MonoLabel("Breach scan")
        VSpace(10.dp)
        Text(
            "Checks every password against hundreds of millions of leaked ones using k-anonymity: only the first 5 characters of each password's SHA-1 hash ever leave this phone, padded so even the response size reveals nothing.",
            style = VoidType.BodySmall, color = VoidColors.TextTertiary,
        )
        VSpace(12.dp)
        if (scanning) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(VoidColors.Line)) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(VoidColors.Accent))
            }
            VSpace(8.dp)
            MonoLabel("Scanning · ${(progress * 100).toInt()}%", color = VoidColors.Accent)
        } else {
            OutlineButton(if (lastScanAt == 0L) "Run breach scan" else "Scan again", Modifier.fillMaxWidth(), icon = VoidIcons.ShieldCheck) { scan() }
            if (lastScanAt != 0L) { VSpace(10.dp); MonoLabel("Last scan ${relativeTime(lastScanAt)}", color = VoidColors.TextMuted) }
        }
        VSpace(48.dp)
    }
}

@Composable
fun HealthListScreen(vm: VaultManager, nav: Navigator, kind: HealthKind) {
    val report = rememberReport(vm)
    val haptics = rememberHaptics()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.Gutter)) {
        TopBar(left = "Health / ${kind.label}", onBack = { nav.pop() })
        VSpace(20.dp)
        Text(kind.label + ".", style = VoidType.DisplayL, color = VoidColors.TextPrimary)
        VSpace(10.dp)
        Text(kind.blurb, style = VoidType.Body, color = VoidColors.TextSecondary)
        VSpace(28.dp)
        val groups: List<List<VaultItem>> = when {
            report == null -> emptyList()
            kind == HealthKind.REUSED -> report.reused
            else -> listOf(report.items(kind))
        }
        groups.forEachIndexed { gi, group ->
            if (kind == HealthKind.REUSED) {
                MonoLabel("Group ${gi + 1} · ${group.size} logins share one password", color = VoidColors.Danger)
                VSpace(8.dp)
            }
            group.forEachIndexed { i, item ->
                Hairline()
                Row(
                    Modifier.fillMaxWidth().clickable { haptics.tap(); nav.push(Route.Detail(item.id)) }.padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonoLabel((i + 1).toString().padStart(2, '0'), color = VoidColors.TextMuted, modifier = Modifier.width(34.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = VoidType.BodyLarge, color = VoidColors.TextPrimary)
                        Text(
                            when (kind) {
                                HealthKind.BREACHED -> "Seen ${item.breachCount ?: 0} times"
                                HealthKind.OLD -> "Changed ${relativeTime(item.passwordUpdatedAt)}"
                                else -> item.subtitle
                            },
                            style = VoidType.MonoBody, color = VoidColors.TextTertiary,
                        )
                    }
                    ArrowLink("Fix", underline = false, color = VoidColors.TextSecondary, modifier = Modifier.padding(start = 8.dp)) { nav.push(Route.Edit(item.id, ItemType.LOGIN)) }
                }
            }
            Hairline()
            VSpace(24.dp)
        }
        VSpace(40.dp)
    }
}
