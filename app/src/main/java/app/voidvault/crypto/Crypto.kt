package app.voidvault.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Thrown when authenticated decryption fails: wrong key, or data was tampered with. */
class DecryptionException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Argon2id parameters. Memory is in KiB. Every field is bound into the vault header's AAD. */
data class KdfParams(
    val memoryKiB: Int = 64 * 1024,
    val iterations: Int = 3,
    val parallelism: Int = 1,
    val salt: ByteArray,
) {
    init {
        require(memoryKiB >= 19 * 1024) { "Argon2 memory below OWASP minimum" }
        require(iterations >= 2) { "Argon2 iterations below minimum" }
        require(memoryKiB <= 1024 * 1024) { "Argon2 memory above 1 GiB" }
        require(iterations <= 64) { "Argon2 iterations above 64" }
        require(parallelism in 1..8)
        require(salt.size >= 16)
    }

    override fun equals(other: Any?): Boolean =
        other is KdfParams && memoryKiB == other.memoryKiB && iterations == other.iterations &&
            parallelism == other.parallelism && salt.contentEquals(other.salt)

    override fun hashCode(): Int = salt.contentHashCode() * 31 + memoryKiB
}

object Crypto {
    const val KEY_BYTES = 32
    const val IV_BYTES = 12
    private const val TAG_BITS = 128

    val random: SecureRandom by lazy { SecureRandom() }

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    /** Derives a 256-bit key-encryption key from the master password with Argon2id. */
    fun deriveKey(password: CharArray, params: KdfParams): ByteArray {
        val pwBytes = charsToUtf8(password)
        try {
            val p = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(params.memoryKiB)
                .withIterations(params.iterations)
                .withParallelism(params.parallelism)
                .withSalt(params.salt)
                .build()
            val gen = Argon2BytesGenerator().apply { init(p) }
            val out = ByteArray(KEY_BYTES)
            gen.generateBytes(pwBytes, out)
            return out
        } finally {
            wipe(pwBytes)
        }
    }

    /** AES-256-GCM. Returns (iv, ciphertext||tag). */
    fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray): Sealed {
        require(key.size == KEY_BYTES)
        val iv = randomBytes(IV_BYTES)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        c.updateAAD(aad)
        return Sealed(iv, c.doFinal(plaintext))
    }

    fun open(key: ByteArray, sealed: Sealed, aad: ByteArray): ByteArray {
        require(key.size == KEY_BYTES)
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, sealed.iv))
            c.updateAAD(aad)
            return c.doFinal(sealed.ciphertext)
        } catch (e: AEADBadTagException) {
            throw DecryptionException("Authentication failed", e)
        } catch (e: javax.crypto.BadPaddingException) {
            throw DecryptionException("Authentication failed", e)
        }
    }

    fun wipe(bytes: ByteArray?) { bytes?.fill(0) }
    fun wipe(chars: CharArray?) { chars?.fill('\u0000') }

    fun charsToUtf8(chars: CharArray): ByteArray {
        val bb = Charsets.UTF_8.newEncoder().encode(java.nio.CharBuffer.wrap(chars))
        val out = ByteArray(bb.remaining())
        bb.get(out)
        if (bb.hasArray()) bb.array().fill(0)
        return out
    }

    /** Constant-time comparison. */
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean =
        java.security.MessageDigest.isEqual(a, b)
}

class Sealed(val iv: ByteArray, val ciphertext: ByteArray)
