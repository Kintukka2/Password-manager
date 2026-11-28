package app.voidvault.generator

import android.content.Context
import java.io.InputStream
import java.time.Year
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Result of [Strength.estimate].
 *
 * @property score 0..4 (VERY WEAK .. VERY STRONG).
 * @property entropyBits log2 of the estimated number of guesses an informed attacker needs.
 * @property crackTime human-readable offline crack time at [Strength.GUESSES_PER_SECOND].
 * @property warning the most important weakness found, or null.
 */
data class StrengthResult(
    val score: Int,
    val entropyBits: Double,
    val crackTime: String,
    val label: String,
    val warning: String?,
)

/**
 * Word sets used by the estimator.
 *
 * @param commonPasswords most common passwords, most frequent first (rank = index + 1).
 * @param dictionary plain dictionary words (e.g. the EFF wordlist).
 */
class StrengthData(commonPasswords: List<String>, dictionary: Collection<String>) {
    internal val commonRank: Map<String, Int> = HashMap<String, Int>(commonPasswords.size * 2).apply {
        commonPasswords.forEachIndexed { i, p -> putIfAbsent(p.lowercase(), i + 1) }
    }
    internal val words: Set<String> = dictionary.mapTo(HashSet(dictionary.size * 2)) { it.lowercase() }

    companion object {
        const val COMMON_ASSET = "common_passwords.txt"

        /** Loads both lists through [open] (asset name → stream, or null if unavailable). */
        fun load(open: (String) -> InputStream?): StrengthData {
            fun read(name: String) = runCatching { open(name)?.use(Wordlist::read) }.getOrNull()
            val common = read(COMMON_ASSET) ?: FALLBACK_COMMON
            val words = read(Wordlist.ASSET) ?: emptyList()
            return StrengthData(common, words)
        }

        /** A tiny built-in list used only when the bundled assets cannot be read. */
        internal val FALLBACK_COMMON = listOf(
            "123456", "password", "12345678", "qwerty", "123456789", "12345", "1234", "111111",
            "1234567", "dragon", "123123", "baseball", "abc123", "football", "monkey", "letmein",
            "696969", "shadow", "master", "666666", "qwertyuiop", "123321", "mustang", "1234567890",
            "michael", "654321", "superman", "1qaz2wsx", "7777777", "121212", "000000", "qazwsx",
            "123qwe", "killer", "trustno1", "jordan", "jennifer", "zxcvbnm", "asdfgh", "hunter",
            "buster", "soccer", "harley", "batman", "andrew", "tigger", "sunshine", "iloveyou",
            "2000", "charlie", "robert", "thomas", "hockey", "ranger", "daniel", "starwars",
            "klaster", "112233", "george", "computer", "michelle", "jessica", "pepper", "1111",
            "zxcvbn", "555555", "11111111", "131313", "freedom", "777777", "pass", "maggie",
            "159753", "aaaaaa", "ginger", "princess", "joshua", "cheese", "amanda", "summer",
            "love", "ashley", "nicole", "chelsea", "biteme", "matthew", "access", "yankees",
            "987654321", "dallas", "austin", "thunder", "taylor", "matrix", "admin", "welcome",
            "qwerty123", "password1", "passw0rd", "login", "solo", "starwars", "whatever",
        )
    }
}

/**
 * A zxcvbn-style password strength estimator ("zxcvbn-lite").
 *
 * The password is decomposed into the cheapest-to-guess sequence of patterns: common passwords
 * (bundled 10k list, ranked), dictionary words (EFF list), the user's own inputs, with case and
 * l33t variations and reversals; keyboard walks (QWERTY); repeats; sequences (abc, 9753); years
 * and dates; and brute force over the password's character pool for everything else. The total
 * guess count is `k! × Π guesses(segment)` minimised over decompositions with k segments.
 *
 * [StrengthResult.crackTime] assumes an offline attack at 1e10 guesses/second against a fast,
 * unsalted hash — a deliberately pessimistic worst case. Void's own vault key is derived with
 * Argon2id, which makes guessing the master password many orders of magnitude slower.
 *
 * Word lists load lazily on first use. On Android call [init] once (e.g. in `Application`);
 * on the plain JVM call [install] or [useLoader]. Without either, the estimator tries the
 * current Android application and finally falls back to a small built-in list.
 */
object Strength {
    const val GUESSES_PER_SECOND = 1e10
    val LABELS = listOf("VERY WEAK", "WEAK", "FAIR", "STRONG", "VERY STRONG")

    /** log10(guesses) thresholds for scores 1, 2, 3, 4 (≈0.01 s, 100 s, 12 days, 300 years). */
    private val SCORE_THRESHOLDS = doubleArrayOf(8.0, 12.0, 16.0, 20.0)

    private const val MAX_ANALYZED = 64
    private const val MAX_WORD = 32
    private const val MAX_SEGMENTS = 12
    private const val WORD_GUESSES = 3888.0 // median rank in a 7,776-word list
    private val LOG2_10 = log2(10.0)

    @Volatile private var loader: ((String) -> InputStream?)? = null
    @Volatile private var data: StrengthData? = null

    /** Loads word lists from this app's assets (lazily, on first estimate). */
    fun init(context: Context) {
        val app = context.applicationContext
        useLoader { app.assets.open(it) }
    }

    /** Uses a custom asset loader (asset name → stream). Clears any loaded data. */
    fun useLoader(open: (String) -> InputStream?) {
        synchronized(this) { loader = open; data = null }
    }

    /** Installs pre-built word sets (tests, or callers that load lists themselves). */
    fun install(d: StrengthData) {
        synchronized(this) { data = d }
    }

    private fun data(): StrengthData = data ?: synchronized(this) {
        data ?: StrengthData.load(loader ?: defaultLoader()).also { data = it }
    }

    private fun defaultLoader(): (String) -> InputStream? {
        val app = runCatching {
            Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Context
        }.getOrNull()
        if (app != null) return { app.assets.open(it) }
        return { Strength::class.java.classLoader?.getResourceAsStream("assets/$it") }
    }

    // ------------------------------------------------------------------ public API

    /** Estimates the strength of [password]; [userInputs] (username, site, name…) are penalised. */
    fun estimate(password: String, userInputs: List<String> = emptyList()): StrengthResult {
        if (password.isEmpty()) return StrengthResult(0, 0.0, "instant", LABELS[0], null)
        val ctx = Ctx(data(), userTokens(userInputs), log2(cardinality(password).toDouble()))
        val period = period(password)
        val bits: Double
        val seq: List<Match>
        if (period < password.length && password.length > MAX_ANALYZED) {
            // A long exact repetition ("abcabc…"): guesses(base) × repetitions.
            val base = minimumGuesses(password.take(period).take(MAX_ANALYZED), ctx)
            bits = base.first + log2((password.length / period).toDouble())
            seq = listOf(Match(0, password.length - 1, Kind.REPEAT, bits))
        } else {
            // Long passwords are analysed in independent chunks to bound the cost.
            val chunks = password.chunked(MAX_ANALYZED).map { minimumGuesses(it, ctx) }
            bits = chunks.sumOf { it.first }
            seq = chunks.first().second
        }
        val log10 = bits / LOG2_10
        val score = SCORE_THRESHOLDS.count { log10 >= it }
        return StrengthResult(score, bits, crackTime(bits), LABELS[score], warning(password, seq, score))
    }

    /** Formats the offline crack time for a guess count of 2^[bits]. */
    fun crackTime(bits: Double): String {
        val seconds = 2.0.pow(bits) / GUESSES_PER_SECOND
        val minute = 60.0; val hour = 3600.0; val day = 86400.0
        val month = 2_629_746.0; val year = 31_556_952.0
        fun fmt(v: Double, unit: String, plural: String = unit + "s"): String {
            val n = v.toLong().coerceAtLeast(1)
            return "$n ${if (n == 1L) unit else plural}"
        }
        return when {
            seconds < 1 -> "instant"
            seconds < minute -> fmt(seconds, "second")
            seconds < hour -> fmt(seconds / minute, "minute")
            seconds < day -> fmt(seconds / hour, "hour")
            seconds < month -> fmt(seconds / day, "day")
            seconds < year -> fmt(seconds / month, "month")
            seconds < 100 * year -> fmt(seconds / year, "year")
            seconds < 100_000 * year -> fmt(seconds / (100 * year), "century", "centuries")
            else -> "eons"
        }
    }

    // ------------------------------------------------------------------ matching

    internal enum class Kind { COMMON, USER, WORD, SPATIAL, REPEAT, SEQUENCE, DATE, YEAR }

    /** A pattern covering password[i..j] (inclusive) that takes 2^[bits] guesses. */
    internal class Match(val i: Int, val j: Int, val kind: Kind, val bits: Double, val l33t: Boolean = false)

    private class Ctx(val data: StrengthData, val user: Map<String, Int>, val poolBits: Double) {
        /** Memoised guess counts of repeated base strings. */
        val baseBits = HashMap<String, Double>()
    }

    /** Returns (log2 guesses, chosen pattern sequence) for [pw] (≤ [MAX_ANALYZED] chars). */
    private fun minimumGuesses(pw: String, ctx: Ctx): Pair<Double, List<Match>> {
        val n = pw.length
        val byEnd = Array(n + 1) { ArrayList<Match>() }
        for (m in findMatches(pw, ctx)) byEnd[m.j + 1].add(m)

        val kMax = min(n, MAX_SEGMENTS)
        val inf = Double.POSITIVE_INFINITY
        val best = Array(kMax + 1) { DoubleArray(n + 1) { inf } }
        val backStart = Array(kMax + 1) { IntArray(n + 1) { -1 } }
        val backMatch = Array(kMax + 1) { arrayOfNulls<Match>(n + 1) }
        best[0][0] = 0.0

        for (j in 1..n) for (k in 1..kMax) {
            val prevRow = best[k - 1]
            for (m in byEnd[j]) {
                val prev = prevRow[m.i]
                if (prev == inf) continue
                val c = prev + floored(m.bits, m.j - m.i + 1, m.i == 0 && j == n)
                if (c < best[k][j]) { best[k][j] = c; backStart[k][j] = m.i; backMatch[k][j] = m }
            }
            for (i in 0 until j) {
                val prev = prevRow[i]
                if (prev == inf) continue
                val c = prev + floored((j - i) * ctx.poolBits, j - i, i == 0 && j == n)
                if (c < best[k][j]) { best[k][j] = c; backStart[k][j] = i; backMatch[k][j] = null }
            }
        }

        var bestK = 1
        var bestBits = inf
        var logFact = 0.0
        for (k in 1..kMax) {
            logFact += log2(k.toDouble())
            val v = best[k][n] + logFact
            if (v < bestBits) { bestBits = v; bestK = k }
        }
        val seq = ArrayList<Match>()
        var pos = n
        var k = bestK
        while (k > 0 && pos > 0) {
            backMatch[k][pos]?.let { seq.add(it) }
            pos = backStart[k][pos]
            k--
        }
        return bestBits to seq.asReversed()
    }

    /** Sub-matches get a floor so that splitting into many trivial pieces is not rewarded. */
    private fun floored(bits: Double, len: Int, whole: Boolean): Double =
        if (whole) max(bits, 0.0) else max(bits, if (len == 1) log2(10.0) else log2(50.0))

    private fun findMatches(pw: String, ctx: Ctx): List<Match> = buildList {
        dictionaryMatches(pw, ctx, this)
        spatialMatches(pw, this)
        repeatMatches(pw, ctx, this)
        sequenceMatches(pw, this)
        dateMatches(pw, this)
    }

    // ---- dictionary (common passwords, user inputs, EFF words), with case / l33t / reversal

    private val L33T: Map<Char, String> = mapOf(
        '4' to "a", '@' to "a", '8' to "b", '(' to "c", '{' to "c", '[' to "c", '<' to "c",
        '3' to "e", '6' to "g", '9' to "g", '1' to "il", '!' to "i", '|' to "il", '0' to "o",
        '$' to "s", '5' to "s", '7' to "t", '+' to "t", '%' to "x", '2' to "z",
    )

    private fun dictionaryMatches(pw: String, ctx: Ctx, out: MutableList<Match>) {
        val lower = pw.lowercase()
        val n = pw.length
        for (i in 0 until n) {
            for (j in i until min(n, i + MAX_WORD)) {
                val len = j - i + 1
                val whole = i == 0 && j == n - 1
                if (len < 3 && !whole) continue
                val token = lower.substring(i, j + 1)
                val original = pw.substring(i, j + 1)
                val caseBits = log2(uppercaseVariations(original))
                lookup(token, ctx)?.let { (kind, g) -> out += Match(i, j, kind, log2(g) + caseBits) }
                if (len >= 4) lookup(token.reversed(), ctx)?.let { (kind, g) ->
                    out += Match(i, j, kind, log2(g) + caseBits + 1.0)
                }
                if (token.any { it in L33T }) {
                    var bestL33t: Match? = null
                    for ((variant, subs) in unleet(token)) {
                        val (kind, g) = lookup(variant, ctx) ?: continue
                        val bits = log2(g) + caseBits + log2(l33tVariations(token, subs))
                        if (bestL33t == null || bits < bestL33t.bits) bestL33t = Match(i, j, kind, bits, l33t = true)
                    }
                    bestL33t?.let { out += it }
                }
            }
        }
    }

    /** Cheapest dictionary hit for an exact lowercase token: (kind, guesses). */
    private fun lookup(token: String, ctx: Ctx): Pair<Kind, Double>? {
        var best: Pair<Kind, Double>? = null
        fun offer(kind: Kind, g: Double) { if (best == null || g < best!!.second) best = kind to g }
        ctx.user[token]?.let { offer(Kind.USER, it.toDouble()) }
        ctx.data.commonRank[token]?.let { offer(Kind.COMMON, it.toDouble()) }
        if (token in ctx.data.words) offer(Kind.WORD, WORD_GUESSES)
        return best
    }

    /** All de-l33ted variants of [token] (capped), each with its substitution map. */
    private fun unleet(token: String): List<Pair<String, Map<Char, Char>>> {
        val chars = token.filter { it in L33T }.toSet().take(4)
        var acc = listOf(emptyMap<Char, Char>())
        for (c in chars) {
            acc = acc.flatMap { m -> listOf(m) + L33T.getValue(c).map { letter -> m + (c to letter) } }
            if (acc.size > 64) break
        }
        return acc.filter { it.isNotEmpty() }.map { subs ->
            String(CharArray(token.length) { k -> subs[token[k]] ?: token[k] }) to subs
        }
    }

    private fun l33tVariations(token: String, subs: Map<Char, Char>): Double {
        var v = 1.0
        for ((sub, letter) in subs) {
            val s = token.count { it == sub }
            val u = token.count { it == letter }
            v *= if (s == 0 || u == 0) 2.0 else (1..min(s, u)).sumOf { nCk(s + u, it) }
        }
        return v
    }

    private fun uppercaseVariations(word: String): Double {
        val letters = word.filter { it.isLetter() }
        val upper = letters.count { it.isUpperCase() }
        if (upper == 0) return 1.0
        val lower = letters.length - upper
        if (lower == 0 || (upper == 1 && (word.first().isUpperCase() || word.last().isUpperCase()))) return 2.0
        return (1..min(upper, lower)).sumOf { nCk(upper + lower, it) }
    }

    private fun userTokens(inputs: List<String>): Map<String, Int> {
        val ignore = setOf("www", "com", "net", "org", "http", "https", "mail", "gmail", "outlook", "hotmail", "yahoo")
        val out = LinkedHashMap<String, Int>()
        for (raw in inputs) {
            val s = raw.trim().lowercase()
            if (s.isEmpty()) continue
            val parts = listOf(s, s.substringBefore('@')) + s.split(Regex("[^\\p{L}\\p{N}]+"))
            for (p in parts) if (p.length >= 3 && p !in ignore) out.putIfAbsent(p, out.size + 1)
        }
        return out
    }

    // ---- keyboard walks

    private val KEY_ROWS = listOf(
        "`1234567890-=" to "~!@#$%^&*()_+",
        "qwertyuiop[]\\" to "QWERTYUIOP{}|",
        "asdfghjkl;'" to "ASDFGHJKL:\"",
        "zxcvbnm,./" to "ZXCVBNM<>?",
    )

    /** char → (row, col, shifted) */
    private val KEY_POS: Map<Char, Triple<Int, Int, Boolean>> = HashMap<Char, Triple<Int, Int, Boolean>>().apply {
        KEY_ROWS.forEachIndexed { r, (plain, shifted) ->
            plain.forEachIndexed { c, ch -> put(ch, Triple(r, c, false)) }
            shifted.forEachIndexed { c, ch -> put(ch, Triple(r, c, true)) }
        }
    }

    /** Direction from a to b if adjacent on a QWERTY keyboard (rows are staggered), else null. */
    private fun keyDirection(a: Char, b: Char): Int? {
        val (r1, c1) = KEY_POS[a] ?: return null
        val (r2, c2) = KEY_POS[b] ?: return null
        return when (r2 - r1) {
            0 -> if (c2 - c1 == 1) 0 else if (c2 - c1 == -1) 1 else null
            -1 -> if (c2 == c1) 2 else if (c2 == c1 + 1) 3 else null
            1 -> if (c2 == c1 - 1) 4 else if (c2 == c1) 5 else null
            else -> null
        }
    }

    private fun spatialMatches(pw: String, out: MutableList<Match>) {
        val starts = 47.0
        val degree = 4.6
        var i = 0
        while (i < pw.length - 2) {
            var j = i
            var turns = 0
            var lastDir = -1
            while (j + 1 < pw.length) {
                val dir = keyDirection(pw[j], pw[j + 1]) ?: break
                if (dir != lastDir) { turns++; lastDir = dir }
                j++
            }
            val len = j - i + 1
            if (len >= 3) {
                var g = 0.0
                for (l in 2..len) for (t in 1..min(turns, l - 1)) g += nCk(l - 1, t - 1) * starts * degree.pow(t)
                val seg = pw.substring(i, j + 1)
                val shifted = seg.count { KEY_POS[it]?.third == true }
                val unshifted = len - shifted
                if (shifted > 0) g *= if (unshifted == 0) 2.0 else (1..min(shifted, unshifted)).sumOf { nCk(len, it) }
                out += Match(i, j, Kind.SPATIAL, log2(g))
                i = j
            } else i++
        }
    }

    // ---- repeats ("aaaa", "abcabc")

    private fun repeatMatches(pw: String, ctx: Ctx, out: MutableList<Match>) {
        val n = pw.length
        for (i in 0 until n) {
            for (b in 1..(n - i) / 2) {
                var r = 1
                while (i + (r + 1) * b <= n && pw.regionMatches(i, pw, i + r * b, b)) r++
                if (r < 2 || r * b < 3) continue
                val base = pw.substring(i, i + b)
                if (b > 1 && (1 until b).any { p -> b % p == 0 && base.regionMatches(0, base, p, b - p) }) continue // not primitive
                val baseBits = if (b == 1) log2(cardinality(base).toDouble())
                else ctx.baseBits.getOrPut(base) { minimumGuesses(base, ctx).first }
                out += Match(i, i + r * b - 1, Kind.REPEAT, baseBits + log2(r.toDouble()))
            }
        }
    }

    // ---- sequences ("abcd", "9753", "ZYX")

    private fun sequenceMatches(pw: String, out: MutableList<Match>) {
        fun cls(c: Char) = when { c in 'a'..'z' -> 1; c in 'A'..'Z' -> 2; c in '0'..'9' -> 3; else -> 0 }
        var i = 0
        while (i < pw.length - 2) {
            val delta = pw[i + 1] - pw[i]
            val c = cls(pw[i])
            if (c == 0 || delta == 0 || abs(delta) > 3) { i++; continue }
            var j = i + 1
            while (j + 1 < pw.length && pw[j + 1] - pw[j] == delta && cls(pw[j + 1]) == c) j++
            if (cls(pw[j]) != c) { i++; continue }
            val len = j - i + 1
            if (len >= 3) {
                val first = pw[i]
                var base = when {
                    first in "aAzZ019" -> 4.0
                    c == 3 -> 10.0
                    else -> 26.0
                }
                if (delta < 0) base *= 2
                base *= abs(delta)
                out += Match(i, j, Kind.SEQUENCE, log2(base * len))
                i = j
            } else i++
        }
    }

    // ---- years and dates

    private val refYear: Int get() = Year.now().value
    private val YEAR = Regex("(?:19|20)\\d\\d")
    private val SEP_DATE = Regex("(?=(\\d{1,4})([\\s/\\\\_.-])(\\d{1,2})\\2(\\d{1,4}))")

    private fun yearSpace(y: Int) = max(abs(y - refYear), 20).toDouble()

    private fun dateMatches(pw: String, out: MutableList<Match>) {
        for (m in YEAR.findAll(pw)) {
            out += Match(m.range.first, m.range.last, Kind.YEAR, log2(yearSpace(m.value.toInt())))
        }
        // Separated: 1/2/1990, 1990-02-01, 01.02.90
        for (m in SEP_DATE.findAll(pw)) {
            val g = m.groups
            val a = g[1]!!.value; val b = g[3]!!.value; val c = g[4]!!.value
            val year = validDate(a, b, c) ?: continue
            val start = m.range.first
            val end = start + a.length + b.length + c.length + 1
            out += Match(start, end, Kind.DATE, log2(365.0 * yearSpace(year) * 4))
        }
        // Unseparated: 4..8 digit runs, e.g. 19900201, 010290, 1290
        val splits = mapOf(
            4 to listOf(1 to 2, 2 to 3), 5 to listOf(1 to 3, 2 to 3),
            6 to listOf(1 to 2, 2 to 4, 4 to 5), 7 to listOf(1 to 3, 2 to 3, 4 to 5, 4 to 6),
            8 to listOf(2 to 4, 4 to 6),
        )
        val n = pw.length
        for (i in 0 until n) for (len in 4..8) {
            val j = i + len
            if (j > n || !pw.substring(i, j).all { it.isDigit() }) continue
            val s = pw.substring(i, j)
            var bestYear: Int? = null
            for ((p, q) in splits.getValue(len)) {
                val y = validDate(s.substring(0, p), s.substring(p, q), s.substring(q)) ?: continue
                if (bestYear == null || abs(y - refYear) < abs(bestYear - refYear)) bestYear = y
            }
            bestYear?.let { out += Match(i, j - 1, Kind.DATE, log2(365.0 * yearSpace(it))) }
        }
    }

    /** If (a, b, c) forms a plausible day/month/year in some order, returns the year. */
    private fun validDate(a: String, b: String, c: String): Int? {
        fun year(s: String): Int? {
            val v = s.toIntOrNull() ?: return null
            return when (s.length) {
                2 -> if (v > 50) 1900 + v else 2000 + v
                4 -> v.takeIf { it in 1000..2050 }
                else -> null
            }
        }
        fun dm(x: String, y: String): Boolean {
            val d = x.toIntOrNull() ?: return false
            val m = y.toIntOrNull() ?: return false
            return x.length <= 2 && y.length <= 2 && d in 1..31 && m in 1..12
        }
        year(c)?.let { if (dm(a, b) || dm(b, a)) return it }
        year(a)?.let { if (dm(c, b) || dm(b, c)) return it }
        return null
    }

    // ------------------------------------------------------------------ helpers

    /** Size of the character pool [s] appears to be drawn from. */
    internal fun cardinality(s: String): Int {
        var lower = false; var upper = false; var digit = false; var symbol = false; var other = false
        for (c in s) when {
            c in 'a'..'z' -> lower = true
            c in 'A'..'Z' -> upper = true
            c in '0'..'9' -> digit = true
            c.code in 0x20..0x7e -> symbol = true
            else -> other = true
        }
        val pool = (if (lower) 26 else 0) + (if (upper) 26 else 0) + (if (digit) 10 else 0) +
            (if (symbol) 33 else 0) + (if (other) 100 else 0)
        return max(pool, 10)
    }

    /** Smallest p such that s is a whole repetition of its first p chars (s.length if none). */
    private fun period(s: String): Int {
        val pi = IntArray(s.length)
        for (i in 1 until s.length) {
            var k = pi[i - 1]
            while (k > 0 && s[i] != s[k]) k = pi[k - 1]
            if (s[i] == s[k]) k++
            pi[i] = k
        }
        val p = s.length - pi[s.length - 1]
        return if (s.length % p == 0) p else s.length
    }

    private fun nCk(n: Int, k: Int): Double {
        if (k < 0 || k > n) return 0.0
        var r = 1.0
        for (i in 1..k) r = r * (n - k + i) / i
        return r
    }

    private fun warning(pw: String, seq: List<Match>, score: Int): String? {
        if (score > 2) return null
        val whole = seq.singleOrNull()?.takeIf { it.i == 0 && it.j == pw.length - 1 }
        if (whole?.kind == Kind.COMMON) return if (whole.l33t) "Common password with predictable substitutions" else "Common password"
        val kinds = seq.map { it.kind }.toSet()
        return when {
            Kind.USER in kinds -> "Contains your username or site name"
            Kind.SPATIAL in kinds -> "Keyboard pattern"
            Kind.REPEAT in kinds -> "Repeated characters"
            Kind.SEQUENCE in kinds -> "Predictable sequence like abc or 123"
            Kind.DATE in kinds -> "Contains a date"
            Kind.YEAR in kinds -> "Contains a year"
            Kind.COMMON in kinds -> "Contains a common password"
            Kind.WORD in kinds -> "Contains a dictionary word"
            pw.length < 8 -> "Too short"
            else -> null
        }
    }
}
