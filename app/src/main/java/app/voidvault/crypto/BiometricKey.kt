package app.voidvault.crypto

import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed key that wraps the vault key for fingerprint unlock.
 *
 * The key lives in the Android Keystore (StrongBox / Titan M2 when available), can only be
 * used after a Class 3 (strong) biometric authentication for each operation, and is
 * permanently invalidated if a new fingerprint is enrolled.
 */
class BiometricKey(private val pm: PackageManager) {
    private val alias = "void.biometric.v1"
    private val ks: KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun exists(): Boolean = ks.containsAlias(alias)

    fun delete() { if (exists()) ks.deleteEntry(alias) }

    private fun generate(): SecretKey {
        fun spec(strongBox: Boolean) = KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            .setInvalidatedByBiometricEnrollment(true)
            .setIsStrongBoxBacked(strongBox)
            .build()

        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val strongBox = pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        return try {
            kg.init(spec(strongBox)); kg.generateKey()
        } catch (e: StrongBoxUnavailableException) {
            kg.init(spec(false)); kg.generateKey()
        }
    }

    private fun key(): SecretKey = (ks.getKey(alias, null) as? SecretKey) ?: generate()

    /** Cipher to be unlocked by BiometricPrompt, then used to wrap the vault key. */
    fun encryptCipher(): Cipher {
        delete()
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
    }

    /** Returns null when the key was invalidated (new fingerprint enrolled) or is missing. */
    fun decryptCipher(iv: ByteArray): Cipher? {
        if (!exists()) return null
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            delete(); null
        }
    }
}
