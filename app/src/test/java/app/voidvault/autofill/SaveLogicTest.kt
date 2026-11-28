package app.voidvault.autofill

import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveLogicTest {
    private val chromeDigest = "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83"
    private val netflixDigest = "aa".repeat(32)
    private val device = SignerVerifier { pkg, hex ->
        (pkg == "com.android.chrome" && hex == chromeDigest) || (pkg == "com.netflix.mediaclient" && hex == netflixDigest)
    }
    private val web = Requester.of("github.com", "https", "com.android.chrome", device)
    private val httpWeb = Requester.of("github.com", "http", "com.android.chrome", device)
    private val app = Requester.of(null, null, "com.netflix.mediaclient", device, appSigner = netflixDigest)

    @Test fun createsNewWebLogin() {
        val plan = SaveLogic.plan(emptyList(), CapturedLogin("octo", "s3cret", web, "github.com"), device, now = 100)
        plan as SavePlan.Create
        assertEquals(ItemType.LOGIN, plan.item.type)
        assertEquals("github.com", plan.item.title)
        assertEquals(listOf("https://github.com"), plan.item.urls)
        assertTrue(plan.item.androidApps.isEmpty())
        assertEquals("octo", plan.item.username)
        assertEquals("s3cret", plan.item.password)
    }

    @Test fun createsNewAppLoginWithLabel() {
        val plan = SaveLogic.plan(emptyList(), CapturedLogin("me", "pw", app, "Netflix"), device)
        plan as SavePlan.Create
        assertEquals("Netflix", plan.item.title)
        assertEquals(listOf("com.netflix.mediaclient@$netflixDigest"), plan.item.androidApps)
        assertTrue(plan.item.urls.isEmpty())
    }

    @Test fun updatesPasswordOfSameUsername() {
        val existing = VaultItem(id = "1", title = "GitHub", username = "Octo", password = "old", urls = listOf("github.com"))
        val other = VaultItem(id = "2", title = "GitHub work", username = "work", password = "w", urls = listOf("github.com"))
        val plan = SaveLogic.plan(listOf(other, existing), CapturedLogin("octo", "new", web, "github.com"), device, now = 5)
        plan as SavePlan.Update
        assertEquals("1", plan.item.id)
        assertEquals("new", plan.item.password)
        assertEquals("old", plan.item.history.first().password)
    }

    @Test fun differentUsernameCreates() {
        val existing = VaultItem(id = "1", title = "GitHub", username = "octo", password = "old", urls = listOf("github.com"))
        assertTrue(SaveLogic.plan(listOf(existing), CapturedLogin("someone", "pw", web, "github.com"), device) is SavePlan.Create)
    }

    @Test fun unchangedWhenSame() {
        val existing = VaultItem(id = "1", username = "octo", password = "pw", urls = listOf("github.com"))
        assertTrue(SaveLogic.plan(listOf(existing), CapturedLogin("octo", "pw", web, "github.com"), device) is SavePlan.Unchanged)
    }

    @Test fun heuristicMatchNeverOverwrites() {
        val existing = VaultItem(id = "1", username = "me", password = "real", urls = listOf("netflix.com"))
        val lookalike = Requester.of(null, null, "com.x.netflix", device, appSigner = "ee".repeat(32))
        val plan = SaveLogic.plan(listOf(existing), CapturedLogin("me", "phished", lookalike, "Netflix"), device)
        plan as SavePlan.Create
        assertEquals("phished", plan.item.password)
        assertEquals(listOf("com.x.netflix@" + "ee".repeat(32)), plan.item.androidApps)
    }

    @Test fun verifiedAppLinkUpdates() {
        val existing = VaultItem(id = "1", username = "me", password = "old", androidApps = listOf("com.netflix.mediaclient@$netflixDigest"))
        val plan = SaveLogic.plan(listOf(existing), CapturedLogin("me", "new", app, "Netflix"), device)
        plan as SavePlan.Update
        assertEquals(existing.androidApps, plan.item.androidApps)
    }

    @Test fun insecurePageNeverOverwritesHttpsItem() {
        val existing = VaultItem(id = "1", username = "octo", password = "real", urls = listOf("https://github.com"))
        val plan = SaveLogic.plan(listOf(existing), CapturedLogin("octo", "x", httpWeb, "github.com"), device)
        plan as SavePlan.Create
        assertEquals(listOf("http://github.com"), plan.item.urls)
    }

    @Test fun linkToPinsSignerAndReplacesLegacy() {
        val item = VaultItem(id = "1", androidApps = listOf("com.netflix.mediaclient", "other.app"))
        val linked = SaveLogic.linkTo(item, app)
        assertEquals(listOf("other.app", "com.netflix.mediaclient@$netflixDigest"), linked.androidApps)
        assertEquals(linked, SaveLogic.linkTo(linked, app))
    }

    @Test fun passwordOnlyUpdatesUnambiguousMatch() {
        val existing = VaultItem(id = "1", username = "me", password = "old", urls = listOf("github.com"))
        val plan = SaveLogic.plan(listOf(existing), CapturedLogin("", "new", web, "github.com"), device)
        assertTrue(plan is SavePlan.Update)
    }

    @Test fun neverLinksBrowser() {
        val item = VaultItem(id = "1", urls = listOf("github.com"))
        assertEquals(item, SaveLogic.linkTo(item, web))
        assertEquals(item, SaveLogic.linkTo(item, Requester.of(null, null, "com.android.chrome", device)))
    }
}
