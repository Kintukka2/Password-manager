package app.voidvault.audit

import app.voidvault.generator.Strength
import app.voidvault.vault.Domains
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import kotlin.math.roundToInt

/** Result of a vault health audit. All lists contain logins only. */
data class HealthReport(
    /** 0..100, see [HealthAnalyzer] for the formula. */
    val score: Int,
    /** All login items, including those without a password (which are not audited). */
    val totalLogins: Int,
    /** Strength score ≤ 1. */
    val weak: List<VaultItem>,
    /** Groups of ≥ 2 logins sharing the same password. */
    val reused: List<List<VaultItem>>,
    /** Password not changed for more than 365 days. */
    val old: List<VaultItem>,
    /** No TOTP configured although the site is known to support 2FA. */
    val missing2fa: List<VaultItem>,
    /** Password found in a breach corpus (breach count > 0). */
    val breached: List<VaultItem>,
)

/**
 * Computes a [HealthReport] for the logins in a vault. Purely local; breach data is supplied by
 * the caller (see [PwnedPasswords.scan]).
 *
 * Score formula, over the N logins that have a password (an empty vault scores 100):
 * ```
 * score = round(100 − 40·B/N − 25·R/N − 20·W/N − 8·O/N − 7·M/N), clamped to 0..100
 * ```
 * where B = breached, R = logins in any reuse group, W = weak, O = old and M = missing-2FA
 * counts. Each category's penalty is proportional to the share of affected logins, so a vault in
 * which every password is breached loses 40 points, and one with every problem at once scores 0.
 * Breaches weigh heaviest because they are directly exploitable via credential stuffing.
 */
object HealthAnalyzer {
    const val OLD_AFTER_MS = 365L * 24 * 60 * 60 * 1000

    private const val W_BREACHED = 40.0
    private const val W_REUSED = 25.0
    private const val W_WEAK = 20.0
    private const val W_OLD = 8.0
    private const val W_MISSING_2FA = 7.0

    fun analyze(
        items: List<VaultItem>,
        breachCounts: Map<String, Int> = emptyMap(),
        now: Long = System.currentTimeMillis(),
        strength: (String) -> Int = { Strength.estimate(it).score },
    ): HealthReport {
        val totalLogins = items.count { it.type == ItemType.LOGIN }
        val logins = items.filter { it.type == ItemType.LOGIN && it.password.isNotEmpty() }
        if (logins.isEmpty()) return HealthReport(100, totalLogins, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())

        val scoreCache = HashMap<String, Int>()
        val weak = logins.filter { scoreCache.getOrPut(it.password) { strength(it.password) } <= 1 }
        val reused = logins.groupBy { it.password }.values.filter { it.size >= 2 }
            .sortedByDescending { it.size }
        val old = logins.filter { now - it.passwordUpdatedAt > OLD_AFTER_MS }
        val missing2fa = logins.filter { it.totp.isBlank() && TwoFactorSites.supports(it.urls) }
        val breached = logins.filter { (breachCounts[it.id] ?: 0) > 0 }

        val n = logins.size.toDouble()
        val penalty = W_BREACHED * breached.size / n +
            W_REUSED * reused.sumOf { it.size } / n +
            W_WEAK * weak.size / n +
            W_OLD * old.size / n +
            W_MISSING_2FA * missing2fa.size / n
        val score = (100 - penalty).roundToInt().coerceIn(0, 100)
        return HealthReport(score, totalLogins, weak, reused, old, missing2fa, breached)
    }
}

/** Popular sites known to offer two-factor authentication (registrable domains). */
object TwoFactorSites {
    val domains: Set<String> = setOf(
        // Big tech & email
        "google.com", "gmail.com", "youtube.com", "microsoft.com", "live.com", "outlook.com",
        "office.com", "apple.com", "icloud.com", "amazon.com", "amazon.co.uk", "amazon.de",
        "aws.amazon.com", "yahoo.com", "aol.com", "proton.me", "protonmail.com", "fastmail.com",
        "tutanota.com", "zoho.com", "gmx.com", "mail.ru", "yandex.com", "yandex.ru",
        // Social & messaging
        "facebook.com", "instagram.com", "twitter.com", "x.com", "linkedin.com", "reddit.com",
        "snapchat.com", "tiktok.com", "pinterest.com", "tumblr.com", "discord.com", "slack.com",
        "telegram.org", "whatsapp.com", "signal.org", "twitch.tv", "mastodon.social", "threads.net",
        "vk.com", "quora.com", "medium.com", "nextdoor.com", "bsky.app",
        // Developer & cloud
        "github.com", "gitlab.com", "bitbucket.org", "atlassian.com", "npmjs.com", "pypi.org",
        "docker.com", "heroku.com", "digitalocean.com", "cloudflare.com", "vercel.com",
        "netlify.com", "azure.com", "oracle.com", "ibm.com", "linode.com", "vultr.com",
        "godaddy.com", "namecheap.com", "porkbun.com", "hover.com", "gandi.net", "stackoverflow.com",
        "jetbrains.com", "sentry.io", "datadoghq.com", "twilio.com", "sendgrid.com", "mailchimp.com",
        "hetzner.com", "ovh.com", "backblaze.com", "rubygems.org", "anthropic.com", "openai.com",
        // Productivity & storage
        "dropbox.com", "box.com", "evernote.com", "notion.so", "trello.com", "asana.com",
        "zoom.us", "adobe.com", "autodesk.com", "salesforce.com", "hubspot.com", "shopify.com",
        "wordpress.com", "squarespace.com", "wix.com", "figma.com", "canva.com", "miro.com",
        "monday.com", "airtable.com", "docusign.com", "mega.nz", "pcloud.com", "sync.com",
        "1password.com", "bitwarden.com", "lastpass.com", "dashlane.com", "nordpass.com",
        // Finance & crypto
        "paypal.com", "stripe.com", "venmo.com", "wise.com", "revolut.com", "coinbase.com",
        "binance.com", "kraken.com", "gemini.com", "crypto.com", "robinhood.com", "fidelity.com",
        "schwab.com", "vanguard.com", "etrade.com", "chase.com", "bankofamerica.com",
        "wellsfargo.com", "capitalone.com", "americanexpress.com", "discover.com", "citi.com",
        "usbank.com", "ally.com", "sofi.com", "monzo.com", "n26.com", "intuit.com",
        "turbotax.com", "mint.com", "creditkarma.com", "square.com", "bitstamp.net", "kucoin.com",
        // Gaming
        "steampowered.com", "steamcommunity.com", "epicgames.com", "playstation.com", "xbox.com",
        "nintendo.com", "ea.com", "blizzard.com", "battle.net", "ubisoft.com", "roblox.com",
        "riotgames.com", "gog.com", "humblebundle.com",
        // Shopping, travel, other
        "ebay.com", "etsy.com", "aliexpress.com", "walmart.com", "bestbuy.com", "target.com",
        "airbnb.com", "booking.com", "expedia.com", "uber.com", "lyft.com", "doordash.com",
        "instacart.com", "netflix.com", "spotify.com", "hulu.com", "disneyplus.com", "patreon.com",
        "kickstarter.com", "namesilo.com", "tesla.com", "ring.com", "nest.com", "samsung.com",
        "wikipedia.org", "archive.org", "duolingo.com", "okta.com", "auth0.com", "gov.uk",
    )

    /** True if any of [urls] belongs to a known 2FA-capable site. */
    fun supports(urls: List<String>): Boolean = urls.any { url ->
        val host = Domains.host(url) ?: return@any false
        host in domains || Domains.registrable(host) in domains
    }
}
