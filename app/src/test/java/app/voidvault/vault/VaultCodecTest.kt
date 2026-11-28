package app.voidvault.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class VaultCodecTest {
    private val kdf = KdfJson(m = 19456, t = 2, p = 1, salt = VaultCodec.b64(ByteArray(16) { (it * 7).toByte() }))
    private val vault = Vault(items = listOf(VaultItem(title = "GitHub", username = "octo", password = "s3cret!", urls = listOf("https://github.com"))), revision = 4)
    private val password = "master password 1".toCharArray()

    @Test fun roundtripAndWrongPasswordAndRewrap() {
        val (env, dek) = VaultCodec.create(password.copyOf(), vault, kdf)
        val decoded = VaultCodec.decode(VaultCodec.encode(env))
        val unwrapped = VaultCodec.unwrapKey(decoded, password.copyOf())
        assertArrayEquals(dek, unwrapped)
        assertEquals(vault, VaultCodec.decryptPayload(decoded, unwrapped))

        assertThrows(WrongPasswordException::class.java) { VaultCodec.unwrapKey(decoded, "nope".toCharArray()) }

        val re = VaultCodec.rewrap(decoded, dek, vault, "new master".toCharArray())
        assertArrayEquals(dek, VaultCodec.unwrapKey(re, "new master".toCharArray()))
        assertThrows(WrongPasswordException::class.java) { VaultCodec.unwrapKey(re, password.copyOf()) }
        assertEquals(vault, VaultCodec.decryptPayload(re, dek))
    }

    @Test fun tamperedKdfParamsDetected() {
        val (env, dek) = VaultCodec.create(password.copyOf(), vault, kdf)
        // Changing t or salt changes both the derived key and the AAD: unwrap must fail.
        val moreIterations = env.copy(kdf = env.kdf.copy(t = 3))
        assertThrows(WrongPasswordException::class.java) { VaultCodec.unwrapKey(moreIterations, password.copyOf()) }
        val otherSalt = env.copy(kdf = env.kdf.copy(salt = VaultCodec.b64(ByteArray(16) { 1 })))
        assertThrows(WrongPasswordException::class.java) { VaultCodec.unwrapKey(otherSalt, password.copyOf()) }
        // Even with the right DEK, the payload is bound to the header.
        assertThrows(CorruptVaultException::class.java) { VaultCodec.decryptPayload(moreIterations, dek) }
        // Downgrade below the minimum is refused outright.
        assertThrows(Exception::class.java) { VaultCodec.unwrapKey(env.copy(kdf = env.kdf.copy(t = 1)), password.copyOf()) }
    }

    @Test fun tamperedPayloadDetected() {
        val (env, dek) = VaultCodec.create(password.copyOf(), vault, kdf)
        val ct = VaultCodec.unb64(env.payload.ct)
        ct[0] = (ct[0].toInt() xor 1).toByte()
        val bad = env.copy(payload = env.payload.copy(ct = VaultCodec.b64(ct)))
        assertThrows(CorruptVaultException::class.java) { VaultCodec.decryptPayload(bad, dek) }
    }

    @Test fun decodeRejectsGarbage() {
        assertThrows(CorruptVaultException::class.java) { VaultCodec.decode("not json") }
        assertThrows(CorruptVaultException::class.java) { VaultCodec.decode("{\"format\":\"other\"}") }
        assertThrows(CorruptVaultException::class.java) {
            VaultCodec.decode("""{"format":"zip","version":1,"kdf":{"m":19456,"t":2,"p":1,"salt":"AAAAAAAAAAAAAAAAAAAAAA"},"wrappedKey":{"iv":"","ct":""},"payload":{"iv":"","ct":""}}""")
        }
    }
}
