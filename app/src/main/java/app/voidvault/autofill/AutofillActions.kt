package app.voidvault.autofill

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import app.voidvault.vault.VaultItem
import app.voidvault.voidApp
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Side effects shared by the service and the unlock activity. */
object AutofillActions {
    private const val TAG = "VoidAutofill"

    /** Outlives the short-lived unlock activity so bookkeeping writes finish after it closes. */
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            CoroutineExceptionHandler { _, e -> Log.w(TAG, "Background task failed: ${e.javaClass.simpleName}") },
    )

    /** Human label for the requester: the domain, or the app's label. */
    fun requesterLabel(context: Context, requester: Requester): String {
        requester.webDomain?.let { return it }
        val pkg = requester.packageName ?: return "Unknown app"
        return appLabel(context, pkg)
    }

    /**
     * App label from PackageManager. Package visibility rules may hide the app from us; fall back
     * to a guess from the package name.
     */
    fun appLabel(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString()
    } catch (_: Exception) {
        PackageLabels.guessAppLabel(pkg)
    }

    /**
     * After a login was handed to the framework from the activity: record use and put the TOTP code
     * on the clipboard (cleared after the user's configured timeout) if the form had no OTP field.
     */
    fun onFilled(context: Context, item: VaultItem, targets: FillTargets) {
        val app = context.voidApp
        if (targets.otps.isEmpty()) {
            Datasets.totpCode(item)?.let { code ->
                runCatching { app.clipboard.copy("2FA", code, clearAfterSeconds = app.vault.settings.current.clipboardClearSeconds) }
            }
        }
        scope.launch {
            val vault = app.vault
            if (vault.isUnlocked) vault.touch(item.id)
        }
    }

    /** Links the requesting app to [item] after explicit confirmation. Returns the stored item. */
    suspend fun link(context: Context, item: VaultItem, requester: Requester): VaultItem {
        val linked = SaveLogic.linkTo(item, requester)
        if (linked != item) context.voidApp.vault.upsert(linked)
        return linked
    }

    /** Saves a captured login into the unlocked vault. */
    suspend fun save(context: Context, login: CapturedLogin): SavePlan {
        val vault = context.voidApp.vault
        val items = vault.vault?.items ?: error("Vault locked")
        val plan = SaveLogic.plan(items, login, PackageSigners(context))
        when (plan) {
            is SavePlan.Create -> vault.upsert(plan.item)
            is SavePlan.Update -> vault.upsert(plan.item)
            is SavePlan.Unchanged -> Unit
        }
        return plan
    }
}
