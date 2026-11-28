package app.voidvault.autofill

import android.os.SystemClock
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Captured logins waiting for the vault to be unlocked. Lives only in this process's memory (the
 * service and the unlock activity share the process), so the plaintext password never touches disk
 * or an intent extra; the intent carries only a random token. Entries expire after a few minutes.
 */
object PendingSaves {
    private const val TTL_MS = 5 * 60 * 1000L
    private val random = SecureRandom()
    private val entries = ConcurrentHashMap<String, Pair<Long, CapturedLogin>>()

    fun put(login: CapturedLogin): String {
        prune()
        val bytes = ByteArray(16).also(random::nextBytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        entries[token] = SystemClock.elapsedRealtime() to login
        return token
    }

    /** Returns the login without removing it (the user may cancel and retry the unlock). */
    fun peek(token: String?): CapturedLogin? {
        prune()
        return token?.let { entries[it]?.second }
    }

    fun remove(token: String?) { token?.let { entries.remove(it) } }

    private fun prune() {
        val now = SystemClock.elapsedRealtime()
        entries.entries.removeIf { now - it.value.first > TTL_MS }
    }
}
