package app.voidvault.vault

import app.voidvault.crypto.Crypto
import app.voidvault.crypto.DecryptionException
import app.voidvault.crypto.KdfParams
import app.voidvault.crypto.Sealed
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

/**
 * On-disk vault container.
 *
 * master password --Argon2id(params, salt)--> KEK
 * random 256-bit vault key (DEK) --AES-GCM(KEK, aad=header)--> wrappedKey
 * vault JSON --AES-GCM(DEK, aad=header)--> payload
 *
 * The header (format, version, every KDF parameter, salt) is authenticated as AAD on both
 * layers, so KDF downgrade or parameter swapping is detected. All item metadata (titles, URLs,
 * usernames) lives inside the encrypted payload; nothing about the contents is in plaintext.
 */
@Serializable
data class VaultEnvelope(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val kdf: KdfJson,
    val wrappedKey: SealedJson,
    val payload: SealedJson,
) {
    companion object {
        const val FORMAT = "void-vault"
        const val VERSION = 1
    }
}

@Serializable
data class KdfJson(val alg: String = "argon2id", val m: Int, val t: Int, val p: Int, val salt: String)

@Serializable
data class SealedJson(val iv: String, val ct: String)

class WrongPasswordException : Exception("Wrong master password")
class CorruptVaultException(msg: String) : Exception(msg)

object VaultCodec {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val b64e = Base64.getEncoder().withoutPadding()
    private val b64d = Base64.getDecoder()

    fun b64(b: ByteArray): String = b64e.encodeToString(b)
    fun unb64(s: String): ByteArray = b64d.decode(s)

    fun headerAad(kdf: KdfJson): ByteArray =
        "${VaultEnvelope.FORMAT}|${VaultEnvelope.VERSION}|${kdf.alg}|m=${kdf.m}|t=${kdf.t}|p=${kdf.p}|${kdf.salt}"
            .toByteArray(Charsets.UTF_8)

    fun kdfParams(k: KdfJson): KdfParams {
        if (k.alg != "argon2id") throw CorruptVaultException("Unsupported KDF ${k.alg}")
        return KdfParams(k.m, k.t, k.p, unb64(k.salt))
    }

    fun newKdf(memoryKiB: Int = 64 * 1024, iterations: Int = 3): KdfJson =
        KdfJson(m = memoryKiB, t = iterations, p = 1, salt = b64(Crypto.randomBytes(16)))

    /** Creates a fresh envelope. Returns the envelope and the (caller-owned) DEK. */
    fun create(password: CharArray, vault: Vault, kdf: KdfJson = newKdf()): Pair<VaultEnvelope, ByteArray> {
        val dek = Crypto.randomBytes(Crypto.KEY_BYTES)
        val kek = Crypto.deriveKey(password, kdfParams(kdf))
        try {
            val aad = headerAad(kdf)
            val wrapped = Crypto.seal(kek, dek, aad)
            val env = VaultEnvelope(kdf = kdf, wrappedKey = wrapped.toJson(), payload = encryptPayload(dek, vault, kdf))
            return env to dek
        } finally {
            Crypto.wipe(kek)
        }
    }

    fun encryptPayload(dek: ByteArray, vault: Vault, kdf: KdfJson): SealedJson {
        val plain = json.encodeToString(Vault.serializer(), vault).toByteArray(Charsets.UTF_8)
        try {
            return Crypto.seal(dek, plain, headerAad(kdf)).toJson()
        } finally {
            Crypto.wipe(plain)
        }
    }

    /** Unwraps the DEK with the master password. Throws [WrongPasswordException]. */
    fun unwrapKey(env: VaultEnvelope, password: CharArray): ByteArray {
        validate(env)
        val kek = Crypto.deriveKey(password, kdfParams(env.kdf))
        try {
            return Crypto.open(kek, env.wrappedKey.toSealed(), headerAad(env.kdf))
        } catch (e: DecryptionException) {
            throw WrongPasswordException()
        } finally {
            Crypto.wipe(kek)
        }
    }

    fun decryptPayload(env: VaultEnvelope, dek: ByteArray): Vault {
        validate(env)
        val plain = try {
            Crypto.open(dek, env.payload.toSealed(), headerAad(env.kdf))
        } catch (e: DecryptionException) {
            throw CorruptVaultException("Vault payload failed authentication")
        }
        try {
            return json.decodeFromString(Vault.serializer(), String(plain, Charsets.UTF_8))
        } finally {
            Crypto.wipe(plain)
        }
    }

    /** Re-wraps an existing DEK under a new master password (and fresh salt). */
    fun rewrap(env: VaultEnvelope, dek: ByteArray, vault: Vault, newPassword: CharArray): VaultEnvelope {
        val kdf = newKdf(env.kdf.m, env.kdf.t)
        val kek = Crypto.deriveKey(newPassword, kdfParams(kdf))
        try {
            val wrapped = Crypto.seal(kek, dek, headerAad(kdf))
            return VaultEnvelope(kdf = kdf, wrappedKey = wrapped.toJson(), payload = encryptPayload(dek, vault, kdf))
        } finally {
            Crypto.wipe(kek)
        }
    }

    fun encode(env: VaultEnvelope): String = json.encodeToString(VaultEnvelope.serializer(), env)

    fun decode(text: String): VaultEnvelope = try {
        json.decodeFromString(VaultEnvelope.serializer(), text).also { validate(it) }
    } catch (e: CorruptVaultException) {
        throw e
    } catch (e: Exception) {
        throw CorruptVaultException("Not a Void vault: ${e.message}")
    }

    private fun validate(env: VaultEnvelope) {
        if (env.format != VaultEnvelope.FORMAT) throw CorruptVaultException("Unknown format")
        if (env.version != VaultEnvelope.VERSION) throw CorruptVaultException("Unsupported version ${env.version}")
        kdfParams(env.kdf) // range checks: refuses downgraded parameters
    }

    private fun Sealed.toJson() = SealedJson(b64(iv), b64(ciphertext))
    private fun SealedJson.toSealed() = Sealed(unb64(iv), unb64(ct))
}
