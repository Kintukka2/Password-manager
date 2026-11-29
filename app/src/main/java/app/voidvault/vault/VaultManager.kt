package app.voidvault.vault

import android.content.Context
import android.os.SystemClock
import app.voidvault.crypto.BiometricKey
import app.voidvault.crypto.Crypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.crypto.Cipher

sealed interface VaultState {
    data object Empty : VaultState              // no vault created yet
    data object Locked : VaultState
    data class Unlocked(val vault: Vault) : VaultState
}

/** Thrown by mutations when the vault was locked before or during the operation. */
class VaultLockedException : IllegalStateException("Vault locked")

/** Wrong PIN; [attemptsLeft] more tries before PIN unlock is erased. */
class WrongPinException(val attemptsLeft: Int) : Exception("Wrong PIN")

/** PIN unlock is unavailable (never set, erased after too many misses, or hardware key gone). */
class PinLockedOutException : Exception("PIN unlock disabled")

/**
 * Owns the vault file, the in-memory vault key and the lock state. Process-wide singleton so the
 * app UI and the autofill service share one session.
 *
 * Concurrency model:
 *  - [stateLock] guards the live session (key + envelope) and [epoch]. It is only ever held for
 *    O(1) work, so [lock] can be called from the main thread at any moment without blocking.
 *  - Every operation snapshots a *private copy* of the key under [stateLock], works on the copy,
 *    and wipes it afterwards. [lock] wipes only the session's own copy, so it can never zero a key
 *    another thread is using.
 *  - [epoch] increments on every lock. A finished operation commits its result to the session only
 *    if the epoch is unchanged; otherwise the vault stays locked.
 *  - [io] serialises everything that reads-modifies-writes the file.
 */
class VaultManager(private val context: Context, val settings: Settings) {
    private val file = File(context.filesDir, "vault.void")
    private val backup = File(context.filesDir, "vault.void.bak")
    private val io = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private class Live(val dek: ByteArray, val env: VaultEnvelope)
    private val stateLock = Any()
    private var live: Live? = null          // guarded by stateLock
    private var epoch = 0L                  // guarded by stateLock

    private var lockJob: Job? = null
    @Volatile private var backgroundAt = 0L // elapsedRealtime when the app left the foreground; 0 = foreground

    /** Called after every lock (e.g. to wipe a pending clipboard secret). */
    var onLocked: (() -> Unit)? = null

    /** Set while the app deliberately leaves the foreground (file picker, QR scanner). */
    @Volatile var holdAutoLock: Boolean = false

    val biometricKey by lazy { BiometricKey(context.packageManager) }

    /** Outer hardware layer for PIN unlock. Replaceable for JVM tests (no Keystore there). */
    @Volatile var pinWrapperFactory: () -> app.voidvault.crypto.HardwareWrapper = { app.voidvault.crypto.KeystoreWrapper(context.packageManager) }
    private val pinWrapper by lazy { pinWrapperFactory() }

    private val _state = MutableStateFlow<VaultState>(if (file.exists() || backup.exists()) VaultState.Locked else VaultState.Empty)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    val vault: Vault? get() = (_state.value as? VaultState.Unlocked)?.vault
    val isUnlocked: Boolean get() = _state.value is VaultState.Unlocked

    /** True if the file on disk is older than the newest revision this device has written. */
    @Volatile var rollbackDetected: Boolean = false
        private set

    /** True if the primary file was unreadable and the last-known-good copy was opened instead. */
    @Volatile var restoredFromBackup: Boolean = false
        private set

    private data class Snapshot(val dek: ByteArray, val env: VaultEnvelope, val vault: Vault, val epoch: Long)

    private fun snapshot(): Snapshot = synchronized(stateLock) {
        val l = live ?: throw VaultLockedException()
        val v = (_state.value as? VaultState.Unlocked)?.vault ?: throw VaultLockedException()
        Snapshot(l.dek.copyOf(), l.env, v, epoch)
    }

    /** Commits a new session if no lock happened since [startEpoch]. Takes ownership of [dek]. */
    private fun commit(startEpoch: Long, dek: ByteArray, env: VaultEnvelope, vault: Vault): Boolean = synchronized(stateLock) {
        if (epoch != startEpoch) { Crypto.wipe(dek); return false }
        live?.dek?.let { if (it !== dek) Crypto.wipe(it) }
        live = Live(dek, env)
        _state.value = VaultState.Unlocked(vault)
        true
    }

    private fun currentEpoch(): Long = synchronized(stateLock) { epoch }

    // ---------------------------------------------------------------- lifecycle

    suspend fun create(password: CharArray) = withContext(Dispatchers.Default) {
        io.withLock {
            val e = currentEpoch()
            val (env, key) = VaultCodec.create(password, Vault())
            writeAtomic(env, key, keepBackup = false)
            settings.lastRevision = 0
            commit(e, key, env, Vault())
        }
    }

    /** @throws WrongPasswordException */
    suspend fun unlock(password: CharArray) = withContext(Dispatchers.Default) {
        io.withLock {
            val e = currentEpoch()
            openWith(e) { env -> VaultCodec.unwrapKey(env, password) }
        }
    }

    /** Cipher for BiometricPrompt, or null if biometric unlock is unavailable/invalidated. */
    fun biometricUnlockCipher(): Cipher? {
        if (!settings.current.biometricEnabled) return null
        val blob = settings.bioBlob ?: return null
        val c = try {
            biometricKey.decryptCipher(blob.first)
        } catch (e: java.security.GeneralSecurityException) {
            null
        } catch (e: java.security.ProviderException) {
            null
        }
        if (c == null) disableBiometric()
        return c
    }

    suspend fun unlockWithBiometric(authenticated: Cipher) = withContext(Dispatchers.Default) {
        io.withLock {
            val e = currentEpoch()
            val blob = settings.bioBlob ?: error("No biometric key")
            val key = authenticated.doFinal(blob.second)
            try {
                openWith(e) { key.copyOf() }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    /**
     * Opens the primary vault file, falling back to the last-known-good copy if the primary is
     * unreadable or fails authentication. [keyFor] derives the vault key for an envelope.
     */
    private fun openWith(startEpoch: Long, keyFor: (VaultEnvelope) -> ByteArray) {
        val candidates = listOf(file, backup).filter { it.exists() }
        if (candidates.isEmpty()) throw CorruptVaultException("Vault missing")
        var firstError: Exception? = null
        for ((i, f) in candidates.withIndex()) {
            val env = try { VaultCodec.decode(f.readText()) } catch (e: Exception) { firstError = firstError ?: e; continue }
            val key = try { keyFor(env) } catch (e: WrongPasswordException) {
                // Wrong password on the primary is the user's answer; don't silently try older copies.
                if (i == 0) throw e else { firstError = firstError ?: e; continue }
            }
            val v = try { VaultCodec.decryptPayload(env, key) } catch (e: Exception) {
                Crypto.wipe(key); firstError = firstError ?: e; continue
            }
            rollbackDetected = v.revision < settings.lastRevision
            restoredFromBackup = i > 0
            if (commit(startEpoch, key, env, v)) settings.update { it.copy(failedAttempts = 0) }
            return
        }
        throw firstError ?: CorruptVaultException("Vault unreadable")
    }

    fun biometricEnrollCipher(): Cipher = biometricKey.encryptCipher()

    /** @throws VaultLockedException if the vault locked while the prompt was showing. */
    fun enableBiometric(authenticated: Cipher) {
        val s = snapshot()
        try {
            val ct = authenticated.doFinal(s.dek)
            settings.bioBlob = authenticated.iv to ct
            settings.update { it.copy(biometricEnabled = true) }
        } finally {
            Crypto.wipe(s.dek)
        }
    }

    fun disableBiometric() {
        settings.bioBlob = null
        runCatching { biometricKey.delete() }
        settings.update { it.copy(biometricEnabled = false) }
    }

    // ---------------------------------------------------------------- PIN unlock

    val pinEnabled: Boolean get() = settings.current.pinLength > 0 && settings.pinBlob != null

    /** Wraps the current vault key under [pin] (Argon2id) and then the hardware key. */
    suspend fun enablePin(pin: CharArray) = withContext(Dispatchers.Default) {
        require(pin.size in PIN_MIN..PIN_MAX && pin.all { it in '0'..'9' }) { "PIN must be $PIN_MIN–$PIN_MAX digits" }
        val s = snapshot()
        try {
            val salt = Crypto.randomBytes(16)
            val k = Crypto.deriveKey(pin, app.voidvault.crypto.KdfParams(PIN_KDF_M, PIN_KDF_T, 1, salt))
            try {
                val inner = Crypto.seal(k, s.dek, pinAad(pin.size))
                val packed = inner.iv + inner.ciphertext
                val outer = try { pinWrapper.wrap(packed) } finally { Crypto.wipe(packed) }
                settings.pinBlob = PinBlob(
                    salt = VaultCodec.b64(salt), m = PIN_KDF_M, t = PIN_KDF_T, length = pin.size,
                    outerIv = VaultCodec.b64(outer.iv), outerCt = VaultCodec.b64(outer.ciphertext),
                )
                settings.pinFailures = 0
                settings.update { it.copy(pinLength = pin.size) }
            } finally {
                Crypto.wipe(k)
            }
        } finally {
            Crypto.wipe(s.dek)
        }
    }

    fun disablePin() {
        settings.pinBlob = null
        settings.pinFailures = 0
        runCatching { pinWrapper.delete() }
        settings.update { it.copy(pinLength = 0) }
    }

    /**
     * @throws WrongPinException with the attempts left, or [PinLockedOutException] once PIN
     * unlock has been erased (after [PIN_MAX_ATTEMPTS] misses, or if the hardware key is gone).
     */
    suspend fun unlockWithPin(pin: CharArray) = withContext(Dispatchers.Default) {
        io.withLock {
            val e = currentEpoch()
            val blob = settings.pinBlob ?: throw PinLockedOutException()
            if (settings.pinFailures >= PIN_MAX_ATTEMPTS) { disablePin(); throw PinLockedOutException() }
            // Count the attempt before checking it: killing the app mid-check never grants a free try.
            settings.pinFailures = settings.pinFailures + 1

            val packed = try {
                pinWrapper.unwrap(app.voidvault.crypto.Sealed(VaultCodec.unb64(blob.outerIv), VaultCodec.unb64(blob.outerCt)))
            } catch (ex: Exception) {
                disablePin(); throw PinLockedOutException()
            }
            val dek = try {
                if (pin.size != blob.length) throw app.voidvault.crypto.DecryptionException("length")
                val k = Crypto.deriveKey(pin, app.voidvault.crypto.KdfParams(blob.m, blob.t, 1, VaultCodec.unb64(blob.salt)))
                try {
                    Crypto.open(k, app.voidvault.crypto.Sealed(packed.copyOfRange(0, Crypto.IV_BYTES), packed.copyOfRange(Crypto.IV_BYTES, packed.size)), pinAad(blob.length))
                } finally {
                    Crypto.wipe(k)
                }
            } catch (ex: app.voidvault.crypto.DecryptionException) {
                val left = PIN_MAX_ATTEMPTS - settings.pinFailures
                if (left <= 0) { disablePin(); throw PinLockedOutException() }
                throw WrongPinException(left)
            } finally {
                Crypto.wipe(packed)
            }
            settings.pinFailures = 0
            try {
                openWith(e) { dek.copyOf() }
            } finally {
                Crypto.wipe(dek)
            }
        }
    }

    private fun pinAad(length: Int) = "void-pin|v1|len=$length".toByteArray(Charsets.UTF_8)

    fun recordFailedAttempt() = settings.update { it.copy(failedAttempts = it.failedAttempts + 1) }

    /** Wipes the key from memory. Safe to call from any thread, at any time. */
    fun lock() {
        val wasUnlocked: Boolean
        synchronized(stateLock) {
            epoch++
            live?.dek?.let { Crypto.wipe(it) }
            live = null
            wasUnlocked = _state.value is VaultState.Unlocked
            if (wasUnlocked) _state.value = VaultState.Locked
        }
        lockJob?.cancel()
        if (wasUnlocked) onLocked?.invoke()
    }

    fun onAppBackgrounded() {
        if (!isUnlocked) return
        backgroundAt = SystemClock.elapsedRealtime()
        val secs = timeoutSeconds() ?: return
        lockJob?.cancel()
        lockJob = scope.launch {
            delay(secs * 1000L)
            lock()
        }
    }

    fun onAppForegrounded() {
        enforceTimeout()
        lockJob?.cancel()
        backgroundAt = 0L
        holdAutoLock = false
    }

    /**
     * Locks if the app has been in the background longer than the timeout. Uses elapsedRealtime,
     * which keeps counting in deep sleep (coroutine delays don't). Call from any entry point.
     */
    fun enforceTimeout() {
        val since = backgroundAt
        if (since == 0L || !isUnlocked) return
        val secs = timeoutSeconds() ?: return
        if (SystemClock.elapsedRealtime() - since >= secs * 1000L) lock()
    }

    /** Effective timeout; while deliberately away (picker/scanner) it is capped, never infinite. */
    private fun timeoutSeconds(): Int? {
        val secs = settings.current.autoLockSeconds
        if (secs < 0) return null // "never"
        return if (holdAutoLock) maxOf(secs, 300) else secs
    }

    fun onScreenOff() {
        if (settings.current.lockOnScreenOff) lock()
    }

    // ---------------------------------------------------------------- mutations

    suspend fun upsert(item: VaultItem) = mutate { v ->
        val now = System.currentTimeMillis()
        val exists = v.items.any { it.id == item.id }
        val updated = item.copy(updatedAt = now)
        v.copy(items = if (exists) v.items.map { if (it.id == item.id) updated else it } else v.items + updated)
    }

    suspend fun delete(id: String) = mutate { v -> v.copy(items = v.items.filterNot { it.id == id }) }

    suspend fun toggleFavorite(id: String) = mutate { v ->
        v.copy(items = v.items.map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
    }

    suspend fun touch(id: String) = mutate { v ->
        v.copy(items = v.items.map { if (it.id == id) it.copy(lastUsedAt = System.currentTimeMillis()) else it })
    }

    /** Persists breach-scan results (itemId → count) into the encrypted vault. */
    suspend fun recordBreachScan(results: Map<String, Int>) = mutate { v ->
        val now = System.currentTimeMillis()
        v.copy(
            items = v.items.map { item ->
                val c = results[item.id]
                if (c == null || item.password.isEmpty()) item
                else item.copy(breach = BreachResult(c, now, passwordFingerprint(item.password)))
            },
            lastBreachScanAt = now,
        )
    }

    /**
     * Adds items, skipping exact duplicates (same title, username and password). Items whose id is
     * already taken get a fresh id, so a restored backup can never collide. Returns count added.
     */
    suspend fun importItems(items: List<VaultItem>): Int {
        var added = 0
        mutate { v ->
            val seen = v.items.map { Triple(it.title.lowercase(), it.username, it.password) }.toMutableSet()
            val ids = v.items.mapTo(HashSet()) { it.id }
            val fresh = items
                .filter { seen.add(Triple(it.title.lowercase(), it.username, it.password)) }
                .map { if (ids.add(it.id)) it else it.copy(id = UUID.randomUUID().toString()).also { c -> ids.add(c.id) } }
            added = fresh.size
            v.copy(items = v.items + fresh)
        }
        return added
    }

    /** @throws VaultLockedException when locked before or during the write. */
    private suspend fun mutate(f: (Vault) -> Vault) = withContext(Dispatchers.Default) {
        io.withLock {
            val s = snapshot()
            try {
                val next = f(s.vault).copy(updatedAt = System.currentTimeMillis(), revision = s.vault.revision + 1)
                val newEnv = s.env.copy(payload = VaultCodec.encryptPayload(s.dek, next, s.env.kdf))
                writeAtomic(newEnv, s.dek)
                settings.lastRevision = next.revision
                // The write is valid either way; only re-publish the session if still unlocked.
                if (!commit(s.epoch, s.dek.copyOf(), newEnv, next)) throw VaultLockedException()
            } finally {
                Crypto.wipe(s.dek)
            }
        }
    }

    // ---------------------------------------------------------------- master password, backup

    /**
     * Re-encrypts the vault under a brand-new vault key derived from [new] (fresh salt, fresh DEK),
     * so an old envelope + old password can't decrypt anything written afterwards. The previous
     * last-known-good copy is replaced and fingerprint unlock is reset (it wrapped the old key).
     * @throws WrongPasswordException if [current] is wrong.
     */
    suspend fun changeMasterPassword(current: CharArray, new: CharArray) = withContext(Dispatchers.Default) {
        io.withLock {
            val s = snapshot()
            try {
                val check = VaultCodec.unwrapKey(s.env, current)
                val same = Crypto.constantTimeEquals(check, s.dek)
                Crypto.wipe(check)
                if (!same) throw WrongPasswordException()
                val next = s.vault.copy(revision = s.vault.revision + 1, updatedAt = System.currentTimeMillis())
                val (newEnv, newKey) = VaultCodec.create(new, next, VaultCodec.newKdf(s.env.kdf.m, s.env.kdf.t))
                writeAtomic(newEnv, newKey, keepBackup = false)
                settings.lastRevision = next.revision
                disableBiometric()
                disablePin()
                if (!commit(s.epoch, newKey, newEnv, next)) throw VaultLockedException()
            } finally {
                Crypto.wipe(s.dek)
            }
        }
    }

    /** Encrypted backup: the vault file itself, protected by the master password. */
    fun exportEncrypted(): String = synchronized(stateLock) { VaultCodec.encode(live?.env ?: throw VaultLockedException()) }

    /** Decrypts a backup made by [exportEncrypted] with that backup's password. */
    suspend fun readBackup(text: String, password: CharArray): Vault = withContext(Dispatchers.Default) {
        val env = VaultCodec.decode(text)
        val key = VaultCodec.unwrapKey(env, password)
        try { VaultCodec.decryptPayload(env, key) } finally { Crypto.wipe(key) }
    }

    /** Destroys the vault and every key. Irreversible. */
    fun wipe() {
        lock()
        file.delete(); backup.delete()
        disableBiometric()
        disablePin()
        settings.clearAll()
        _state.value = VaultState.Empty
    }

    // ---------------------------------------------------------------- disk

    /**
     * temp file → fsync → verify it decrypts with [key] → (copy primary to .bak, fsync) → rename.
     * With [keepBackup] false the .bak is replaced by the new file itself (no older envelope kept).
     */
    private fun writeAtomic(env: VaultEnvelope, key: ByteArray, keepBackup: Boolean = true) {
        val bytes = VaultCodec.encode(env).toByteArray(Charsets.UTF_8)
        // Never put something on disk we can't read back.
        VaultCodec.decryptPayload(VaultCodec.decode(String(bytes, Charsets.UTF_8)), key)

        val tmp = File(context.filesDir, "vault.void.tmp")
        writeSynced(tmp, bytes)
        if (keepBackup && file.exists()) {
            writeSynced(File(context.filesDir, "vault.void.bak.tmp"), file.readBytes())
            File(context.filesDir, "vault.void.bak.tmp").renameTo(backup)
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "Could not write vault" }
        }
        if (!keepBackup) {
            writeSynced(File(context.filesDir, "vault.void.bak.tmp"), bytes)
            File(context.filesDir, "vault.void.bak.tmp").renameTo(backup)
        }
    }

    private fun writeSynced(f: File, bytes: ByteArray) {
        FileOutputStream(f).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
    }
}

const val PIN_MIN = 6
const val PIN_MAX = 8
const val PIN_MAX_ATTEMPTS = 5
/** PIN KDF: OWASP Argon2id floor (19 MiB, t=2). Speed matters for a keypad; the hardware layer carries the real weight. */
private const val PIN_KDF_M = 19 * 1024
private const val PIN_KDF_T = 2

/** Rejects PINs that are trivially guessable (repeats, straight runs, common picks). */
fun isWeakPin(pin: String): Boolean {
    if (pin.length < PIN_MIN || pin.any { it !in '0'..'9' }) return true
    if (pin.toSet().size <= 2) return true
    val d = pin.map { it - '0' }
    val steps = d.zipWithNext { a, b -> b - a }
    if (steps.all { it == 1 } || steps.all { it == -1 }) return true
    val common = setOf("123123", "121212", "112233", "123321", "696969", "147258", "159753", "789456", "012345", "987654", "102030", "11223344", "12341234", "13579135")
    if (pin in common) return true
    // Repeated halves (abcabc, abcdabcd)
    if (pin.length % 2 == 0 && pin.substring(0, pin.length / 2) == pin.substring(pin.length / 2)) return true
    return false
}
