package app.voidvault.autofill

import app.voidvault.ui.components.PadKey
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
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
import app.voidvault.ui.components.OutlineButton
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

    private enum class Phase { UNLOCK, LIST, CONFIRM, DONE }
    private enum class Confirm { LINK_APP, INSECURE }

    private lateinit var request: AutofillContract.Request
    private lateinit var requester: Requester
    private lateinit var vault: VaultManager
    private lateinit var signers: PackageSigners
    private lateinit var label: String

    private var confirmItem by mutableStateOf<VaultItem?>(null)
    private var confirmKind by mutableStateOf(Confirm.LINK_APP)

    private var phase by mutableStateOf(Phase.UNLOCK)
    private var password by mutableStateOf("")
    private var error by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var usePin by mutableStateOf(false)
    private var pin by mutableStateOf("")
    private var pinState by mutableStateOf(app.voidvault.ui.components.PinState.IDLE)
    private var pinShake by mutableStateOf(0)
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
        runCatching { vault.enforceTimeout() }
        if (req == null || vault.state.value is VaultState.Empty) { finish(); return }
        request = req
        signers = PackageSigners(this)
        // Re-read the signer now rather than trusting a value captured earlier.
        requester = req.requester.let { r -> r.appPackage?.let { r.copy(appSigner = signers.currentDigest(it)) } ?: r }
        label = AutofillActions.requesterLabel(this, requester)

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

    private fun unlockWithPin() {
        if (busy) return
        val chars = pin.toCharArray()
        busy = true
        error = null
        pinState = app.voidvault.ui.components.PinState.BUSY
        lifecycleScope.launch {
            try {
                vault.unlockWithPin(chars)
                pinState = app.voidvault.ui.components.PinState.SUCCESS
                onUnlocked()
            } catch (e: app.voidvault.vault.WrongPinException) {
                error = "WRONG PIN · ${e.attemptsLeft} LEFT"
                pinState = app.voidvault.ui.components.PinState.ERROR; pinShake++
                kotlinx.coroutines.delay(650)
                pin = ""; pinState = app.voidvault.ui.components.PinState.IDLE
            } catch (e: app.voidvault.vault.PinLockedOutException) {
                error = "PIN ERASED · USE MASTER PASSWORD"
                pin = ""; pinState = app.voidvault.ui.components.PinState.IDLE; usePin = false
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "COULD NOT UNLOCK"
                pin = ""; pinState = app.voidvault.ui.components.PinState.IDLE
            } finally {
                chars.fill('\u0000')
                busy = false
            }
        }
    }

    private fun onUnlocked() {
        try {
            when (request.mode) {
                AutofillContract.MODE_FILL_ITEM, AutofillContract.MODE_CONFIRM -> {
                    val item = vault.vault?.items?.firstOrNull { it.id == request.itemId }
                    if (item != null) choose(item, fromPicker = false) else phase = Phase.LIST
                }
                AutofillContract.MODE_SAVE -> save()
                else -> phase = Phase.LIST
            }
        } catch (e: Exception) {
            error = "SOMETHING WENT WRONG"
            phase = Phase.UNLOCK
        }
    }

    /**
     * Decides how a login may be filled. Only a verified app link or a same-site https match fills
     * straight away; a look-alike app, a manual pick inside an app, or an http page asks first.
     */
    private fun choose(item: VaultItem, fromPicker: Boolean) {
        val match = LoginMatcher.matchOf(item, requester, signers)
        when {
            match != null && !match.needsConfirmation -> fill(item)
            match?.insecure == true -> confirm(item, Confirm.INSECURE)
            requester.appPackage != null -> confirm(item, Confirm.LINK_APP)
            requester.webScheme == "http" && fromPicker -> confirm(item, Confirm.INSECURE)
            fromPicker -> fill(item)
            else -> phase = Phase.LIST
        }
    }

    private fun confirm(item: VaultItem, kind: Confirm) {
        confirmItem = item
        confirmKind = kind
        error = null
        phase = Phase.CONFIRM
    }

    private fun linkAndFill(item: VaultItem) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try {
                fill(AutofillActions.link(applicationContext, item, requester))
            } catch (e: Exception) {
                error = "COULD NOT LINK · TRY AGAIN"
            } finally {
                busy = false
            }
        }
    }

    // ---------------------------------------------------------------- results

    private fun fill(item: VaultItem) {
        val dataset = runCatching { Datasets.filled(item, request.targets, null) }.getOrNull()
        if (dataset == null) {
            Toast.makeText(this, "NOTHING TO FILL", Toast.LENGTH_SHORT).show()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset))
        runCatching { AutofillActions.onFilled(applicationContext, item, request.targets) }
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
                phase = Phase.UNLOCK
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
        val state by vault.state.collectAsState()
        LaunchedEffect(state) {
            // Locked underneath us (timeout, screen off): drop decrypted lists and ask again.
            if (state !is VaultState.Unlocked && (phase == Phase.LIST || phase == Phase.CONFIRM)) {
                confirmItem = null
                phase = Phase.UNLOCK
            }
        }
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
                        Phase.CONFIRM -> ConfirmPane()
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
        LaunchedEffect(Unit) { if (vault.pinEnabled) usePin = true }
        Text(
            if (request.mode == AutofillContract.MODE_SAVE) "Unlock to save." else "Unlock to fill.",
            style = VoidType.Headline, color = VoidColors.TextPrimary,
        )
        if (usePin && vault.pinEnabled) {
            val len = vault.settings.current.pinLength
            VSpace(20.dp)
            androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth(), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                MonoLabel(error ?: if (busy) "Checking" else "Enter PIN", color = if (error != null) VoidColors.Danger else VoidColors.TextSecondary)
                VSpace(14.dp)
                app.voidvault.ui.components.PinDots(len, pin.length, pinState, pinShake)
                VSpace(16.dp)
                app.voidvault.ui.components.PinPad(
                    enabled = !busy,
                    keyHeight = 56.dp,
                    onDigit = { d ->
                        if (pin.length < len && !busy) {
                            error = null
                            if (pinState == app.voidvault.ui.components.PinState.ERROR) pinState = app.voidvault.ui.components.PinState.IDLE
                            pin += d
                            if (pin.length == len) unlockWithPin()
                        }
                    },
                    onBackspace = { if (!busy) pin = pin.dropLast(1) },
                    onClear = { if (!busy) pin = "" },
                    leftKey = if (bioAvailable) ({
                        PadKey(height = 56.dp, label = "Unlock with fingerprint", onClick = { promptBiometric() }) { _ ->
                            androidx.compose.material3.Icon(app.voidvault.ui.components.VoidIcons.Fingerprint, null, tint = VoidColors.Accent, modifier = Modifier.size(24.dp))
                        }
                    }) else null,
                )
                ArrowLink("Use master password", icon = app.voidvault.ui.components.VoidIcons.Key, underline = false, color = VoidColors.TextSecondary) {
                    usePin = false; pin = ""; error = null; focusPassword++
                }
            }
            return
        }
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
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            PrimaryButton(if (busy) "Unlocking" else "Unlock", Modifier.weight(1f), enabled = password.isNotEmpty(), busy = busy, icon = if (busy) null else app.voidvault.ui.components.VoidIcons.ArrowRight) {
                unlockWithPassword()
            }
            if (bioAvailable) {
                OutlineButton("", Modifier.width(52.dp).semantics { contentDescription = "Unlock with fingerprint" }, icon = app.voidvault.ui.components.VoidIcons.Fingerprint) { promptBiometric() }
            }
        }
        if (vault.pinEnabled) {
            ArrowLink("Use PIN", icon = app.voidvault.ui.components.VoidIcons.ArrowRight, underline = false, color = VoidColors.TextSecondary) {
                usePin = true; password = ""; error = null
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
        val matches = remember(items) { LoginMatcher.rank(items, requester, signers).map { it.item } }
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
                    LoginRow(i + 1, item) { haptics.confirm(); choose(item, fromPicker = true) }
                }
            }
            if (results.isNotEmpty()) {
                item { SectionLabel(if (query.isBlank()) "All logins" else "Results · ${results.size.toString().padStart(2, '0')}") }
                val offset = if (query.isBlank()) matches.size else 0
                itemsIndexed(results, key = { _, it -> "a" + it.id }) { i, item ->
                    LoginRow(offset + i + 1, item) { haptics.confirm(); choose(item, fromPicker = true) }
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
    private fun ConfirmPane() {
        val item = confirmItem ?: return
        val title = item.title.ifBlank { item.primaryHost ?: "this login" }
        when (confirmKind) {
            Confirm.LINK_APP -> {
                Text("Link $label to $title?", style = VoidType.Headline, color = VoidColors.TextPrimary)
                VSpace(16.dp)
                MonoLabel(requester.packageName ?: "", color = VoidColors.TextSecondary)
                VSpace(6.dp)
                MonoLabel("Signer SHA-256 · ${signers.short(requester.appSigner)}", color = if (requester.appSigner == null) VoidColors.Warn else VoidColors.TextTertiary)
                VSpace(12.dp)
                Text(
                    "Only link apps you trust. Void will fill this login in this app from now on.",
                    style = VoidType.BodySmall, color = VoidColors.TextTertiary,
                )
            }
            Confirm.INSECURE -> {
                Text("$label is not using HTTPS.", style = VoidType.Headline, color = VoidColors.TextPrimary)
                VSpace(12.dp)
                Text(
                    "Fill $title on an unencrypted page? Anyone on the network could read it.",
                    style = VoidType.BodySmall, color = VoidColors.TextTertiary,
                )
            }
        }
        error?.let { VSpace(12.dp); MonoLabel(it, color = VoidColors.Danger) }
        VSpace(24.dp)
        when (confirmKind) {
            Confirm.LINK_APP -> {
                PrimaryButton("Link & fill", Modifier.fillMaxWidth(), busy = busy, icon = app.voidvault.ui.components.VoidIcons.Check) { linkAndFill(item) }
                VSpace(8.dp)
                OutlineButton("Fill once", Modifier.fillMaxWidth(), enabled = !busy) { fill(item) }
            }
            Confirm.INSECURE -> PrimaryButton("Fill anyway", Modifier.fillMaxWidth(), busy = busy, icon = app.voidvault.ui.components.VoidIcons.Alert) { fill(item) }
        }
        Row(Modifier.padding(top = 8.dp)) {
            ArrowLink("Cancel", icon = app.voidvault.ui.components.VoidIcons.Close, underline = false) { confirmItem = null; error = null; phase = Phase.LIST }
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
