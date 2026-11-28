package app.voidvault.autofill

import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {
    private val chromeDigest = "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83"
    private val netflixDigest = "aa".repeat(32)
    private val evilDigest = "ee".repeat(32)

    /** Pretends exactly these (package, digest) pairs are installed. */
    private fun installed(vararg pairs: Pair<String, String>) = SignerVerifier { pkg, hex -> (pkg to hex) in pairs.toSet() }
    private val device = installed(
        "com.android.chrome" to chromeDigest,
        "org.mozilla.firefox" to "a78b62a5165b4494b2fead9e76a280d22d937fee6251aece599446b2ea319b04",
        "com.netflix.mediaclient" to netflixDigest,
    )
    private fun req(domain: String?, scheme: String?, pkg: String?) = Requester.of(domain, scheme, pkg, device)
    private fun login(title: String, urls: List<String> = emptyList(), apps: List<String> = emptyList(), user: String = "me", lastUsed: Long = 0) =
        VaultItem(id = title, title = title, username = user, password = "pw-$title", urls = urls, androidApps = apps, lastUsedAt = lastUsed)

    @Test fun packageLabels() {
        assertEquals(listOf("netflix"), PackageLabels.meaningful("com.netflix.mediaclient"))
        assertEquals(listOf("github"), PackageLabels.meaningful("com.github.android"))
        assertEquals(listOf("google", "youtube"), PackageLabels.meaningful("com.google.android.youtube"))
        assertEquals(listOf("spotify", "music"), PackageLabels.meaningful("com.spotify.music"))
        assertEquals(emptyList<String>(), PackageLabels.meaningful("com.android.app"))
        assertEquals("google", PackageLabels.siteLabel("https://accounts.google.com/login"))
        assertEquals("bbc", PackageLabels.siteLabel("www.bbc.co.uk"))
        assertEquals("Netflix", PackageLabels.guessAppLabel("com.netflix.mediaclient"))
    }

    @Test fun requesterTrustsDomainsOnlyFromBrowsers() {
        val chrome = req("www.GitHub.com", "https", "com.android.chrome")
        assertEquals("github.com", chrome.webDomain)
        assertNull(chrome.appPackage)
        assertTrue(chrome.isBrowser)

        val webViewApp = req("accounts.google.com", "https", "com.evil.app")
        assertNull(webViewApp.webDomain)
        assertEquals("com.evil.app", webViewApp.appPackage)

        val chromeNoDomain = req(null, null, "org.mozilla.firefox")
        assertNull(chromeNoDomain.webDomain)
        assertNull(chromeNoDomain.appPackage)

        assertNull(req("example.com", "file", "com.android.chrome").webDomain)
        assertEquals("http", req("example.com", "http", "com.android.chrome").webScheme)
    }

    @Test fun browserTrustRequiresPinnedSigner() {
        // Same package name, wrong certificate: a sideloaded fake Chrome is just an app.
        val fake = Requester.of("github.com", "https", "com.android.chrome", installed("com.android.chrome" to evilDigest))
        assertNull(fake.webDomain)
        assertNull(fake.appPackage) // and, being named like a browser, it is never linked either
        // Unpinned browsers never get their web domain trusted.
        assertNull(Requester.of("github.com", "https", "com.kiwibrowser.browser", SignerVerifier { _, _ -> true }).webDomain)
        assertEquals("github.com", req("github.com", "https", "com.android.chrome").webDomain)
    }

    @Test fun appLinkPinnedToSigner() {
        val pinned = login("Pinned", apps = listOf("com.netflix.mediaclient@${netflixDigest.uppercase()}"))
        val legacy = login("Legacy", apps = listOf("com.netflix.mediaclient"))
        val wrongSigner = login("Wrong", apps = listOf("com.netflix.mediaclient@$evilDigest"), urls = listOf("netflix.com"))
        val malformed = login("Malformed", apps = listOf("com.netflix.mediaclient@nothex"))
        val ranked = LoginMatcher.rank(listOf(pinned, legacy, wrongSigner, malformed), req(null, null, "com.netflix.mediaclient"), device)
        assertEquals(setOf("Pinned", "Legacy"), ranked.map { it.item.title }.toSet())
        assertTrue(ranked.all { it.kind == MatchKind.APP_LINK })
    }

    @Test fun heuristicNeedsConfirmation() {
        val paypal = login("PayPal", urls = listOf("https://paypal.com"))
        val m = LoginMatcher.matchOf(paypal, req(null, null, "com.x.paypal"), device)!!
        assertEquals(MatchKind.HEURISTIC, m.kind)
        assertTrue(m.needsConfirmation)
    }

    @Test fun httpDowngradeNeedsConfirmation() {
        val item = login("Site", urls = listOf("https://example.com/login"))
        val insecure = LoginMatcher.matchOf(item, req("example.com", "http", "com.android.chrome"), device)!!
        assertTrue(insecure.insecure && insecure.needsConfirmation)
        val secure = LoginMatcher.matchOf(item, req("example.com", "https", "com.android.chrome"), device)!!
        assertFalse(secure.needsConfirmation)
        val httpItem = login("Old", urls = listOf("http://example.com"))
        assertFalse(LoginMatcher.matchOf(httpItem, req("example.com", "http", "com.android.chrome"), device)!!.insecure)
    }

    @Test fun appLinkCodec() {
        assertEquals(AppLink("com.a.b", "ab".repeat(32)), AppLink.parse("com.A.b@" + "AB:".repeat(31) + "AB"))
        assertEquals(AppLink("com.a.b"), AppLink.parse("androidapp://com.a.b"))
        assertEquals("com.a.b@" + "ab".repeat(32), AppLink("com.a.b", "ab".repeat(32)).encode())
    }

    @Test fun browserWithoutDomainMatchesNothing() {
        val items = listOf(login("Chrome?", apps = listOf("com.android.chrome")), login("Google", urls = listOf("google.com")))
        assertTrue(LoginMatcher.rank(items, req(null, null, "com.android.chrome"), device).isEmpty())
    }

    @Test fun webMatching() {
        val items = listOf(
            login("GitHub", urls = listOf("https://github.com/login")),
            login("Gist", urls = listOf("https://gist.github.com")),
            login("Other", urls = listOf("https://gitlab.com")),
            VaultItem(id = "card", type = ItemType.CARD, title = "Card", urls = listOf("github.com")),
        )
        val ranked = LoginMatcher.rank(items, req("gist.github.com", "https", "com.android.chrome"), device)
        assertEquals(listOf("Gist", "GitHub"), ranked.map { it.item.title })
        assertTrue(ranked.all { it.kind == MatchKind.DOMAIN })
        assertTrue(ranked.first().exactHost)
    }

    @Test fun appMatchingAndRanking() {
        val items = listOf(
            login("Netflix site", urls = listOf("https://www.netflix.com"), lastUsed = 50),
            login("Netflix app", apps = listOf("com.netflix.mediaclient"), lastUsed = 1),
            login("Netflix legacy", urls = listOf("androidapp://com.netflix.mediaclient")),
            login("Unrelated", urls = listOf("https://example.com"), lastUsed = 999),
        )
        val ranked = LoginMatcher.rank(items, req(null, null, "com.netflix.mediaclient"), device)
        assertEquals(listOf("Netflix app", "Netflix legacy", "Netflix site"), ranked.map { it.item.title })
        assertEquals(listOf(MatchKind.APP_LINK, MatchKind.APP_LINK, MatchKind.HEURISTIC), ranked.map { it.kind })
    }

    @Test fun lastUsedBreaksTies() {
        val items = listOf(
            login("A", urls = listOf("example.com"), lastUsed = 10),
            login("B", urls = listOf("example.com"), lastUsed = 30),
            login("C", urls = listOf("example.com"), lastUsed = 20),
        )
        val ranked = LoginMatcher.rank(items, req("example.com", "https", "org.mozilla.firefox"), device)
        assertEquals(listOf("B", "C", "A"), ranked.map { it.item.title })
    }

    @Test fun heuristicNeedsMeaningfulLabel() {
        val items = listOf(login("Android", urls = listOf("https://android.com")), login("App", urls = listOf("https://app.com")))
        assertTrue(LoginMatcher.rank(items, req(null, null, "com.android.app.client"), device).isEmpty())
    }

    @Test fun search() {
        val items = listOf(
            login("GitHub", urls = listOf("github.com"), user = "octo", lastUsed = 1),
            login("Bank", user = "jane", lastUsed = 5),
            VaultItem(id = "n", type = ItemType.NOTE, title = "GitHub recovery codes"),
        )
        assertEquals(listOf("Bank", "GitHub"), LoginMatcher.search(items, "").map { it.title })
        assertEquals(listOf("GitHub"), LoginMatcher.search(items, "OCTO").map { it.title })
        assertEquals(listOf("GitHub"), LoginMatcher.search(items, "github").map { it.title })
        assertFalse(LoginMatcher.search(items, "recovery").any())
    }
}
