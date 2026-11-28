package app.voidvault.generator

import android.content.Context
import java.io.InputStream

/** The EFF large wordlist (7,776 words, CC BY 3.0 US), loaded once from assets. */
object Wordlist {
    const val ASSET = "eff_large_wordlist.txt"

    @Volatile private var cached: List<String>? = null

    /** Returns the cached word list, loading it from `assets/eff_large_wordlist.txt` on first use. */
    fun get(context: Context): List<String> =
        cached ?: synchronized(this) {
            cached ?: context.applicationContext.assets.open(ASSET).use(::read).also { cached = it }
        }

    /** Reads a one-word-per-line list, skipping blanks. Also accepts the "11111\tword" dice format. */
    fun read(stream: InputStream): List<String> =
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.map { it.trim().substringAfter('\t').trim() }.filter { it.isNotEmpty() }.toList()
        }
}
