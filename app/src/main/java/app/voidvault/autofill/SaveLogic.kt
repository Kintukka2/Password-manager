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

    /** Decides whether a captured login updates an existing item or becomes a new one. */
    fun plan(items: List<VaultItem>, login: CapturedLogin, now: Long = System.currentTimeMillis()): SavePlan {
        val req = login.requester
        val matches = LoginMatcher.rank(items, req).map { it.item }
        val user = login.username.trim()
        val existing = if (user.isNotEmpty()) {
            matches.firstOrNull { it.username.trim().equals(user, ignoreCase = true) }
        } else {
            // No username on the form (password-only page): only update if it is unambiguous.
            matches.singleOrNull() ?: matches.firstOrNull { it.username.isBlank() }
        }

        if (existing != null) {
            val linked = withLinks(existing, req)
            if (existing.password == login.password && linked == existing) return SavePlan.Unchanged(existing)
            return SavePlan.Update(linked.withPassword(login.password, now).copy(updatedAt = now))
        }

        return SavePlan.Create(
            VaultItem(
                type = ItemType.LOGIN,
                title = titleFor(login),
                username = user,
                password = login.password,
                urls = req.webDomain?.let { listOf("${req.webScheme ?: "https"}://$it") } ?: emptyList(),
                androidApps = listOfNotNull(req.appPackage),
                createdAt = now,
                updatedAt = now,
                passwordUpdatedAt = now,
            ),
        )
    }

    /** Adds the requesting app to an item matched only heuristically, so it matches exactly next time. */
    fun withLinks(item: VaultItem, req: Requester): VaultItem {
        val pkg = req.appPackage ?: return item
        if (pkg.lowercase(Locale.ROOT) in LoginMatcher.linkedApps(item)) return item
        return item.copy(androidApps = item.androidApps + pkg)
    }

    fun titleFor(login: CapturedLogin): String {
        login.requester.webDomain?.let { return it }
        return login.label.ifBlank { login.requester.packageName?.let(PackageLabels::guessAppLabel) ?: "Login" }
    }
}
