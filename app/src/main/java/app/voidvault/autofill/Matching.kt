package app.voidvault.autofill

import app.voidvault.vault.Domains
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import java.util.Locale

/** Answers "is [pkg] installed and signed by the certificate with this SHA-256?". */
fun interface SignerVerifier {
    fun matches(pkg: String, sha256Hex: String): Boolean

    companion object {
        /** Verifies nothing: no browser is trusted and digest-pinned links never match. */
        val NONE = SignerVerifier { _, _ -> false }
    }
}

/** Who is asking for credentials. */
data class Requester(
    /** Site the form belongs to, only set when it comes from a signature-verified browser. */
    val webDomain: String? = null,
    val webScheme: String? = null,
    /** Package of the app showing the form (the browser itself for web forms). */
    val packageName: String? = null,
    /** SHA-256 (hex) of the requesting app's current signing certificate, when known. */
    val appSigner: String? = null,
) {
    /** Browser by name, verified or not. Browsers are never linked to logins. */
    val isBrowser: Boolean get() = packageName != null && Browsers.isBrowserName(packageName)
    val isWeb: Boolean get() = webDomain != null

    /** App package to match or link logins to; never a browser. */
    val appPackage: String? get() = packageName?.takeUnless { isWeb || isBrowser }

    companion object {
        /**
         * Web domains are only trusted from browsers whose signing certificate matches a pinned
         * digest: any other app (or a sideloaded fake "com.android.chrome") can host a WebView on a
         * real site and read what gets filled into it, so such requests are matched by package.
         */
        fun of(webDomain: String?, webScheme: String?, packageName: String?, verifier: SignerVerifier, appSigner: String? = null): Requester {
            val scheme = webScheme?.lowercase(Locale.ROOT)
            val usableDomain = webDomain?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.")
                ?.takeIf { it.isNotEmpty() }
                ?.takeIf { scheme == null || scheme == "https" || scheme == "http" }
            val trusted = packageName != null && Browsers.isTrusted(packageName, verifier)
            return Requester(
                webDomain = if (trusted) usableDomain else null,
                webScheme = if (trusted && usableDomain != null) scheme else null,
                packageName = packageName,
                appSigner = appSigner?.let(Hex::normalize),
            )
        }
    }
}

enum class MatchKind(val score: Int) { APP_LINK(3), DOMAIN(2), HEURISTIC(1) }

data class Match(
    val item: VaultItem,
    val kind: MatchKind,
    val exactHost: Boolean = false,
    /** Page is plain http but the stored URLs are https. */
    val insecure: Boolean = false,
) {
    /** Must not be filled with one tap: the user confirms in the unlock activity first. */
    val needsConfirmation: Boolean get() = kind == MatchKind.HEURISTIC || insecure
}

/** A package linked to a login, optionally pinned to its signing certificate ("pkg@sha256hex"). */
data class AppLink(val pkg: String, val sha256: String? = null) {
    fun encode(): String = if (sha256 != null) "$pkg@$sha256" else pkg

    companion object {
        private const val ANDROID_APP_SCHEME = "androidapp://"

        fun parse(raw: String): AppLink? {
            var s = raw.trim()
            if (s.startsWith(ANDROID_APP_SCHEME, ignoreCase = true)) s = s.substring(ANDROID_APP_SCHEME.length).trim('/')
            if (s.isEmpty()) return null
            val at = s.indexOf('@')
            if (at < 0) return AppLink(s.lowercase(Locale.ROOT))
            val pkg = s.substring(0, at).trim().lowercase(Locale.ROOT)
            if (pkg.isEmpty()) return null
            // A malformed digest is kept as-is so it fails closed (never verifies) instead of becoming unpinned.
            val digest = s.substring(at + 1).trim()
            return AppLink(pkg, Hex.normalize(digest) ?: digest.ifEmpty { "invalid" })
        }

        fun isAppUrl(url: String) = url.trim().startsWith(ANDROID_APP_SCHEME, ignoreCase = true)
    }
}

object Hex {
    /** Lower-case 64-char hex from "AB:CD…" or "abcd…", or null if it is not a SHA-256. */
    fun normalize(s: String): String? {
        val h = s.replace(":", "").trim().lowercase(Locale.ROOT)
        return h.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    }

    fun decode(hex: String): ByteArray = ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    fun encode(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}

object Browsers {
    /**
     * Signing-certificate SHA-256 digests, from Google's Credential Manager privileged browser list
     * (https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json, fetched 2026-11-28).
     */
    private val pinned: Map<String, List<String>> = mapOf(
        "com.android.chrome" to listOf("f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83", "1975b2f17177bc89a5dff31f9e64a6cae281a53dc1d1d59b1d147fe1c82afa00"),
        "com.chrome.beta" to listOf("da633d34b69e63ae2103b49d53ce052fc5f7f3c53aab94fdc2a208bdfd14249c", "3d7a1223019aa39d9ea0e3436ab7c0896bfb4fb679f4de5fe7c23f326c8f994a"),
        "com.chrome.dev" to listOf("9044ee5fee4bbc5e21dd44665431c4eb1f1f71a32716a0bc927bcbb39233cabf", "3d7a1223019aa39d9ea0e3436ab7c0896bfb4fb679f4de5fe7c23f326c8f994a"),
        "com.chrome.canary" to listOf("2019dfa1fb23efbf70c5bcd1443c5beab04f3f2ff4366e9ac1e3457639a24cfc"),
        "org.mozilla.firefox" to listOf("a78b62a5165b4494b2fead9e76a280d22d937fee6251aece599446b2ea319b04"),
        "org.mozilla.firefox_beta" to listOf("a78b62a5165b4494b2fead9e76a280d22d937fee6251aece599446b2ea319b04"),
        "org.mozilla.fenix" to listOf("5004779088e7f988d5bc5cc5f8798febf4f8cd084a1b2a46efd4c8ee4aeaf211"),
        "org.mozilla.focus" to listOf("6203a473be36d64ee37f87fa500edbc79eab930610ab9b9fa4ca7d5c1f1b4ffc"),
        "org.mozilla.klar" to listOf("6203a473be36d64ee37f87fa500edbc79eab930610ab9b9fa4ca7d5c1f1b4ffc"),
        "com.brave.browser" to listOf("9c2db70513515fdbfbbc585b3edf3d7123d4dc67c94ffd306361c1d79bbf18ac"),
        "com.brave.browser_beta" to listOf("9c2db70513515fdbfbbc585b3edf3d7123d4dc67c94ffd306361c1d79bbf18ac"),
        "com.brave.browser_nightly" to listOf("9c2db70513515fdbfbbc585b3edf3d7123d4dc67c94ffd306361c1d79bbf18ac"),
        "com.microsoft.emmx" to listOf("01e1999710a82c2749b4d50c445dc85d670b6136089d0a766a73827c82a1eac9"),
        "com.microsoft.emmx.beta" to listOf("01e1999710a82c2749b4d50c445dc85d670b6136089d0a766a73827c82a1eac9"),
        "com.microsoft.emmx.dev" to listOf("01e1999710a82c2749b4d50c445dc85d670b6136089d0a766a73827c82a1eac9"),
        "com.microsoft.emmx.canary" to listOf("01e1999710a82c2749b4d50c445dc85d670b6136089d0a766a73827c82a1eac9"),
        "com.duckduckgo.mobile.android" to listOf("bb7bb31c573c46a1da7fc5c528a6acf432108456feec50810c7f33694eb3d2d4"),
        "com.sec.android.app.sbrowser" to listOf("34df0e7a9f1cf1892e45c056b4973cd81ccf148a4050d11aea4ac5a65f900a42", "c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8"),
        "com.sec.android.app.sbrowser.beta" to listOf("34df0e7a9f1cf1892e45c056b4973cd81ccf148a4050d11aea4ac5a65f900a42", "c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8"),
        "com.vivaldi.browser" to listOf("e8a78544655ba8c09817f732768f5689b1662ec4b2bc5a0bc0ec138d33ca3d1e"),
        "com.vivaldi.browser.snapshot" to listOf("e8a78544655ba8c09817f732768f5689b1662ec4b2bc5a0bc0ec138d33ca3d1e"),
        "com.opera.browser" to listOf("5d6afbf87f652af04647ada0df634cf22370900b164b09d50bd23aa2cb5285b8"),
        "com.opera.browser.beta" to listOf("5d6afbf87f652af04647ada0df634cf22370900b164b09d50bd23aa2cb5285b8"),
        "com.opera.mini.native" to listOf("57acbc525f1b2ebd19196cd6f014397cc910fd18841e0ae850febc3e1e593ff2"),
        "app.vanadium.browser" to listOf("c6adb8b83c6d4c17d292afde56fd488a51d316ff8f2c11c5410223bff8a7dbb3"),
    )

    /** Other browsers: never linked as apps, but their web domains are not trusted. */
    private val unpinnedNames = setOf(
        "org.chromium.chrome", "com.google.android.apps.chrome", "org.mozilla.fennec_aurora",
        "org.mozilla.reference.browser", "org.torproject.torbrowser", "io.github.forkmaintainers.iceraven",
        "us.spotco.fennec_dos", "org.gnu.icecat", "com.opera.gx", "com.kiwibrowser.browser", "com.ecosia.android",
        "org.bromite.bromite", "org.cromite.cromite", "app.cromite", "com.yandex.browser", "com.yandex.browser.beta",
        "com.ucmobile.intl", "com.mi.globalbrowser", "com.huawei.browser", "com.qwant.liberty", "mark.via.gp",
        "com.naver.whale", "com.cloudmosa.puffinfree", "com.stoutner.privacybrowser.standard", "net.waterfox.android.release",
    )

    fun isTrusted(pkg: String, verifier: SignerVerifier): Boolean =
        pinned[pkg]?.any { verifier.matches(pkg, it) } == true

    fun isBrowserName(pkg: String): Boolean = pkg in pinned || pkg.lowercase(Locale.ROOT) in unpinnedNames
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

    /** Packages an item is linked to, including Bitwarden-style androidapp:// URLs. */
    fun linkedApps(item: VaultItem): List<AppLink> =
        (item.androidApps + item.urls.filter(AppLink::isAppUrl)).mapNotNull(AppLink::parse)

    /**
     * True if [item] is linked to [pkg] and, where the link pins a signer, the installed app is
     * signed by it. Legacy links without a digest still match by package name.
     */
    fun isVerifiedLink(item: VaultItem, pkg: String, verifier: SignerVerifier): Boolean {
        val p = pkg.lowercase(Locale.ROOT)
        return linkedApps(item).any { it.pkg == p && (it.sha256 == null || verifier.matches(pkg, it.sha256)) }
    }

    private fun webUrls(item: VaultItem) = item.urls.filterNot(AppLink::isAppUrl)

    fun matchOf(item: VaultItem, req: Requester, verifier: SignerVerifier): Match? {
        if (item.type != ItemType.LOGIN) return null
        val domain = req.webDomain
        if (domain != null) {
            val urls = webUrls(item).filter { Domains.matches(it, domain) }
            if (urls.isEmpty()) return null
            val exact = urls.any { Domains.host(it) == domain }
            val insecure = req.webScheme == "http" && urls.all { it.trim().startsWith("https://", ignoreCase = true) }
            return Match(item, MatchKind.DOMAIN, exact, insecure)
        }
        val pkg = req.appPackage ?: return null
        if (isVerifiedLink(item, pkg, verifier)) return Match(item, MatchKind.APP_LINK, true)
        // Linked to this package but pinned to another signer: a different app wearing its name.
        if (linkedApps(item).any { it.pkg == pkg.lowercase(Locale.ROOT) }) return null
        val labels = PackageLabels.meaningful(pkg).toSet()
        if (labels.isEmpty()) return null
        val hit = webUrls(item).any { url -> PackageLabels.siteLabel(url)?.let { it in labels } == true }
        return if (hit) Match(item, MatchKind.HEURISTIC) else null
    }

    /** Ranked matches: app link > domain > heuristic; exact host first; then most recently used. */
    fun rank(items: List<VaultItem>, req: Requester, verifier: SignerVerifier): List<Match> =
        items.mapNotNull { matchOf(it, req, verifier) }.sortedWith(
            compareByDescending<Match> { it.kind.score }
                .thenBy { it.insecure }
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
