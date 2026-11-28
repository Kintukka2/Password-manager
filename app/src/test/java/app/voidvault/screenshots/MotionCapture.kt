package app.voidvault.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.voidvault.VoidApp
import app.voidvault.ui.Route
import app.voidvault.ui.VoidRoot
import app.voidvault.vault.VaultItem
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Captures frame sequences (build/motion/<name>/NNN.png) for GIF previews of key animations. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-night-mdpi", application = VoidApp::class)
class MotionCapture {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = RuntimeEnvironment.getApplication() as VoidApp

    private fun frame(dir: File, n: Int) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File(dir, "%03d.png".format(n)).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun capture(name: String, frames: Int, stepMs: Long, onFrame: (Int) -> Unit = {}) {
        val dir = File("build/motion/$name").apply { deleteRecursively(); mkdirs() }
        for (i in 0 until frames) {
            onFrame(i)
            rule.mainClock.advanceTimeBy(stepMs)
            frame(dir, i)
        }
    }

    @Test fun lockAndUnlock() {
        val pw = "correct horse battery staple"
        runBlocking {
            app.vault.create(pw.toCharArray())
            app.vault.importItems(listOf("GitHub", "Google", "Figma", "Linear", "Netflix", "Proton", "Spotify").map {
                VaultItem(title = it, username = "me@proton.me", password = "x", urls = listOf("${it.lowercase()}.com"))
            })
            app.vault.lock()
        }
        rule.mainClock.autoAdvance = false
        rule.setContent { VoidRoot(app.vault) }
        // 0–2.4s: intro (particles converge, letters rise), then unlock and disperse
        capture("lock", frames = 78, stepMs = 50) { i ->
            if (i == 48) runBlocking { app.vault.unlock(pw.toCharArray()) }
        }
    }

    @Test fun generatorScramble() {
        runBlocking { app.vault.create("correct horse battery staple".toCharArray()) }
        rule.mainClock.autoAdvance = false
        rule.setContent { VoidRoot(app.vault, listOf(Route.Generator)) }
        capture("generator", frames = 40, stepMs = 40)
    }
}
