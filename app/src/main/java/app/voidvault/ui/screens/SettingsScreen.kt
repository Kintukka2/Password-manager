package app.voidvault.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.view.autofill.AutofillManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voidvault.BuildConfig
import app.voidvault.generator.Strength
import app.voidvault.io.BitwardenJsonImport
import app.voidvault.io.CsvExport
import app.voidvault.io.CsvImport
import app.voidvault.io.ImportResult
import app.voidvault.ui.Biometric
import app.voidvault.ui.Navigator
import app.voidvault.ui.components.ConfirmSheet
import app.voidvault.ui.components.Hairline
import app.voidvault.ui.components.LocalToaster
import app.voidvault.ui.components.MonoLabel
import app.voidvault.ui.components.OutlineButton
import app.voidvault.ui.components.PrimaryButton
import app.voidvault.ui.components.TerminalPanel
import app.voidvault.ui.components.Toggle
import app.voidvault.ui.components.VSpace
import app.voidvault.ui.components.VoidField
import app.voidvault.ui.components.VoidSheet
import app.voidvault.ui.components.enter
import app.voidvault.ui.components.Chip
import app.voidvault.ui.components.PinDots
import app.voidvault.ui.components.PinPad
import app.voidvault.ui.components.PinState
import app.voidvault.ui.components.DisplayText
import app.voidvault.ui.components.VoidIcons
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import app.voidvault.ui.components.guard
import app.voidvault.ui.components.rememberHaptics
import app.voidvault.ui.theme.Space
import app.voidvault.ui.theme.VoidColors
import app.voidvault.ui.theme.VoidType
import app.voidvault.vault.VaultCodec
import app.voidvault.vault.VaultManager
import app.voidvault.vault.WrongPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val autoLockOptions = listOf(0 to "Immediately", 30 to "30 sec", 60 to "1 min", 300 to "5 min", 900 to "15 min", -1 to "Never")
private val clipOptions = listOf(15 to "15 sec", 30 to "30 sec", 60 to "60 sec", 0 to "Never")

private sealed interface Pending {
    data class Csv(val result: ImportResult) : Pending
    data class Backup(val text: String) : Pending
}

@Composable
fun SettingsScreen(vm: VaultManager, nav: Navigator) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val prefs by vm.settings.prefs.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val haptics = rememberHaptics()

    var pending by remember { mutableStateOf<Pending?>(null) }
    var changePw by remember { mutableStateOf(false) }
    var pinSetup by remember { mutableStateOf(false) }
    var wipe by remember { mutableStateOf(false) }
    var csvWarn by remember { mutableStateOf(false) }
    var autofillOn by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(resumeTick) {
        autofillOn = context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.currentStateFlow.collect { if (it == androidx.lifecycle.Lifecycle.State.RESUMED) resumeTick++ }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.holdAutoLock = false
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            } ?: run { toaster.show("Could not read file"); return@launch }
            val trimmed = text.trimStart('﻿', ' ', '\n', '\r', '\t')
            pending = when {
                trimmed.startsWith("{") && trimmed.contains("\"void-vault\"") -> Pending.Backup(text)
                trimmed.startsWith("{") -> runCatching { BitwardenJsonImport.parse(text) }.getOrNull()?.let { Pending.Csv(it) }
                else -> runCatching { CsvImport.parse(text) }.getOrNull()?.let { Pending.Csv(it) }
            }
            if (pending == null) toaster.show("Unrecognised file")
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        vm.holdAutoLock = false
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(vm.exportEncrypted().toByteArray()) } }.isSuccess
            }
            toaster.show(if (ok) "Encrypted backup saved" else "Backup failed")
        }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        vm.holdAutoLock = false
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(CsvExport.export(vm.vault?.items ?: emptyList()).toByteArray()) } }.isSuccess
            }
            toaster.show(if (ok) "CSV exported · delete it after use" else "Export failed")
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.Gutter)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            MonoLabel("Void / settings", color = VoidColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            MonoLabel("v${BuildConfig.VERSION_NAME}", color = VoidColors.TextTertiary)
        }
        VSpace(40.dp)
        DisplayText("Settings", VoidType.DisplayXL, modifier = Modifier.enter(0))
        VSpace(28.dp)

        Section("Security")
        ToggleRow("Fingerprint unlock", "Hardware-backed, Class 3 biometrics", prefs.biometricEnabled) { on ->
            if (!on) { vm.disableBiometric(); return@ToggleRow }
            val act = activity ?: return@ToggleRow
            if (!Biometric.available(act)) { toaster.show("No strong biometrics enrolled"); return@ToggleRow }
            Biometric.prompt(act, vm.biometricEnrollCipher(), "Enable fingerprint unlock", negative = "Cancel",
                onSuccess = { c ->
                    runCatching { vm.enableBiometric(c) }
                        .onSuccess { haptics.confirm(); toaster.show("Fingerprint enabled") }
                        .onFailure { toaster.show("Vault locked · try again") }
                },
                onError = { toaster.show(it) })
        }
        ToggleRow(
            "PIN unlock",
            if (prefs.pinLength > 0) "${prefs.pinLength} digits · erased after 5 wrong tries" else "Quick unlock, protected by the Pixel's security chip",
            prefs.pinLength > 0,
        ) { on ->
            if (on) pinSetup = true else { vm.disablePin(); toaster.show("PIN unlock off") }
        }
        CycleRow("Auto-lock", "After leaving the app", autoLockOptions, prefs.autoLockSeconds) { v -> vm.settings.update { it.copy(autoLockSeconds = v) } }
        ToggleRow("Lock on screen off", "Seal the vault when the display sleeps", prefs.lockOnScreenOff) { on -> vm.settings.update { it.copy(lockOnScreenOff = on) } }
        CycleRow("Clear clipboard", "Copied secrets are wiped after", clipOptions, prefs.clipboardClearSeconds) { v -> vm.settings.update { it.copy(clipboardClearSeconds = v) } }
        ToggleRow("Block screenshots", "Also hides the vault in Recents", prefs.secureScreen) { on -> vm.settings.update { it.copy(secureScreen = on) } }
        LinkRow("Change master password", "Re-wraps the vault key with a fresh salt") { changePw = true }
        LinkRow("Lock now", "Wipes the key from memory") { vm.lock() }

        Section("Autofill")
        LinkRow(
            if (autofillOn) "Autofill service · active" else "Set Void as autofill service",
            if (autofillOn) "Fills logins in apps and Chrome" else "Fill passwords in any app or browser",
            accent = autofillOn,
        ) {
            runCatching {
                context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${context.packageName}")))
            }.onFailure { context.startActivity(Intent(AndroidSettings.ACTION_SETTINGS)) }
        }
        Text(
            "In Chrome, also enable Settings → Autofill services → “Autofill using another service”.",
            style = VoidType.BodySmall, color = VoidColors.TextTertiary, modifier = Modifier.padding(bottom = 12.dp),
        )

        Section("Data")
        LinkRow("Import", "Bitwarden, 1Password, Chrome, Apple, LastPass, Proton, Dashlane, NordPass, KeePassXC, Void backup") {
            vm.holdAutoLock = true
            importLauncher.launch(arrayOf("text/*", "application/json", "application/octet-stream", "*/*"))
        }
        LinkRow("Export encrypted backup", "A .void file sealed with your master password") {
            vm.holdAutoLock = true
            backupLauncher.launch("void-backup-${LocalDate.now()}.void")
        }
        LinkRow("Export as CSV", "Plaintext · for moving to another manager", danger = true) { csvWarn = true }

        Section("Feel")
        ToggleRow("Haptics", "Ticks, confirms and rejects", prefs.haptics) { on -> vm.settings.update { it.copy(haptics = on) } }

        Section("Security model")
        TerminalPanel("void --spec", Modifier.fillMaxWidth()) {
            listOf(
                "kdf" to "argon2id m=64MiB t=3 p=1",
                "cipher" to "aes-256-gcm, 96-bit nonce",
                "aad" to "header + every kdf param",
                "key" to "random 256-bit vault key",
                "bio" to "keystore aes key, strongbox,",
                "" to "invalidated on new enrolment",
                "storage" to "app-private, atomic writes",
                "cloud" to "none · backups excluded",
                "network" to "breach check only (opt-in)",
                "rev" to "rollback counter on every save",
            ).forEach { (k, v) ->
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text(k.padEnd(8), style = VoidType.MonoBody, color = VoidColors.Accent)
                    Text(v, style = VoidType.MonoBody, color = VoidColors.TextSecondary)
                }
            }
        }
        if (vm.restoredFromBackup) {
            VSpace(12.dp)
            Notice(VoidIcons.Alert, "Opened the last-known-good copy · latest edit may be missing", VoidColors.Warn)
        }
        if (vm.rollbackDetected) {
            VSpace(12.dp)
            Notice(VoidIcons.Alert, "Vault file is older than the last saved revision", VoidColors.Danger)
        }

        Section("Danger")
        OutlineButton("Wipe vault", Modifier.fillMaxWidth(), color = VoidColors.Danger, icon = VoidIcons.Trash) { wipe = true }
        VSpace(24.dp)
        MonoLabel("Void ${BuildConfig.VERSION_NAME} · fonts: Halden (fontzz), JetBrains Mono · OFL 1.1", color = VoidColors.TextMuted)
        VSpace(48.dp)
    }

    // ------------------------------------------------------------------ sheets

    when (val p = pending) {
        is Pending.Csv -> ConfirmSheet(
            label = "Import",
            title = "${p.result.items.size} items from ${p.result.source}",
            body = (if (p.result.skipped > 0) "${p.result.skipped} empty rows skipped. " else "") +
                "Duplicates already in your vault are ignored. Delete the export file afterwards — it's unencrypted.",
            confirm = "Import",
            onDismiss = { pending = null },
            onConfirm = {
                pending = null
                scope.launch {
                    var n = 0
                    if (toaster.guard { n = vm.importItems(p.result.items) }) { haptics.confirm(); toaster.show("$n items sealed into vault") }
                }
            },
        )
        is Pending.Backup -> BackupPasswordSheet(
            onDismiss = { pending = null },
            onSubmit = { pw, done ->
                scope.launch {
                    try {
                        val v = vm.readBackup(p.text, pw)
                        val n = vm.importItems(v.items) // errors fall through to the generic catch below
                        pending = null
                        haptics.confirm(); toaster.show("$n items restored")
                    } catch (e: WrongPasswordException) {
                        haptics.reject(); done("Wrong password for this backup")
                    } catch (e: Exception) {
                        done(e.message ?: "Corrupt backup")
                    } finally { pw.fill('\u0000') }
                }
            },
        )
        null -> {}
    }

    if (csvWarn) {
        ConfirmSheet(
            label = "Export CSV",
            title = "Export everything in plaintext?",
            body = "Anyone with the file can read every password. Only do this to move to another manager, and delete the file straight after.",
            confirm = "I understand", danger = true,
            onDismiss = { csvWarn = false },
            onConfirm = { csvWarn = false; vm.holdAutoLock = true; csvLauncher.launch("void-export-${LocalDate.now()}.csv") },
        )
    }
    if (changePw) ChangePasswordSheet(vm, onDismiss = { changePw = false })
    if (pinSetup) PinSetupSheet(vm, onDismiss = { pinSetup = false })
    if (wipe) WipeSheet(onDismiss = { wipe = false }) { vm.wipe(); wipe = false }
}

@Composable
private fun Section(title: String) {
    VSpace(36.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        MonoLabel(title, color = VoidColors.Accent)
        Spacer(Modifier.width(12.dp))
        Hairline(Modifier.weight(1f))
    }
    VSpace(4.dp)
}

@Composable
private fun Notice(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = VoidType.BodySmall, color = color)
    }
}

@Composable
private fun RowShell(
    title: String,
    sub: String,
    onClick: () -> Unit,
    titleColor: androidx.compose.ui.graphics.Color = VoidColors.TextPrimary,
    rowModifier: Modifier? = null,
    trailing: @Composable () -> Unit,
) {
    val haptics = rememberHaptics()
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val bg by androidx.compose.animation.animateColorAsState(if (pressed) VoidColors.BgRaised else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.animation.core.tween(120), label = "row")
    Column {
        Row(
            Modifier.fillMaxWidth()
                .background(bg)
                .then(rowModifier ?: Modifier.clickable(src, null, role = androidx.compose.ui.semantics.Role.Button) { haptics.tap(); onClick() })
                .heightIn(min = 64.dp)
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = VoidType.BodyLarge, color = titleColor)
                Text(sub, style = VoidType.BodySmall, color = VoidColors.TextTertiary)
            }
            Spacer(Modifier.width(16.dp))
            trailing()
        }
        Hairline()
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    RowShell(
        title, sub, onClick = {},
        rowModifier = Modifier.toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch) { haptics.toggle(it); onChange(it) },
    ) { Toggle(checked) }
}

@Composable
private fun CycleRow(title: String, sub: String, options: List<Pair<Int, String>>, value: Int, onChange: (Int) -> Unit) {
    val idx = options.indexOfFirst { it.first == value }.coerceAtLeast(0)
    RowShell(title, sub, onClick = { onChange(options[(idx + 1) % options.size].first) }) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = options[idx].second }) {
            AnimatedContent(options[idx].second, transitionSpec = {
                (androidx.compose.animation.slideInVertically { it / 2 } + androidx.compose.animation.fadeIn()) togetherWith
                    (androidx.compose.animation.slideOutVertically { -it / 2 } + androidx.compose.animation.fadeOut())
            }, label = "cycle") { v -> Text(v.uppercase(), style = VoidType.Label, color = VoidColors.TextSecondary) }
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.Icon(VoidIcons.Refresh, null, tint = VoidColors.TextTertiary, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun LinkRow(title: String, sub: String, danger: Boolean = false, accent: Boolean = false, onClick: () -> Unit) {
    RowShell(title, sub, onClick, titleColor = when { danger -> VoidColors.Danger; accent -> VoidColors.Accent; else -> VoidColors.TextPrimary }) {
        androidx.compose.material3.Icon(VoidIcons.ChevronRight, null, tint = VoidColors.TextTertiary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun BackupPasswordSheet(onDismiss: () -> Unit, onSubmit: (CharArray, (String) -> Unit) -> Unit) {
    var pw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    VoidSheet(onDismiss, "Restore backup") {
        Text("Backup password", style = VoidType.Headline, color = VoidColors.TextPrimary)
        VSpace(8.dp)
        Text("The master password that was active when this backup was made.", style = VoidType.Body, color = VoidColors.TextSecondary)
        VSpace(24.dp)
        VoidField(pw, { pw = it; error = null }, "Password", secret = true, imeAction = ImeAction.Done)
        error?.let { VSpace(8.dp); MonoLabel(it, color = VoidColors.Danger) }
        VSpace(24.dp)
        PrimaryButton(if (busy) "Decrypting" else "Restore", Modifier.fillMaxWidth(), enabled = pw.isNotEmpty(), busy = busy, icon = VoidIcons.Download) {
            busy = true
            onSubmit(pw.toCharArray()) { error = it; busy = false }
        }
    }
}

@Composable
private fun ChangePasswordSheet(vm: VaultManager, onDismiss: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val haptics = rememberHaptics()
    val strength = remember(next) { if (next.isEmpty()) null else Strength.estimate(next) }
    val ok = current.isNotEmpty() && next.length >= 10 && (strength?.score ?: 0) >= 3 && next == confirm

    VoidSheet(onDismiss, "Master password") {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            VoidField(current, { current = it; error = null }, "Current", secret = true)
            VoidField(next, { next = it }, "New", secret = true)
            StrengthMeter(strength)
            VoidField(confirm, { confirm = it }, "Confirm new", secret = true, imeAction = ImeAction.Done)
            Text(
                "The vault is re-encrypted under a brand-new key. Fingerprint and PIN unlock reset (re-enable them after). Backups you exported earlier still open with the old password.",
                style = VoidType.BodySmall, color = VoidColors.TextTertiary,
            )
            error?.let { MonoLabel(it, color = VoidColors.Danger) }
            PrimaryButton(if (busy) "Re-sealing" else "Change password", Modifier.fillMaxWidth(), enabled = ok, busy = busy, icon = VoidIcons.Key) {
                busy = true
                scope.launch {
                    val a = current.toCharArray(); val b = next.toCharArray()
                    try {
                        vm.changeMasterPassword(a, b)
                        haptics.confirm(); toaster.show("Master password changed"); onDismiss()
                    } catch (e: WrongPasswordException) {
                        haptics.reject(); error = "Current password is wrong"
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = e.message ?: "Could not change password"
                    } finally {
                        a.fill('\u0000'); b.fill('\u0000'); busy = false
                    }
                }
            }
        }
    }
}

@Composable
private fun PinSetupSheet(vm: VaultManager, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val haptics = rememberHaptics()
    var length by remember { mutableIntStateOf(6) }
    var first by remember { mutableStateOf<String?>(null) }
    var entry by remember { mutableStateOf("") }
    var state by remember { mutableStateOf(PinState.IDLE) }
    var message by remember { mutableStateOf<String?>(null) }
    var shake by remember { mutableIntStateOf(0) }

    fun reject(msg: String) {
        message = msg; state = PinState.ERROR; shake++; haptics.reject()
        scope.launch { kotlinx.coroutines.delay(650); entry = ""; state = PinState.IDLE }
    }

    fun complete(value: String) {
        val firstPin = first
        when {
            firstPin == null && app.voidvault.vault.isWeakPin(value) -> reject("Too easy to guess · try another")
            firstPin == null -> { first = value; entry = ""; message = null; haptics.tick() }
            value != firstPin -> { first = null; reject("PINs didn't match · start again") }
            else -> {
                state = PinState.BUSY
                scope.launch {
                    val chars = value.toCharArray()
                    try {
                        vm.enablePin(chars)
                        state = PinState.SUCCESS; haptics.confirm()
                        toaster.show("PIN unlock on")
                        kotlinx.coroutines.delay(350)
                        onDismiss()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        first = null; reject(e.message?.take(60) ?: "Could not set PIN")
                    } finally {
                        chars.fill('\u0000')
                    }
                }
            }
        }
    }

    VoidSheet(onDismiss, "PIN unlock") {
        Text(if (first == null) "Choose a PIN" else "Confirm it", style = VoidType.Headline, color = VoidColors.TextPrimary)
        VSpace(8.dp)
        Text(
            "Your vault key is wrapped by the PIN and then by a hardware key that never leaves this phone, so a copied vault can't be guessed offline. Five wrong PINs erase PIN unlock.",
            style = VoidType.BodySmall, color = VoidColors.TextTertiary,
        )
        VSpace(16.dp)
        if (first == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(6, 8).forEach { n -> Chip("$n digits", length == n) { length = n; entry = ""; message = null; state = PinState.IDLE } }
            }
            VSpace(8.dp)
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            MonoLabel(message ?: if (first == null) "Enter $length digits" else "Re-enter to confirm", color = if (message != null) VoidColors.Danger else VoidColors.TextSecondary)
            VSpace(16.dp)
            PinDots(length, entry.length, state, shake)
            VSpace(20.dp)
            PinPad(
                enabled = state != PinState.BUSY && state != PinState.SUCCESS,
                keyHeight = 58.dp,
                onDigit = { d ->
                    if (entry.length < length && state != PinState.BUSY) {
                        if (state == PinState.ERROR) state = PinState.IDLE
                        message = null
                        entry += d
                        if (entry.length == length) complete(entry)
                    }
                },
                onBackspace = { entry = entry.dropLast(1) },
                onClear = { entry = "" },
            )
        }
    }
}

@Composable
private fun WipeSheet(onDismiss: () -> Unit, onWipe: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    VoidSheet(onDismiss, "Wipe") {
        Text("Destroy the vault?", style = VoidType.Headline, color = VoidColors.Danger)
        VSpace(8.dp)
        Text("Every item, key and setting on this device is erased. Without an encrypted backup, nothing can bring it back.", style = VoidType.Body, color = VoidColors.TextSecondary)
        VSpace(24.dp)
        VoidField(typed, { typed = it }, "Type WIPE to confirm", mono = true, imeAction = ImeAction.Done)
        VSpace(24.dp)
        OutlineButton("Wipe everything", Modifier.fillMaxWidth(), enabled = typed.trim() == "WIPE", color = VoidColors.Danger, icon = VoidIcons.Trash, onClick = onWipe)
    }
}

@Suppress("unused") private val keep = VaultCodec
