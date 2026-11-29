package app.voidvault.vault

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Non-secret preferences. Nothing here reveals vault contents. */
data class Prefs(
    val autoLockSeconds: Int = 60,
    val clipboardClearSeconds: Int = 30,
    val biometricEnabled: Boolean = false,
    val secureScreen: Boolean = true,
    val haptics: Boolean = true,
    val lockOnScreenOff: Boolean = true,
    val failedAttempts: Int = 0,
    /** Digits in the unlock PIN; 0 = PIN unlock off. */
    val pinLength: Int = 0,
)

class Settings(context: Context) {
    private val sp = context.getSharedPreferences("void.prefs", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(read())
    val prefs: StateFlow<Prefs> = _prefs.asStateFlow()
    val current: Prefs get() = _prefs.value

    private fun read() = Prefs(
        autoLockSeconds = sp.getInt("autoLock", 60),
        clipboardClearSeconds = sp.getInt("clip", 30),
        biometricEnabled = sp.getBoolean("bio", false),
        secureScreen = sp.getBoolean("secure", true),
        haptics = sp.getBoolean("haptics", true),
        lockOnScreenOff = sp.getBoolean("screenOff", true),
        failedAttempts = sp.getInt("failed", 0),
        pinLength = sp.getInt("pinLen", 0),
    )

    fun update(f: (Prefs) -> Prefs) {
        val n = f(_prefs.value)
        sp.edit()
            .putInt("autoLock", n.autoLockSeconds)
            .putInt("clip", n.clipboardClearSeconds)
            .putBoolean("bio", n.biometricEnabled)
            .putBoolean("secure", n.secureScreen)
            .putBoolean("haptics", n.haptics)
            .putBoolean("screenOff", n.lockOnScreenOff)
            .putInt("failed", n.failedAttempts)
            .putInt("pinLen", n.pinLength)
            .apply()
        _prefs.value = n
    }

    /** Biometric-wrapped vault key (iv + ciphertext), encrypted by the Keystore key. */
    var bioBlob: Pair<ByteArray, ByteArray>?
        get() {
            val iv = sp.getString("bioIv", null) ?: return null
            val ct = sp.getString("bioCt", null) ?: return null
            return VaultCodec.unb64(iv) to VaultCodec.unb64(ct)
        }
        set(v) {
            sp.edit().apply {
                if (v == null) { remove("bioIv"); remove("bioCt") }
                else { putString("bioIv", VaultCodec.b64(v.first)); putString("bioCt", VaultCodec.b64(v.second)) }
            }.apply()
        }

    /** PIN-wrapped vault key (all fields are ciphertext or public KDF params). */
    var pinBlob: PinBlob?
        get() = sp.getString("pinBlob", null)?.let { runCatching { VaultCodec.json.decodeFromString(PinBlob.serializer(), it) }.getOrNull() }
        set(v) {
            sp.edit().apply {
                if (v == null) remove("pinBlob") else putString("pinBlob", VaultCodec.json.encodeToString(PinBlob.serializer(), v))
            }.commit()
        }

    /** Consecutive wrong PINs since the last successful unlock. */
    var pinFailures: Int
        get() = sp.getInt("pinFail", 0)
        set(v) { sp.edit().putInt("pinFail", v).commit() }

    /** One-time UI hints (non-secret). */
    var longPressHintSeen: Boolean
        get() = sp.getBoolean("hintLongPress", false)
        set(v) { sp.edit().putBoolean("hintLongPress", v).apply() }

    var lastRevision: Long
        get() = sp.getLong("rev", 0)
        set(v) { sp.edit().putLong("rev", v).apply() }

    fun clearAll() { sp.edit().clear().apply(); _prefs.value = Prefs() }
}

/**
 * PIN unlock material. inner = AES-GCM(Argon2id(PIN, salt), vault key); outer = hardware-key
 * AES-GCM(inner.iv || inner.ct). Without the device's Keystore key the inner layer is unreachable,
 * so the PIN can't be brute-forced off-device; on-device, 5 misses delete the blob.
 */
@kotlinx.serialization.Serializable
data class PinBlob(
    val salt: String,
    val m: Int,
    val t: Int,
    val length: Int,
    val outerIv: String,
    val outerCt: String,
)
