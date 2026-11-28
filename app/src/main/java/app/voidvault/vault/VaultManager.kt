package app.voidvault.vault

import android.content.Context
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
import javax.crypto.Cipher

sealed interface VaultState {
    data object Empty : VaultState              // no vault created yet
    data object Locked : VaultState
    data class Unlocked(val vault: Vault) : VaultState
}

/**
 * Owns the vault file, the in-memory vault key and the lock state. Process-wide singleton so the
 * app UI and the autofill service share one session.
 */
class VaultManager(private val context: Context, val settings: Settings) {
    private val file = File(context.filesDir, "vault.void")
    private val backup = File(context.filesDir, "vault.void.bak")
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var dek: ByteArray? = null
    private var envelope: VaultEnvelope? = null
    private var lockJob: Job? = null

    /** Set while the app deliberately leaves the foreground (file picker, QR scanner). */
    @Volatile var holdAutoLock: Boolean = false

    val biometricKey by lazy { BiometricKey(context.packageManager) }

    private val _state = MutableStateFlow<VaultState>(if (file.exists() || backup.exists()) VaultState.Locked else VaultState.Empty)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    val vault: Vault? get() = (_state.value as? VaultState.Unlocked)?.vault
    val isUnlocked: Boolean get() = _state.value is VaultState.Unlocked

    /** True if the file on disk is older than the newest revision this device has written. */
    var rollbackDetected: Boolean = false
        private set

    // ---------------------------------------------------------------- lifecycle

    suspend fun create(password: CharArray) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val (env, key) = VaultCodec.create(password, Vault())
            writeAtomic(env)
            envelope = env
            dek = key
            settings.lastRevision = 0
            _state.value = VaultState.Unlocked(Vault())
        }
    }

    /** @throws WrongPasswordException */
    suspend fun unlock(password: CharArray) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val env = readEnvelope()
            val key = VaultCodec.unwrapKey(env, password)
            open(env, key)
        }
    }

    /** Cipher for BiometricPrompt, or null if biometric unlock is unavailable/invalidated. */
    fun biometricUnlockCipher(): Cipher? {
        if (!settings.current.biometricEnabled) return null
        val blob = settings.bioBlob ?: return null
        val c = biometricKey.decryptCipher(blob.first)
        if (c == null) disableBiometric()
        return c
    }

    suspend fun unlockWithBiometric(authenticated: Cipher) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val blob = settings.bioBlob ?: error("No biometric key")
            val key = authenticated.doFinal(blob.second)
            open(readEnvelope(), key)
        }
    }

    fun biometricEnrollCipher(): Cipher = biometricKey.encryptCipher()

    fun enableBiometric(authenticated: Cipher) {
        val key = dek ?: error("Vault locked")
        val ct = authenticated.doFinal(key)
        settings.bioBlob = authenticated.iv to ct
        settings.update { it.copy(biometricEnabled = true) }
    }

    fun disableBiometric() {
        settings.bioBlob = null
        biometricKey.delete()
        settings.update { it.copy(biometricEnabled = false) }
    }

    private fun open(env: VaultEnvelope, key: ByteArray) {
        val v = VaultCodec.decryptPayload(env, key)
        rollbackDetected = v.revision < settings.lastRevision
        envelope = env
        dek?.let { Crypto.wipe(it) }
        dek = key
        settings.update { it.copy(failedAttempts = 0) }
        _state.value = VaultState.Unlocked(v)
    }

    fun recordFailedAttempt() = settings.update { it.copy(failedAttempts = it.failedAttempts + 1) }

    fun lock() {
        lockJob?.cancel()
        dek?.let { Crypto.wipe(it) }
        dek = null
        envelope = null
        if (_state.value is VaultState.Unlocked) _state.value = VaultState.Locked
    }

    fun onAppBackgrounded() {
        if (!isUnlocked || holdAutoLock) return
        val secs = settings.current.autoLockSeconds
        if (secs < 0) return // never
        lockJob?.cancel()
        lockJob = scope.launch {
            delay(secs * 1000L)
            lock()
        }
    }

    fun onAppForegrounded() {
        lockJob?.cancel()
        holdAutoLock = false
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

    /** Adds items, skipping exact duplicates (same title, username and password). Returns count added. */
    suspend fun importItems(items: List<VaultItem>): Int {
        var added = 0
        mutate { v ->
            val seen = v.items.map { Triple(it.title.lowercase(), it.username, it.password) }.toMutableSet()
            val fresh = items.filter { seen.add(Triple(it.title.lowercase(), it.username, it.password)) }
            added = fresh.size
            v.copy(items = v.items + fresh)
        }
        return added
    }

    private suspend fun mutate(f: (Vault) -> Vault) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val current = vault ?: error("Vault locked")
            val key = dek ?: error("Vault locked")
            val env = envelope ?: error("Vault locked")
            val next = f(current).copy(updatedAt = System.currentTimeMillis(), revision = current.revision + 1)
            val newEnv = env.copy(payload = VaultCodec.encryptPayload(key, next, env.kdf))
            writeAtomic(newEnv)
            envelope = newEnv
            settings.lastRevision = next.revision
            _state.value = VaultState.Unlocked(next)
        }
    }

    // ---------------------------------------------------------------- master password, backup

    /** @throws WrongPasswordException if [current] is wrong. */
    suspend fun changeMasterPassword(current: CharArray, new: CharArray) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val env = envelope ?: error("Vault locked")
            val check = VaultCodec.unwrapKey(env, current)
            val key = dek ?: error("Vault locked")
            val same = Crypto.constantTimeEquals(check, key)
            Crypto.wipe(check)
            if (!same) throw WrongPasswordException()
            val newEnv = VaultCodec.rewrap(env, key, vault!!, new)
            writeAtomic(newEnv)
            envelope = newEnv
        }
    }

    /** Encrypted backup: the vault file itself, protected by the master password. */
    fun exportEncrypted(): String = VaultCodec.encode(envelope ?: error("Vault locked"))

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
        settings.clearAll()
        _state.value = VaultState.Empty
    }

    // ---------------------------------------------------------------- disk

    private fun readEnvelope(): VaultEnvelope {
        val primary = runCatching { VaultCodec.decode(file.readText()) }
        primary.getOrNull()?.let { return it }
        // Primary unreadable (interrupted write): fall back to the previous good copy.
        if (backup.exists()) return VaultCodec.decode(backup.readText())
        throw primary.exceptionOrNull() ?: CorruptVaultException("Vault missing")
    }

    private fun writeAtomic(env: VaultEnvelope) {
        val tmp = File(context.filesDir, "vault.void.tmp")
        tmp.outputStream().use { out ->
            out.write(VaultCodec.encode(env).toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (file.exists()) file.copyTo(backup, overwrite = true)
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "Could not write vault" }
        }
    }
}
