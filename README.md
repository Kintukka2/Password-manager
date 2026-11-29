# Void

**Every key, one place. Nothing to leak.**

A local-only password manager for Android (built for a Pixel), designed in black and white.
No account, no cloud, no tracking. The vault never leaves the phone.

<p align="center"><img src="docs/lock.gif" width="300" alt="Unlock animation"> &nbsp; <img src="docs/generator.gif" width="300" alt="Generator scramble"></p>

| | | | |
|---|---|---|---|
| ![Lock](docs/screenshots/02_lock.png) | ![Vault](docs/screenshots/03_vault.png) | ![Detail](docs/screenshots/04_detail.png) | ![Generator](docs/screenshots/06_generator.png) |
| ![Health](docs/screenshots/07_health.png) | ![Card](docs/screenshots/05_card.png) | ![Settings](docs/screenshots/09_settings.png) | ![Onboarding](docs/screenshots/01_onboarding.png) |

## Features

- **Vault**: logins, payment cards and secure notes. Search, filters, favourites, tags, A–Z index and long-press to copy.
- **Particle-sphere lock screen**: 2,400 depth-lit particles that you can drag, which tighten while the key is derived and scatter when the vault unlocks.
- **PIN unlock (6 or 8 digits)**: the PIN goes through Argon2id and encrypts the vault key, and that result is encrypted again by a hardware Keystore key (StrongBox when available) that only works while the phone is unlocked. A copied vault can't be brute-forced offline. Five wrong PINs erase PIN unlock, and guessable PINs are refused.
- **Fingerprint unlock**: the vault key is wrapped by an Android Keystore key, held in StrongBox (Titan M2) when available. That key requires a Class 3 biometric for each use and is destroyed if a new fingerprint is enrolled.
- **Autofill service**: fills apps and browsers. It matches websites by registrable domain and apps by package name. Website domains are only trusted when they come from known browsers, so a WebView inside another app can't phish your credentials. It can save new logins, works with keyboard inline suggestions, and puts the 2FA code on the clipboard after filling.
- **2FA codes (TOTP)**: RFC 6238 with SHA-1/256/512 and 6 or 8 digits. Add them by scanning a QR code (Google code scanner, no camera permission needed) or by pasting the secret or an `otpauth://` link. The code shows with a countdown ring.
- **Generator**: random passwords, EFF word passphrases and PINs, shown in a terminal-style panel. It has a snapping length drum, a scramble-reveal effect and live entropy and crack-time figures.
- **Health**: a 0–100 score from weak, reused, old and breached passwords, and from sites that support 2FA but don't have it set up. It includes an opt-in breach scan (HIBP k-anonymity, padded responses).
- **Import** from Bitwarden (CSV and JSON), 1Password, Chrome/Edge, Firefox, Apple Passwords, LastPass, Proton Pass, Dashlane, NordPass, Keeper, Enpass, KeePassXC, or a Void backup.
- **Export** as an encrypted `.void` backup, or as plaintext CSV after a warning.
- **Hygiene**: clipboard entries are marked sensitive and cleared automatically. Auto-lock and lock on screen-off are built in. `FLAG_SECURE` blocks screenshots, and the app is hidden in Recents. The vault is excluded from cloud backup and device transfer.

## Security model

```
master password ──Argon2id(m=64 MiB, t=3, p=1, 128-bit salt)──▶ KEK
random 256-bit vault key ──AES-256-GCM(KEK, aad = header)──▶ wrappedKey
vault JSON ──AES-256-GCM(vault key, aad = header)──▶ payload
```

- The header (format, version, every KDF parameter and the salt) is authenticated on both layers. Tampering or a KDF downgrade fails decryption, and parameters below the minimums are refused before any key derivation happens.
- All metadata (titles, URLs, usernames) is inside the encrypted payload.
- Writes are atomic (temp file, then fsync, then rename) and keep a last-known-good copy. A revision counter detects rollback to an older vault file.
- The only network access is the opt-in breach check, which sends just 5 hex characters of each SHA-1 hash.
- Design choices come from the 2026 research in [`research/`](research/REPORT.md). Because there is no server at all, the "malicious server" attacks found by ETH Zurich in cloud managers don't apply.

## Build

Requirements: JDK 17 or newer and the Android SDK (platform 36).

```bash
./gradlew :app:assembleDebug            # debug APK
./gradlew :app:testDebugUnitTest        # unit tests + Robolectric screenshot renders (app/build/screenshots)
./gradlew :app:assembleRelease          # needs signing.properties (not committed)
```

`signing.properties` (git-ignored):
```
storeFile=/path/to/void-release.jks
storePassword=…
keyAlias=void
keyPassword=…
```

## Install on a Pixel

1. Copy `app-release.apk` to the phone and open it. Allow "Install unknown apps" for whichever app you opened it from.
2. Open Void and create your master password.
3. **Void → Settings → Set Void as autofill service**. In Chrome, also enable *Settings → Autofill services → Autofill using another service*.

## Project layout

```
app/src/main/java/app/voidvault/
  crypto/      Argon2id + AES-GCM, Keystore biometric key
  vault/       model, envelope format, VaultManager (state, auto-lock, atomic I/O), prefs
  totp/        RFC 6238 + otpauth parsing
  generator/   passwords, passphrases, strength estimator
  audit/       health analysis, Pwned Passwords k-anonymity client
  io/          CSV/JSON importers, CSV export
  autofill/    AutofillService, structure parser, matching, unlock activity
  ui/          theme (Halden + JetBrains Mono), effects (particle sphere, AGSL dither, scramble text, drum picker), screens
design/        design brief, fonts, reference captures
research/      app store market research
```

Fonts: [Halden](https://fontzz.vercel.app/) (fontzz) and JetBrains Mono, both under SIL OFL 1.1.
