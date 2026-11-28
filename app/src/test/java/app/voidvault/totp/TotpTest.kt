package app.voidvault.totp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TotpTest {
    private val seed1 = "12345678901234567890".toByteArray()
    private val seed256 = "12345678901234567890123456789012".toByteArray()
    private val seed512 = "1234567890123456789012345678901234567890123456789012345678901234".toByteArray()

    // RFC 6238 Appendix B: time (s) → SHA1, SHA256, SHA512
    private val vectors = listOf(
        59L to Triple("94287082", "46119246", "90693936"),
        1111111109L to Triple("07081804", "68084774", "25091201"),
        1111111111L to Triple("14050471", "67062674", "99943326"),
        1234567890L to Triple("89005924", "91819424", "93441116"),
        2000000000L to Triple("69279037", "90698825", "38618901"),
        20000000000L to Triple("65353130", "77737706", "47863826"),
    )

    @Test fun rfc6238Vectors() {
        for ((t, codes) in vectors) {
            val ms = t * 1000
            assertEquals("SHA1 @$t", codes.first, Totp.code(TotpSpec(seed1, 8, 30, "SHA1"), ms))
            assertEquals("SHA256 @$t", codes.second, Totp.code(TotpSpec(seed256, 8, 30, "SHA256"), ms))
            assertEquals("SHA512 @$t", codes.third, Totp.code(TotpSpec(seed512, 8, 30, "SHA512"), ms))
        }
    }

    @Test fun parsesOtpauthUri() {
        val secret = Base32.encode(seed1)
        val spec = Totp.parse("otpauth://totp/ACME%20Co:jane@example.com?secret=$secret&issuer=ACME%20Co&digits=8&period=60&algorithm=SHA256")
        assertNotNull(spec)
        spec!!
        assertArrayEquals(seed1, spec.secret)
        assertEquals("ACME Co", spec.issuer)
        assertEquals("jane@example.com", spec.account)
        assertEquals(8, spec.digits)
        assertEquals(60, spec.period)
        assertEquals("SHA256", spec.algorithm)
    }

    @Test fun parsesDefaultsAndBareSecret() {
        val spec = Totp.parse("otpauth://totp/Example:alice?secret=JBSWY3DPEHPK3PXP")!!
        assertEquals(6, spec.digits); assertEquals(30, spec.period); assertEquals("SHA1", spec.algorithm)
        assertEquals("Example", spec.issuer)
        assertArrayEquals("Hello!Þ­¾ï".toByteArray(Charsets.ISO_8859_1), Totp.parse("jbsw y3dp ehpk 3pxp")!!.secret)
        assertNull(Totp.parse("otpauth://hotp/x?secret=JBSWY3DPEHPK3PXP"))
        assertNull(Totp.parse("not base32 !"))
        assertNull(Totp.parse(""))
    }

    @Test fun base32Roundtrip() {
        val rnd = java.util.Random(1)
        for (len in 0..40) {
            val b = ByteArray(len).also(rnd::nextBytes)
            val enc = Base32.encode(b)
            if (len == 0) assertEquals("", enc) else assertArrayEquals(b, Base32.decode(enc))
        }
        assertEquals("MZXW6YTBOI", Base32.encode("foobar".toByteArray()))
        assertArrayEquals("foobar".toByteArray(), Base32.decode("MZXW6YTBOI======"))
    }
}
