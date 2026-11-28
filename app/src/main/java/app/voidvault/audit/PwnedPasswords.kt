package app.voidvault.audit

import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/**
 * Have I Been Pwned "Pwned Passwords" lookups using the k-anonymity range API.
 *
 * Only the first 5 hex characters of the password's SHA-1 ever leave the device; the service
 * returns every suffix with that prefix and the match is done locally. Responses are padded
 * (`Add-Padding: true`) so the response size does not leak the prefix's popularity; padding
 * entries carry a count of 0 and are ignored.
 */
object PwnedPasswords {
    private const val ENDPOINT = "https://api.pwnedpasswords.com/range/"

    /** Fetches the raw range response for a 5-char prefix. Replaceable in tests. */
    internal var fetchRange: suspend (prefix: String) -> String = ::httpGet

    /** Number of times [password] appears in known breaches (0 = not found). Throws [IOException]. */
    suspend fun count(password: String): Int {
        if (password.isEmpty()) return 0
        val hash = sha1Hex(password)
        return parseRange(fetchRange(hash.take(5)))[hash.drop(5)] ?: 0
    }

    /**
     * Checks every login with a non-empty password. Identical passwords are hashed and queried
     * once, and each 5-char prefix is fetched only once. Returns itemId → breach count for every
     * scanned login (0 when not found). [onProgress] reports unique passwords done / total.
     * Throws [IOException] if any request fails.
     */
    suspend fun scan(
        items: List<VaultItem>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Map<String, Int> {
        val logins = items.filter { it.type == ItemType.LOGIN && it.password.isNotEmpty() }
        val hashes = logins.map { it.password }.distinct().associateWith { sha1Hex(it) }
        val rangeCache = HashMap<String, Map<String, Int>>()
        val counts = HashMap<String, Int>()
        val total = hashes.size
        onProgress(0, total)
        var done = 0
        for ((password, hash) in hashes) {
            val prefix = hash.take(5)
            val range = rangeCache[prefix] ?: parseRange(fetchRange(prefix)).also { rangeCache[prefix] = it }
            counts[password] = range[hash.drop(5)] ?: 0
            onProgress(++done, total)
        }
        return logins.associate { it.id to (counts[it.password] ?: 0) }
    }

    /** Parses "SUFFIX:COUNT" lines into suffix → count, dropping zero-count padding lines. */
    internal fun parseRange(body: String): Map<String, Int> {
        val out = HashMap<String, Int>()
        for (line in body.lineSequence()) {
            val sep = line.indexOf(':')
            if (sep <= 0) continue
            val count = line.substring(sep + 1).trim().toIntOrNull() ?: continue
            if (count > 0) out[line.substring(0, sep).trim().uppercase()] = count
        }
        return out
    }

    /** Uppercase hex SHA-1 of the UTF-8 password. */
    internal fun sha1Hex(password: String): String {
        val bytes = password.toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
        bytes.fill(0)
        return digest.joinToString("") { "%02X".format(it) }
    }

    private suspend fun httpGet(prefix: String): String = withContext(Dispatchers.IO) {
        require(prefix.length == 5 && prefix.all { it in '0'..'9' || it in 'A'..'F' })
        val conn = URL(ENDPOINT + prefix).openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.useCaches = false
            conn.setRequestProperty("Add-Padding", "true")
            conn.setRequestProperty("User-Agent", "Void-Password-Manager")
            val code = conn.responseCode
            if (code != HttpsURLConnection.HTTP_OK) throw IOException("Pwned Passwords returned HTTP $code")
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
