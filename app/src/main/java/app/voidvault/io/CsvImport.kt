package app.voidvault.io

import app.voidvault.vault.CardData
import app.voidvault.vault.Domains
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem

/**
 * Result of an import.
 *
 * @property source detected source app, e.g. "Bitwarden", "1Password", "CSV" (generic).
 * @property skipped rows that could not be turned into an item (empty, identities, folders…).
 */
data class ImportResult(val items: List<VaultItem>, val source: String, val skipped: Int)

/**
 * Imports CSV exports from other password managers. The source is auto-detected from the
 * header row: Bitwarden, 1Password, Apple Passwords / iCloud Keychain, Chrome / Edge (Google
 * Password Manager), Firefox, LastPass, Proton Pass, Dashlane, NordPass, Keeper (headerless),
 * Enpass (label/value pairs), KeePassXC, and a generic fallback that maps common column names.
 */
object CsvImport {
    private enum class Format(val source: String) {
        BITWARDEN("Bitwarden"), ONEPASSWORD("1Password"), APPLE("Apple Passwords"),
        CHROME("Chrome / Edge"), FIREFOX("Firefox"), LASTPASS("LastPass"), PROTON("Proton Pass"),
        DASHLANE("Dashlane"), NORDPASS("NordPass"), KEEPER("Keeper"), ENPASS("Enpass"),
        KEEPASSXC("KeePassXC"), GENERIC("CSV"),
    }

    // Column aliases (normalised: lowercase, alphanumerics only), in priority order.
    private val TITLE = listOf("name", "title", "itemname", "accountname", "account", "entry", "entryname")
    private val USERNAME = listOf("loginusername", "username", "login", "loginname", "user", "userid", "email", "emailaddress", "username2")
    private val PASSWORD = listOf("loginpassword", "password", "pass", "passwd")
    private val URL = listOf("loginuri", "url", "uri", "website", "websiteaddress", "loginurl", "web", "hostname", "site")
    private val TOTP = listOf("logintotp", "totp", "otpauth", "otpurl", "otpsecret", "otp", "onetimepassword", "twofactor", "authenticatorkey", "2fa")
    private val NOTES = listOf("notes", "note", "extra", "comments", "comment", "description")
    private val FAVORITE = listOf("favorite", "fav", "favourite", "starred")
    private val FOLDER = listOf("folder", "grouping", "group", "category", "vault", "collections")
    private val TAGS = listOf("tags", "labels")
    private val CARD_HOLDER = listOf("cardholdername", "cardholder", "nameoncard")
    private val CARD_NUMBER = listOf("cardnumber", "ccnumber", "number")
    private val CARD_CVV = listOf("cvc", "cvv", "securitycode", "code", "cardcvv")
    private val CARD_EXPIRY = listOf("expirydate", "expirationdate", "expiration", "expiry", "expires")
    private val CARD_PIN = listOf("pin", "cardpin")
    private val KNOWN: Set<String> = (TITLE + USERNAME + PASSWORD + URL + TOTP + NOTES + FAVORITE + FOLDER + TAGS +
        CARD_HOLDER + listOf("cardnumber", "ccnumber", "type")).toSet()

    fun parse(text: String): ImportResult {
        val rows = Csv.parse(text, Csv.sniffDelimiter(text)).filter { r -> r.any { it.isNotBlank() } }
        if (rows.isEmpty()) return ImportResult(emptyList(), Format.GENERIC.source, 0)

        val header = rows.first().map(::norm)
        val hs = header.toSet()
        if (header.firstOrNull() == "title" && ("field" in hs || "value" in hs)) return parseEnpass(rows.drop(1))
        if (header.count { it in KNOWN } < 2 || (header.first() !in KNOWN && looksLikeEnpass(rows.take(1)))) {
            // No recognisable header: Enpass rows (title, label, value, …) or Keeper rows
            // (folder, title, login, password, url, notes, …). Both are exported headerless.
            return if (looksLikeEnpass(rows)) parseEnpass(rows) else parseKeeper(rows)
        }

        val format = detect(hs)
        var skipped = 0
        val items = rows.drop(1).mapNotNull { cells ->
            toItem(format, Row(header, cells)).also { if (it == null) skipped++ }
        }
        return ImportResult(items, format.source, skipped)
    }

    private fun detect(h: Set<String>): Format = when {
        "loginuri" in h || "loginpassword" in h -> Format.BITWARDEN
        "extra" in h && "grouping" in h -> Format.LASTPASS
        "httprealm" in h || "formactionorigin" in h || "timepasswordchanged" in h -> Format.FIREFOX
        "cardholdername" in h || "additionalurls" in h -> Format.NORDPASS
        "username2" in h || "otpsecret" in h || ("category" in h && "title" in h && "note" in h) -> Format.DASHLANE
        "vault" in h && ("createtime" in h || "email" in h) -> Format.PROTON
        "group" in h && "title" in h && ("lastmodified" in h || "icon" in h || "created" in h) -> Format.KEEPASSXC
        "otpauth" in h && ("archived" in h || "favorite" in h || "tags" in h) -> Format.ONEPASSWORD
        "otpauth" in h -> Format.APPLE
        "websiteaddress" in h -> Format.KEEPER
        h == setOf("name", "url", "username", "password") || h == setOf("name", "url", "username", "password", "note") -> Format.CHROME
        "title" in h && ("website" in h || "url" in h) && "type" in h -> Format.ONEPASSWORD
        else -> Format.GENERIC
    }

    private class Row(private val header: List<String>, private val cells: List<String>) {
        fun col(name: String): String? {
            val idx = header.indexOf(name)
            return if (idx in cells.indices) cells[idx] else null
        }
        /** First non-blank value among [names], trimmed; "" if none. */
        fun get(names: List<String>): String =
            names.firstNotNullOfOrNull { n -> col(n)?.trim()?.takeIf { it.isNotEmpty() } } ?: ""
        fun has(name: String) = name in header
    }

    private fun toItem(format: Format, r: Row): VaultItem? {
        var title = r.get(TITLE)
        var username = r.get(USERNAME)
        val password = r.col("loginpassword") ?: r.col("password") ?: r.get(PASSWORD)
        var notes = r.get(NOTES)
        val urls = when (format) {
            Format.BITWARDEN -> splitUrls(r.get(URL), commas = true)
            Format.NORDPASS -> splitUrls(r.get(URL)) + jsonStringArray(r.get(listOf("additionalurls")))
            else -> splitUrls(r.get(URL))
        }.toMutableList()
        val tags = buildList {
            r.get(FOLDER).let { f -> if (f.isNotEmpty()) add(cleanFolder(f)) }
            r.get(TAGS).split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.forEach(::add)
        }.filter { it.isNotEmpty() }.distinct()
        var type = typeOf(r.get(listOf("type")))
            ?: return null // identity, folder, ssh key…: unsupported
        // Note-only exports (e.g. Dashlane's "title,note" secure notes file) have no login columns.
        if (!r.has("type") && listOf(USERNAME, PASSWORD, URL).all { names -> names.none(r::has) }) type = ItemType.NOTE
        var card: CardData? = null

        if (format == Format.BITWARDEN) {
            val fields = r.get(listOf("fields"))
            if (fields.isNotEmpty()) notes = listOf(notes, fields).filter { it.isNotEmpty() }.joinToString("\n\n")
        }
        if (format == Format.LASTPASS && urls.firstOrNull() == "http://sn") {
            urls.clear()
            type = ItemType.NOTE
            if (notes.startsWith("NoteType:Credit Card")) {
                val kv = keyValues(notes)
                card = CardData(
                    holder = kv["name on card"].orEmpty(),
                    number = kv["number"].orEmpty(),
                    expiry = normalizeExpiry(kv["expiration date"].orEmpty()),
                    cvv = kv["security code"].orEmpty(),
                )
                type = ItemType.CARD
                notes = kv["notes"].orEmpty()
            }
        }
        if (format == Format.FIREFOX && urls.any { it.startsWith("chrome://") }) return null
        if (format == Format.DASHLANE && r.has("ccnumber")) {
            type = ItemType.CARD
            title = r.get(listOf("name", "accountname"))
            card = CardData(
                holder = r.get(listOf("accountname")),
                number = r.get(listOf("ccnumber")),
                expiry = normalizeExpiry("${r.get(listOf("expirationmonth"))}/${r.get(listOf("expirationyear"))}"),
                cvv = r.get(listOf("code")),
            )
        }
        if (format == Format.PROTON && username.isEmpty()) username = r.get(listOf("email"))

        val cardNumber = r.get(CARD_NUMBER).takeIf { r.has("cardnumber") || r.has("ccnumber") || type == ItemType.CARD }.orEmpty()
        if (card == null && cardNumber.isNotEmpty()) {
            type = ItemType.CARD
            card = CardData(
                holder = r.get(CARD_HOLDER),
                number = cardNumber,
                expiry = normalizeExpiry(r.get(CARD_EXPIRY)),
                cvv = r.get(CARD_CVV),
                pin = r.get(CARD_PIN),
            )
        }

        if (title.isEmpty() && urls.isEmpty() && username.isEmpty() && password.isEmpty() &&
            card == null && (type != ItemType.NOTE || notes.isEmpty())
        ) return null
        if (title.isEmpty()) {
            title = urls.firstNotNullOfOrNull { Domains.host(it) } ?: username.ifEmpty {
                when (type) { ItemType.CARD -> "Card"; ItemType.NOTE -> "Note"; ItemType.LOGIN -> "Login" }
            }
        }
        val totp = r.get(TOTP)
        return VaultItem(
            type = type,
            title = title,
            username = if (type == ItemType.LOGIN) username else "",
            password = if (type == ItemType.LOGIN) password else "",
            urls = if (type == ItemType.LOGIN) urls.distinct() else emptyList(),
            totp = if (type == ItemType.LOGIN) totp else "",
            notes = notes,
            card = card,
            tags = tags,
            favorite = parseBool(r.get(FAVORITE)),
        )
    }

    // ---------------------------------------------------------------- headerless formats

    private val ENPASS_LOGIN_LABELS = setOf("username", "password", "email", "e-mail", "url", "website", "login")

    private fun looksLikeEnpass(rows: List<List<String>>): Boolean = rows.take(20).any { row ->
        row.indices.any { i -> i % 2 == 1 && row[i].trim().lowercase() in ENPASS_LOGIN_LABELS + setOf("cardholder", "number", "note") }
    }

    /** Enpass: title, label₁, value₁, label₂, value₂, …, [trailing note when the row length is even]. */
    private fun parseEnpass(rows: List<List<String>>): ImportResult {
        var skipped = 0
        val items = rows.mapNotNull { row ->
            if (row.size < 2) { skipped++; return@mapNotNull null }
            val hasNote = row.size % 2 == 0
            val notes = if (hasNote) row.last().trim() else ""
            val end = if (hasNote) row.size - 1 else row.size
            val pairs = (1 until end - 1 step 2).map { row[it].trim().lowercase() to row[it + 1].trim() }
                .filter { it.second.isNotEmpty() }
            fun v(vararg labels: String) = pairs.firstOrNull { it.first in labels }?.second.orEmpty()
            val labels = pairs.map { it.first }.toSet()
            val title = row[0].trim()
            val item = when {
                "cardholder" in labels && "number" in labels -> VaultItem(
                    type = ItemType.CARD, title = title.ifEmpty { "Card" }, notes = notes,
                    card = CardData(v("cardholder"), v("number"), normalizeExpiry(v("expiry date")), v("cvc", "cvv", "security code"), v("pin")),
                )
                labels.none { it in ENPASS_LOGIN_LABELS } -> {
                    val extra = pairs.joinToString("\n") { "${it.first}: ${it.second}" }
                    VaultItem(type = ItemType.NOTE, title = title.ifEmpty { "Note" }, notes = listOf(notes, extra).filter { it.isNotEmpty() }.joinToString("\n\n"))
                }
                else -> {
                    val urls = pairs.filter { it.first == "url" || it.first == "website" }.flatMap { splitUrls(it.second) }
                    VaultItem(
                        title = title.ifEmpty { urls.firstNotNullOfOrNull { Domains.host(it) } ?: "Login" },
                        username = v("username", "email", "e-mail", "login"),
                        password = v("password"),
                        urls = urls.distinct(),
                        totp = v("totp", "one-time code", "authenticator key"),
                        notes = notes,
                    )
                }
            }
            if (item.title.isBlank() && item.notes.isBlank()) { skipped++; null } else item
        }
        return ImportResult(items, Format.ENPASS.source, skipped)
    }

    /** Keeper: folder, title, login, password, website, notes, shared folder, custom fields… */
    private fun parseKeeper(rows: List<List<String>>): ImportResult {
        var skipped = 0
        val items = rows.mapNotNull { row ->
            if (row.size < 6) { skipped++; return@mapNotNull null }
            val urls = splitUrls(row[4])
            val title = row[1].trim()
            val username = row[2].trim()
            val password = row[3]
            if (title.isEmpty() && urls.isEmpty() && username.isEmpty() && password.isEmpty()) {
                skipped++; return@mapNotNull null
            }
            val custom = row.drop(7).chunked(2).filter { it.size == 2 && it[1].isNotBlank() }
            val totp = custom.firstOrNull { it[0] == "TFC:Keeper" }?.get(1).orEmpty()
            val extra = custom.filter { it[0] != "TFC:Keeper" }.joinToString("\n") { "${it[0]}: ${it[1]}" }
            VaultItem(
                title = title.ifEmpty { urls.firstNotNullOfOrNull { Domains.host(it) } ?: username },
                username = username, password = password, urls = urls, totp = totp,
                notes = listOf(row[5].trim(), extra).filter { it.isNotEmpty() }.joinToString("\n\n"),
                tags = listOfNotNull(row[0].trim().takeIf { it.isNotEmpty() }),
            )
        }
        return ImportResult(items, Format.KEEPER.source, skipped)
    }

    // ---------------------------------------------------------------- helpers

    internal fun norm(h: String): String = h.trim().lowercase().filter { it.isLetterOrDigit() }

    /** Maps a "type" column value to an item type; null for unsupported types (identity…). */
    private fun typeOf(value: String): ItemType? {
        val v = norm(value)
        return when {
            v.isEmpty() || v in setOf("login", "password", "1", "web", "website", "logins") -> ItemType.LOGIN
            "note" in v -> ItemType.NOTE
            "card" in v || v == "payment" -> ItemType.CARD
            v in setOf("identity", "folder", "sshkey", "alias", "address", "bankaccount", "passport", "id") -> null
            else -> ItemType.LOGIN
        }
    }

    private fun splitUrls(value: String, commas: Boolean = false): List<String> =
        value.split(*if (commas) arrayOf("\n", ",") else arrayOf("\n"))
            .map { it.trim() }.filter { it.isNotEmpty() }

    /** Parses a JSON array of strings like `["a","b"]` (NordPass additional_urls). */
    private fun jsonStringArray(value: String): List<String> {
        if (!value.startsWith("[")) return splitUrls(value)
        return runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(value).let { el ->
                (el as kotlinx.serialization.json.JsonArray).mapNotNull {
                    (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim()?.takeIf { s -> s.isNotEmpty() }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun cleanFolder(f: String): String =
        f.trim().removePrefix("Root/").removePrefix("Root\\").let { if (it == "Root") "" else it }

    private fun parseBool(v: String): Boolean = v.trim().lowercase() in setOf("1", "true", "yes", "y", "x", "*", "on")

    /** "Key:Value" lines (LastPass notes); a "Notes:" key swallows the remaining lines. */
    private fun keyValues(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val lines = text.lines()
        for ((i, line) in lines.withIndex()) {
            val key = line.substringBefore(':', "").trim().lowercase()
            if (key.isEmpty()) continue
            if (key == "notes") {
                out[key] = (listOf(line.substringAfter(':')) + lines.drop(i + 1)).joinToString("\n").trim()
                break
            }
            out[key] = line.substringAfter(':').trim()
        }
        return out
    }

    /** Normalises card expiry to MM/YY ("1/2027", "2027-01", "January,2027", "01/27"). */
    internal fun normalizeExpiry(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty() || s == "/") return ""
        val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        val parts = s.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
        if (parts.size < 2) return s
        var (a, b) = parts[0] to parts[1]
        if (a.length == 4 && a.all { it.isDigit() }) { val t = a; a = b; b = t } // YYYY-MM
        val month = a.toIntOrNull() ?: (months.indexOf(a.take(3).lowercase()) + 1).takeIf { it > 0 } ?: return s
        val year = b.toIntOrNull() ?: return s
        if (month !in 1..12) return s
        return "%02d/%02d".format(month, year % 100)
    }
}
