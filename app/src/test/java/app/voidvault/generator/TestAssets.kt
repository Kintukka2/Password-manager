package app.voidvault.generator

import java.io.File

/** Loads bundled assets from the module source tree (unit tests run with the module as cwd). */
object TestAssets {
    private fun file(name: String): File =
        listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.exists() }

    val words: List<String> by lazy { file(Wordlist.ASSET).inputStream().use(Wordlist::read) }

    fun installStrength() = Strength.useLoader { file(it).inputStream() }
}
