package app.voidvault.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CryptoTest {
    private val key = Crypto.randomBytes(Crypto.KEY_BYTES)
    private val aad = "header|v1".toByteArray()
    private val plain = "correct horse battery staple".toByteArray()

    @Test fun sealOpenRoundtrip() {
        val sealed = Crypto.seal(key, plain, aad)
        assertEquals(Crypto.IV_BYTES, sealed.iv.size)
        assertEquals(plain.size + 16, sealed.ciphertext.size)
        assertArrayEquals(plain, Crypto.open(key, sealed, aad))
    }

    @Test fun freshIvEachTime() {
        val a = Crypto.seal(key, plain, aad)
        val b = Crypto.seal(key, plain, aad)
        assertNotEquals(a.iv.toList(), b.iv.toList())
    }

    @Test(expected = DecryptionException::class) fun tamperedCiphertextDetected() {
        val s = Crypto.seal(key, plain, aad)
        s.ciphertext[3] = (s.ciphertext[3].toInt() xor 1).toByte()
        Crypto.open(key, s, aad)
    }

    @Test(expected = DecryptionException::class) fun tamperedTagDetected() {
        val s = Crypto.seal(key, plain, aad)
        s.ciphertext[s.ciphertext.size - 1] = (s.ciphertext.last().toInt() xor 0x80).toByte()
        Crypto.open(key, s, aad)
    }

    @Test(expected = DecryptionException::class) fun tamperedAadDetected() {
        val s = Crypto.seal(key, plain, aad)
        Crypto.open(key, s, "header|v2".toByteArray())
    }

    @Test(expected = DecryptionException::class) fun wrongKeyRejected() {
        val s = Crypto.seal(key, plain, aad)
        Crypto.open(Crypto.randomBytes(Crypto.KEY_BYTES), s, aad)
    }

    @Test fun argon2IsDeterministicPerSalt() {
        val salt = ByteArray(16) { it.toByte() }
        val p = KdfParams(19 * 1024, 2, 1, salt)
        val a = Crypto.deriveKey("pw".toCharArray(), p)
        val b = Crypto.deriveKey("pw".toCharArray(), p)
        val c = Crypto.deriveKey("pw".toCharArray(), p.copy(salt = ByteArray(16) { 9 }))
        assertArrayEquals(a, b)
        assertNotEquals(a.toList(), c.toList())
        assertEquals(32, a.size)
    }
}
