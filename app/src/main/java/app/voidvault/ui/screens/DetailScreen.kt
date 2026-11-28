package app.voidvault.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voidvault.generator.Strength
import app.voidvault.totp.Totp
import app.voidvault.ui.Navigator
import app.voidvault.ui.Route
import app.voidvault.ui.Session
import app.voidvault.ui.components.ConfirmSheet
import app.voidvault.ui.components.CopyAction
import app.voidvault.ui.components.DashedBadge
import app.voidvault.ui.components.DisplayText
import app.voidvault.ui.components.Hairline
import app.voidvault.ui.components.IconAction
import app.voidvault.ui.components.LocalToaster
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.OutlineButton
import app.voidvault.ui.components.RingTimer
import app.voidvault.ui.components.ScrambleText
import app.voidvault.ui.components.TopBar
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.VoidIcons
import app.voidvault.ui.components.enter
import app.voidvault.ui.components.guard
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.theme.Motion
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import app.voidvault.voidApp
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import app.voidvault.vault.VaultManager
import app.voidvault.vault.VaultState
import kotlinx.coroutines.launch

private typealias Copier = (label: String, value: String, sensitive: Boolean) -> Unit

@Composable
fun DetailScreen(vm: VaultManager, nav: Navigator, id: String) {
    val state by vm.state.collectAsStateWithLifecycle()
    val item = (state as? VaultState.Unlocked)?.vault?.items?.firstOrNull { it.id == id }
    if (item == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val haptics = rememberHaptics()
    var confirmDelete by remember { mutableStateOf(false) }
    val starBounce = remember { Animatable(1f) }

    val copy: Copier = { label, value, sensitive ->
        if (value.isNotEmpty()) {
            val clear = if (sensitive) vm.settings.current.clipboardClearSeconds else 0
            context.voidApp.clipboard.copy(label, value, sensitive, clear)
            toaster.show(if (sensitive && clear > 0) "$label copied · clears in ${clear}s" else "$label copied")
            scope.launch { toaster.guard { vm.touch(item.id) } }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.Gutter)) {
        TopBar(left = "Vault / ${item.type.name.lowercase()}", onBack = { nav.pop() }) {
            IconAction(
                if (item.favorite) VoidIcons.StarFilled else VoidIcons.Star,
                if (item.favorite) "Remove from favourites" else "Add to favourites",
                tint = if (item.favorite) VoidColors.Accent else VoidColors.TextSecondary,
                modifier = Modifier.graphicsLayer { scaleX = starBounce.value; scaleY = starBounce.value },
            ) {
                haptics.tick()
                scope.launch {
                    if (toaster.guard { vm.toggleFavorite(item.id) }) {
                        starBounce.snapTo(0.7f)
                        starBounce.animateTo(1f, tween(Motion.REVEAL - 300, easing = Motion.Overshoot))
                    }
                }
            }
            IconAction(VoidIcons.Edit, "Edit item", tint = VoidColors.TextPrimary, modifier = Modifier.graphicsLayer { translationX = 12.dp.toPx() }) {
                nav.push(Route.Edit(item.id, item.type))
            }
        }

        VSpace(24.dp)
        MonoLabel(item.primaryHost ?: item.type.name.lowercase(), color = VoidColors.TextTertiary, modifier = Modifier.enter(0))
        VSpace(8.dp)
        DisplayText(item.title.ifBlank { "Untitled" }, VoidType.DisplayL, modifier = Modifier.enter(1))
        if (item.tags.isNotEmpty()) {
            VSpace(14.dp)
            TagRow(item.tags)
        }
        VSpace(28.dp)

        when (item.type) {
            ItemType.LOGIN -> LoginBody(item, copy, context)
            ItemType.CARD -> CardBody(item, copy)
            ItemType.NOTE -> {}
        }

        if (item.notes.isNotBlank()) {
            Field("Notes", Modifier.enter(6)) {
                Text(item.notes, style = VoidType.Body, color = VoidColors.TextSecondary)
            }
        }

        if (item.history.isNotEmpty()) HistoryBlock(item, copy)

        Hairline()
        VSpace(16.dp)
        Text(
            "CREATED ${relativeTime(item.createdAt).uppercase()} · EDITED ${relativeTime(item.updatedAt).uppercase()} · USED ${relativeTime(item.lastUsedAt).uppercase()}",
            style = VoidType.Label.copy(lineHeight = 18.sp), color = VoidColors.TextMuted,
        )
        VSpace(32.dp)
        OutlineButton("Delete item", Modifier.fillMaxWidth(), color = VoidColors.Danger, icon = VoidIcons.Trash) { confirmDelete = true }
        VSpace(48.dp)
    }

    if (confirmDelete) {
        ConfirmSheet(
            label = "Delete", title = "Delete “${item.title}”?",
            body = "It will be erased from the vault on this device. This can't be undone unless you have a backup.",
            confirm = "Delete", danger = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                scope.launch { if (toaster.guard { vm.delete(item.id) }) { haptics.confirm(); toaster.show("Deleted"); nav.pop() } }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagRow(tags: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { DashedBadge(it) }
    }
}

/** Field block: hairline, mono label, then a row of value (left) + icon actions (right). */
@Composable
private fun Field(
    label: String,
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Hairline()
        VSpace(14.dp)
        MonoLabel(label)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(vertical = 6.dp)) { content() }
            if (actions != null) Row(Modifier.graphicsLayer { translationX = 12.dp.toPx() }) { actions() }
        }
        footer?.invoke()
        VSpace(14.dp)
    }
}

@Composable
private fun RevealAction(revealed: Boolean, what: String, onToggle: () -> Unit) {
    IconAction(if (revealed) VoidIcons.EyeOff else VoidIcons.Eye, if (revealed) "Hide $what" else "Reveal $what", onClick = onToggle)
}

@Composable
private fun LoginBody(item: VaultItem, copy: Copier, context: android.content.Context) {
    val haptics = rememberHaptics()
    var revealed by remember(item.id) { mutableStateOf(false) }
    val strength = remember(item.password) { if (item.password.isEmpty()) null else Strength.estimate(item.password, listOf(item.username, item.title)) }
    val breaches = Session.breachCounts[item.id]

    if (item.username.isNotEmpty()) {
        Field("Username", Modifier.enter(2), actions = { CopyAction("Username") { copy("Username", item.username, false) } }) {
            Text(
                item.username, style = VoidType.Secret, color = VoidColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Copy username") { haptics.heavy(); copy("Username", item.username, false) },
            )
        }
    }
    if (item.password.isNotEmpty()) {
        Field(
            "Password", Modifier.enter(3),
            actions = {
                RevealAction(revealed, "password") { revealed = !revealed; haptics.tick() }
                CopyAction("Password") { copy("Password", item.password, true) }
            },
            footer = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    if (strength != null) MonoLabel(strength.label, color = strengthColor(strength.score))
                    MonoLabel("Changed ${relativeTime(item.passwordUpdatedAt)}", color = VoidColors.TextMuted)
                }
                if (breaches != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Icon(if (breaches > 0) VoidIcons.Alert else VoidIcons.ShieldCheck, null, tint = if (breaches > 0) VoidColors.Danger else VoidColors.Accent, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(8.dp))
                        MonoLabel(
                            if (breaches > 0) "Seen in $breaches breaches · change it" else "Not found in known breaches",
                            color = if (breaches > 0) VoidColors.Danger else VoidColors.Accent,
                        )
                    }
                }
            },
        ) {
            Box(
                Modifier
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClickLabel = if (revealed) "Hide password" else "Reveal password") { revealed = !revealed; haptics.tick() }
                    .semantics { if (!revealed) contentDescription = "Password hidden" },
            ) {
                ScrambleText(item.password, revealed, onTick = { haptics.tick() })
            }
        }
    }
    val spec = remember(item.totp) { Totp.parse(item.totp) }
    if (spec != null) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(spec) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(250) } }
        val code = Totp.code(spec, now)
        val remaining = Totp.secondsRemaining(spec, now)
        val urgent = remaining < 6
        val grouped = code.chunked(if (code.length == 8) 4 else 3).joinToString(" ")
        Field("One-time code", Modifier.enter(4), actions = {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                RingTimer(remaining / spec.period, Modifier.size(34.dp), color = if (urgent) VoidColors.Danger else VoidColors.Accent)
                Text(remaining.toInt().toString(), style = VoidType.Label, color = VoidColors.TextSecondary)
            }
            CopyAction("Code") { copy("Code", code, true) }
        }) {
            Box(Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Copy code") { haptics.heavy(); copy("Code", code, true) }) {
                // Each new code scrambles in (digits only).
                key(code) {
                    ScrambleText(grouped, revealed = true, style = VoidType.SecretXL, glyphs = "0123456789", color = if (urgent) VoidColors.Danger else VoidColors.TextPrimary)
                }
            }
        }
    }
    if (item.urls.isNotEmpty()) {
        Field("Websites", Modifier.enter(5)) {
            Column {
                item.urls.forEach { url ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(url, style = VoidType.MonoBody, color = VoidColors.TextSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconAction(VoidIcons.ArrowUpRight, "Open $url", modifier = Modifier.graphicsLayer { translationX = 12.dp.toPx() }) {
                            val u = if ("://" in url) url else "https://$url"
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    }
                }
            }
        }
    }
    if (item.androidApps.isNotEmpty()) {
        Field("Linked apps") {
            Column { item.androidApps.forEach { Text(it.substringBefore('@'), style = VoidType.MonoBody, color = VoidColors.TextTertiary) } }
        }
    }
}

@Composable
private fun CardBody(item: VaultItem, copy: Copier) {
    val card = item.card ?: return
    val haptics = rememberHaptics()
    var revealed by remember(item.id) { mutableStateOf(false) }
    val digits = card.number.filter { it.isDigit() }
    val grouped = digits.chunked(4).joinToString(" ")
    val brand = when {
        digits.startsWith("4") -> "VISA"
        digits.take(2).toIntOrNull() in 51..55 || digits.take(4).toIntOrNull() in 2221..2720 -> "MASTERCARD"
        digits.startsWith("34") || digits.startsWith("37") -> "AMEX"
        else -> "CARD"
    }
    val tilt by animateFloatAsState(if (revealed) 1f else 0f, tween(Motion.REVEAL, easing = Motion.EaseOutExpo), label = "tilt")

    // Wireframe card: tap to reveal; it lifts slightly while open.
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .graphicsLayer { rotationX = -4f * tilt; cameraDistance = 24f * density }
            .border(1.dp, if (revealed) VoidColors.TextTertiary else VoidColors.LineStrong)
            .background(VoidColors.BgRaised)
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClickLabel = if (revealed) "Hide card number" else "Reveal card number") { revealed = !revealed; haptics.tick() }
            .padding(20.dp)
            .enter(2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(brand, color = VoidColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(width = 36.dp, height = 26.dp).border(1.dp, VoidColors.LineStrong))
        }
        Spacer(Modifier.weight(1f))
        ScrambleText(grouped, revealed, style = VoidType.Secret.copy(fontSize = VoidType.Title.fontSize), mask = '•', glyphs = "0123456789")
        VSpace(14.dp)
        Row {
            Column(Modifier.weight(1f)) {
                MonoLabel("Holder", color = VoidColors.TextMuted)
                Text(card.holder.uppercase().ifBlank { "—" }, style = VoidType.MonoBody, color = VoidColors.TextSecondary, maxLines = 1)
            }
            Column {
                MonoLabel("Exp", color = VoidColors.TextMuted)
                Text(card.expiry.ifBlank { "—" }, style = VoidType.MonoBody, color = VoidColors.TextSecondary)
            }
        }
    }
    VSpace(24.dp)
    if (digits.isNotEmpty()) Field("Number", actions = { CopyAction("Card number") { copy("Card number", digits, true) } }) {
        Text("•••• " + digits.takeLast(4), style = VoidType.Secret, color = VoidColors.TextPrimary)
    }
    if (card.cvv.isNotEmpty()) SecretField("CVV", card.cvv, copy)
    if (card.pin.isNotEmpty()) SecretField("PIN", card.pin, copy)
}

@Composable
private fun SecretField(label: String, value: String, copy: Copier) {
    val haptics = rememberHaptics()
    var revealed by remember { mutableStateOf(false) }
    Field(label, actions = {
        RevealAction(revealed, label) { revealed = !revealed; haptics.tick() }
        CopyAction(label) { copy(label, value, true) }
    }) {
        ScrambleText(value, revealed, glyphs = "0123456789")
    }
}

@Composable
private fun HistoryBlock(item: VaultItem, copy: Copier) {
    var open by remember { mutableStateOf(false) }
    val rot by animateFloatAsState(if (open) 90f else 0f, tween(Motion.QUICK, easing = Motion.EaseOutQuint), label = "rot")
    Column(Modifier.fillMaxWidth()) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = if (open) "Collapse history" else "Expand history") { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoLabel("Password history · ${item.history.size}", modifier = Modifier.weight(1f))
            Icon(VoidIcons.ChevronRight, null, tint = VoidColors.TextTertiary, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rot })
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(bottom = 12.dp)) {
                item.history.forEach { h ->
                    var r by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, null) { r = !r }.padding(vertical = 6.dp)) {
                            ScrambleText(h.password, r, style = VoidType.MonoBody, maxLines = 1)
                            MonoLabel("Retired ${relativeTime(h.retiredAt)}", color = VoidColors.TextMuted)
                        }
                        CopyAction("Old password", Modifier.graphicsLayer { translationX = 12.dp.toPx() }) { copy("Old password", h.password, true) }
                    }
                }
            }
        }
    }
}

