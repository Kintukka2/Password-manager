package app.voidvault.io

import app.voidvault.vault.CardData
import app.voidvault.vault.Domains
import app.voidvault.vault.HistoryEntry
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.time.Instant

/**
 * Imports an **unencrypted** Bitwarden JSON export: logins (URIs, TOTP), secure notes and cards,
 * with notes, favorites, folders and collections (→ tags), custom fields (appended to notes),
 * password history and timestamps. Identities and SSH keys are counted as skipped.
 *
 * @throws IllegalArgumentException if the text is not a Bitwarden export or is encrypted.
 */
object BitwardenJsonImport {
    private const val TYPE_LOGIN = 1
    private const val TYPE_NOTE = 2
    private const val TYPE_CARD = 3

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String): ImportResult {
        val root = runCatching { json.parseToJsonElement(text.removePrefix("﻿")) }.getOrNull() as? JsonObject
            ?: throw IllegalArgumentException("Not a valid JSON file")
        if (root.bool("encrypted") == true) {
            throw IllegalArgumentException("Encrypted Bitwarden exports are not supported. Export as unencrypted .json instead.")
        }
        val items = root["items"] as? JsonArray ?: throw IllegalArgumentException("Not a Bitwarden export (no items)")
        val folders = names(root["folders"])
        val collections = names(root["collections"])

        var skipped = 0
        val out = items.mapNotNull { el ->
            val obj = el as? JsonObject
            val item = obj?.let { toItem(it, folders, collections) }
            if (item == null) skipped++
            item
        }
        return ImportResult(out, "Bitwarden", skipped)
    }

    private fun toItem(o: JsonObject, folders: Map<String, String>, collections: Map<String, String>): VaultItem? {
        val type = (o["type"] as? JsonPrimitive)?.intOrNull ?: return null
        if (type != TYPE_LOGIN && type != TYPE_NOTE && type != TYPE_CARD) return null

        val tags = buildList {
            o.str("folderId")?.let { folders[it] }?.let(::add)
            (o["collectionIds"] as? JsonArray)?.forEach { id -> (id as? JsonPrimitive)?.content?.let { collections[it] }?.let(::add) }
        }.filter { it.isNotBlank() }.distinct()

        val fields = (o["fields"] as? JsonArray).orEmpty().mapNotNull { f ->
            val fo = f as? JsonObject ?: return@mapNotNull null
            if ((fo["type"] as? JsonPrimitive)?.intOrNull == 3) return@mapNotNull null // linked field
            val name = fo.str("name").orEmpty()
            val value = fo.str("value").orEmpty()
            if (name.isEmpty() && value.isEmpty()) null else "$name: $value"
        }
        val notes = listOfNotNull(o.str("notes")?.takeIf { it.isNotEmpty() }, fields.takeIf { it.isNotEmpty() }?.joinToString("\n"))
            .joinToString("\n\n")

        val now = System.currentTimeMillis()
        val created = o.time("creationDate") ?: now
        val updated = o.time("revisionDate") ?: created
        val history = (o["passwordHistory"] as? JsonArray).orEmpty().mapNotNull { h ->
            val ho = h as? JsonObject ?: return@mapNotNull null
            val pw = ho.str("password")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            HistoryEntry(pw, ho.time("lastUsedDate") ?: updated)
        }.take(20)

        var title = o.str("name").orEmpty().trim()
        val base = VaultItem(
            title = title, notes = notes, tags = tags, favorite = o.bool("favorite") == true,
            createdAt = created, updatedAt = updated, passwordUpdatedAt = updated, history = history,
        )
        return when (type) {
            TYPE_LOGIN -> {
                val login = o["login"] as? JsonObject
                val urls = (login?.get("uris") as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonObject)?.str("uri")?.trim()?.takeIf { u -> u.isNotEmpty() } }.distinct()
                val username = login?.str("username").orEmpty()
                val password = login?.str("password").orEmpty()
                if (title.isEmpty()) title = urls.firstNotNullOfOrNull { Domains.host(it) } ?: username
                if (title.isEmpty() && password.isEmpty()) return null
                base.copy(
                    type = ItemType.LOGIN, title = title, username = username, password = password, urls = urls,
                    totp = login?.str("totp").orEmpty(),
                    passwordUpdatedAt = login?.time("passwordRevisionDate") ?: updated,
                )
            }
            TYPE_NOTE -> base.copy(type = ItemType.NOTE, title = title.ifEmpty { "Note" })
            else -> {
                val c = o["card"] as? JsonObject
                val month = c?.str("expMonth").orEmpty()
                val year = c?.str("expYear").orEmpty()
                base.copy(
                    type = ItemType.CARD,
                    title = title.ifEmpty { c?.str("brand") ?: "Card" },
                    card = CardData(
                        holder = c?.str("cardholderName").orEmpty(),
                        number = c?.str("number").orEmpty(),
                        expiry = if (month.isNotEmpty() && year.isNotEmpty()) CsvImport.normalizeExpiry("$month/$year") else "",
                        cvv = c?.str("code").orEmpty(),
                    ),
                )
            }
        }
    }

    private fun names(el: JsonElement?): Map<String, String> = (el as? JsonArray).orEmpty().mapNotNull {
        val o = it as? JsonObject ?: return@mapNotNull null
        val id = o.str("id") ?: return@mapNotNull null
        id to o.str("name").orEmpty()
    }.toMap()

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()

    private fun JsonObject.str(key: String): String? {
        val v = this[key]
        return if (v == null || v is JsonNull) null else (v as? JsonPrimitive)?.content
    }

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.time(key: String): Long? = str(key)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
}
