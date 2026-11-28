# Password Manager Security Profiles (market research)

*Compiled 2026-11-28. Sources are linked inline. Wherever a claim rests only on a vendor's own marketing, a secondary review site, or could not be confirmed, it is marked **[vendor claim]**, **[secondary]** or **[unverified]**. Absence of an entry ("none found") means only that this research found nothing, not that nothing exists.*

---

## 0. Headline findings

1. **The "malicious server" threat model is now the industry's biggest credibility issue.** ETH Zurich and USI researchers (Scarlata, Torrisi, Backendal, Paterson) published *"Zero Knowledge (About) Encryption: A Comparative Security Analysis of Four Cloud-based Password Managers"* (USENIX Security '26; full version IACR ePrint 2026/058). The ePrint version reports **Bitwarden 12, LastPass 7, Dashlane 6 and 1Password 6 attacks**. The full version's added 1Password results explain why press counts differ: 25, 26 or 28 total, and 2 or 3 for 1Password. The attacks reached full vault compromise for Bitwarden and LastPass and compromise of shared/organisation vaults for Dashlane. Root causes: unauthenticated public keys, key-escrow/account recovery, item-level encryption with unauthenticated metadata, and legacy-crypto downgrade. [ePrint](https://eprint.iacr.org/2026/058) · [USENIX prepub PDF](https://www.usenix.org/system/files/conference/usenixsecurity26/sec26_prepub_scarlata.pdf) · [Help Net Security](https://www.helpnetsecurity.com/2026/02/17/password-managers-weaknesses-vault-attacks/) · [SecurityWeek](https://www.securityweek.com/password-managers-vulnerable-to-vault-compromise-under-malicious-server)
2. **2026 was a heavy incident year:**
   - Bitwarden CLI npm supply-chain compromise (Apr)
   - Dashlane vault theft through brute-forced 2FA (Jun)
   - LastPass customer data exposed via the Klue/Salesforce supply chain (Jun)
   - Microsoft Edge kept every saved password in plaintext in memory (May; Microsoft has since changed this)
   - Avira Password Manager cross-origin autofill CVE (Jun, no fix planned)
   - mSecure encrypted cloud database stolen (Nov)
   - 1Password backend breach through an employee's GitHub account (disclosed 25 Nov)
3. **Autofill is the weakest client surface.** Marek Tóth's DEF CON 33 (Aug 2025) DOM-based extension clickjacking work hit 11 extensions. As of his 14 Jan 2026 update, **1Password and LastPass were still listed as unfixed**; everyone else tested had patched. [marektoth.com](https://marektoth.com/blog/dom-based-extension-clickjacking/)
4. **LastPass 2022 fallout is still running:**
   - UK ICO fine of £1.2M (penalty notice 20 Nov 2025, announced 11 Dec 2025)
   - US class settlement of about $24.5M, including a $16.25M crypto-loss pool
   - Crypto thefts linked to the stolen vaults: more than $35M by 2023, plus a $150M heist reported in 2025
5. **Passkey portability is real but uneven.** CXF reached FIDO *Proposed Standard* (14 Aug 2025; errata 9 Mar 2026). Apple shipped CXP in iOS 26 (Sep 2025) and Android added it via Play Services (Jul 2026). Bitwarden and 1Password (iOS/Android) support it. Others are unconfirmed.

---

## 1. Summary comparison table

Legend: OSS = open source. "Self-host" = an official option to run the server yourself. Cipher/KDF shows the documented defaults.

| Vendor | HQ / owner | OSS (client / server) | Self-host | Vault cipher / KDF (default) | Major incidents (selected) | Independent audits / certs / bounty | Passkeys / CXP |
|---|---|---|---|---|---|---|---|
| **1Password** | Toronto; private (ICONIQ-led $620M round, $6.8B valuation) | No / No | No | AES-256-GCM [secondary]; PBKDF2-HMAC-SHA256 650k + 128-bit Secret Key (2SKD); SRP | Okta-linked 2023 (no user data); **Nov 2026 GitHub/CI-CD breach: customer names, emails, IDs, SRP params, provisioning tokens; no vault data**; DEF CON 2025 clickjacking listed as unfixed (Jan 2026) | ISE 2020; annual pentests via Trust Center (firms not public); SOC 2 Type 2; ISO 27001/27017/27018/27701; HackerOne (since Dec 2024; $1M top reward announced 2022 on Bugcrowd) | Yes; CXP export/import on iOS (Apr 2026) and Android direct transfer (May 2026); macOS not confirmed |
| **Bitwarden** | Santa Barbara, CA; PSG minority stake (2022, $100M) | Yes (GPLv3 core; SDK moved to GPLv3 Nov 2024; enterprise features source-available) / Yes | Yes (official); Vaultwarden is unofficial | AES-256-CBC + HMAC [HMAC not confirmed in fetched docs]; PBKDF2-SHA256 600k (min raised to 600k in 2026.2.1) or Argon2id | **Apr 2026 npm @bitwarden/cli 2026.4.0 trojanised for 93 min (Checkmarx/TeamPCP campaign)**; 12 malicious-server attacks (ETH, fixed per vendor); clickjacking fixed 2025.8.2 | Cure53 yearly 2018–2025; ETH Zurich crypto 2025; Unit 42, Mandiant, IOActive, Fracture Labs; SOC 2 Type 2, SOC 3, ISO 27001, HIPAA; private HackerOne | Yes (all plans); first third-party app with CXP on iOS 26; Android Jul 2026 |
| **LastPass** | Boston; independent of GoTo since May 2024, controlled by Francisco Partners + Elliott | No / No | No | AES-256; PBKDF2 min 600k for new/updated accounts (historically 5k → 100,100) | **2022 vault-backup theft**; >$35M (2023) and $150M (2025) crypto thefts linked; ICO £1.2M fine; ~$24.5M US settlement; Sep 2025 fake GitHub/AMOS malware; **Jun 2026 Klue/Salesforce support-data breach**; 7 malicious-server attacks; clickjacking unfixed (Jan 2026) | ISO 27001, SOC 2 Type II, SOC 3, BSI C5 [vendor claim]; Bugcrowd (historic) | Passkeys GA Aug 2025; CXP [unverified] |
| **Dashlane** | New York + Paris; VC-backed private | Client source published / No | No | AES-256-CBC-HMAC; Argon2d (3 it, 32 MB, 2 threads); AWS Nitro Enclaves for SSO | **Jun 2026: ~12–20 encrypted vaults stolen via brute-forced 2FA device registration**; 6 malicious-server attacks (downgrade fixed Nov 2025) | SOC 2 Type II, ISO 27001, yearly pentest, bug bounty (platform/payouts not found) | Yes; CXP claimed by one secondary source [unverified] |
| **Keeper** | Chicago; private (Insight Partners minority 2020) | Partly (Commander SDK) / No | No (cloud; on-prem gateways) | AES-256-GCM per record; PBKDF2 1,000,000 rounds (newer docs; older docs say 100k) | CVE-2023-36266 (disputed, memory); 2019 extension XSS fixed in 3 h; AutoSpill (2023) | FedRAMP High, SOC 2 Type 2, ISO 27001 [vendor claim]; Bugcrowd | Yes; CXP [unverified] |
| **NordPass** | Vilnius, Lithuania; Nord Security (Novator, Warburg Pincus, Burda, General Catalyst) | No / No | No | XChaCha20-Poly1305; Argon2id (parameters not public) | None found | Cure53 2020 (later 2022/2024 follow-ups [unverified]); ISO 27001, SOC 2 badges; "white hats" program, platform unconfirmed | Yes; CXP working-group member; shipped status [unverified] |
| **RoboForm** | Siber Systems (Virginia, US) [background, not re-verified] | No / No | No | AES-256; PBKDF2-SHA256 (">8M iterations" [secondary, unverified]) | Pre-2015 generator seeded by the clock, used to recover a $3M BTC wallet (Grand, 2024) | Secfault Security audits (2023; full platform 2025, summary only); bug bounty; SOC 2 [unverified] | Yes [secondary] |
| **Enpass** | Sinew Software, India [unverified] | No / No (local-first; you choose the sync cloud) | N/A (no server) | SQLCipher AES-256-CBC; PBKDF2-HMAC-SHA512 320k | AutoSpill 2023; clickjacking fixed 6.11.6 | Cure53 Jul 2022 (apps), May 2023 (Hub) | Yes [unverified detail] |
| **Proton Pass** | Geneva HQ; moving infrastructure to Germany/Norway (2025) | Yes / No (clients OSS) | No | AES-256-GCM per item; user key protected by bcrypt; hardened SRP; OpenPGP Curve25519 for sharing | None found (Proton rejected Venak claims) | Cure53 (May–Jun 2023); Recurity Labs (Jan–Apr 2026, "well above par"); bug bounty since 2014 | Yes (all plans); CXP **not supported** per a user-voice request (undated) |
| **Apple Passwords** | Apple, Cupertino | No / No | No | iCloud Keychain E2EE; HSM-cluster escrow with 10-attempt limit | CVE-2024-54492 (icons fetched over HTTP, fixed iOS 18.2; no bounty); clickjacking in iCloud Passwords extension fixed 3.1.30 (Oct 2025) | Apple Platform Security guide (no third-party audit published) | Yes; **CXP native in iOS 26** (ASCredentialExportManager) |
| **Google Password Manager** | Google | Chromium OSS / No | No | Optional on-device encryption; GPM PIN for E2EE passkey sync (Sep 2024); Chrome app-bound encryption on Windows (Chrome 127, cookies first) | Infostealer bypasses of app-bound encryption (2024) | Google VRP [background] | Yes; CXP via Play Services (Jul 2026) |
| **Microsoft (Edge / Authenticator)** | Microsoft | Chromium OSS / No | No | Not documented on support page | Authenticator autofill retired Jun–Aug 2025 (moved to Edge); **May 2026 Edge decrypted all passwords into memory at startup, "by design"; changed in Edge 148+** | — | Passkeys via Authenticator / Windows; CXP WG member |
| **Samsung Pass** | Samsung | No / No | No | Knox / Knox Matrix sync (details not public) | Run of CVEs 2022–2026 (CVE-2022-39892 CVSS 9.8; CVE-2026-21057) | — | Passkeys via Samsung Pass / Wallet; CXP WG member |
| **Zoho Vault** | Zoho (Chennai, India) | No / No | No | AES-256 client-side; PBKDF2-HMAC-SHA256 | Zoho-wide incidents 2020–21 (Vault reportedly unaffected [secondary]) | ISO 27001/27017/27018, SOC 2 Type II; pentest Jul 2023 [secondary]; Zoho bug bounty (max $3,000 critical) | [unverified] |
| **Sticky Password** | Lamantine Software a.s., Brno, CZ (ex-AVG founders) | No / No | Local / Wi-Fi sync | AES-256 [vendor claim] | None found | None found | [unverified] |
| **Norton Password Manager** | Gen Digital (Tempe, AZ / Prague) | No / No | No | AES-256, zero-knowledge [vendor claim]; KDF not published | **Dec 2022–Jan 2023 credential stuffing: ~6,450 PM users notified; 925k accounts secured** | None found | [unverified] |
| **Kaspersky Password Manager** | Kaspersky (Russia) | No / No | No | AES-256 [background] | CVE-2020-27020 (time-seeded generator, reported 2019); **US sales banned 20 Jul 2024, updates ended 29 Sep 2024** | — | [unverified] |
| **McAfee True Key** | McAfee | No / No | No | — | Native apps end-of-life; standalone subscriptions no longer renewable | — | — |
| **Avira Password Manager** | Gen Digital | No / No | No | AES-256; PBKDF2 (10k cited in old forum post) [unverified] | **CVE-2026-12068 (CVSS 7.4): cross-origin iframe autofill disclosure in Firefox; "no software update currently planned"** | None found | [unverified] |
| **Bitdefender Password Manager** | Bitdefender (Romania) | No / No | No | AES-256-CCM, SHA-512, bcrypt [vendor claim] | None found | None found | [unverified] |
| **KeePass 2.x** | Dominik Reichl (DE); volunteer | Yes / N/A | N/A (local file) | KDBX4: AES-256 or ChaCha20; Argon2d default (Argon2id, AES-KDF available) | CVE-2023-32784 (master-password memory recovery, fixed 2.54); CVE-2023-24055 (disputed config export trigger); 2025 trojanised "KeeLoader" via Bing ads | EU-FOSSA 2016 (KeePass 1.31); BSI/MGM code analysis 2024 (low findings only) | Plugins only |
| **KeePassXC** | Volunteer project | Yes / N/A | N/A | KDBX4 (Argon2, AES/ChaCha20/Twofish) | CVE-2023-35866 (disputed); AI-contribution policy debate (Nov 2025) | Molotnikov audit (Jan 2023, v2.7.4); **ANSSI Security Visa (Nov 2025, v2.7.9)**; clickjacking fixed in KeePassXC-Browser 1.9.11 | Yes (passkeys in KeePassXC) [background] |
| **KeePassDX / Keepass2Android** | Kunzisoft (FR) / Philipp Crocoll | Yes (GPLv3) / N/A | N/A | AES, Twofish, ChaCha20, Argon2 | Keepass2Android affected by AutoSpill (2023) | None found | [unverified] |
| **Strongbox** | Applause (acquired Mar 2025; seller Phoebe Code Ltd) | Was OSS (GitHub) [background] / N/A | N/A | KDBX / Password Safe formats | Ownership-change concerns | None found | [unverified] |
| **KeePassium** | KeePassium Labs (iOS) | Yes / N/A | N/A | KDBX | — | **Cure53 Oct 2024** (all issues fixed) | [unverified] |
| **SafeInCloud** | SAFEINCLOUD SAS (dev. Andrei Shcherbakov) | No / N/A | Uses your own cloud | AES-256 [vendor claim] | None found | None (support said an audit was "planned" [unverified]) | [unverified] |
| **mSecure** | mSeven Software | No / No | No | AES-256; vendor said it had "not implemented rounds of PBKDF2" (forum) | **Nov 2026: encrypted mSecure Cloud database exfiltrated; users told to reset passwords, 2FA and passkeys** | None found | Stores passkeys [secondary] |
| **Passbolt** | Passbolt SA, Belvaux, Luxembourg | Yes (CE) / Yes | Yes | OpenPGP | None found | Cure53 multiple (PBL-01…PBL-13, May 2025); Quarkslab pre-CSPN (ANSSI) 2025 | N/A (team-focused) |
| **Psono** | esaqa GmbH, Vorra, Germany | Yes / Yes | Yes | [not checked] | None found | X41 D-Sec 2024; Cure53 Mar 2025 and Mar 2026 | [unverified] |
| **Total Password** | Total Security Ltd (TotalAV) | No / No | No | AES-256 [vendor claim] | None found | **No published audit** | [unverified] |
| *Passwordstate (enterprise, not on app stores)* | Click Studios (Australia) | No | On-prem | — | **Apr 2021 update-mechanism supply-chain attack (Moserpass, 28 h)**; CVE-2022-3875; Aug 2025 Emergency Access auth bypass (fixed 9.9 build 9972) | — | — |

---

## 2. Cross-cutting research

### 2.1 ETH Zurich / USI, malicious-server analysis (Feb 2026, USENIX Security '26)
- Paper and authors: [IACR ePrint 2026/058](https://eprint.iacr.org/2026/058); [USENIX prepub](https://www.usenix.org/system/files/conference/usenixsecurity26/sec26_prepub_scarlata.pdf)
- Attack counts in the ePrint full version: Bitwarden 12, LastPass 7, Dashlane 6, 1Password 6. Earlier press reports gave 1Password 2 or 3 ([Help Net Security](https://www.helpnetsecurity.com/2026/02/17/password-managers-weaknesses-vault-attacks/); [Infosecurity](https://infosecurity-magazine.com/news/vulnerabilities-password-managers); [The Hacker News](https://thehackernews.com/2026/02/study-uncovers-25-password-recovery.html)).
- Attack classes:
  - key-escrow and account-recovery abuse
  - item-level encryption with unauthenticated metadata, e.g. a "field swap" that leaks plaintext through icon fetching (Bitwarden, LastPass)
  - unauthenticated public keys in sharing
  - downgrades through backwards compatibility
- Vendor responses:
  - **Bitwarden** says all issues are resolved. Its 2025 audit list includes an ETH Zurich "Cryptography Report … assuming a malicious server" ([Bitwarden audits](https://bitwarden.com/help/is-bitwarden-audited.md)).
  - **Dashlane** removed legacy crypto in extension 6.2544.1 (5 Nov 2025). It treats public-key substitution as an accepted risk while it evaluates Key Transparency, and treats transaction replay as an accepted trade-off ([Dashlane blog, 16 Feb 2026](https://www.dashlane.com/blog/zero-knowledge-malicious-server)).
  - **1Password** says the paper found nothing beyond its published white paper, and points to SRP.
- Key point for a new entrant: authenticated encryption of every field and its metadata, verified public keys (key transparency), no silent legacy fallback, and recovery escrow that a malicious server cannot abuse are now table-stakes claims that researchers will test.

### 2.2 DEF CON 33 DOM-based extension clickjacking (Marek Tóth, Aug 2025)
Source: [marektoth.com, updated 14 Jan 2026](https://marektoth.com/blog/dom-based-extension-clickjacking/); also [The Hacker News](https://thehackernews.com/2025/08/dom-based-extension-clickjacking.html), [Nudge Security](https://www.nudgesecurity.com/post/dom-based-extension-clickjacking-vulnerabilities-in-popular-password-managers), [heise](https://heise.de/-10573607).

| Extension | Status (Jan 2026) | Fixed in / date |
|---|---|---|
| 1Password | **Vulnerable** (≤8.11.27.2) | Only the credit-card dialog text was fixed (Aug 2025) |
| LastPass | **Vulnerable** (≤4.150.1) | Card/personal data fixed Dec 2023 |
| Bitwarden | Fixed | 2025.8.2 (31 Aug 2025) |
| Dashlane | Fixed | v6.2531.1 (1 Aug 2025) |
| Enpass | Fixed | 6.11.6 (13 Aug 2025) |
| iCloud Passwords | Fixed | 3.1.30 (21 Oct 2025) |
| Keeper | Fixed | 17.2.0 (25 Jul 2025) |
| LogMeOnce | Fixed | 7.12.7 (9 Sep 2025) |
| NordPass | Fixed | 5.13.24 (15 Feb 2024) |
| Proton Pass | Fixed | 1.31.6 |
| RoboForm | Fixed | 9.7.6 (25 Jul 2025) |
| KeePassXC-Browser (not in the original 11) | Fixed | 1.9.11 (26 Nov 2025) |

Passwordstate also added clickjacking protection in its Aug 2025 release ([THN](https://thehackernews.com/2025/08/click-studios-patches-passwordstate.html)).

### 2.3 Other autofill and phishing research
- **USENIX Security 2025**: Anliker, Lain and Čapkun (ETH Zurich), "Phishing Attacks against Password Manager Browser Extensions". A spoofed in-page "locked vault" UI got more than 30% of participants to type their master password, up to 58% for one manager. [USENIX](https://www.usenix.org/conference/usenixsecurity25/presentation/anliker)
- **AutoSpill** (Gangwal et al., IIIT Hyderabad, Black Hat EU 2023): Android WebView autofill leaked credentials to the host app in 1Password 7.9.4, LastPass 5.11, Enpass 6.8.2, Keeper 16.4.3 and Keepass2Android. Google Smart Lock and Dashlane leaked only when JavaScript injection was used. [Slides](https://i.blackhat.com/EU-23/Presentations/EU-23-Gangwal-AutoSpill-Zero-Effort-Credential-Stealing.pdf) · [TechCrunch](https://techcrunch.com/2023/12/06/your-mobile-password-manager-might-be-exposing-your-credentials/) · [Dashlane](https://dashlane.com/blog/dashlane-protects-from-autospill)
- Earlier work: Oesch & Ruoti, USENIX Security 2020 ([link](https://usenix.org/conference/usenixsecurity20/presentation/oesch)); Silver et al., USENIX Security 2014 ([link](https://usenix.org/conference/usenixsecurity14/technical-sessions/presentation/silver)).

### 2.4 Weak random password generators (a recurring bug class)
- **Kaspersky Password Manager**: the generator was seeded only by time (CVE-2020-27020). Ledger Donjon reported it in 2019 and it took almost two years to fix. [Ledger Donjon](https://www.ledger.com/blog/kaspersky-password-manager) · [TechRadar](https://techradar.com/news/kasperskys-random-password-generator-isnt-actually-random-at-all)
- **RoboForm**: versions before 7.9.14 (Jun 2015) generated passwords from the system clock. Joe Grand used this to recover 43.6 BTC (about $3M) in 2024. [The Block](https://www.theblock.co/news/ecosystems/2024-05-28-researchers-recover-nearly-3-million-in-bitcoin-by-retrieving-lost-password-to-2013-crypto-wallet) · [Tom's Hardware](https://www.tomshardware.com/tech-industry/cryptocurrency/researchers-cracked-open-dollar16-million-bitcoin-wallet-after-20-character-password-was-lost-well-worth-the-six-months-of-effort)

### 2.5 FIDO Credential Exchange (CXP/CXF)
- **CXF** timeline: Working Draft Oct 2024; Review Draft 13 Mar 2025; **Proposed Standard 14 Aug 2025**; errata 9 Mar 2026. **CXP** is still published as a working draft. [CXF PS](https://fidoalliance.org/specs/cx/cxf-v1.0-ps-20250814.html) · [errata](https://fidoalliance.org/specs/cx/cxf-v1.0-ps-errata-20260309.html) · [CXP WD](https://fidoalliance.org/specs/cx/cxp-v1.0-wd-20241003.html)
- Who has shipped it:
  - **Apple**: iOS 26 (Sep 2025), via the system API.
  - **Android**: Google Play Services 26.21+, Android 14+ (23 Jul 2026).
  - **Bitwarden**: iOS and Android ([Bitwarden blog](https://bitwarden.com/blog/security-vendors-join-forces-to-make-passkeys-more-portable-for-everyone/)).
  - **1Password**: iOS import Feb 2026, iOS export Apr 2026, iOS/Android direct transfer May 2026 ([1Password community](https://1password.community/discussions/1password/request-support-apple-passwords-passkey-transfer--export-destination/167429); [iPhone in Canada](https://www.iphoneincanada.ca/2026/05/05/1password-finally-adds-native-iphone-integration-and-new-transfer-tool/)).
- Working-group members without confirmed shipping: Dashlane, NordPass, Microsoft, Samsung, Google, Okta. **Proton Pass** is reported as not supporting it ([Proton UserVoice](https://protonmail.uservoice.com/forums/953584-proton-pass-authenticator/suggestions/51122917-support-fido-alliance-passkey-import-export-standa)). Passkeys that use a signature counter cannot be transferred.

---

## 3. Per-vendor profiles

### 1Password
- **Ownership / HQ**: AgileBits Inc., Toronto. Private. The ICONIQ-led $620M round valued it at $6.8B ([SecurityWeek](https://www.securityweek.com/1password-raises-mammoth-620-million-funding-round/amp/)). CB Insights also lists a $100M raise in Oct 2025 [secondary].
- **Encryption**:
  - Two-Secret Key Derivation: account password + 128-bit Secret Key
  - PBKDF2-HMAC-SHA256 at **650,000** iterations (raised from 100k in white paper v0.4.1, Feb 2023)
  - SRP for authentication
  - [Support: PBKDF2](https://support.1password.com/pbkdf2/) · [white paper changelog](https://agilebits.github.io/security-design/changelog.html)
  - The AES-256-GCM vault cipher is cited by a secondary source; the white paper is the primary reference.
  - Closed source. No self-hosting.
- **Incidents**:
  - **Nov 2026**: an attacker took over an employee's corporate GitHub account. They copied private source code, reached CI/CD, and pushed malicious code to backend services that downloaded customer records. Investigation began 19 Nov; disclosure came 25 Nov.
    - Exposed: names, emails, account/user IDs, creation and last sign-in times, public keys, SRP parameters, and tokens from invitation/provisioning/recovery emails.
    - 1Password says no vault data, vault keys or recovery keys were accessed.
    - The six-digit code was lengthened to ten alphanumeric characters. CI/CD secrets were rotated.
    - Not disclosed: how the account was compromised, or how many users were affected.
    - [1Password advisory](https://1password.com/blog/update-on-nov-2026-security-incident) · [Help Net Security](https://www.helpnetsecurity.com/2026/11/26/1password-breach-github-customer-records/) · [The Hacker News](https://thehackernews.com/2026/11/1password-hacked-customer-data-and.html)
  - **Oct 2023**: Okta support-system compromise reached an IT employee's Okta dashboard; no user data affected ([Dark Reading](https://www.darkreading.com/endpoint-security/1password-latest-victim-okta-customer-service-breach)).
  - Oct 2025: fake Watchtower breach-alert phishing aimed at users ([Malwarebytes](https://www.malwarebytes.com/?p=319653)).
  - DEF CON 2025 clickjacking: still listed as vulnerable in Jan 2026.
  - AutoSpill (2023).
  - ETH Zurich attacks (3 in press reports, 6 in the full paper).
- **Audits / certs / bounty**:
  - ISE pentest and code review (2020)
  - Annual pentests distributed through the Trust Center since 3 Nov 2025 (firms not named)
  - SOC 2 Type 2; ISO 27001:2022, 27017, 27018, 27701
  - Bug bounty on HackerOne since Dec 2024. The top reward was raised to $1M in 2022, when the program was on Bugcrowd; the current level is unverified.
  - [Security assessments](https://support.1password.com/security-assessments/) · [$1M bounty blog](https://1password.com/blog/increasing-our-bug-bounty-investment)
- **Passkeys / CXP**: Yes. CXP on iOS/Android (see §2.5).

### Bitwarden
- **Ownership / HQ**: Bitwarden Inc., Santa Barbara. PSG led a $100M minority round in 2022 (Battery Ventures participated) ([BusinessWire](https://www.businesswire.com/news/home/20220906005153/en)).
- **Open source**:
  - Core clients and server are GPLv3/AGPL; business features are under a source-available license.
  - The Oct 2024 SDK licence controversy ended with the SDK moved to GPLv3 ([The Register](https://www.theregister.com/2024/11/04/bitwarden_gpls_password_manager/)).
  - Official self-hosting. BSI found two "high" bugs in the unofficial Vaultwarden server in 2024 ([heise](https://heise.de/-9982432)).
- **Encryption**:
  - Vault: AES-256-CBC
  - KDF: PBKDF2-SHA256 at 600,000 iterations (default), or Argon2id (Argon2id default parameters not confirmed here: a search snippet of the help page gave memory 32 / iterations 6 / parallelism 4, with no units, which differs from commonly cited 64 MiB / 3 / 4 [unverified])
  - Release 2026.2.1 raised the minimum PBKDF2 count to 600k
  - [KDF docs](https://bitwarden.com/help/kdf-algorithms/) · [encryption](https://bitwarden.com/help/what-encryption-is-used/)
- **Incidents**:
  - **22 Apr 2026**: npm `@bitwarden/cli@2026.4.0` was trojanised for about 93 minutes (17:57–19:30 ET). It carried the credential-stealer `bw1.js`/`bw_setup.js`, which used the Bun runtime and stole GitHub/npm tokens, SSH keys and cloud secrets.
    - Linked to the Checkmarx-related supply-chain campaign attributed to TeamPCP, via a compromised GitHub Action / dev tool.
    - Reportedly the first compromise of a package that used npm trusted publishing.
    - Fixed in 2026.4.1. Vault data and other distributions were not affected.
    - [BleepingComputer](https://www.bleepingcomputer.com/news/security/bitwarden-cli-npm-package-compromised-to-steal-developer-credentials/) · [THN](https://thehackernews.com/2026/04/bitwarden-cli-compromised-in-ongoing.html) · [Palo Alto](https://www.paloaltonetworks.com/blog/cloud-security/bitwardencli-supply-chain-attack/) · [community](https://community.bitwarden.com/t/bitwarden-cli-2026-4-0-infected-with-malware/96126)
  - ETH Zurich: 12 attacks; vendor says all resolved.
  - Clickjacking fixed 31 Aug 2025.
- **Audits / certs**:
  - 2025: Cure53 (extension and autofill overlay, core, desktop, web vault, RustCrypto); ETH Zurich crypto; Unit 42 (mobile); Fracture Labs
  - 2024: IOActive, Mandiant, Cure53, PIE
  - Cure53 every year 2021–2023, plus 2018
  - SOC 2 Type 2, SOC 3, ISO 27001, HIPAA
  - Private HackerOne program (payouts not public)
  - [Audit list](https://bitwarden.com/help/is-bitwarden-audited.md)
- **Passkeys**: All plans. Passkey login to the browser extension in 2025.11.0. Windows 11 passkey-provider beta (Nov 2025). CXP shipped ([blog](https://bitwarden.com/blog/bitwarden-launches-passkey-management/)).

### LastPass
- **Ownership / HQ**: Spun out of GoTo in May 2024 under LMI Parent, L.P. Controlled by Francisco Partners and Elliott Investment Management ([TechRadar](https://www.techradar.com/pro/lastpass-officially-splits-from-former-parent-goto); [press release](https://www.lastpass.com/company/newsroom/b948ad48-3268-4c9e-8b45-0d6d02d0b4e7)).
- **Encryption**: AES-256. PBKDF2 minimum 600,000 for new or updated accounts. Older vaults sat at 5,000 or 100,100 iterations, a central factor in the post-breach cracking ([Trust Center](https://www.lastpass.com/security)). Closed source.
- **2022 breach timeline** ([Wikipedia summary](https://en.wikipedia.org/wiki/2022_LastPass_data_breach)):
  - Aug 2022: a developer laptop was compromised and source code taken.
  - A senior DevOps engineer's home PC was compromised through an unpatched Plex server; a keylogger captured his master password.
  - With that access, the attacker took the backup database and vault backups (unencrypted URLs plus encrypted fields).
- **Fallout**:
  - Crypto thefts: more than 150 victims and over $35M by Sep 2023 (Krebs on Security, as summarised by [Wikipedia](https://en.wikipedia.org/wiki/2022_LastPass_data_breach)); a $150M heist linked by Krebs in Mar 2025.
  - **UK ICO**: £1,228,283 fine (initially proposed £2.6M, cut 30%). Penalty notice dated 20 Nov 2025, announced 11 Dec 2025. Up to 1.6M UK users affected. [ICO](https://ico.org.uk/about-the-ico/media-centre/news-and-blogs/2025/12/password-manager-provider-fined) · [notice PDF](https://ico.org.uk/media2/xfbl1uaa/lastpass-uk-ltd-penalty-notice.pdf)
  - **US class action** (*In re LastPass Data Security Incident Litigation*, 1:22-cv-12047, D. Mass.):
    - about $24.45M settlement: at least $8.2M cash plus up to $16.25M crypto reimbursement (max $900k per claimant)
    - claims deadline 2 Jul 2026; fairness hearing 14 Jul 2026
    - **final approval not confirmed** in sources found
    - [ClassAction.org](https://www.classaction.org/news/8.2m-lastpass-settlement-ends-class-action-lawsuit-over-2022-data-breach) · [Bloomberg Law](https://news.bloomberglaw.com/litigation/lastpass-agrees-to-reimburse-crypto-in-data-breach-settlement) · [RecordingLaw](https://www.recordinglaw.com/us-laws/data-breach-settlements/lastpass-data-breach-settlement/)
  - **Canada** (BC) class settlement final approval 18 Feb 2026 [secondary] ([MobileSyrup](https://mobilesyrup.com/2026/03/27/canada-lastpas-data-breach-settlement-claim/)).
- **Later incidents**:
  - Sep 2025: SEO-poisoned fake "LastPass for Mac" GitHub pages delivering the Atomic macOS Stealer ([LastPass](https://blog.lastpass.com/posts/attack-targeting-macs-via-github-pages)).
  - **Jun 2026**: Klue, a competitive-intelligence vendor, was breached. The attackers used its OAuth tokens to pull LastPass Salesforce support records: names, phone numbers, emails, addresses and support content. Vaults were not accessed. The "Icarus" group claimed it ([TNW](https://thenextweb.com/news/lastpass-klue-supply-chain-breach-customer-data-stolen)).
  - Clickjacking still listed as unfixed in Jan 2026.
  - ETH Zurich: 7 attacks.
- **Certs**: ISO 27001, SOC 2 Type II, SOC 3, BSI C5, TRUSTe [vendor claim]. Has used Bugcrowd ([blog](https://blog.lastpass.com/posts/lastpass-bugcrowd-update)).
- **Passkeys**: GA Aug 2025 ([Help Net Security](https://www.helpnetsecurity.com/2025/08/20/lastpass-passkeys/)).

### Dashlane
- **Ownership / HQ**: Dashlane Inc., New York and Paris (Lisbon office). VC-backed (FirstMark, Bessemer, Sequoia and others) [secondary]. CEO John Bennett (2025 press releases). Free plan ended 16 Sep 2025 ([Dashlane](https://www.dashlane.com/blog/dashlane-free-ending)).
- **Encryption** (from "Security at a Glance", Mar 2026):
  - AES256-CBC-HMAC
  - **Argon2d** (3 iterations, 32 MB, 2 threads)
  - 40-byte device keys
  - Curve25519 pairing for passwordless accounts
  - AWS Nitro Enclaves for Confidential SSO
  - Data hosted in AWS Ireland
  - [White paper](https://dashlane.com/security/white-paper) · [Two-pager PDF](https://www.dashlane.com/uploads/2026/01/Security-at-a-Glance-Two-Pager_Updated-March-2026.pdf)
  - Client source is public (the reason ETH Zurich included it).
- **Incidents**:
  - **Jun 2026** (weekend before 2 Jun): attackers brute-forced the numeric 2FA codes to register new devices, then downloaded encrypted vaults: "at least a dozen" vaults, about 20 accounts. Dashlane gave no details of its fix ([TechCrunch](https://techcrunch.com/2026/06/02/password-manager-dashlane-says-hackers-stole-some-customers-password-vaults/)). Lesson: rate-limit and lock out device registration.
  - ETH Zurich: 6 attacks; downgrade fixed Nov 2025.
  - Clickjacking fixed 1 Aug 2025, but automatic autofill is still on by default.
- **Certs**: SOC 2 Type II, ISO 27001, yearly pentest, bug bounty (platform and payouts not found), CISA Secure by Design pledge.
- **Passkeys**: Yes. CXP status unverified.

### Keeper Security
- **Ownership / HQ**: Chicago. Insight Partners took a $60M minority stake in 2020; Summit Partners is also listed [secondary] ([Insight](https://www.insightpartners.com/about-us/news-press/keeper-security-closes-60-million-in-growth-funding/)).
- **Encryption**: Per-record AES-256-GCM keys. PBKDF2 at 1,000,000 rounds for the master-password key (older docs say 100k). ECC for sharing. A NIST CMVP (FIPS 140) certificate is referenced in search results [unverified] ([Keeper encryption model](https://docs.keeper.io/en/enterprise-guide/keeper-encryption-model)).
- **Incidents**: CVE-2023-36266 (plaintext in memory; disputed) ([NVD](https://nvd.nist.gov/vuln/detail/CVE-2023-36266)). 2019 extension XSS fixed within 3 hours ([release notes](https://docs.keeper.io/release-notes/browser-extensions/browser-extension/older/browser-extension-version-12.4.1)). AutoSpill. Clickjacking fixed 17.2.0.
- **Certs**: FedRAMP High, SOC 2 Type 2, ISO 27001 [vendor claim] ([Keeper security](https://www.keepersecurity.com/security)). Bugcrowd bounty/VDP (payouts not found).
- **Passkeys**: Yes [secondary]. CXP unverified.

### NordPass
- **Ownership / HQ**: Nord Security, Vilnius (NordVPN entity in Panama). Investors: Novator-led $100M (2022, $1.6B valuation); Warburg Pincus-led $100M (2023, about $3B) ([TechCrunch](https://techcrunch.com/2022/04/06/nord-security-the-startup-behind-nordvpn-raises-its-first-ever-funding-100m-at-a-1-6b-valuation); [lithuania.lt](https://lithuania.lt/news/business-and-innovations-in-lithuania/nord-security-raises-100-million-from-warburg-pincus-hits-3-billion-valuation/)).
- **Encryption**: XChaCha20-Poly1305. Argon2id with a 16-byte salt (parameters not published) ([NordPass security](https://nordpass.com/es/security/)). Closed source.
- **Audits**: Cure53 2020 white-box audit (one High finding, fixed) ([NordPass](https://nordpass.com/blog/nordpass-security-audit-2020/)). Later audits unverified. ISO 27001 and SOC 2 Type 2 [vendor/secondary].
- **Incidents**: None found. Clickjacking fixed Feb 2024.

### RoboForm
- **Owner**: Siber Systems [background]. AES-256 with PBKDF2-SHA256 ([RoboForm security](https://fastly.roboform.com/security)). The iteration count is not confirmed by a primary source.
- **Audits**: Secfault Security (2023, plus a full-platform audit in 2025; summary only published) ([help](https://help.roboform.com/hc/en-us/articles/15888502834061-Has-RoboForm-undergone-a-third-party-security-audit); [blog](https://blog.roboform.com/2023/05/17/roboform-completes-third-party-security-audit/)). Bug bounty ([researchers page](https://www.roboform.com/researchers)).
- **Incidents**: Pre-2015 clock-seeded generator (see §2.4). Clickjacking fixed 9.7.6.

### Enpass
- **Model**: Local-first; you sync through your own cloud. SQLCipher with AES-256-CBC and **320,000 PBKDF2-HMAC-SHA512** rounds (white paper v1.4, Aug 2025) ([security](https://enpass.io/security); [white paper](https://dl.enpass.io/docs/whitepaper/enpass-security-whitepaper.pdf)).
- **Audits**: Cure53, Jul 2022 (apps) and May 2023 (Enpass Hub) [secondary for the 2023 one].
- **Incidents**: AutoSpill. Clickjacking fixed 6.11.6. HQ/owner (Sinew Software, India) not confirmed in this research.

### Proton Pass
- **Ownership / HQ**: Proton AG, Geneva. Ownership by the Proton Foundation nonprofit is **unverified here**. In 2025, citing proposed Swiss surveillance-law amendments, Proton said it is moving most physical infrastructure to Germany and Norway; Lumo moved first ([TechRadar](https://www.techradar.com/vpn/vpn-privacy-security/is-proton-leaving-switzerland-legal-uncertainty-of-proposed-surveillance-laws-is-pushing-them-to-make-several-changes); [heise](https://heise.de/-10538664)).
- **Encryption**:
  - Vault key: 32-byte random, encrypted to the user key
  - Item keys and data: AES-256-GCM
  - User key protected by bcrypt of the password
  - Hardened SRP for login
  - OpenPGP (Curve25519) for sharing
  - Clients are open source
  - [Security model](https://proton.me/blog/proton-pass-security-model)
- **Audits**: Cure53 (May–Jun 2023) ([Proton](https://proton.me/blog/pass-open-source-security-audit)). **Recurity Labs (Jan–Apr 2026)**: 57-page report rating it "well above par"; low-severity findings mostly in the CLI, plus subdomain autofill matching ([Proton](https://proton.me/blog/proton-pass-audit-2026)). Public bug bounty since 2014 ([Proton](https://proton.me/blog/bug-bounty-partnership-continues)).
- **Incidents**: None found. Clickjacking fixed 1.31.6.
- **Passkeys**: All plans. CXP reportedly not supported.

### Apple Passwords (iOS 18+)
- **Architecture**: A front end for iCloud Keychain, which is end-to-end encrypted. Escrow recovery uses an HSM cluster that destroys the record after 10 failed attempts ([Apple Platform Security](https://support.apple.com/guide/security/sec3e341e75d/)).
- **Incidents**:
  - CVE-2024-54492: the app fetched icons over HTTP for about three months after launch, opening a phishing vector. Fixed in iOS 18.2; Apple paid no bounty ([9to5Mac](https://9to5mac.com/2025/03/18/apples-passwords-app-was-vulnerable-to-phishing-attacks-for-nearly-three-months-after-launch/)).
  - iCloud Passwords extension clickjacking fixed in 3.1.30 (Oct 2025).
- **iOS 26**: password version history; CXP import/export through ASCredentialExportManager ([MacRumors](https://www.macrumors.com/2025/06/13/apples-passwords-app-gains-version-history-feature/); [9to5Mac](https://9to5mac.com/2025/06/13/ios-26-passkeys-password-transfer/)).

### Google Password Manager
- Optional on-device encryption: Google holds no key, and it cannot be turned off once enabled ([Google](https://support.google.com/accounts/answer/11350823)). The **GPM PIN** (Sep 2024) end-to-end encrypts passkey sync across Android, desktop Chrome and iOS ([Google blog](https://blog.google/technology/safety-security/google-password-manager-passkeys-update-september-2024/)).
- Chrome on Windows: app-bound encryption since Chrome 127 (Jul 2024; cookies first, passwords planned). Infostealers bypassed it within months ([Google Security Blog](https://security.googleblog.com/2024/07/improving-security-of-chrome-cookies-on.html); [Elastic](https://www.elastic.co/security-labs/katz-and-mouse-game)).
- CXP on Android via Play Services (Jul 2026).

### Microsoft (Authenticator, Edge)
- **Authenticator autofill retirement (2025)**:
  - June 2025: saving new passwords stopped
  - July 2025: autofill stopped
  - August 2025: stored passwords no longer accessible in the app
  - Passwords and addresses moved to Edge / Microsoft Password Manager tied to the Microsoft account; generated-password history and payment cards were not carried over
  - Month-level dates come from press coverage; Microsoft's page gives no dates
  - [Microsoft support](https://support.microsoft.com/en-US/authenticator/changes-to-microsoft-authenticator-autofill) · [TechRadar](https://www.techradar.com/pro/security/microsoft-authenticator-begins-password-autofill-phase-out-this-week-so-export-now-or-you-could-lose-them-forever) · [9to5Mac](https://9to5mac.com/2025/06/30/reminder-microsoft-authenticator-is-dropping-password-autofill-in-july/)
- **Edge plaintext-in-memory (May 2026)**: Researcher Tom Jøran Sønstebyseter Rønning showed that Edge decrypted every saved password into process memory at startup. Microsoft first said this was "by design", then changed it: Edge 148+ decrypts passwords only on demand ([Malwarebytes, 18 May 2026](https://www.malwarebytes.com/blog/news/2026/05/microsoft-is-changing-edges-plaintext-password-behavior); [Tom's Guide](https://www.tomsguide.com/computing/online-security/only-chromium-based-browser-ive-tested-that-behaves-this-way-microsoft-edge-has-a-huge-password-vulnerability-researcher-claims)).

### Samsung Pass
- Passkeys and credentials sync through Knox Matrix "Credential Sync" ([Samsung CH](https://news.samsung.com/ch/beitragsserie-zu-knox-security-die-knox-journals-passwortlose-sicherheit-6-6)). Encryption-at-rest details not public.
- CVE history, mostly needing local/physical access:
  - [CVE-2022-39892](https://www.incibe.es/en/incibe-cert/early-warning/vulnerabilities/cve-2022-39892) (CVSS 9.8, "keep open" auth bypass)
  - [CVE-2022-39910](https://nvd.nist.gov/vuln/detail/CVE-2022-39910)
  - [CVE-2023-30675](https://nvd.nist.gov/vuln/detail/CVE-2023-30675)
  - CVE-2023-42554/42575
  - [CVE-2024-49405](https://nvd.nist.gov/vuln/detail/CVE-2024-49405)
  - [CVE-2026-21057](https://nvd.nist.gov/vuln/detail/cve-2026-21057) (OOB write, fixed 5.2.10.3)

### Zoho Vault
- Client-side AES-256 with a PBKDF2-HMAC-SHA256 master key ([spec PDF](https://cdn.zoho.com/sites/zweb/images/vault/zoho-vault-security-specifications.pdf)). ISO 27001/27017/27018 and SOC 2 Type II, audited annually ([Zoho FAQ](https://www.zoho.com/ar/security-faq.html)). Zoho bug bounty pays up to $3,000 for critical issues ([bugbounty.zoho.com](https://bugbounty.zoho.com/bb/info)).

### Sticky Password
- Lamantine Software a.s., Orlí 1, Brno, CZ; founders include ex-AVG staff. Has licensed technology to third parties, reportedly including Kaspersky ([Chrome Web Store](https://chromewebstore.google.com/publisher/lamantine-software-as/uc875efa1542cd6dc09584c942b584bf8); [e15](https://www.e15.cz/magazin/puvodni-tvurci-avg-v-brne-formuji-novy-bezpecnostni-projekt-1041957)). AES-256 local encryption [vendor claim]. No audit found.

### Norton Password Manager / Avira Password Manager (Gen Digital)
- **Norton**: AES-256, zero-knowledge [vendor claim]; KDF not published ([Norton support](https://support.norton.com/sp/en/us/home/current/solutions/v2023020811075540)).
  - Credential stuffing from about 1 Dec 2022, detected 12 Dec. About 6,450 customers who appeared to use the password manager were notified; 925k accounts were secured ([TechCrunch](https://techcrunch.com/?p=2470499); [GovInfoSecurity](https://www.govinfosecurity.com/norton-password-manager-accounts-at-risk-after-attack-a-20943)).
- **Avira**: Part of Gen Digital via Norton's acquisition (Avast merger 2022 [background]).
  - **CVE-2026-12068** (NVD, 12 Jun 2026; CVSS 3.1 7.4): a cross-origin iframe can receive credentials autofilled for the parent page in Firefox (CWE-669). The CNA says **no software update is currently planned** ([NVD](https://nvd.nist.gov/vuln/detail/CVE-2026-12068); [cve.report](https://cve.report/CVE-2026-12068)).
  - KDF: an old forum post mentions PBKDF2 at 10k [unverified] ([Avira community](https://support.avira.com/hc/de/community/posts/360012865577-Was-Avira-Password-Manager-Audited-What-Encryption-Algorithm-is-being-used)).

### Kaspersky Password Manager
- CVE-2020-27020 (weak generator; see §2.4).
- **US ban**: no new US sales from 20 Jul 2024; no updates after 29 Sep 2024. US users were migrated to UltraAV (Pango) [secondary] ([BIS](https://www.bis.gov/press-release/commerce-department-prohibits-russian-kaspersky-software-u.s.-customers); [Kaspersky FAQ](https://support.kaspersky.com/us/faq/2024-us-sales-statement)). Unsuitable for US market comparison.

### McAfee True Key
- Native apps are end-of-life. Standalone subscriptions cannot be renewed; True Key survives only as an extension inside McAfee bundles ([McAfee forum](https://forums.mcafee.com/t5/True-Key/True-Key-Premium-can-t-renew-it-anymore/m-p/705246); [Tom's Guide](https://tomsguide.com/us/true-key,review-3779.html)). No exact EOL date found.

### Bitdefender Password Manager
- AES-256-CCM, SHA-512, bcrypt, HTTPS/WSS [vendor claim] ([Bitdefender](https://bitdefender.com/en-gb/solutions/password-manager)). No audit or incidents found. Some reviews call it "SecurePass" [secondary].

### KeePass family (local-file, open source)
- **KeePass 2.x**: KDBX4 with AES-256 or ChaCha20; Argon2d is the default KDF (Argon2id and AES-KDF are also available) ([KDBX 4](https://keepass.info/help/kb/kdbx_4.html)).
  - CVE-2023-32784: master password recoverable from memory; fixed in 2.54.
  - CVE-2023-24055: config-file export trigger; disputed by the developer ([BleepingComputer](https://www.bleepingcomputer.com/news/security/keepass-disputes-vulnerability-allowing-stealthy-password-theft/)).
  - 2025 "KeeLoader": a trojanised, signed KeePass build pushed through Bing ads and typosquat domains. It dropped Cobalt Strike and led to ESXi ransomware (UNC4696) ([WithSecure](https://www.withsecure.com/en/resources-hub/w-labs/keepass-trojanised-in-advanced-malware-campaign/)).
  - Audits: EU-FOSSA 2016; BSI/MGM code analysis 2024 (low findings only) ([heise](https://heise.de/-9982432)).
- **KeePassXC**:
  - Molotnikov audit, Jan 2023, v2.7.4 ([PDF](https://KeePassXC.org/assets/pdf/KeePassXC-Review-V1-Molotnikov.pdf))
  - **ANSSI Security Visa, Nov 2025** (v2.7.9, valid 3 years) ([Privacy Guides](https://www.privacyguides.org/news/2025/11/25/keepassxc-awarded-anssi-security-visa/))
  - Nov 2025 AI-assistance disclosure policy caused community debate ([Linuxiac](https://linuxiac.com/keepassxc-clarifies-ai-policy-used-only-in-development-never-in-the-app/))
  - Browser-extension clickjacking fixed 1.9.11
- **KeePassDX** (GPLv3; AES, Twofish, ChaCha20, Argon2) and **Keepass2Android**: no audits found; Keepass2Android was affected by AutoSpill.
- **Strongbox**: acquired by Applause in Mar 2025, prompting user concern over monetisation ([heise](https://heise.de/-10316743); [Michael Tsai](https://mjtsai.com/blog/2025/03/14/strongbox-acquired-by-applause-group)).
- **KeePassium**: Cure53, Oct 2024 (10 days, full source). Top finding: weak master passwords allowed without warning; also flagged AES-KDF weaknesses. All fixed ([report](https://keepassium.com/audit/2024-10-Cure53.pdf); [KB](https://support.keepassium.com/kb/security-audits/)).

### SafeInCloud
- SAFEINCLOUD SAS (App Store seller: Andrei Shcherbakov). AES-256; syncs through the user's own cloud [vendor claim]. No audit found ([App Store](https://apps.apple.com/us/app/password-manager-safeincloud-1/id785120026)).

### mSecure
- mSeven Software. AES-256 end to end. A staff support reply said "we have not implemented rounds of PBKDF2 hashing" and that the master password is "not what's used to actually encrypt your data" [secondary/forum] ([support](https://support.msecure.com/de/support/discussions/topics/36000024049)).
- **Nov 2026 incident**: an unauthorized actor obtained an encrypted copy of the mSecure Cloud database (customer notice about 3 Nov 2026). Users were told to change stored passwords, reset 2FA and remove passkeys. Not disclosed: attack vector, timing, or user count ([BleepingComputer](https://bleepingcomputer.com/news/security/msecure-password-manager-hack-prompts-password-reset-warnings); [TechRadar](https://techradar.com/pro/security/top-password-manager-msecure-tells-users-to-change-passwords-immediately); [eSecurityPlanet](https://www.esecurityplanet.com/threats/news-msecure-security-incident-password-warning/)).

### Passbolt
- Passbolt SA, Belvaux, Luxembourg. Open-source Community Edition. Self-hosted or cloud. OpenPGP-based.
- Audits: many Cure53 rounds, including PBL-13 (Apr–May 2025, v5.1); Quarkslab pre-CSPN for ANSSI (2025); white paper v5.10 (Mar 2026) ([audit results](https://www.passbolt.com/incidents/passbolt-v5-1-security-audit-results); [white paper](https://www.passbolt.com/docs/files/security_white_paper_-_passbolt_pro_edition_v5.10_-_(march_2026_-_rev10).pdf)).

### Psono
- esaqa GmbH, Vorra, Germany. Open source, self-hosted or SaaS.
- Audits: X41 D-Sec (Jun 2024); Cure53 (Mar 2025: extensions and API); Cure53 (Mar 2026: Console) ([2025](https://psono.com/blog/security-audit-2025); [2026](https://psono.com/blog/security-audit-2026)).

### Total Password
- Total Security Ltd (TotalAV). AES-256 and zero-knowledge are vendor claims only; **no independent audit is documented**. Steep renewal pricing ([Security.org](https://www.security.org/password-manager/total-password); [Cybernews](https://cybernews.com/password-managers/total-password-review/)).

### Kape / ExpressVPN Keys (context)
- The Keys feature inside the ExpressVPN app sunset on 5 Mar 2026, replaced by the standalone ExpressKeys app. Lapsed subscribers can no longer add new items ([ExpressVPN](https://expressvpn.com/blog/expresskeys-password-manager/); [Tom's Guide](https://www.tomsguide.com/computing/vpns/expressvpn-has-secretly-nerfed-its-free-forever-password-manager)). Cure53 has a pentest report on ExpressKeys ([PDF](https://cure53.de/pentest-report_expressvpn-expresskeys.pdf)), not reviewed in detail.

### Passwordstate (enterprise reference case)
- Apr 2021: a 28-hour supply-chain attack through the in-app updater (Moserpass), followed by phishing that reused the breach notice; the updater was later removed ([TechCrunch](https://techcrunch.com/2021/08/04/passwordstate-supply-chain-attack/)).
- CVE-2022-3875 (API auth bypass, CVSS 9.1).
- Aug 2025 Emergency Access auth bypass, fixed in 9.9 build 9972 ([THN](https://thehackernews.com/2025/08/click-studios-patches-passwordstate.html)).

---

## 4. Not verified / open questions
- Final court approval of the US LastPass settlement (hearing 14 Jul 2026; no order found).
- How the 1Password employee's GitHub account was taken over, and how many customers were affected.
- How Dashlane's 2FA brute force succeeded, and what it changed afterwards.
- The mSecure attack vector and the KDF actually in use.
- Whether 1Password and LastPass have fixed the DEF CON clickjacking issues since Jan 2026.
- Current bug-bounty payout ceilings for 1Password (HackerOne), Bitwarden (private), Keeper, Dashlane and NordPass.
- RoboForm's PBKDF2 iteration count and SOC 2 status; Norton's KDF; Avira's current KDF; SafeInCloud/Sticky/Total Password/Bitdefender internals.
- CXP shipping status for Dashlane, NordPass, Keeper, Proton Pass, Enpass, RoboForm, Samsung and Microsoft.
- Proton AG's ownership structure (Proton Foundation) and the final status of the Swiss surveillance-law revision.
- NordPass's legal entity and jurisdiction; Enpass's owner and HQ.
- Exact McAfee True Key end-of-life date.
