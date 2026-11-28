package app.voidvault.autofill

import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import java.util.Locale

/** Credentials captured from a submitted form, held in memory only. */
data class CapturedLogin(
    val username: String,
    val password: String,
    val requester: Requester,
    /** Human label for the requester (app label or domain), used as the title of new items. */
    val label: String,
)

sealed interface SavePlan {
    data class Update(val item: VaultItem) : SavePlan
    data class Create(val item: VaultItem) : SavePlan
    /** Same username and password already stored. */
    data class Unchanged(val item: VaultItem) : SavePlan
}

object SaveLogic {

    /**
     * Decides whether a captured login updates an existing item or becomes a new one. Only trusted
     * matches (verified app link, or same-site domain on a page that is not an http downgrade) count
     * as "existing": a look-alike app or an insecure page must never overwrite a stored password.
     */
    fun plan(items: List<VaultItem>, login: CapturedLogin, verifier: SignerVerifier, now: Long = System.currentTimeMillis()): SavePlan {
        val req = login.requester
        val matches = LoginMatcher.rank(items, req, verifier)
            .filter { it.kind != MatchKind.HEURISTIC && !it.insecure }
            .map { it.item }
        val user = login.username.trim()
        val existing = if (user.isNotEmpty()) {
            matches.firstOrNull { it.username.trim().equals(user, ignoreCase = true) }
        } else {
            // No username on the form (password-only page): only update if it is unambiguous.
            matches.singleOrNull() ?: matches.firstOrNull { it.username.isBlank() }
        }

        if (existing != null) {
            if (existing.password == login.password) return SavePlan.Unchanged(existing)
            return SavePlan.Update(existing.withPassword(login.password, now).copy(updatedAt = now))
        }

        return SavePlan.Create(
            VaultItem(
                type = ItemType.LOGIN,
                title = titleFor(login),
                username = user,
                password = login.password,
                urls = req.webDomain?.let { listOf("${req.webScheme ?: "https"}://$it") } ?: emptyList(),
                androidApps = listOfNotNull(req.appPackage?.let { AppLink(it, req.appSigner).encode() }),
                createdAt = now,
                updatedAt = now,
                passwordUpdatedAt = now,
            ),
        )
    }

    /**
     * Links the requesting app to [item] after the user explicitly confirmed it, pinned to the app's
     * signer when known. Replaces older links for the same package. Browsers are never linked.
     */
    fun linkTo(item: VaultItem, req: Requester): VaultItem {
        val pkg = req.appPackage ?: return item
        val p = pkg.lowercase(Locale.ROOT)
        val link = AppLink(p, req.appSigner).encode()
        val kept = item.androidApps.filterNot { AppLink.parse(it)?.pkg == p }
        val next = kept + link
        return if (next == item.androidApps) item else item.copy(androidApps = next)
    }

    fun titleFor(login: CapturedLogin): String {
        login.requester.webDomain?.let { return it }
        return login.label.ifBlank { login.requester.packageName?.let(PackageLabels::guessAppLabel) ?: "Login" }
    }
}
