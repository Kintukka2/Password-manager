package app.voidvault.autofill

import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.util.Log
import android.view.autofill.AutofillId
import android.widget.Toast
import app.voidvault.vault.VaultManager
import app.voidvault.vault.VaultState
import app.voidvault.voidApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Void's autofill service. Runs in the app process and shares the [VaultManager] session with the UI.
 *
 * - Unlocked: up to [MAX_MATCHES] matching logins as datasets plus a "search vault" entry.
 * - Locked: one "unlock to fill" entry that opens [AutofillUnlockActivity].
 * - Password forms get a [SaveInfo]; captured logins are saved directly or after an unlock.
 *
 * Nothing secret is logged, and any failure answers with an empty response instead of crashing.
 */
class VoidAutofillService : AutofillService() {

    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        val cancelled = AtomicBoolean(false)
        cancellationSignal.setOnCancelListener { cancelled.set(true) }
        val response = try {
            buildFillResponse(request, cancelled)
        } catch (e: Exception) {
            Log.w(TAG, "Fill request failed: ${e.javaClass.simpleName}")
            null
        }
        if (cancelled.get()) return
        try {
            callback.onSuccess(response)
        } catch (e: Exception) {
            Log.w(TAG, "Fill callback failed: ${e.javaClass.simpleName}")
        }
    }

    private fun buildFillResponse(request: FillRequest, cancelled: AtomicBoolean): FillResponse? {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return null
        val pkg = structure.activityComponent?.packageName ?: return null
        if (pkg == packageName) return null

        val vault = voidApp.vault
        vault.enforceTimeout()
        val state = vault.state.value
        if (state is VaultState.Empty) return null

        val signers = PackageSigners(this)
        val screen = StructureParser.parse(structure, signers)
        val groups = screen.groups
        if (groups.isEmpty || cancelled.get()) return null

        val requester = screen.requester
        val targets = FillTargets.of(groups)
        val label = AutofillActions.requesterLabel(this, requester)
        val manual = request.flags and FillRequest.FLAG_MANUAL_REQUEST != 0
        val ui = PresentationFactory(this, request.inlineSuggestionsRequest)
        val builder = FillResponse.Builder()
        var datasets = 0

        if (!targets.isEmpty) {
            when (state) {
                is VaultState.Locked -> {
                    val pres = ui.build("VOID · UNLOCK TO FILL", label, "Unlock Void to fill $label")
                    val intent = AutofillContract.intent(this, AutofillContract.MODE_PICK, targets, requester)
                    builder.addDataset(Datasets.authenticated(targets.all, pres, AutofillContract.sender(this, intent)))
                    datasets++
                }
                is VaultState.Unlocked -> {
                    val otpOnly = !groups.hasLogin
                    val matches = LoginMatcher.rank(state.vault.items, requester, signers)
                        .filter { if (otpOnly) it.item.totp.isNotBlank() else true }
                        .take(MAX_MATCHES)
                    for (m in matches) {
                        val item = m.item
                        val title = item.title.ifBlank { label }
                        val subtitle = item.username.ifBlank { if (otpOnly) "2FA CODE" else "••••••••" }
                        val pres = ui.build(
                            title, if (m.needsConfirmation) "CONFIRM · $subtitle" else subtitle,
                            "Void login for $title", inline = ui.inlineAvailable(reserve = 1),
                        )
                        val dataset = if (m.needsConfirmation) {
                            // Look-alike app or http page: never hand over values without asking.
                            val intent = AutofillContract.intent(this, AutofillContract.MODE_CONFIRM, targets, requester, itemId = item.id)
                            Datasets.authenticated(targets.all, pres, AutofillContract.sender(this, intent), id = item.id)
                        } else if (item.totp.isNotBlank()) {
                            // Routed through the activity so the code is fresh and can go to the clipboard.
                            val ids = Datasets.values(item, targets).map { it.first }.ifEmpty { targets.all }
                            val intent = AutofillContract.intent(this, AutofillContract.MODE_FILL_ITEM, targets, requester, itemId = item.id)
                            Datasets.authenticated(ids, pres, AutofillContract.sender(this, intent), id = item.id)
                        } else {
                            Datasets.filled(item, targets, pres)
                        }
                        if (dataset != null) { builder.addDataset(dataset); datasets++ }
                    }
                    val searchTitle = if (datasets == 0 || manual) "VOID · SEARCH VAULT" else "VOID · MORE"
                    val pres = ui.build(searchTitle, label, "Search Void for a login")
                    val intent = AutofillContract.intent(this, AutofillContract.MODE_PICK, targets, requester)
                    builder.addDataset(Datasets.authenticated(targets.all, pres, AutofillContract.sender(this, intent)))
                    datasets++
                }
                VaultState.Empty -> Unit
            }
        }

        val saveInfo = saveInfo(groups, requester)
        saveInfo?.let(builder::setSaveInfo)
        if (datasets == 0 && saveInfo == null) return null
        return builder.build()
    }

    private fun saveInfo(groups: FieldGroups<AutofillId>, requester: Requester): SaveInfo? {
        if (requester.webDomain == null && requester.appPackage == null) return null
        if (groups.hasPassword) {
            val required = (groups.passwords + groups.newPasswords).distinct().toTypedArray()
            var type = SaveInfo.SAVE_DATA_TYPE_PASSWORD
            if (groups.username != null) type = type or SaveInfo.SAVE_DATA_TYPE_USERNAME
            val b = SaveInfo.Builder(type, required).setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
            groups.username?.let { b.setOptionalIds(arrayOf(it)) }
            return b.build()
        }
        if (groups.username != null) {
            // Username-only first step of a two-page login: keep this screen for the next request.
            return SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_USERNAME).setFlags(SaveInfo.FLAG_DELAY_SAVE).build()
        }
        return null
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        try {
            val vault = voidApp.vault
            vault.enforceTimeout()
            val login = capture(request)
            if (login == null || vault.state.value is VaultState.Empty) {
                callback.onSuccess()
                return
            }
            if (vault.isUnlocked) {
                callback.onSuccess()
                AutofillActions.scope.launch {
                    val message = try {
                        when (AutofillActions.save(this@VoidAutofillService, login)) {
                            is SavePlan.Create -> "SAVED TO VOID"
                            is SavePlan.Update -> "PASSWORD UPDATED"
                            is SavePlan.Unchanged -> "ALREADY IN VOID"
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Save failed: ${e.javaClass.simpleName}")
                        "VOID COULD NOT SAVE"
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                val token = PendingSaves.put(login)
                val intent = AutofillContract.intent(this, AutofillContract.MODE_SAVE, FillTargets(), login.requester, saveToken = token)
                callback.onSuccess(AutofillContract.sender(this, intent))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Save request failed: ${e.javaClass.simpleName}")
            runCatching { callback.onFailure("Void could not save this login") }
        }
    }

    /** Pulls the submitted username and password out of every screen of this autofill session. */
    private fun capture(request: SaveRequest): CapturedLogin? {
        var username: String? = null
        var password: String? = null
        var requester: Requester? = null
        val signers = PackageSigners(this)
        for (ctx in request.fillContexts) { // oldest first
            val pkg = ctx.structure.activityComponent?.packageName
            if (pkg == null || pkg == packageName) continue
            val screen = StructureParser.parse(ctx.structure, signers)
            val (u, p) = FieldClassifier.extractCredentials(screen.nodes, screen.groups)
            if (u != null) username = u
            if (p != null) { password = p; requester = screen.requester }
            if (requester == null) requester = screen.requester
        }
        val pw = password ?: return null
        val req = requester ?: return null
        if (req.webDomain == null && req.appPackage == null) return null
        return CapturedLogin(username.orEmpty(), pw, req, AutofillActions.requesterLabel(this, req))
    }

    companion object {
        private const val TAG = "VoidAutofill"
        const val MAX_MATCHES = 5
    }
}
