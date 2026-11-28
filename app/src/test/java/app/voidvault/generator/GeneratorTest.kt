package app.voidvault.generator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log2

class GeneratorTest {
    @Test fun lengthsAreClamped() {
        for (len in listOf(4, 8, 20, 64, 128)) assertEquals(len, Generator.password(GenOptions(length = len)).length)
        assertEquals(4, Generator.password(GenOptions(length = 1)).length)
        assertEquals(128, Generator.password(GenOptions(length = 1000)).length)
    }

    @Test fun everyEnabledClassIsPresent() {
        repeat(500) {
            val p = Generator.password(GenOptions(length = 4))
            assertTrue(p, p.any { it.isUpperCase() } && p.any { it.isLowerCase() } && p.any { it.isDigit() } && p.any { !it.isLetterOrDigit() })
        }
        repeat(200) {
            val p = Generator.password(GenOptions(length = 12, upper = false, symbols = false))
            assertTrue(p, p.all { it in 'a'..'z' || it in '0'..'9' } && p.any { it.isDigit() } && p.any { it.isLetter() })
        }
        val digitsOnly = Generator.password(GenOptions(length = 10, upper = false, lower = false, symbols = false))
        assertTrue(digitsOnly.all { it.isDigit() })
        val none = Generator.password(GenOptions(upper = false, lower = false, digits = false, symbols = false))
        assertTrue(none.all { it in 'a'..'z' })
    }

    @Test fun avoidAmbiguousExcludesLookalikes() {
        val o = GenOptions(length = 128, avoidAmbiguous = true)
        assertFalse(Generator.charset(o).any { it in "Il1O0" })
        repeat(50) { assertFalse(Generator.password(o).any { it in "Il1O0" }) }
        assertTrue(Generator.charset(GenOptions()).let { cs -> "Il1O0".all { it in cs } })
    }

    @Test fun pin() {
        val p = Generator.pin(6)
        assertEquals(6, p.length)
        assertTrue(p.all { it.isDigit() })
        assertEquals(4, Generator.pin(1).length)
    }

    @Test fun passphrase() {
        val words = TestAssets.words
        assertEquals(7776, words.size)
        val o = PassphraseOptions(words = 6, separator = ".", capitalize = true, includeNumber = true)
        val p = Generator.passphrase(words, o)
        val parts = p.split(".")
        assertEquals(6, parts.size)
        assertTrue(parts.all { it[0].isUpperCase() })
        assertEquals(1, parts.count { it.last().isDigit() })
        val plain = Generator.passphrase(words, PassphraseOptions(words = 4, separator = " ", capitalize = false, includeNumber = false))
        assertEquals(4, plain.split(" ").size)
        assertTrue(plain.split(" ").all { it in words })
    }

    @Test fun entropyMath() {
        // Single class: exactly len * log2(pool).
        assertEquals(10 * log2(10.0), Generator.passwordEntropy(GenOptions(length = 10, upper = false, lower = false, symbols = false)), 1e-9)
        // Class requirement removes only a sliver for long passwords.
        val o = GenOptions(length = 20)
        val pool = Generator.charset(o).length
        val e = Generator.passwordEntropy(o)
        assertTrue(e < 20 * log2(pool.toDouble()))
        assertTrue(e > 20 * log2(pool.toDouble()) - 1)
        // lower+digits, length 4: exact count = 36^4 − 26^4 − 10^4 = 1,212,640.
        assertEquals(log2(1_212_640.0), Generator.passwordEntropy(GenOptions(length = 4, upper = false, symbols = false)), 1e-9)
        assertEquals(5 * log2(7776.0), Generator.passphraseEntropy(7776, PassphraseOptions(words = 5, includeNumber = false)), 1e-9)
        assertEquals(5 * log2(7776.0) + log2(10.0) + log2(5.0), Generator.passphraseEntropy(7776, PassphraseOptions()), 1e-9)
    }

    @Test fun roughlyUniform() {
        val o = GenOptions(length = 100, upper = false, lower = false, symbols = false)
        val counts = IntArray(10)
        repeat(200) { Generator.password(o).forEach { counts[it - '0']++ } }
        val expected = 20_000 / 10.0
        val chi2 = counts.sumOf { (it - expected) * (it - expected) / expected }
        assertTrue("chi2=$chi2 counts=${counts.toList()}", chi2 < 40) // df=9, p≈1e-5
    }
}
