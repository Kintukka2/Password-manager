package app.voidvault.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.voidvault.VoidApp
import app.voidvault.review.FakeHardware
import app.voidvault.ui.Route
import app.voidvault.ui.VoidRoot
import app.voidvault.ui.screens.HealthKind
import app.voidvault.vault.CardData
import app.voidvault.vault.HistoryEntry
import app.voidvault.vault.ItemType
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

/**
 * Renders real screens with Robolectric native graphics into build/screenshots/ (Pixel-sized).
 * Run: ./gradlew :app:testDebugUnitTest --tests 'app.voidvault.screenshots.*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-night-xxhdpi", application = VoidApp::class)
class Screenshots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as VoidApp
    private val day = 86_400_000L

    private fun seed(empty: Boolean = false) = runBlocking {
        app.vault.create("correct horse battery staple".toCharArray())
        if (empty) return@runBlocking
        val now = System.currentTimeMillis()
        val items = listOf(
            VaultItem(title = "GitHub", username = "octo.dev@proton.me", password = "x7#Kp2!vQz9@Lm4\$wR8n", urls = listOf("https://github.com"), totp = "otpauth://totp/GitHub:octo?secret=JBSWY3DPEHPK3PXP&issuer=GitHub", favorite = true, lastUsedAt = now - 3_600_000, tags = listOf("dev", "work"),
                history = listOf(HistoryEntry("oldGithubPass2023!", now - 200 * day))),
            VaultItem(title = "Google", username = "me@gmail.com", password = "Sunset-Velvet-Orbit-42", urls = listOf("accounts.google.com"), totp = "JBSWY3DPEHPK3PXQ", lastUsedAt = now - 7_200_000),
            VaultItem(title = "Netflix", username = "me@gmail.com", password = "password123", urls = listOf("netflix.com"), passwordUpdatedAt = now - 800 * day),
            VaultItem(title = "Spotify", username = "me@gmail.com", password = "password123", urls = listOf("spotify.com"), lastUsedAt = now - 86_000_000),
            VaultItem(title = "Amazon", username = "me@gmail.com", password = "Tr0ub4dor&3", urls = listOf("amazon.com"), passwordUpdatedAt = now - 420 * day),
            VaultItem(title = "Arc'teryx", username = "me@gmail.com", password = "Kq9!rT2#mZ8@pL5", urls = listOf("arcteryx.com")),
            VaultItem(title = "Binance", username = "me@gmail.com", password = "Zw8\$Jm3!Qx6#Nb1@Vr", urls = listOf("binance.com"), totp = "JBSWY3DPEHPK3PXR"),
            VaultItem(title = "Discord", username = "voidwalker", password = "letmein2020", urls = listOf("discord.com")),
            VaultItem(title = "Figma", username = "me@studio.design", password = "Glass-Harbor-Quiet-Ember-7", urls = listOf("figma.com"), favorite = true),
            VaultItem(title = "Linear", username = "me@studio.design", password = "Hf4%Lp9!Wd2@", urls = listOf("linear.app")),
            VaultItem(type = ItemType.CARD, title = "Revolut Metal", card = CardData("D. VOID", "4539148803436467", "08/29", "321", "4821"), favorite = true),
            VaultItem(type = ItemType.NOTE, title = "Wi-Fi · Home", notes = "SSID: void-5G\nKey: obsidian-lantern-miles"),
            VaultItem(title = "Proton", username = "octo.dev@proton.me", password = "Bv7#Qe2!Ln9\$Tx4@Mk", urls = listOf("proton.me"), totp = "JBSWY3DPEHPK3PXS"),
            VaultItem(title = "Vercel", username = "octo-dev", password = "Pq3!Zr8#Wm1@", urls = listOf("vercel.com")),
            VaultItem(title = "X", username = "@void", password = "qwerty", urls = listOf("x.com")),
        )
        app.vault.importItems(items)
    }

    private fun shot(name: String, settleMs: Long = 2600, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent(content)
        // advance in frames so frame-driven animations (particles, reveals) progress
        var t = 0L
        while (t < settleMs) { rule.mainClock.advanceTimeBy(16); t += 16 }
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screenshots").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun firstId(title: String) = app.vault.vault!!.items.first { it.title == title }.id

    @Test fun s01_onboarding() { shot("01_onboarding", 3000) { VoidRoot(app.vault) } }

    @Test fun s02_lock() { seed(); app.vault.lock(); shot("02_lock", 3200) { VoidRoot(app.vault) } }

    @Test fun s03_vault() { seed(); shot("03_vault") { VoidRoot(app.vault) } }

    @Test fun s04_detail() {
        seed()
        shot("04_detail") { VoidRoot(app.vault, listOf(Route.Vault, Route.Detail(firstId("GitHub")))) }
    }

    @Test fun s05_card() {
        seed()
        shot("05_card") { VoidRoot(app.vault, listOf(Route.Vault, Route.Detail(firstId("Revolut Metal")))) }
    }

    @Test fun s06_generator() { seed(); shot("06_generator", 3000) { VoidRoot(app.vault, listOf(Route.Generator)) } }

    @Test fun s07_health() {
        seed()
        runBlocking { app.vault.recordBreachScan(mapOf(firstId("Netflix") to 3_861_401, firstId("X") to 10_713_794, firstId("GitHub") to 0)) }
        shot("07_health", 3200) { VoidRoot(app.vault, listOf(Route.Health)) }
    }

    @Test fun s08_health_list() {
        seed()
        shot("08_health_reused") { VoidRoot(app.vault, listOf(Route.Health, Route.HealthList(HealthKind.REUSED))) }
    }

    @Test fun s09_settings() { seed(); shot("09_settings") { VoidRoot(app.vault, listOf(Route.Settings)) } }

    @Test fun s10_edit() { seed(); shot("10_edit") { VoidRoot(app.vault, listOf(Route.Vault, Route.Edit(null, ItemType.LOGIN))) } }

    @Test fun s11_empty() { seed(empty = true); shot("11_empty") { VoidRoot(app.vault) } }

    // ---- stress: small phone + 130% system font

    @Config(qualifiers = "w360dp-h760dp-night-xxhdpi")
    @Test fun s12_small_large_font_vault() { RuntimeEnvironment.setFontScale(1.3f); seed(); shot("12_small_bigfont_vault") { VoidRoot(app.vault) } }

    @Config(qualifiers = "w360dp-h760dp-night-xxhdpi")
    @Test fun s13_small_large_font_detail() {
        RuntimeEnvironment.setFontScale(1.3f); seed()
        shot("13_small_bigfont_detail") { VoidRoot(app.vault, listOf(Route.Vault, Route.Detail(firstId("GitHub")))) }
    }

    @Config(qualifiers = "w360dp-h760dp-night-xxhdpi")
    @Test fun s14_small_large_font_lock() { RuntimeEnvironment.setFontScale(1.3f); seed(); app.vault.lock(); shot("14_small_bigfont_lock", 3200) { VoidRoot(app.vault) } }

    @Test fun s15_new_sheet() {
        seed()
        shot("15_generator_words") { VoidRoot(app.vault, listOf(Route.Generator)) }
    }

    @Test fun s16_lock_pin() {
        seed()
        app.vault.pinWrapperFactory = { FakeHardware() }
        runBlocking { app.vault.enablePin("482916".toCharArray()) }
        app.vault.lock()
        shot("16_lock_pin", 3000) { VoidRoot(app.vault) }
    }
}
