package app.voidvault.autofill

import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {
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
        val chrome = Requester.of("www.GitHub.com", "https", "com.android.chrome")
        assertEquals("github.com", chrome.webDomain)
        assertNull(chrome.appPackage)
        assertTrue(chrome.isBrowser)

        val webViewApp = Requester.of("accounts.google.com", "https", "com.evil.app")
        assertNull(webViewApp.webDomain)
        assertEquals("com.evil.app", webViewApp.appPackage)

        val chromeNoDomain = Requester.of(null, null, "org.mozilla.firefox")
        assertNull(chromeNoDomain.webDomain)
        assertNull(chromeNoDomain.appPackage)

        assertNull(Requester.of("example.com", "file", "com.android.chrome").webDomain)
        assertEquals("http", Requester.of("example.com", "http", "com.android.chrome").webScheme)
    }

    @Test fun browserWithoutDomainMatchesNothing() {
        val items = listOf(login("Chrome?", apps = listOf("com.android.chrome")), login("Google", urls = listOf("google.com")))
        assertTrue(LoginMatcher.rank(items, Requester.of(null, null, "com.android.chrome")).isEmpty())
    }

    @Test fun webMatching() {
        val items = listOf(
            login("GitHub", urls = listOf("https://github.com/login")),
            login("Gist", urls = listOf("https://gist.github.com")),
            login("Other", urls = listOf("https://gitlab.com")),
            VaultItem(id = "card", type = ItemType.CARD, title = "Card", urls = listOf("github.com")),
        )
        val ranked = LoginMatcher.rank(items, Requester.of("gist.github.com", "https", "com.android.chrome"))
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
        val ranked = LoginMatcher.rank(items, Requester.of(null, null, "com.netflix.mediaclient"))
        assertEquals(listOf("Netflix app", "Netflix legacy", "Netflix site"), ranked.map { it.item.title })
        assertEquals(listOf(MatchKind.APP_LINK, MatchKind.APP_LINK, MatchKind.HEURISTIC), ranked.map { it.kind })
    }

    @Test fun lastUsedBreaksTies() {
        val items = listOf(
            login("A", urls = listOf("example.com"), lastUsed = 10),
            login("B", urls = listOf("example.com"), lastUsed = 30),
            login("C", urls = listOf("example.com"), lastUsed = 20),
        )
        val ranked = LoginMatcher.rank(items, Requester.of("example.com", "https", "org.mozilla.firefox"))
        assertEquals(listOf("B", "C", "A"), ranked.map { it.item.title })
    }

    @Test fun heuristicNeedsMeaningfulLabel() {
        val items = listOf(login("Android", urls = listOf("https://android.com")), login("App", urls = listOf("https://app.com")))
        assertTrue(LoginMatcher.rank(items, Requester.of(null, null, "com.android.app.client")).isEmpty())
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
