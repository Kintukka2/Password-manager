package app.voidvault.generator

import java.security.SecureRandom
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow

/** Options for random character passwords. */
data class GenOptions(
    val length: Int = 20,
    val upper: Boolean = true,
    val lower: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val avoidAmbiguous: Boolean = false,
)

/** Options for diceware-style passphrases. */
data class PassphraseOptions(
    val words: Int = 5,
    val separator: String = "-",
    val capitalize: Boolean = true,
    val includeNumber: Boolean = true,
)

/**
 * Cryptographically secure password, passphrase and PIN generation.
 *
 * Every random choice uses [SecureRandom.nextInt] with a bound, which is unbiased (the JDK
 * implementation rejection-samples internally). Passwords are drawn uniformly from the set of
 * strings that contain at least one character of every enabled class, by rejection sampling
 * whole candidates; this keeps [passwordEntropy] exact instead of an over-estimate.
 */
object Generator {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 128

    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.<>?/~|"

    /** Characters that are easily confused with each other in many fonts. */
    const val AMBIGUOUS = "Il1O0o|"

    private val random: SecureRandom by lazy { SecureRandom() }

    /** The enabled character classes after applying [GenOptions.avoidAmbiguous]. Never empty. */
    private fun classes(o: GenOptions): List<String> {
        val raw = buildList {
            if (o.upper) add(UPPER)
            if (o.lower) add(LOWER)
            if (o.digits) add(DIGITS)
            if (o.symbols) add(SYMBOLS)
        }.ifEmpty { listOf(LOWER) }
        return if (o.avoidAmbiguous) raw.map { cls -> cls.filterNot { it in AMBIGUOUS } } else raw
    }

    private fun effectiveLength(o: GenOptions) = o.length.coerceIn(MIN_LENGTH, MAX_LENGTH)

    /** The full pool of characters a password with these options is drawn from. */
    fun charset(o: GenOptions): String = classes(o).joinToString("")

    /**
     * A random password of `length` (clamped to 4..128) containing at least one character from
     * every enabled class. If no class is enabled, lowercase letters are used.
     */
    fun password(o: GenOptions): String {
        val classes = classes(o)
        val pool = classes.joinToString("")
        val len = effectiveLength(o)
        val buf = CharArray(len)
        while (true) {
            for (i in 0 until len) buf[i] = pool[random.nextInt(pool.length)]
            if (classes.all { cls -> buf.any { it in cls } }) return String(buf)
        }
    }

    /**
     * A passphrase of `words` (clamped to 3..20) words drawn uniformly from [words]. With
     * [PassphraseOptions.includeNumber], a random digit is appended to one random word.
     */
    fun passphrase(words: List<String>, o: PassphraseOptions): String {
        require(words.isNotEmpty()) { "Word list is empty" }
        val n = o.words.coerceIn(3, 20)
        val chosen = MutableList(n) { words[random.nextInt(words.size)] }
        if (o.capitalize) chosen.replaceAll { w -> w.replaceFirstChar { it.uppercaseChar() } }
        if (o.includeNumber) {
            val i = random.nextInt(n)
            chosen[i] = chosen[i] + random.nextInt(10)
        }
        return chosen.joinToString(o.separator)
    }

    /** A numeric PIN of [length] digits (clamped to 4..32). */
    fun pin(length: Int): String {
        val len = length.coerceIn(4, 32)
        return String(CharArray(len) { DIGITS[random.nextInt(10)] })
    }

    /**
     * Exact entropy in bits of [password] output: log2 of the number of strings of the given
     * length over the pool that contain every enabled class (inclusion–exclusion).
     */
    fun passwordEntropy(o: GenOptions): Double {
        val classes = classes(o)
        val pool = classes.sumOf { it.length }.toDouble()
        val len = effectiveLength(o)
        // N = pool^len * Σ_S (-1)^|S| ((pool - |S chars|)/pool)^len over subsets S of classes.
        var fraction = 0.0
        for (mask in 0 until (1 shl classes.size)) {
            var excluded = 0
            for (i in classes.indices) if (mask and (1 shl i) != 0) excluded += classes[i].length
            val sign = if (Integer.bitCount(mask) % 2 == 0) 1.0 else -1.0
            fraction += sign * ((pool - excluded) / pool).pow(len)
        }
        return len * log2(pool) + ln(fraction) / ln(2.0)
    }

    /** Entropy in bits of [passphrase] output for a word list of [listSize] words. */
    fun passphraseEntropy(listSize: Int, o: PassphraseOptions): Double {
        if (listSize <= 1) return 0.0
        val n = o.words.coerceIn(3, 20)
        var bits = n * log2(listSize.toDouble())
        if (o.includeNumber) bits += log2(10.0) + log2(n.toDouble())
        return bits
    }
}
