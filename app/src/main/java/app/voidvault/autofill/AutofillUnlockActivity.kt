package app.voidvault.autofill

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import app.voidvault.ui.Biometric
import app.voidvault.ui.components.ArrowLink
import app.voidvault.ui.components.Hairline
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.PrimaryButton
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.VoidField
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidTheme
import app.voidvault.ui.theme.VoidType
import app.voidvault.vault.VaultItem
import app.voidvault.vault.VaultManager
import app.voidvault.vault.VaultState
import app.voidvault.vault.WrongPasswordException
import app.voidvault.voidApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Bottom sheet launched by autofill authentication. Unlocks the vault (fingerprint first, master
 * password as fallback), then either returns a [android.service.autofill.Dataset] for the chosen
 * login through [AutofillManager.EXTRA_AUTHENTICATION_RESULT], or saves a captured login.
 */
class AutofillUnlockActivity : FragmentActivity() {

    private enum class Phase { UNLOCK, LIST, DONE }

    private lateinit var request: AutofillContract.Request
    private lateinit var vault: VaultManager
    private lateinit var label: String

    private var phase by mutableStateOf(Phase.UNLOCK)
    private var password by mutableStateOf("")
    private var error by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var doneTitle by mutableStateOf("")
    private var doneDetail by mutableStateOf("")
    private var bioAvailable by mutableStateOf(false)
    /** Bumped when the fingerprint prompt is dismissed, to move focus to the password field. */
    private var focusPassword by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setResult(RESULT_CANCELED)

        val req = AutofillContract.read(intent)
        vault = voidApp.vault
        if (req == null || vault.state.value is VaultState.Empty) { finish(); return }
        request = req
        label = AutofillActions.requesterLabel(this, req.requester)

        if (vault.isUnlocked) {
            onUnlocked()
            if (isFinishing) return
        }

        bioAvailable = runCatching { Biometric.available(this) && vault.settings.current.biometricEnabled }.getOrDefault(false)

        setContent { VoidTheme(haptics = true) { Sheet() } }

        if (savedInstanceState == null && phase == Phase.UNLOCK) {
            window.decorView.post { promptBiometric() }
        }
    }

    // ---------------------------------------------------------------- unlock

    private fun promptBiometric() {
        if (isFinishing || vault.isUnlocked) return
        val cipher = runCatching { vault.biometricUnlockCipher() }.getOrNull()
        if (cipher == null) { bioAvailable = false; return }
        Biometric.prompt(
            this, cipher,
            title = "Unlock Void",
            subtitle = if (request.mode == AutofillContract.MODE_SAVE) "Save login for $label" else "Fill $label",
            negative = "USE PASSWORD",
            onSuccess = { authed ->
                lifecycleScope.launch {
                    busy = true
                    try {
                        vault.unlockWithBiometric(authed)
                        onUnlocked()
                    } catch (e: Exception) {
                        error = "FINGERPRINT KEY REJECTED · USE PASSWORD"
                    } finally {
                        busy = false
                    }
                }
            },
            onFallback = { focusPassword++ },
            onError = { error = it.uppercase(); focusPassword++ },
        )
    }

    private fun unlockWithPassword() {
        if (busy || password.isEmpty()) return
        val chars = password.toCharArray()
        password = ""
        busy = true
        error = null
        lifecycleScope.launch {
            try {
                vault.unlock(chars)
                onUnlocked()
            } catch (e: WrongPasswordException) {
                vault.recordFailedAttempt()
                error = "WRONG PASSWORD"
            } catch (e: Exception) {
                error = "COULD NOT UNLOCK"
            } finally {
                chars.fill('\u0000')
                busy = false
            }
        }
    }

    private fun onUnlocked() {
        when (request.mode) {
            AutofillContract.MODE_FILL_ITEM -> {
                val item = vault.vault?.items?.firstOrNull { it.id == request.itemId }
                if (item != null) fill(item, picked = false) else phase = Phase.LIST
            }
            AutofillContract.MODE_SAVE -> save()
            else -> phase = Phase.LIST
        }
    }

    // ---------------------------------------------------------------- results

    private fun fill(item: VaultItem, picked: Boolean) {
        val dataset = runCatching { Datasets.filled(item, request.targets, null) }.getOrNull()
        if (dataset == null) {
            Toast.makeText(this, "NOTHING TO FILL", Toast.LENGTH_SHORT).show()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset))
        AutofillActions.onFilled(applicationContext, item, request.targets, request.requester, linkApp = picked)
        finish()
    }

    private fun save() {
        val login = PendingSaves.peek(request.saveToken)
        if (login == null) {
            Toast.makeText(this, "SAVE EXPIRED", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        busy = true
        lifecycleScope.launch {
            val plan = try {
                AutofillActions.save(applicationContext, login)
            } catch (e: Exception) {
                null
            }
            busy = false
            if (plan == null) {
                error = "COULD NOT SAVE"
                return@launch
            }
            PendingSaves.remove(request.saveToken)
            doneTitle = when (plan) {
                is SavePlan.Create -> "Saved."
                is SavePlan.Update -> "Updated."
                is SavePlan.Unchanged -> "Already saved."
            }
            doneDetail = listOf(login.label, login.username).filter { it.isNotBlank() }.joinToString(" · ")
            phase = Phase.DONE
            delay(1100)
            finish()
        }
    }

    // ---------------------------------------------------------------- UI

    @Composable
    private fun Sheet() {
        val noRipple = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .clickable(noRipple, indication = null) { if (!busy) finish() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(VoidColors.Bg)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Hairline(color = VoidColors.Line)
                Column(Modifier.padding(horizontal = Space.Gutter).padding(top = 20.dp, bottom = 24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MonoLabel("VOID / AUTOFILL", color = VoidColors.TextPrimary)
                        Spacer(Modifier.weight(1f))
                        MonoLabel(label, color = VoidColors.TextTertiary)
                    }
                    VSpace(28.dp)
                    when (phase) {
                        Phase.UNLOCK -> UnlockPane()
                        Phase.LIST -> PickPane()
                        Phase.DONE -> DonePane()
                    }
                }
            }
        }
    }

    @Composable
    private fun UnlockPane() {
        val focus = remember { FocusRequester() }
        val fails = vault.settings.current.failedAttempts
        Text(
            if (request.mode == AutofillContract.MODE_SAVE) "Unlock to save." else "Unlock to fill.",
            style = VoidType.Headline, color = VoidColors.TextPrimary,
        )
        VSpace(28.dp)
        VoidField(
            value = password,
            onValueChange = { password = it; error = null },
            label = "Master password",
            placeholder = "••••••••••••",
            secret = true,
            imeAction = ImeAction.Go,
            onIme = { unlockWithPassword() },
            modifier = Modifier.focusRequester(focus),
        )
        VSpace(12.dp)
        MonoLabel(
            when {
                busy -> "Deriving key · argon2id"
                error != null -> error!!
                fails > 0 -> "$fails failed attempt${if (fails == 1) "" else "s"}"
                else -> " "
            },
            color = if (error != null) VoidColors.Danger else VoidColors.TextMuted,
        )
        VSpace(16.dp)
        PrimaryButton(if (busy) "Unlocking…" else "Unlock  →", Modifier.fillMaxWidth(), enabled = password.isNotEmpty() && !busy) {
            unlockWithPassword()
        }
        if (bioAvailable) {
            Row(Modifier.padding(top = 8.dp)) {
                ArrowLink("Fingerprint", glyph = "◉", underline = false) { promptBiometric() }
            }
        }
        LaunchedEffect(bioAvailable, focusPassword) {
            if (!bioAvailable || focusPassword > 0) runCatching { focus.requestFocus() }
        }
    }

    @Composable
    private fun PickPane() {
        val state by vault.state.collectAsState()
        val items = (state as? VaultState.Unlocked)?.vault?.items.orEmpty()
        var query by remember { mutableStateOf("") }
        val matches = remember(items) { LoginMatcher.rank(items, request.requester).map { it.item } }
        val results = remember(items, query) {
            val all = LoginMatcher.search(items, query)
            if (query.isBlank()) all.filterNot { a -> matches.any { it.id == a.id } } else all
        }
        val haptics = rememberHaptics()

        VoidField(
            value = query,
            onValueChange = { query = it },
            label = "Search logins",
            placeholder = "Title, username, site",
            imeAction = ImeAction.Search,
        )
        VSpace(16.dp)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            if (query.isBlank() && matches.isNotEmpty()) {
                item { SectionLabel("Matches · ${matches.size.toString().padStart(2, '0')}") }
                itemsIndexed(matches, key = { _, it -> "m" + it.id }) { i, item ->
                    LoginRow(i + 1, item) { haptics.confirm(); fill(item, picked = true) }
                }
            }
            if (results.isNotEmpty()) {
                item { SectionLabel(if (query.isBlank()) "All logins" else "Results · ${results.size.toString().padStart(2, '0')}") }
                val offset = if (query.isBlank()) matches.size else 0
                itemsIndexed(results, key = { _, it -> "a" + it.id }) { i, item ->
                    LoginRow(offset + i + 1, item) { haptics.confirm(); fill(item, picked = true) }
                }
            }
            if (matches.isEmpty() && results.isEmpty()) {
                item {
                    Text(
                        if (query.isBlank()) "No logins yet." else "Nothing matches.",
                        style = VoidType.Body, color = VoidColors.TextTertiary,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
        }
    }

    @Composable
    private fun SectionLabel(text: String) {
        Column {
            VSpace(12.dp)
            MonoLabel(text, color = VoidColors.TextTertiary)
            VSpace(8.dp)
            Hairline()
        }
    }

    @Composable
    private fun LoginRow(index: Int, item: VaultItem, onClick: () -> Unit) {
        Column(Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)) {
            Row(Modifier.padding(vertical = Space.RowPad), verticalAlignment = Alignment.CenterVertically) {
                MonoLabel(index.toString().padStart(2, '0'), color = VoidColors.TextMuted, modifier = Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title.ifBlank { item.primaryHost ?: "Untitled" },
                        style = VoidType.BodyLarge, color = VoidColors.TextPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    val sub = item.username.ifBlank { item.primaryHost ?: "" }
                    if (sub.isNotBlank()) {
                        VSpace(4.dp)
                        Text(sub, style = VoidType.MonoBody, color = VoidColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (item.totp.isNotBlank()) MonoLabel("2FA", color = VoidColors.Accent, modifier = Modifier.padding(start = 12.dp))
                MonoLabel("→", color = VoidColors.TextSecondary, modifier = Modifier.padding(start = 12.dp))
            }
            Hairline()
        }
    }

    @Composable
    private fun DonePane() {
        Text(doneTitle, style = VoidType.Headline, color = VoidColors.TextPrimary)
        VSpace(12.dp)
        MonoLabel(doneDetail, color = VoidColors.Accent)
        VSpace(24.dp)
    }
}
