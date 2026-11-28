package app.voidvault.autofill

import app.voidvault.vault.Domains
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import java.util.Locale

/** Who is asking for credentials. */
data class Requester(
    /** Site the form belongs to, only set when it comes from a trusted browser. */
    val webDomain: String? = null,
    val webScheme: String? = null,
    /** Package of the app showing the form (the browser itself for web forms). */
    val packageName: String? = null,
) {
    val isBrowser: Boolean get() = packageName != null && Browsers.isBrowser(packageName)
    val isWeb: Boolean get() = webDomain != null

    /** App package to match or link logins to; never a browser. */
    val appPackage: String? get() = packageName?.takeUnless { isWeb || isBrowser }

    companion object {
        /**
         * Web domains are only trusted from browsers: any other app hosting a WebView can load a real
         * site and read what gets filled into it, so those requests are matched by package instead.
         */
        fun of(webDomain: String?, webScheme: String?, packageName: String?): Requester {
            val scheme = webScheme?.lowercase(Locale.ROOT)
            val usableDomain = webDomain?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.")
                ?.takeIf { it.isNotEmpty() && it.contains('.') }
                ?.takeIf { scheme == null || scheme == "https" || scheme == "http" }
            val trusted = packageName != null && Browsers.isBrowser(packageName)
            return Requester(
                webDomain = if (trusted) usableDomain else null,
                webScheme = if (trusted && usableDomain != null) scheme else null,
                packageName = packageName,
            )
        }
    }
}

enum class MatchKind(val score: Int) { APP_LINK(3), DOMAIN(2), HEURISTIC(1) }

data class Match(val item: VaultItem, val kind: MatchKind, val exactHost: Boolean = false)

object Browsers {
    private val packages = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
        "org.chromium.chrome", "com.google.android.apps.chrome",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.fennec_aurora",
        "org.mozilla.focus", "org.mozilla.klar", "org.mozilla.reference.browser", "org.torproject.torbrowser",
        "io.github.forkmaintainers.iceraven", "us.spotco.fennec_dos", "org.gnu.icecat",
        "com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly",
        "com.microsoft.emmx", "com.microsoft.emmx.beta", "com.microsoft.emmx.dev",
        "com.opera.browser", "com.opera.browser.beta", "com.opera.mini.native", "com.opera.gx",
        "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta",
        "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.vivaldi.browser.snapshot",
        "com.kiwibrowser.browser", "com.ecosia.android", "app.vanadium.browser", "org.bromite.bromite",
        "org.cromite.cromite", "com.yandex.browser", "com.yandex.browser.beta", "com.UCMobile.intl",
        "com.mi.globalbrowser", "com.huawei.browser", "com.qwant.liberty", "mark.via.gp",
        "com.naver.whale", "com.cloudmosa.puffinFree", "com.stoutner.privacybrowser.standard",
        "app.cromite", "net.waterfox.android.release",
    )

    fun isBrowser(pkg: String): Boolean = pkg in packages
}

object PackageLabels {
    private val stop = setOf(
        "com", "org", "net", "io", "co", "de", "uk", "us", "fr", "eu", "me", "app", "apps", "android",
        "mobile", "client", "clients", "mediaclient", "main", "prod", "production", "release", "free",
        "lite", "pro", "beta", "debug", "www", "phone", "tablet", "official", "global", "intl",
        "international", "launcher", "activity", "ui", "core", "base", "full", "paid", "plus",
    )

    /** Meaningful labels of a package name, e.g. com.netflix.mediaclient → [netflix]. */
    fun meaningful(pkg: String): List<String> =
        pkg.lowercase(Locale.ROOT).split('.', '_')
            .map { it.filter { c -> c.isLetterOrDigit() } }
            .filter { it.length >= 3 && it !in stop && !it.all(Char::isDigit) }

    /** First label of a host's registrable domain, e.g. accounts.google.com → google. */
    fun siteLabel(url: String): String? = Domains.host(url)?.let { Domains.registrable(it) }?.substringBefore('.')?.takeIf { it.isNotEmpty() }

    /** Best-effort human label for an app we cannot look up ("com.netflix.mediaclient" → "Netflix"). */
    fun guessAppLabel(pkg: String): String =
        meaningful(pkg).firstOrNull()?.replaceFirstChar { it.titlecase(Locale.ROOT) } ?: pkg
}

object LoginMatcher {
    private const val ANDROID_APP_SCHEME = "androidapp://"

    /** Packages an item is linked to, including Bitwarden-style androidapp:// URLs. */
    fun linkedApps(item: VaultItem): Set<String> =
        (item.androidApps + item.urls.filter { it.startsWith(ANDROID_APP_SCHEME, ignoreCase = true) }
            .map { it.substring(ANDROID_APP_SCHEME.length).trim('/') })
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()

    private fun webUrls(item: VaultItem) = item.urls.filterNot { it.startsWith(ANDROID_APP_SCHEME, ignoreCase = true) }

    fun matchOf(item: VaultItem, req: Requester): Match? {
        if (item.type != ItemType.LOGIN) return null
        val domain = req.webDomain
        if (domain != null) {
            val urls = webUrls(item)
            if (urls.none { Domains.matches(it, domain) }) return null
            val exact = urls.any { Domains.host(it) == domain }
            return Match(item, MatchKind.DOMAIN, exact)
        }
        val pkg = req.appPackage?.lowercase(Locale.ROOT) ?: return null
        if (pkg in linkedApps(item)) return Match(item, MatchKind.APP_LINK, true)
        val labels = PackageLabels.meaningful(pkg).toSet()
        if (labels.isEmpty()) return null
        val hit = webUrls(item).any { url -> PackageLabels.siteLabel(url)?.let { it in labels } == true }
        return if (hit) Match(item, MatchKind.HEURISTIC) else null
    }

    /** Ranked matches: app link > domain > heuristic; exact host first; then most recently used. */
    fun rank(items: List<VaultItem>, req: Requester): List<Match> =
        items.mapNotNull { matchOf(it, req) }.sortedWith(
            compareByDescending<Match> { it.kind.score }
                .thenByDescending { it.exactHost }
                .thenByDescending { it.item.lastUsedAt }
                .thenBy { it.item.title.lowercase(Locale.ROOT) },
        )

    /** Free-text filter for the manual picker. */
    fun search(items: List<VaultItem>, query: String): List<VaultItem> {
        val logins = items.filter { it.type == ItemType.LOGIN }
        val q = query.trim().lowercase(Locale.ROOT)
        val sorted = logins.sortedWith(compareByDescending<VaultItem> { it.lastUsedAt }.thenBy { it.title.lowercase(Locale.ROOT) })
        if (q.isEmpty()) return sorted
        return sorted.filter { item ->
            item.title.lowercase(Locale.ROOT).contains(q) ||
                item.username.lowercase(Locale.ROOT).contains(q) ||
                item.urls.any { it.lowercase(Locale.ROOT).contains(q) } ||
                item.tags.any { it.lowercase(Locale.ROOT).contains(q) }
        }
    }
}
