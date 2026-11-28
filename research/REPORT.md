# Password Manager Apps: App Store Research Report

*Compiled 27–28 November 2026. Data was pulled live from the stores, then checked against vendor pages and press coverage.*

## Contents of this folder

| File | What it holds |
|---|---|
| `REPORT.md` | This summary |
| `market_trends.md` | Market size, adoption, vendor finances, passkeys, review picks, shutdowns, regulation |
| `security_profiles.md` | Per-vendor breaches, audits, encryption design, ownership and jurisdiction, passkey/CXP status |
| `pricing_features.md` | Pricing table, feature matrix, per-vendor notes with sources |
| `data/appstore_apps.csv` / `appstore_raw.json` | 1,799 Apple App Store apps (938 password managers, 737 authenticators, 124 generators) across 9 storefronts |
| `data/appstore_details.json` / `appstore_charts.json` | In-app purchase lists, privacy labels and chart ranks for 56 apps |
| `data/play_apps.csv` / `play_raw.json` | 190 Google Play apps with installs, histograms, data safety, IAP and ads (612 candidates in raw) |
| `data/play_reviews.json` / `play_review_themes.csv` | 7,800 reviews across 26 apps, plus complaint-theme counts |
| `data/browser_extensions.csv` / `other_stores.json` | Chrome, Firefox, Edge, Opera, Microsoft Store, Mac App Store, F-Droid, Flathub, Snap, Galaxy Store |
| `data/pricing.csv` | 87 plan rows, each with a confidence tag and source URL |

---

## 1. The landscape in numbers

- **Apple App Store:** 938 password-manager apps (818 iOS, 120 macOS), plus 737 authenticator apps. 120 of the password managers charge an upfront price.
- **Google Play:** 125 genuine password managers, plus 54 authenticator-only apps. 11 password managers show ads; 13 are paid upfront.
- **The long tail is huge, and the head is concentrated.** Fewer than 15 brands account for nearly all ratings, installs and extension users.
- **Built-in managers dominate usage.** Apple Passwords has 1.49M ratings across 9 storefronts, more than 5× the next app (Keeper, 280K). Google is the main password manager for 32% of US password-manager users, and Apple for 23% (Security.org, 2024).
- **Adoption has stalled at about one third of adults.** 36% of US adults use a password manager (Security.org, 2024) and 32% per Pew (2023). 79% of users pay nothing.
- **Market size:** about US$2.4–3.75B in 2025, growing 14–27% a year depending on the analyst firm. Business customers drive revenue: they make up over 75% of 1Password's ARR.

## 2. Cross-store scoreboard (major brands)

| Brand | iOS ratings (9 storefronts) / ★ | Play installs / ★ / ★ of newest 200 reviews | Chrome users / ★ | Firefox daily users | Edge installs | Individual price (annual) |
|---|---|---|---|---|---|---|
| Apple Passwords | **1,491K** / 4.71 | n/a (Google PM 4.14) | 7M (iCloud ext.) / 2.62 | 201K | 1.66M | Free |
| Keeper | 280K / 4.87 | 10M+ / 4.67 / **3.00** | 2M / 4.48 | 70K | 2.06M | $42.99 |
| Dashlane | 184K / 4.78 | 5M+ / 4.51 / **2.98** | 1M / ~4.7 | 112K | 945K | ~$60–65 (no free plan since Sep 2025) |
| LastPass | 81K / 4.37 | 10M+ / 3.78 / n/a | 8M / **1.75** | 390K | **3.76M** | $36 |
| 1Password | 74K (+57K legacy v7) / 4.64 | 1M+ / 4.64 / **3.06** | 7M / 4.47 | 387K | 2.35M | $47.88 (raised Mar 2026) |
| Bitwarden | 74K / 4.74 | 5M+ / 4.74 / 4.05 | 7M / 2.75 | **1.07M** | 3.24M | Free; Premium $19.80 (doubled Jan 2026) |
| Norton PM | 70K / 4.44 | 1M+ / 4.39 | 5M / 1.91 | 151K | 3.19M | Bundled with Norton |
| RoboForm | 65K / 4.71 | 1M+ / 4.73 / 4.06 | 600K | 55K | 500K | $29.88 renewal |
| NordPass | 24K / 4.63 | 1M+ / 4.47 / 3.23 | **9M** / 4.65 | 149K | 95K | $1.89/mo intro |
| Proton Pass | 17K / **4.82** | 1M+ / 4.76 / 4.14 | 1M / ~4.7 | 203K | 191K | Free; $35.88 |
| Avira PM | n/a | 1M+ / 4.01 / 3.26 | **9M** / 2.91 | n/a | 3.38M | Bundled |
| SafeInCloud | 10K / 4.73 | 5M+ / 4.48 | n/a | n/a | n/a | Lifetime licence (price shown only in the app) |

**How to read it:**
- **Ratings on the app pages are lagging indicators.** The newest Google Play reviews are 1.2–1.7 stars below the headline score for Keeper, 1Password, Dashlane and NordPass.
- **Chrome and Edge user counts are inflated by antivirus bundling.** Avira and Norton have millions of users but ratings around 2 stars.
- **Each store measures something different.** Compare rankings within a store, not raw numbers across stores.

## 3. What users complain about (7,800 Google Play reviews, 1–2★ keyword themes)

| Theme | Where it dominates |
|---|---|
| **Price increases and paywalls** | Keeper, Dashlane, NordPass, Enpass, Aura, SafeInCloud, mSecure. Matches the 2025–26 price rises and Dashlane's removal of its free plan. |
| **Autofill failures** | LastPass (top complaint), NordPass, Proton Pass |
| **Login and lockout** | Avira, True Key, SecureSafe, Proton Pass, Bitwarden |
| **Biometrics** | 1Password, KeePassDroid |
| **Crashes** | Keepass2Android, KeePassDX |
| **Sync** | Enpass, mSecure |
| **Data loss** | Avira, aWallet |
| **Customer support** | Avira, Dashlane, LastPass |

**Developer reply rate** (on the newest 200 reviews):
- About 100%: 1Password, NordPass, Norton, SafeInCloud
- Bitwarden 19%, Dashlane 14.5%
- Under 1%: LastPass, Google

## 4. Pricing (headline tiers)

- **Cheapest individual plans:** Bitwarden $19.80, Bitdefender SecurePass $19.99, Enpass $23.88.
- **Most expensive individual plans:** Total Password ($119.88 renewal after a $23.88 first year), Dashlane (~$60–65), 1Password ($47.88).
- **Family plans:** most cluster at $44–48 a year for 5–6 users. Dashlane (~$90–97) and Keeper ($91.99) are roughly double.
- **Business plans:** Zoho Vault from $0.90 per user per month. Proton, NordPass and Keeper Starter are about $2. LastPass Business Max is the highest at $11.
- **Lifetime licences are a niche that is still alive:** KeePassium €79.99, Enpass $99.99, Strongbox $124.99, Sticky $199.99. mSecure dropped its lifetime licence in 2025.
- **Strong free tiers:** Bitwarden, Proton Pass and Zoho Vault. 1Password has never had one; Dashlane removed its free plan on 16 Sep 2025.
- **2026 was a year of price rises:**
  - Bitwarden: $10 → $19.80
  - 1Password: Individual $2.99 → $3.99 a month, Families $4.99 → $5.99 a month
  - Keeper: $39.99 → $42.99
  - Dashlane: increase announced in February, new prices not published
  - LastPass Business Max: $9 → $11

Full table: `pricing_features.md`.

## 5. Security picture

- **ETH Zurich / USI "malicious server" paper (USENIX Security '26).** It assumes the vendor's server is fully compromised and finds attacks on Bitwarden (12), LastPass (7), Dashlane (6) and 1Password (6). The outcomes include full vault compromise for Bitwarden and LastPass. Bitwarden says it has fixed all of them; 1Password disputes the findings.
- **2026 incidents:**
  - **1Password (disclosed 25 Nov):** an employee's GitHub account was taken over. The attacker pushed malicious backend code that copied customer names, emails, IDs, SRP parameters and invitation/recovery tokens. 1Password says vault contents and keys were not accessed. Confirmed by [Help Net Security](https://www.helpnetsecurity.com/2026/11/26/1password-breach-github-customer-records/).
  - **mSecure (3 Nov):** an encrypted copy of its cloud user database was stolen. Users were told to reset passwords and 2FA. Confirmed by [BleepingComputer](https://bleepingcomputer.com/news/security/msecure-password-manager-hack-prompts-password-reset-warnings).
  - **Bitwarden CLI (22 Apr):** a trojanised npm package was live for about 93 minutes. It stole developer secrets; vaults were not affected.
  - **Dashlane (Jun):** attackers brute-forced device-registration 2FA and downloaded about 12–20 encrypted vaults.
  - **LastPass (Jun):** a breach at third-party vendor Klue exposed support records held in Salesforce.
  - **Microsoft Edge (May):** Edge decrypted all saved passwords into memory at startup; this was changed in Edge 148+.
  - **Avira (Jun):** a Firefox autofill leak, CVE-2026-12068.
- **LastPass 2022 breach fallout continues:** a £1.23M UK ICO fine, a ~$24.45M US class settlement, and $35M+ (2023) and $150M (2025) in crypto thefts linked to stolen vaults.
- **DEF CON 33 clickjacking research:** as of January 2026, 1Password and LastPass were still listed as unfixed. Most competitors had patched.
- **Best audit records:** Bitwarden (annual Cure53 audits), Proton Pass (Recurity Labs 2026), KeePassXC (ANSSI certification, Nov 2025), Passbolt and Psono (Cure53), KeePassium.
- **No independent audit found:** Total Password, SafeInCloud, Sticky, Bitdefender, Norton, Avira.

## 6. Privacy labels and data practices

- **Apple App Store, "Data Used to Track You":** Dashlane, Kaspersky, SafeInCloud, several Japanese apps, and others.
- **Apple App Store, "Data Not Collected":** KeePassium, Passbolt, Strongbox Pro/Zero, aWallet.
- **Google Play, data shared with third parties:** 19 password managers declare it, including LastPass (device IDs and app interactions), 1Password (name, email, address), Dashlane, Keeper, NordPass, and Bitwarden (crash logs only).

## 7. Market structure and corporate moves

- **1Password:** ARR passed $500M in Oct 2026, with 200K+ business customers. An IPO is reportedly being prepared. It launched "1Password for Agents".
- **Keeper:** $240M+ ARR and 4M+ paid users; it mentions a possible IPO.
- **Bitwarden:** 15M+ users and 80K+ businesses. It is open source and leads on Firefox and Flathub.
- **Shutdowns and exits:**
  - Dropbox Passwords (shut down Oct 2025)
  - Bitdefender Password Manager (end of life Jun 2026)
  - ESET (sales stopped Oct 2025; shuts down Oct 2027)
  - McAfee True Key (last Google Play update Oct 2024)
  - Microsoft Authenticator autofill (removed Aug 2025)
  - Kaspersky (banned in the US since 2024)
- **Review outlets' picks:**
  - Overall: NordPass (TechRadar, PCMag, Cybernews) or 1Password (Tom's Guide, Zapier)
  - Best free or value: Bitwarden
  - Privacy: Proton Pass
- **Passkeys:** 36% of successful sign-ins now use passkeys (FIDO Passkey Index, Oct 2026).
- **Credential Exchange (CXF/CXP), the standard for moving passwords and passkeys between managers:** supported in iOS 26 and on Android since mid-2026. Bitwarden and 1Password have shipped it. Switching between managers is now cheap in both directions.
- **Regulation:**
  - The EU Cyber Resilience Act classes password managers as "important" products. Mandatory reporting of exploited vulnerabilities has applied since 11 Sep 2026; full obligations apply from Dec 2027.
  - NIST SP 800-63B Rev 4 (Jul 2025) removes composition rules and forced resets.

## 8. Regional and store-specific findings

- **Japan has its own password-manager market.** Local apps hold large rating counts: Masaki Sato's app 44.7K, PassManager: Family Handover 39.5K, Easy Pass2 9.1K. 1Password ranks #24 in Japan's Productivity top-grossing chart.
- **Germany:** Safe + and SafeInCloud chart; Avira is strong.
- **Brazil:** iSenhas; Kaspersky's ratings come mostly from Brazil.
- **Samsung Galaxy Store (US):** NordPass is the only active third-party password manager. Bitwarden, Keeper, LastPass, Dashlane and others are suspended or never listed. Samsung Pass itself has only 2.5★ from 10.8K ratings.
- **Huawei AppGallery and Opera:** almost no serious password managers.
- **Linux (Flathub):** Bitwarden 2.32M installs, KeePassXC 1.26M, Proton Pass 210K, 1Password only 51K.
- **Microsoft Store:** Dashlane, NordPass and Proton Pass did not appear in US search.

## 9. Opportunities for a new password manager

1. **Price-rise backlash.** The top complaint across the paid leaders is price. Bitwarden, 1Password, Keeper and Dashlane all raised prices or cut free tiers in 2025–26, and their recent ratings show it. A fair, stable price, or a lifetime option, is a real wedge.
2. **Autofill reliability is the product.** It is the top complaint for LastPass and a leading one for NordPass and Proton Pass. Android's Chrome third-party autofill setting is an onboarding hurdle worth designing around.
3. **Trust signals.** In 2026 alone there were incidents at 1Password, mSecure, Dashlane, LastPass and Bitwarden (CLI), plus the malicious-server paper. A new product can differentiate with:
   - annual public audits
   - authenticated encryption including metadata, and no key escrow
   - an open-source client
   - a "Data Not Collected" privacy label (only a handful of apps hold one)
4. **Credential Exchange makes switching easy.** Support CXF import on day one to capture switchers. The same standard makes it easy for users to leave, so retention has to come from the product.
5. **Under-served distribution:** Samsung Galaxy Store, Huawei AppGallery, Opera, the Microsoft Store (several majors missing), and localized markets such as Japan, Germany and Brazil.
6. **Respond to reviews.** Bitwarden, Dashlane, LastPass and Google barely reply. Near-100% responsiveness is cheap and visible.
7. **Platform exits leave users looking for a new manager:** Dropbox Passwords, Bitdefender, ESET, McAfee True Key and Microsoft Authenticator. Each needs an importer.

## 10. Known gaps and caveats

- **Apple:** the API returns 0 ratings for Mac apps, so App Store totals are effectively iOS only. Description-based feature flags are regex matches and over-match.
- **Google Play:** installs are buckets. Reviews are US English only. The newest-200 review windows span anything from weeks to years, depending on the app.
- **No public download or revenue estimates** (Sensor Tower, Appfigures and the like) exist for this category. That needs a paid data pull.
- **Prices not published:** Dashlane's new personal prices, Keeper's Business and Enterprise list prices, and NordPass renewal prices are hidden behind JavaScript, promotions or sales contact. The Black Friday period also distorted some prices.
- **Unverified:** whether 1Password and LastPass have fixed the clickjacking issue since Jan 2026, and final approval of the LastPass US settlement.
- **Not retrieved:** Huawei AppGallery data (the API needed a session token).

Every figure in the topic files carries a source URL and a confidence tag ([O] official page, [T] third-party, [U]/[unverified]).
