package app.voidvault.audit

import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthAnalyzerTest {
    private val now = 1_700_000_000_000L
    private val day = 24 * 60 * 60 * 1000L
    private val strong: (String) -> Int = { if (it.length >= 12) 4 else 0 }

    private fun login(id: String, pw: String, url: String = "https://example.org", totp: String = "", age: Long = 0) =
        VaultItem(id = id, title = id, password = pw, urls = listOf(url), totp = totp, passwordUpdatedAt = now - age)

    @Test fun emptyVaultScores100() {
        val r = HealthAnalyzer.analyze(emptyList(), now = now)
        assertEquals(100, r.score); assertEquals(0, r.totalLogins)
        val notesOnly = HealthAnalyzer.analyze(listOf(VaultItem(type = ItemType.NOTE, title = "n", notes = "x")), now = now, strength = strong)
        assertEquals(100, notesOnly.score)
    }

    @Test fun healthyVaultScores100() {
        val items = listOf(login("a", "unique-strong-1"), login("b", "unique-strong-2"))
        val r = HealthAnalyzer.analyze(items, now = now, strength = strong)
        assertEquals(100, r.score); assertEquals(2, r.totalLogins)
    }

    @Test fun categoriesAndScore() {
        val items = listOf(
            login("weak", "short"),
            login("r1", "shared-password-xyz"), login("r2", "shared-password-xyz"),
            login("old", "old-but-strong-pw", age = 400 * day),
            login("gh", "github-strong-pass", url = "https://github.com/login"),
            login("gh2fa", "github-strong-pass2", url = "https://github.com", totp = "JBSWY3DPEHPK3PXP"),
            login("breached", "breached-strong-pw"),
            VaultItem(id = "card", type = ItemType.CARD, title = "Visa"),
            login("nopw", ""),
        )
        val r = HealthAnalyzer.analyze(items, breachCounts = mapOf("breached" to 12, "r1" to 0), now = now, strength = strong)
        assertEquals(8, r.totalLogins)
        assertEquals(listOf("weak"), r.weak.map { it.id })
        assertEquals(listOf(listOf("r1", "r2")), r.reused.map { g -> g.map { it.id } })
        assertEquals(listOf("old"), r.old.map { it.id })
        assertEquals(listOf("gh"), r.missing2fa.map { it.id })
        assertEquals(listOf("breached"), r.breached.map { it.id })
        // 7 audited logins (one has no password): 100 − (40·1 + 25·2 + 20·1 + 8·1 + 7·1)/7 = 82.14 → 82
        assertEquals(82, r.score)
    }

    @Test fun worstCaseScoresZero() {
        val items = (1..4).map { login("i$it", "123", url = "https://google.com", age = 999 * day) }
        val r = HealthAnalyzer.analyze(items, breachCounts = items.associate { it.id to 5 }, now = now, strength = strong)
        assertEquals(0, r.score)
    }

    @Test fun twoFactorSiteMatching() {
        assertTrue(TwoFactorSites.supports(listOf("https://accounts.google.com/x")))
        assertTrue(TwoFactorSites.supports(listOf("www.amazon.co.uk")))
        assertTrue(!TwoFactorSites.supports(listOf("https://my-local-forum.example")))
    }

    @Test fun pwnedRangeParsingAndScanDedupes() = runBlocking {
        val hash = PwnedPasswords.sha1Hex("password")
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", hash)
        val parsed = PwnedPasswords.parseRange("1E4C9B93F3F0682250B6CF8331B7EE68FD8:3861493\r\nFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF:0\r\n")
        assertEquals(mapOf("1E4C9B93F3F0682250B6CF8331B7EE68FD8" to 3861493), parsed)

        val requested = mutableListOf<String>()
        val original = PwnedPasswords.fetchRange
        PwnedPasswords.fetchRange = { prefix ->
            requested += prefix
            if (prefix == "5BAA6") "1E4C9B93F3F0682250B6CF8331B7EE68FD8:42\nABC:0" else "0000000000000000000000000000000000A:0"
        }
        try {
            assertEquals(42, PwnedPasswords.count("password"))
            requested.clear()
            val items = listOf(login("a", "password"), login("b", "password"), login("c", "something-else"), login("d", ""))
            var lastProgress = 0 to 0
            val counts = PwnedPasswords.scan(items) { d, t -> lastProgress = d to t }
            assertEquals(mapOf("a" to 42, "b" to 42, "c" to 0), counts)
            assertEquals(2, requested.size) // deduped by password
            assertTrue(requested.all { it.length == 5 })
            assertEquals(2 to 2, lastProgress)
        } finally {
            PwnedPasswords.fetchRange = original
        }
    }
}
