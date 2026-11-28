package app.voidvault.autofill

import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveLogicTest {
    private val web = Requester.of("github.com", "https", "com.android.chrome")
    private val app = Requester.of(null, null, "com.netflix.mediaclient")

    @Test fun createsNewWebLogin() {
        val plan = SaveLogic.plan(emptyList(), CapturedLogin("octo", "s3cret", web, "github.com"), now = 100)
        plan as SavePlan.Create
        assertEquals(ItemType.LOGIN, plan.item.type)
        assertEquals("github.com", plan.item.title)
        assertEquals(listOf("https://github.com"), plan.item.urls)
        assertTrue(plan.item.androidApps.isEmpty())
        assertEquals("octo", plan.item.username)
        assertEquals("s3cret", plan.item.password)
    }

    @Test fun createsNewAppLoginWithLabel() {
        val plan = SaveLogic.plan(emptyList(), CapturedLogin("me", "pw", app, "Netflix"))
        plan as SavePlan.Create
        assertEquals("Netflix", plan.item.title)
        assertEquals(listOf("com.netflix.mediaclient"), plan.item.androidApps)
        assertTrue(plan.item.urls.isEmpty())
    }

    @Test fun updatesPasswordOfSameUsername() {
        val existing = VaultItem(id = "1", title = "GitHub", username = "Octo", password = "old", urls = listOf("github.com"))
        val other = VaultItem(id = "2", title = "GitHub work", username = "work", password = "w", urls = listOf("github.com"))
        val plan = SaveLogic.plan(listOf(other, existing), CapturedLogin("octo", "new", web, "github.com"), now = 5)
        plan as SavePlan.Update
        assertEquals("1", plan.item.id)
        assertEquals("new", plan.item.password)
        assertEquals("old", plan.item.history.first().password)
    }

    @Test fun differentUsernameCreates() {
        val existing = VaultItem(id = "1", title = "GitHub", username = "octo", password = "old", urls = listOf("github.com"))
        assertTrue(SaveLogic.plan(listOf(existing), CapturedLogin("someone", "pw", web, "github.com")) is SavePlan.Create)
    }

    @Test fun unchangedWhenSame() {
        val existing = VaultItem(id = "1", username = "octo", password = "pw", urls = listOf("github.com"))
        assertTrue(SaveLogic.plan(listOf(existing), CapturedLogin("octo", "pw", web, "github.com")) is SavePlan.Unchanged)
    }

    @Test fun heuristicMatchGetsLinked() {
        val existing = VaultItem(id = "1", username = "me", password = "pw", urls = listOf("netflix.com"))
        val plan = SaveLogic.plan(listOf(existing), CapturedLogin("me", "pw", app, "Netflix"))
        plan as SavePlan.Update
        assertEquals(listOf("com.netflix.mediaclient"), plan.item.androidApps)
        assertEquals("pw", plan.item.password)
    }

    @Test fun passwordOnlyUpdatesUnambiguousMatch() {
        val existing = VaultItem(id = "1", username = "me", password = "old", urls = listOf("github.com"))
        val plan = SaveLogic.plan(listOf(existing), CapturedLogin("", "new", web, "github.com"))
        assertTrue(plan is SavePlan.Update)
    }

    @Test fun neverLinksBrowser() {
        val item = VaultItem(id = "1", urls = listOf("github.com"))
        assertEquals(item, SaveLogic.withLinks(item, web))
        assertEquals(item, SaveLogic.withLinks(item, Requester.of(null, null, "com.android.chrome")))
    }
}
