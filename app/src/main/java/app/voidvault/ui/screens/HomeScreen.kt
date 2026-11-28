package app.voidvault.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voidvault.ui.Navigator
import app.voidvault.ui.Route
import app.voidvault.ui.components.ArrowLink
import app.voidvault.ui.components.Chip
import app.voidvault.ui.components.DitherOrb
import app.voidvault.ui.components.Hairline
import app.voidvault.ui.components.LocalToaster
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.PulseDot
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.VoidField
import app.voidvault.ui.components.VoidSheet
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

private enum class Filter(val label: String) { ALL("All"), FAV("★"), LOGIN("Logins"), CARD("Cards"), NOTE("Notes"), TOTP("2FA") }

private sealed interface Row_ {
    data class Header(val label: String) : Row_
    data class Entry(val item: VaultItem, val index: Int) : Row_
}

@Composable
fun HomeScreen(vm: VaultManager, nav: Navigator) {
    val state by vm.state.collectAsStateWithLifecycle()
    val items = (state as? VaultState.Unlocked)?.vault?.items ?: emptyList()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var newSheet by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val filtered = remember(items, query, filter) {
        val q = query.trim().lowercase()
        items.filter {
            when (filter) {
                Filter.ALL -> true
                Filter.FAV -> it.favorite
                Filter.LOGIN -> it.type == ItemType.LOGIN
                Filter.CARD -> it.type == ItemType.CARD
                Filter.NOTE -> it.type == ItemType.NOTE
                Filter.TOTP -> it.totp.isNotBlank()
            }
        }.filter {
            q.isEmpty() || it.title.lowercase().contains(q) || it.username.lowercase().contains(q) ||
                it.urls.any { u -> u.lowercase().contains(q) } || it.tags.any { t -> t.lowercase().contains(q) }
        }
    }

    val rows = remember(filtered, query) {
        val out = mutableListOf<Row_>()
        var idx = 1
        if (query.isBlank()) {
            val recent = filtered.filter { it.lastUsedAt > 0 }.sortedByDescending { it.lastUsedAt }.take(3)
            if (recent.isNotEmpty() && filtered.size > 6) {
                out += Row_.Header("Recent")
                recent.forEach { out += Row_.Entry(it, idx++) }
            }
        }
        filtered.sortedBy { it.title.lowercase() }.groupBy { it.title.firstOrNull()?.uppercaseChar()?.takeIf(Char::isLetter) ?: '#' }
            .toSortedMap()
            .forEach { (letter, group) ->
                out += Row_.Header(letter.toString())
                group.forEach { out += Row_.Entry(it, idx++) }
            }
        out
    }

    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 120.dp), modifier = Modifier.fillMaxSize()) {
            item(key = "head") {
                Column(Modifier.padding(horizontal = Space.Gutter)) {
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        MonoLabel("Void / ${items.size.toString().padStart(3, '0')} items", color = VoidColors.TextPrimary)
                        Spacer(Modifier.weight(1f))
                        PulseDot()
                        MonoLabel("Unlocked", color = VoidColors.TextTertiary)
                        Spacer(Modifier.width(16.dp))
                        ArrowLink("Lock", glyph = "■", underline = false, color = VoidColors.TextSecondary) { vm.lock() }
                    }
                    VSpace(40.dp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("Vault", style = VoidType.DisplayXL, color = VoidColors.TextPrimary, modifier = Modifier.enter(0))
                        Text(
                            items.size.toString(), style = VoidType.Label, color = VoidColors.Accent,
                            modifier = Modifier.padding(start = 6.dp, bottom = 44.dp).enter(1),
                        )
                    }
                    VSpace(28.dp)
                    VoidField(
                        query, { query = it }, "Search",
                        placeholder = "Sites, usernames, tags", imeAction = ImeAction.Search,
                        modifier = Modifier.enter(2),
                    )
                    VSpace(18.dp)
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.Gutter).enter(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Filter.entries.forEach { f ->
                        val count = when (f) {
                            Filter.ALL -> items.size
                            Filter.FAV -> items.count { it.favorite }
                            Filter.LOGIN -> items.count { it.type == ItemType.LOGIN }
                            Filter.CARD -> items.count { it.type == ItemType.CARD }
                            Filter.NOTE -> items.count { it.type == ItemType.NOTE }
                            Filter.TOTP -> items.count { it.totp.isNotBlank() }
                        }
                        Chip(f.label, filter == f, count = count) { filter = f }
                    }
                }
                VSpace(24.dp)
            }

            if (items.isEmpty()) {
                item(key = "empty") { EmptyVault(onNew = { newSheet = true }, onImport = { nav.tab(Route.Settings) }) }
            } else if (rows.isEmpty()) {
                item(key = "none") {
                    Column(Modifier.padding(Space.Gutter)) {
                        Hairline()
                        VSpace(24.dp)
                        Text("No matches.", style = VoidType.Title, color = VoidColors.TextSecondary)
                        MonoLabel("Try a different search", color = VoidColors.TextMuted)
                    }
                }
            }

            items(rows, key = { r -> when (r) { is Row_.Header -> "h:${r.label}"; is Row_.Entry -> "e:${r.item.id}:${r.index}" } }) { r ->
                when (r) {
                    is Row_.Header -> SectionHeader(r.label, Modifier.animateItem())
                    is Row_.Entry -> ItemRow(vm, r.item, r.index, Modifier.animateItem()) { nav.push(Route.Detail(r.item.id)) }
                }
            }
        }

        // Floating "new" block
        if (items.isNotEmpty()) NewButton(Modifier.align(Alignment.BottomEnd).padding(Space.Gutter), compact = collapsed) { newSheet = true }

        if (newSheet) {
            VoidSheet(onDismiss = { newSheet = false }, label = "New item") {
                listOf(
                    Triple(ItemType.LOGIN, "Login", "Website or app credentials"),
                    Triple(ItemType.CARD, "Card", "Payment card"),
                    Triple(ItemType.NOTE, "Secure note", "Anything else, encrypted"),
                ).forEachIndexed { i, (type, title, sub) ->
                    Hairline()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { newSheet = false; nav.push(Route.Edit(null, type)) }
                            .padding(vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MonoLabel("0${i + 1}", color = VoidColors.TextMuted, modifier = Modifier.width(36.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, style = VoidType.BodyLarge, color = VoidColors.TextPrimary)
                            Text(sub, style = VoidType.MonoBody, color = VoidColors.TextTertiary)
                        }
                        Text("→", style = VoidType.LabelLarge, color = VoidColors.TextTertiary)
                    }
                }
                Hairline()
                VSpace(8.dp)
            }
        }
    }
}

@Composable
private fun SectionHeader(label: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = Space.Gutter, end = Space.Gutter, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        MonoLabel(label, color = VoidColors.Accent)
        Spacer(Modifier.width(12.dp))
        Hairline(Modifier.weight(1f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(vm: VaultManager, item: VaultItem, index: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val toaster = LocalToaster.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val bg by animateColorAsState(if (pressed) VoidColors.BgElevated else VoidColors.Bg, tween(Motion.INSTANT), label = "bg")

    Column(modifier.background(bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = src, indication = null,
                    onClick = { haptics.tap(); onClick() },
                    onLongClick = {
                        val secret = when (item.type) {
                            ItemType.LOGIN -> item.password
                            ItemType.CARD -> item.card?.number.orEmpty()
                            ItemType.NOTE -> item.notes
                        }
                        if (secret.isNotEmpty()) {
                            haptics.heavy()
                            val clear = vm.settings.current.clipboardClearSeconds
                            context.voidApp.clipboard.copy(item.title, secret, clearAfterSeconds = clear)
                            toaster.show(if (clear > 0) "Copied · clears in ${clear}s" else "Copied")
                            scope.launch { toaster.guard { vm.touch(item.id) } }
                        }
                    },
                )
                .padding(horizontal = Space.Gutter, vertical = Space.RowPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoLabel(index.toString().padStart(2, '0'), color = VoidColors.TextMuted, modifier = Modifier.width(34.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.title.ifBlank { "Untitled" }, style = VoidType.BodyLarge, color = VoidColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    if (item.favorite) Text("  ★", style = VoidType.Label, color = VoidColors.Accent)
                }
                val sub = item.subtitle
                if (sub.isNotBlank()) {
                    Text(sub, style = VoidType.MonoBody, color = VoidColors.TextTertiary, maxLines = 1)
                }
            }
            Spacer(Modifier.width(12.dp))
            val tag = when {
                item.type == ItemType.CARD -> "CARD"
                item.type == ItemType.NOTE -> "NOTE"
                item.totp.isNotBlank() -> "2FA"
                else -> null
            }
            if (tag != null) MonoLabel(tag, color = VoidColors.TextMuted)
            Spacer(Modifier.width(10.dp))
            Text("→", style = VoidType.LabelLarge, color = VoidColors.TextMuted)
        }
        Hairline(Modifier.padding(horizontal = Space.Gutter))
    }
}

@Composable
private fun NewButton(modifier: Modifier, compact: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val bg by animateColorAsState(if (pressed) VoidColors.Bg else VoidColors.TextPrimary, tween(Motion.INSTANT), label = "b")
    val fg by animateColorAsState(if (pressed) VoidColors.TextPrimary else VoidColors.OnWhite, tween(Motion.INSTANT), label = "f")
    Row(
        modifier
            .background(bg)
            .then(Modifier.graphicsLayer { })
            .clickable(src, null) { haptics.tap(); onClick() }
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("+", style = VoidType.LabelLarge, color = fg)
        if (!compact) {
            Spacer(Modifier.width(12.dp))
            Text("NEW", style = VoidType.LabelLarge, color = fg)
        }
    }
}

@Composable
private fun EmptyVault(onNew: () -> Unit, onImport: () -> Unit) {
    Column(Modifier.padding(horizontal = Space.Gutter)) {
        Hairline()
        Box(Modifier.fillMaxWidth().aspectRatio(1.3f), contentAlignment = Alignment.Center) {
            DitherOrb(Modifier.size(260.dp), cell = 3.dp, ink = VoidColors.TextSecondary)
        }
        Text("Empty,", style = VoidType.DisplayL, color = VoidColors.TextPrimary)
        Text("for now.", style = VoidType.DisplayL.copy(fontWeight = FontWeight.Light), color = VoidColors.Accent)
        VSpace(14.dp)
        Text("Add your first login, or bring everything over from another password manager in one go.", style = VoidType.Body, color = VoidColors.TextSecondary)
        VSpace(20.dp)
        ArrowLink("Add first item", onClick = onNew)
        ArrowLink("Import from another manager", onClick = onImport)
    }
}
