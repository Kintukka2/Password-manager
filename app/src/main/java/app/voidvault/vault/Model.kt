package app.voidvault.vault

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ItemType { LOGIN, CARD, NOTE }

@Serializable
data class HistoryEntry(val password: String, val retiredAt: Long)

/**
 * Result of the last breach check for an item. Stored inside the encrypted vault. [pwHash] is a
 * truncated SHA-256 of the password that was checked, so the result silently expires the moment the
 * password changes, whichever code path changed it.
 */
@Serializable
data class BreachResult(val count: Int, val checkedAt: Long, val pwHash: String)

fun passwordFingerprint(password: String): String {
    val d = java.security.MessageDigest.getInstance("SHA-256").digest(password.toByteArray(Charsets.UTF_8))
    return d.take(8).joinToString("") { "%02x".format(it) }
}

@Serializable
data class CardData(
    val holder: String = "",
    val number: String = "",
    val expiry: String = "",   // MM/YY
    val cvv: String = "",
    val pin: String = "",
)

@Serializable
data class VaultItem(
    val id: String = UUID.randomUUID().toString(),
    val type: ItemType = ItemType.LOGIN,
    val title: String = "",
    val username: String = "",
    val password: String = "",
    val urls: List<String> = emptyList(),
    /** Raw otpauth:// URI or a bare base32 secret. */
    val totp: String = "",
    val notes: String = "",
    val card: CardData? = null,
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    /** Android package names this login is linked to, for autofill in native apps. */
    val androidApps: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val passwordUpdatedAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long = 0,
    val history: List<HistoryEntry> = emptyList(),
    val breach: BreachResult? = null,
) {
    /** Breach count from the last scan, or null if never scanned or the password changed since. */
    val breachCount: Int?
        get() = breach?.takeIf { password.isNotEmpty() && it.pwHash == passwordFingerprint(password) }?.count

    val subtitle: String
        get() = when (type) {
            ItemType.LOGIN -> username.ifBlank { primaryHost ?: "" }
            ItemType.CARD -> card?.number?.takeLast(4)?.let { "•••• $it" } ?: ""
            ItemType.NOTE -> notes.lineSequence().firstOrNull()?.take(48) ?: ""
        }

    val primaryHost: String? get() = urls.firstOrNull()?.let { Domains.host(it) }

    /** Returns a copy with an updated password, pushing the old one into history. */
    fun withPassword(newPassword: String, now: Long = System.currentTimeMillis()): VaultItem {
        if (newPassword == password) return this
        val hist = if (password.isNotEmpty()) (listOf(HistoryEntry(password, now)) + history).take(20) else history
        return copy(password = newPassword, history = hist, passwordUpdatedAt = now, updatedAt = now)
    }
}

@Serializable
data class Vault(
    val items: List<VaultItem> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Monotonic counter; detects rollback to an older copy of the vault file. */
    val revision: Long = 0,
    /** When the last breach scan completed (0 = never). */
    val lastBreachScanAt: Long = 0,
)

/**
 * Domain logic for autofill matching, backed by the full Public Suffix List (ICANN + private
 * sections, bundled as a Java resource). IP literals and single-label hosts only match exactly,
 * and hosts that are themselves public suffixes (e.g. "github.io") never share a registrable domain.
 */
object Domains {
    private class Rules(val exact: Set<String>, val wildcard: Set<String>, val exception: Set<String>)

    private val rules: Rules by lazy {
        val exact = HashSet<String>(16_000); val wild = HashSet<String>(256); val exc = HashSet<String>(64)
        val stream = Domains::class.java.getResourceAsStream("/public_suffix_list.dat")
        stream?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
            lines.forEach { raw ->
                val l = raw.trim()
                if (l.isEmpty() || l.startsWith("//")) return@forEach
                val rule = toAscii(l.substringBefore(' '))
                when {
                    rule.startsWith("!") -> exc += rule.substring(1)
                    rule.startsWith("*.") -> wild += rule.substring(2)
                    else -> exact += rule
                }
            }
        }
        Rules(exact, wild, exc)
    }

    private val ipv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    private fun toAscii(s: String): String =
        runCatching { java.net.IDN.toASCII(s, java.net.IDN.ALLOW_UNASSIGNED) }.getOrDefault(s).lowercase()

    fun host(url: String): String? {
        val s = url.trim()
        if (s.isEmpty()) return null
        val withScheme = if ("://" in s) s else "https://$s"
        val h = runCatching { java.net.URI(withScheme).host }.getOrNull()
            ?: runCatching { java.net.URL(withScheme).host }.getOrNull()
            ?: return null
        return toAscii(h.trim('.', '[', ']')).removePrefix("www.").ifEmpty { null }
    }

    fun isIpOrSingleLabel(host: String): Boolean = ipv4.matches(host) || ':' in host || '.' !in host

    /** The public suffix of [host] per PSL rules (default rule "*"). */
    fun publicSuffix(host: String): String {
        val labels = host.lowercase().trim('.').split('.')
        val r = rules
        var best: Int = labels.size - 1 // default rule "*": last label
        for (i in labels.indices) {
            val suffix = labels.subList(i, labels.size).joinToString(".")
            if (suffix in r.exception) { best = i + 1; return labels.subList(best, labels.size).joinToString(".") }
            val parent = if (i + 1 < labels.size) labels.subList(i + 1, labels.size).joinToString(".") else null
            val matches = suffix in r.exact || (parent != null && parent in r.wildcard)
            if (matches) { best = i; break } // first hit from the left is the longest rule
        }
        return labels.subList(best, labels.size).joinToString(".")
    }

    /** Registrable domain ("accounts.google.com" → "google.com"); the host itself when none exists. */
    fun registrable(host: String): String {
        val h = host.lowercase().trim('.').removePrefix("www.")
        if (isIpOrSingleLabel(h)) return h
        val ps = publicSuffix(h)
        if (ps == h) return h
        val rest = h.removeSuffix(".$ps").split('.')
        return rest.last() + "." + ps
    }

    /** True when [itemUrl]'s host and [webDomain] belong to the same registrable domain. */
    fun matches(itemUrl: String, webDomain: String): Boolean {
        val a = host(itemUrl) ?: return false
        val b = host(webDomain) ?: return false
        if (isIpOrSingleLabel(a) || isIpOrSingleLabel(b)) return a == b
        val ra = registrable(a); val rb = registrable(b)
        // A host that *is* a public suffix (github.io) has no registrable domain: exact only.
        if (ra == publicSuffix(a) || rb == publicSuffix(b)) return a == b
        return ra == rb
    }
}
