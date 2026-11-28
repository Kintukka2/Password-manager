package app.voidvault.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voidvault.generator.Strength
import app.voidvault.totp.Totp
import app.voidvault.ui.Navigator
import app.voidvault.ui.Route
import app.voidvault.ui.Session
import app.voidvault.ui.components.ArrowLink
import app.voidvault.ui.components.ConfirmSheet
import app.voidvault.ui.components.DashedBadge
import app.voidvault.ui.components.Hairline
import app.voidvault.ui.components.LocalToaster
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.OutlineButton
import app.voidvault.ui.components.RingTimer
import app.voidvault.ui.components.ScrambleText
import app.voidvault.ui.components.TopBar
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.enter
import app.voidvault.ui.components.guard
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import app.voidvault.voidApp
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import app.voidvault.vault.VaultManager
import app.voidvault.vault.VaultState
import kotlinx.coroutines.launch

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

    fun copy(label: String, value: String, sensitive: Boolean = true) {
        if (value.isEmpty()) return
        haptics.heavy()
        val clear = if (sensitive) vm.settings.current.clipboardClearSeconds else 0
        context.voidApp.clipboard.copy(label, value, sensitive, clear)
        toaster.show(if (sensitive && clear > 0) "$label copied · clears in ${clear}s" else "$label copied")
        scope.launch { toaster.guard { vm.touch(item.id) } }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.Gutter)) {
        TopBar(
            left = "Vault / ${item.type.name.lowercase()}",
            onBack = { nav.pop() },
        ) {
            Text(
                if (item.favorite) "★" else "☆", style = VoidType.LabelLarge,
                color = if (item.favorite) VoidColors.Accent else VoidColors.TextTertiary,
                modifier = Modifier
                    .clickable(remember { MutableInteractionSource() }, null) { haptics.tick(); scope.launch { toaster.guard { vm.toggleFavorite(item.id) } } }
                    .padding(12.dp),
            )
            ArrowLink("Edit", underline = false) { nav.push(Route.Edit(item.id, item.type)) }
        }

        VSpace(28.dp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.enter(0)) {
            Monogram(item.title, size = 44, accent = item.favorite)
            Spacer(Modifier.width(14.dp))
            Column {
                MonoLabel(item.primaryHost ?: item.type.name, color = VoidColors.TextTertiary)
                MonoLabel("Edited ${relativeTime(item.updatedAt)}", color = VoidColors.TextMuted)
            }
        }
        VSpace(18.dp)
        Text(item.title.ifBlank { "Untitled" }, style = VoidType.DisplayL, color = VoidColors.TextPrimary, modifier = Modifier.enter(1))
        VSpace(32.dp)

        when (item.type) {
            ItemType.LOGIN -> LoginBody(item, ::copy, context)
            ItemType.CARD -> CardBody(item, ::copy)
            ItemType.NOTE -> {}
        }

        if (item.notes.isNotBlank()) {
            Field("Notes", Modifier.enter(6)) {
                Text(item.notes, style = VoidType.Body, color = VoidColors.TextSecondary)
            }
        }
        if (item.tags.isNotEmpty()) {
            Field("Tags") { TagRow(item.tags) }
        }

        if (item.history.isNotEmpty()) HistoryBlock(item, ::copy)

        VSpace(28.dp)
        Hairline()
        VSpace(16.dp)
        MonoLabel("Created ${relativeTime(item.createdAt)} · used ${relativeTime(item.lastUsedAt)}", color = VoidColors.TextMuted)
        VSpace(24.dp)
        OutlineButton("Delete item", Modifier.fillMaxWidth(), color = VoidColors.Danger) { confirmDelete = true }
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

@Composable
private fun Field(label: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Hairline()
        VSpace(14.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(label, modifier = Modifier.weight(1f))
            action?.invoke()
        }
        VSpace(8.dp)
        content()
        VSpace(14.dp)
    }
}

@Composable
private fun LoginBody(item: VaultItem, copy: (String, String, Boolean) -> Unit, context: android.content.Context) {
    val haptics = rememberHaptics()
    var revealed by remember(item.id) { mutableStateOf(false) }
    val strength = remember(item.password) { if (item.password.isEmpty()) null else Strength.estimate(item.password, listOf(item.username, item.title)) }
    val breaches = Session.breachCounts[item.id]

    if (item.username.isNotEmpty()) {
        Field("Username", Modifier.enter(2), action = { ArrowLink("Copy", glyph = "⧉", underline = false) { copy("Username", item.username, false) } }) {
            Text(item.username, style = VoidType.Secret, color = VoidColors.TextPrimary)
        }
    }
    if (item.password.isNotEmpty()) {
        Field("Password", Modifier.enter(3), action = {
            Row {
                ArrowLink(if (revealed) "Hide" else "Reveal", glyph = if (revealed) "◌" else "◉", underline = false) { revealed = !revealed; haptics.tick() }
                Spacer(Modifier.width(16.dp))
                ArrowLink("Copy", glyph = "⧉", underline = false) { copy("Password", item.password, true) }
            }
        }) {
            Box(Modifier.clickable(remember { MutableInteractionSource() }, null) { revealed = !revealed; haptics.tick() }) {
                ScrambleText(item.password, revealed, onTick = { haptics.tick() })
            }
            VSpace(12.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (strength != null) MonoLabel(strength.label, color = strengthColor(strength.score))
                MonoLabel("· changed ${relativeTime(item.passwordUpdatedAt)}", color = VoidColors.TextMuted)
            }
            if (breaches != null) {
                VSpace(6.dp)
                MonoLabel(
                    if (breaches > 0) "⚠ seen in $breaches breaches — change it" else "✓ not found in known breaches",
                    color = if (breaches > 0) VoidColors.Danger else VoidColors.Accent,
                )
            }
        }
    }
    val spec = remember(item.totp) { Totp.parse(item.totp) }
    if (spec != null) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(spec) { while (true) withFrameMillis { now = System.currentTimeMillis() } }
        val code = Totp.code(spec, now)
        val remaining = Totp.secondsRemaining(spec, now)
        val urgent = remaining < 6
        Field("One-time code", Modifier.enter(4), action = { ArrowLink("Copy", glyph = "⧉", underline = false) { copy("Code", code, true) } }) {
            Row(
                Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { copy("Code", code, true) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    code.chunked(if (code.length == 8) 4 else 3).joinToString(" "),
                    style = VoidType.SecretXL,
                    color = if (urgent) VoidColors.Danger else VoidColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    RingTimer(remaining / spec.period, Modifier.fillMaxSize(), color = if (urgent) VoidColors.Danger else VoidColors.Accent)
                    Text(remaining.toInt().toString(), style = VoidType.Label, color = VoidColors.TextSecondary)
                }
            }
        }
    }
    if (item.urls.isNotEmpty()) {
        Field("Websites", Modifier.enter(5)) {
            item.urls.forEach { url ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(url, style = VoidType.MonoBody, color = VoidColors.TextSecondary, modifier = Modifier.weight(1f), maxLines = 1)
                    ArrowLink("Open", glyph = "↗", underline = false) {
                        val u = if ("://" in url) url else "https://$url"
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
            }
        }
    }
    if (item.androidApps.isNotEmpty()) {
        Field("Linked apps") {
            item.androidApps.forEach { Text(it, style = VoidType.MonoBody, color = VoidColors.TextTertiary) }
        }
    }
}

@Composable
private fun CardBody(item: VaultItem, copy: (String, String, Boolean) -> Unit) {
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

    // Wireframe card
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .border(1.dp, VoidColors.LineStrong)
            .background(VoidColors.BgRaised)
            .clickable(remember { MutableInteractionSource() }, null) { revealed = !revealed; haptics.tick() }
            .padding(20.dp)
            .enter(2),
    ) {
        Row {
            MonoLabel(brand, color = VoidColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(width = 36.dp, height = 26.dp).border(1.dp, VoidColors.LineStrong))
        }
        Spacer(Modifier.weight(1f))
        ScrambleText(
            if (revealed) grouped else grouped, revealed,
            style = VoidType.Secret.copy(fontSize = VoidType.Title.fontSize), mask = '•',
            glyphs = "0123456789",
        )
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
    VSpace(20.dp)
    if (digits.isNotEmpty()) Field("Number", action = { ArrowLink("Copy", glyph = "⧉", underline = false) { copy("Card number", digits, true) } }) {
        Text("•••• " + digits.takeLast(4), style = VoidType.Secret, color = VoidColors.TextPrimary)
    }
    if (card.cvv.isNotEmpty()) SecretField("CVV", card.cvv, copy)
    if (card.pin.isNotEmpty()) SecretField("PIN", card.pin, copy)
}

@Composable
private fun SecretField(label: String, value: String, copy: (String, String, Boolean) -> Unit) {
    val haptics = rememberHaptics()
    var revealed by remember { mutableStateOf(false) }
    Field(label, action = {
        Row {
            ArrowLink(if (revealed) "Hide" else "Reveal", glyph = if (revealed) "◌" else "◉", underline = false) { revealed = !revealed; haptics.tick() }
            Spacer(Modifier.width(16.dp))
            ArrowLink("Copy", glyph = "⧉", underline = false) { copy(label, value, true) }
        }
    }) {
        ScrambleText(value, revealed, glyphs = "0123456789")
    }
}

@Composable
private fun HistoryBlock(item: VaultItem, copy: (String, String, Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Field("Password history · ${item.history.size}", action = {
        ArrowLink(if (open) "Collapse" else "Expand", glyph = if (open) "−" else "+", underline = false) { open = !open }
    }) {
        AnimatedVisibility(open) {
            Column {
                item.history.forEach { h ->
                    var r by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, null) { r = !r }) {
                            ScrambleText(h.password, r, style = VoidType.MonoBody, maxLines = 1)
                            MonoLabel("Retired ${relativeTime(h.retiredAt)}", color = VoidColors.TextMuted)
                        }
                        ArrowLink("Copy", glyph = "⧉", underline = false) { copy("Old password", h.password, true) }
                    }
                }
            }
        }
    }
}

@Suppress("unused")
private val lightTitle = VoidType.DisplayL.copy(fontWeight = FontWeight.Light)
