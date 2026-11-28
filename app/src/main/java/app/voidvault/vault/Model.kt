package app.voidvault.vault

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ItemType { LOGIN, CARD, NOTE }

@Serializable
data class HistoryEntry(val password: String, val retiredAt: Long)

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
) {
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
)

object Domains {
    private val multiPartTlds = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "com.au", "net.au", "org.au", "co.nz", "co.jp",
        "com.br", "com.mx", "co.in", "co.za", "com.sg", "com.hk", "com.tr", "com.cn",
    )

    fun host(url: String): String? {
        val s = url.trim().lowercase()
        if (s.isEmpty()) return null
        val withScheme = if ("://" in s) s else "https://$s"
        return runCatching { java.net.URI(withScheme).host?.removePrefix("www.") }.getOrNull()
    }

    /** Registrable domain ("accounts.google.com" → "google.com"). */
    fun registrable(host: String): String {
        val parts = host.lowercase().trim('.').split('.')
        if (parts.size <= 2) return parts.joinToString(".")
        val lastTwo = parts.takeLast(2).joinToString(".")
        return if (lastTwo in multiPartTlds) parts.takeLast(3).joinToString(".") else lastTwo
    }

    fun matches(itemUrl: String, webDomain: String): Boolean {
        val h = host(itemUrl) ?: return false
        return registrable(h) == registrable(webDomain.removePrefix("www."))
    }
}
