package app.voidvault.generator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class StrengthTest {
    companion object {
        @BeforeClass @JvmStatic fun setUp() = TestAssets.installStrength()
    }

    @Test fun commonPasswordsAreWeak() {
        for (p in listOf("password", "123456", "qwerty123", "Password1", "p@ssw0rd", "iloveyou", "letmein!")) {
            val r = Strength.estimate(p)
            assertTrue("$p → $r", r.score <= 1)
            assertNotNull("$p has a warning", r.warning)
        }
        assertEquals("Common password", Strength.estimate("password").warning)
        assertEquals("instant", Strength.estimate("123456").crackTime)
        assertEquals("VERY WEAK", Strength.estimate("123456").label)
    }

    @Test fun patternsAreDetected() {
        assertEquals("Keyboard pattern", Strength.estimate("zxcvbnm,./").warning)
        assertEquals("Repeated characters", Strength.estimate("aaaaaaaaaaa").warning)
        assertTrue(Strength.estimate("abcdefghij").score <= 1)
        assertEquals("Contains a date", Strength.estimate("13/07/1994").warning)
        assertTrue(Strength.estimate("19940713").score <= 1)
    }

    @Test fun randomPasswordIsVeryStrong() {
        repeat(20) {
            val p = Generator.password(GenOptions(length = 20))
            val r = Strength.estimate(p)
            assertEquals("$p → $r", 4, r.score)
            assertTrue(r.entropyBits > 100)
            assertEquals("VERY STRONG", r.label)
        }
        assertEquals(4, Strength.estimate("k#9Vq!2mZx@8Lp\$w7Rt&").score)
    }

    @Test fun passphraseIsStrong() {
        val words = TestAssets.words
        repeat(10) {
            val p = Generator.passphrase(words, PassphraseOptions(words = 6, separator = " ", capitalize = false, includeNumber = false))
            val r = Strength.estimate(p)
            assertTrue("$p → $r", r.score >= 3)
        }
    }

    @Test fun userInputsArePenalised() {
        val pw = "Jonathan.Ackerley.1987"
        val plain = Strength.estimate(pw)
        val personal = Strength.estimate(pw, listOf("jonathan.ackerley@example.com", "github.com"))
        assertTrue("$plain vs $personal", personal.entropyBits < plain.entropyBits - 10)
        assertEquals("Contains your username or site name", Strength.estimate("ackerley22", listOf("ackerley")).warning)
    }

    @Test fun edgeCases() {
        val empty = Strength.estimate("")
        assertEquals(0, empty.score); assertEquals(0.0, empty.entropyBits, 0.0)
        val long = Strength.estimate("x".repeat(500))
        assertTrue(long.score <= 1)
        val longRandom = Strength.estimate(Generator.password(GenOptions(length = 128)))
        assertEquals(4, longRandom.score)
        assertEquals("3 years", Strength.crackTime(60.0))
        assertEquals("37 centuries", Strength.crackTime(70.0))
        assertEquals("eons", Strength.crackTime(200.0))
        assertEquals("instant", Strength.crackTime(10.0))
    }
}
