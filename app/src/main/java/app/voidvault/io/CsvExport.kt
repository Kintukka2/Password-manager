package app.voidvault.io

import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem

/**
 * Exports items as **unencrypted** CSV using Bitwarden's column layout, which most password
 * managers can import. The output contains every secret in plaintext; callers must warn the user.
 *
 * Bitwarden CSV has no card type, so cards are written as secure notes whose notes start with
 * "Cardholder:", "Number:", "Expiry:", "CVV:" and "PIN:" lines. Only the first tag becomes the
 * folder. Values are written verbatim (no spreadsheet-formula escaping) so passwords that start
 * with `=`, `+`, `-` or `@` round-trip unchanged; do not open the file in a spreadsheet.
 */
object CsvExport {
    val HEADER = listOf(
        "folder", "favorite", "type", "name", "notes", "fields", "reprompt",
        "login_uri", "login_username", "login_password", "login_totp",
    )

    fun export(items: List<VaultItem>): String {
        val sb = StringBuilder()
        sb.append(Csv.row(HEADER)).append('\n')
        for (item in items) {
            val isLogin = item.type == ItemType.LOGIN
            val notes = when (item.type) {
                ItemType.CARD -> {
                    val c = item.card
                    val lines = listOfNotNull(
                        c?.holder?.takeIf { it.isNotEmpty() }?.let { "Cardholder: $it" },
                        c?.number?.takeIf { it.isNotEmpty() }?.let { "Number: $it" },
                        c?.expiry?.takeIf { it.isNotEmpty() }?.let { "Expiry: $it" },
                        c?.cvv?.takeIf { it.isNotEmpty() }?.let { "CVV: $it" },
                        c?.pin?.takeIf { it.isNotEmpty() }?.let { "PIN: $it" },
                    )
                    (lines + listOfNotNull(item.notes.takeIf { it.isNotEmpty() })).joinToString("\n")
                }
                else -> item.notes
            }
            val row = listOf(
                item.tags.firstOrNull().orEmpty(),
                if (item.favorite) "1" else "",
                if (isLogin) "login" else "note",
                item.title,
                notes,
                "",
                "0",
                if (isLogin) item.urls.joinToString(",") else "",
                if (isLogin) item.username else "",
                if (isLogin) item.password else "",
                if (isLogin) item.totp else "",
            )
            sb.append(Csv.row(row)).append('\n')
        }
        return sb.toString()
    }
}
