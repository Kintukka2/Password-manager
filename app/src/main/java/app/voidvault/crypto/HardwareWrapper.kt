package app.voidvault.crypto

import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts small blobs with a key that never leaves secure hardware. */
interface HardwareWrapper {
    fun wrap(plain: ByteArray): Sealed
    /** @throws java.security.GeneralSecurityException if the key is gone or the data was altered. */
    fun unwrap(sealed: Sealed): ByteArray
    fun delete()
}

/**
 * Android Keystore AES-256-GCM key (StrongBox / Titan M2 when present) used as the outer layer of
 * PIN unlock. It needs no user authentication per use (the PIN is the authentication), but it is
 * only usable while the device itself is unlocked, and it cannot be exported. So a copied vault
 * file plus PIN blob can't be brute-forced off the phone.
 */
class KeystoreWrapper(private val pm: PackageManager, private val alias: String = "void.pin.v1") : HardwareWrapper {
    private val ks: KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey {
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        fun spec(strongBox: Boolean) = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUnlockedDeviceRequired(true)
            .setIsStrongBoxBacked(strongBox)
            .build()
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        return try {
            kg.init(spec(pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE))); kg.generateKey()
        } catch (e: StrongBoxUnavailableException) {
            kg.init(spec(false)); kg.generateKey()
        }
    }

    override fun wrap(plain: ByteArray): Sealed {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Sealed(c.iv, c.doFinal(plain))
    }

    override fun unwrap(sealed: Sealed): ByteArray {
        val k = ks.getKey(alias, null) as? SecretKey ?: throw java.security.KeyException("PIN key missing")
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, sealed.iv)) }
        return c.doFinal(sealed.ciphertext)
    }

    override fun delete() { if (ks.containsAlias(alias)) ks.deleteEntry(alias) }
}
