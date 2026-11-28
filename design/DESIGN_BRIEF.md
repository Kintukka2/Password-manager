# Design Brief: black and white, minimalist, sleek

Target: native Android (Kotlin + Jetpack Compose), Pixel phone, personal use.
Direction: pure black canvas, white type, grey hierarchy, hairline structure, one restrained teal accent. Large, tightly tracked grotesk headlines, small mono uppercase labels, sharp corners. Motion is slow on the way in and fast on feedback.

Sources: renders of mercuryo.io, lapetitejumelle.com, cantor8.io, temporal.xyz and fontzz.vercel.app at 412x915 (mobile) and 1440x900 (desktop), with computed styles and CSS pulled through Playwright. The user's screenshots of Trionn, xmcp.dev, sharelocal.dev and a launcher mockup were also used. Ten screenshots are in `design/references/`.

---

## 1. Fonts

### What fontzz showed
fontzz.vercel.app (by Hassan and Youssef, repo `Luffixos/fontzz`, also linked as `Nutlope/fontzz`) is a catalogue of **36 original type families drawn in code**. Every family has a variable `wght` axis from 100 to 900, nine static TTFs and a WOFF2, and all are released under **SIL OFL 1.1**. The catalogue is split into Sans 12, Serif 12, Display 9 and Mono 3:

- **Sans:** Halden (neo-grotesque), Rondel (geometric), Tessera (squared grotesque), Alder (humanist), Mallow (rounded), Strata (condensed grotesque), Plaza (extended), Tempo (slanted), Pebble (soft square), Beacon (legible sans), Aurelia (flared), Cove (rounded geometric)
- **Display:** Vesper, Topsy, Orbit, Diode (dot matrix), Marquee, Gravure, Rewind, Spire, Vector
- **Mono:** Signal (monospace), Tally (slab monospace), Fathom (geometric monospace)
- Each family has 285 characters covering Latin-1 and part of Latin Ext-A, with figures, currency and arrows. There is no Cyrillic or Greek, and there are **no OpenType features** (no tnum, no slashed zero).
- The fontzz site itself uses Halden for all its UI, on a warm off-white `#F3F2EE` with ink `#141413`.

### Chosen pairing

| Role | Family | License | Why |
|---|---|---|---|
| Display / UI / body | **Halden** (fontzz) | OFL 1.1 | It is fontzz's own house face. As a clean neo-grotesque it holds up at 64sp+ with -0.045em tracking, which matches the Trionn and Temporal headline look. Its light weight works well for the accent line ("one place.") and its 400 is readable as body text. It also comes from the font site the user pointed to. |
| Mono (labels, secrets, generator) | **JetBrains Mono** (google/fonts) | OFL 1.1 | It has a **dotted zero and clearly different `l` / `1` / `I`**, which a password manager must have. All three fontzz monos (Signal, Tally, Fathom) draw `0` and `O` the same and make `1` and `l` hard to tell apart. fontzz's own README lists "slashed zero to Signal and Tally" as a roadmap item. In the mockup (`references/font_pairing_mock.png`) JetBrains Mono's uppercase labels look almost the same as Signal's, so nothing is lost visually. |
| Optional alt mono | Signal (fontzz) | OFL 1.1 | Kept in `fonts/alt/` for purely decorative uppercase labels if you want a 100% fontzz look. **Never use it for secrets.** |

Rejected: Tessera. It is distinctive and squared but reads too "sci-fi" in body text. Plaza is too wide for a phone. Diode, the dot-matrix face, could be a fun splash or easter-egg wordmark only.

### Files (`design/fonts/`), all verified with fontTools

| File | Family / style | usWeightClass | Notes |
|---|---|---|---|
| `display_light.ttf` | Halden Light | 300 | 297 glyphs, full printable ASCII |
| `display_regular.ttf` | Halden Regular | 400 | |
| `display_medium.ttf` | Halden Medium | 500 | |
| `display_semibold.ttf` | Halden SemiBold | 600 | |
| `display_variable.ttf` | Halden, wght 100–900 | var | 59 KB, for `FontVariation` animation |
| `mono_regular.ttf` | JetBrains Mono Regular | 400 | instanced from the variable font, 1179 glyphs |
| `mono_medium.ttf` | JetBrains Mono Medium | 500 | instanced from the variable font |
| `mono_variable.ttf` | JetBrains Mono, wght 100–800 | var | |
| `OFL_display_halden.txt`, `OFL_mono_jetbrains.txt` | licences | | ship these in the app's open-source notices |
| `alt/mono_alt_signal_{regular,medium}.ttf`, `alt/OFL_signal.txt` | Signal | 400/500 | optional; `res/font` cannot have subfolders, so flatten before use |

Compose wiring: copy the TTFs into `app/src/main/res/font/`. Then:
```kotlin
val Display = FontFamily(
    Font(R.font.display_light, FontWeight.Light),
    Font(R.font.display_regular, FontWeight.Normal),
    Font(R.font.display_medium, FontWeight.Medium),
    Font(R.font.display_semibold, FontWeight.SemiBold),
)
val Mono = FontFamily(Font(R.font.mono_regular, FontWeight.Normal), Font(R.font.mono_medium, FontWeight.Medium))
// Variable (API 26+): Font(R.font.display_variable, variationSettings = FontVariation.Settings(FontVariation.weight(350)))
```
Halden has no tabular figures, so **render counters, timers, TOTP codes and lengths in Mono**.

---

## 2. Colour tokens

These are measured values. Temporal: page `#0A0A0A`, accent CSS `rgb(110,240,220)`, particles on screen peak at `rgb(96,210,193)`, body grey `#B8B8B8`, hairline `#232323`. Mercuryo: `#000`, card borders white at 7–12% alpha, text white at 60%. La Petite Jumelle: pure `#000` / `#FFF`.

| Token | Hex | Use |
|---|---|---|
| `bg` | `#000000` | app background (true black, saves OLED power) |
| `bgRaised` | `#0A0A0A` | sheets, cards, terminal panels (Temporal page colour) |
| `bgElevated` | `#121212` | dialogs, pressed rows |
| `surfaceLine` | `#1F1F1F` | hairline dividers (list rows, grid) |
| `line` | `#2A2A2A` | stronger hairline (input outline, card border) |
| `lineStrong` | `#3A3A3A` | focused or hovered outline |
| `textPrimary` | `#FFFFFF` | headlines, primary values |
| `textSecondary` | `#B8B8B8` | body text, descriptions (Temporal `p`) |
| `textTertiary` | `#8C8C8C` | mono labels, metadata |
| `textMuted` | `#5A5A5A` | indices "01", disabled, placeholder |
| `onWhite` | `#0A0A0A` | text on the solid white primary button |
| `accent` | `#6EF0DC` | **the only colour**: accent word, focus caret, success, live dot, particles |
| `accentDim` | `#60D2C1` | particle peak on screen / pressed accent |
| `accentLow` | `#6EF0DC` at 18% (`#2E6EF0DC`) | accent hairlines and tinted borders (Temporal uses 18–50%) |
| `danger` | `#FF5A4F` | breach / weak password only; use it sparingly and pair it with a text label |

Rules: no gradients except particle and dither alpha. No shadows. Elevation comes from a 1px line or a step from `#000` to `#0A0A0A`, never from blur. The accent covers at most about 5% of any screen.

---

## 3. Type scale (sp)

Tracking is derived from the references. Temporal H1 is 129.6px at -0.035em with line-height 0.95. H2 is 72px at -0.03em with line-height 1.0. 46px is set at -0.02em. Body is 20/32 at -0.004em. Nav labels are 11px uppercase at +0.14em. Cantor8 mono labels are 13px uppercase at +0.08em. Mercuryo body is 16.7/23.3. All tracking values below are in em.

| Style | Font | Size | Weight | Tracking | Line height | Notes |
|---|---|---|---|---|---|---|
| `displayXL` | Halden | 64 | 500 | -0.045 | 0.92× (59) | onboarding / lock screen hero, 2–3 words |
| `displayL` | Halden | 48 | 500 | -0.04 | 0.95× (46) | screen titles ("Vault") |
| `displayAccent` | Halden | same as above | 300 | same | same | accent second line, `accent` colour |
| `headline` | Halden | 32 | 500 | -0.03 | 1.05× (34) | item detail title |
| `title` | Halden | 22 | 400 | -0.015 | 1.2× (26) | section heads, sheet titles |
| `body` | Halden | 16 | 400 | -0.005 | 1.5× (24) | descriptions, notes |
| `bodyLarge` | Halden | 20 | 400 | -0.01 | 1.3× (26) | list item primary (site name) |
| `bodySmall` | Halden | 14 | 400 | 0 | 1.45× (20) | helper text |
| `labelMono` | JetBrains Mono | 11 | 500 | +0.12 | 1.0 | UPPERCASE: nav, section tags, "COPY →" |
| `labelMonoLarge` | JetBrains Mono | 13 | 500 | +0.08 | 1.0 | UPPERCASE: buttons |
| `monoBody` | JetBrains Mono | 13 | 400 | 0 | 1.45× | usernames, URLs, metadata |
| `secret` | JetBrains Mono | 20 | 400 | +0.02 | 1.5× | revealed password / generator output |
| `secretXL` | JetBrains Mono | 32 | 500 | +0.04 | 1.1× | TOTP code, grouped "482 913" |

In Compose, `letterSpacing = (-0.045).em` maps directly. Set `lineHeightStyle = LineHeightStyle(Alignment.Center, Trim.Both)` on the display styles so the tight leading does not clip.

---

## 4. Spacing scale (dp, 4-pt base)

`2, 4, 8, 12, 16, 20, 24, 32, 48, 64, 96`

- Screen side gutter: **20dp** (Temporal mobile gutter is 20px).
- List row: 18dp vertical padding with a 1px divider. Primary line (20sp) plus mono meta (13sp) with a 4dp gap.
- Section gap: 48dp. Space between the hero headline and the first content: 64dp.
- Bottom action bar: 20dp gutter, 8dp gap between buttons, 28dp from the bottom inset.
- Leave large empty space above the fold, as La Petite Jumelle and the launcher mockup do. Restraint is part of what makes it impressive.

---

## 5. Borders and hairlines

- Draw every structural line at **1px** (`Dp.Hairline`, or 1/density for true device pixels), colour `surfaceLine` or `line`.
- Lists are separated by full-bleed horizontal rules, not cards. Use a rule above the first row as well (Trionn and Temporal both do).
- Outline (secondary) button: 1px `#FFFFFF`. Primary button: solid `#FFFFFF` fill with `#0A0A0A` text (Temporal and xmcp).
- Use dashed 1px borders (4 on, 3 off) only for "badge / meta" chips, such as `v1.0`, `LOCAL ONLY` or `NO CLOUD` (xmcp version badge).
- Temporal uses accent-tinted hairlines at 18–50% alpha (`accentLow`) for the frame of a "live" or "active" element (terminal, focused field).
- Optional frame: two vertical hairlines at the gutters running the full screen height. Temporal uses these "rails" on mobile.

---

## 6. Corner radius policy

- **0dp by default** for buttons, inputs, cards, sheets' inner content and the terminal window (Trionn, xmcp, Temporal and Cantor8 use 0–4px).
- **4dp** at most for small chips and tooltips.
- **Full pill (50%)** only for the circular clock or lock ring, status dots, and one "SKIP"-style ghost pill (La Petite Jumelle).
- The bottom sheet top corners stay square. Avoid Material's 28dp default everywhere: override `MaterialTheme.shapes` to `RectangleShape`.

---

## 7. Motion

Observed:
- **Temporal:** `--ease-out: cubic-bezier(.22,1,.36,1)` (easeOutQuint), `--ease-in-out: cubic-bezier(.65,0,.35,1)`. Durations are 120ms (colour/hover), 220ms (transform/bg) and 720ms (entry: fade plus 14px translateY), with 60ms staggers. Caret blink is 1s `steps(2)`. A slow "breathe" loop runs at 5.2–14s (scale 1→1.035, ±0.4° rotation). The live dot pulses at 2.2s.
- **Mercuryo:** `cubic-bezier(.5,1,.89,1)` at 250 / 500 / 750ms, `cubic-bezier(.16,1,.3,1)` at 550ms, and a springy `cubic-bezier(.34,1.56,.64,1)` at 1s for hero cards.
- **Cantor8:** `cubic-bezier(.16,1,.3,1)` at 950ms for big transforms, `(.22,1,.36,1)` at 620ms for reveals, 400ms ease for simple states.
- **La Petite Jumelle:** `cubic-bezier(.19,1,.22,1)` (easeOutExpo) at 750ms, `(0,.5,.5,1)` at 300ms. Per-letter staggered rise and rotate on giant uppercase words.

Tokens for Compose:
```kotlin
val EaseOutQuint = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)   // default
val EaseInOut    = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
val EaseOutExpo  = CubicBezierEasing(0.19f, 1f, 0.22f, 1f)   // big reveals
object Dur { const val instant = 120; const val quick = 220; const val reveal = 720; const val hero = 950; const val stagger = 60 }
```
Principles:
1. Feedback is instant (120ms colour, no bounce). Entrances are slow (720ms ease-out plus a 14dp rise and fade).
2. Stagger list rows and letters by 40–60ms, and cap the total at about 400ms.
3. Ambient motion (particles, breathe) runs at 5–14s periods and very low amplitude. It pauses when the vault is backgrounded and respects "Remove animations".
4. Do not use springs on content. Allow at most one overshoot (`.34,1.56,.64,1`) for a single celebratory moment, such as vault unlocked.
5. Wire haptics to state changes: `HapticFeedbackType.TextHandleMove` on scramble ticks, `LongPress` on copy.

---

## 8. Signature UI ideas (translatable to Compose)

1. **Particle sphere vault core** (Temporal). On the lock screen, a Fibonacci sphere of about 2–4k dots in `accent`, with alpha set by z-depth from 0.15 to 0.9 and dots 1–1.5px. Draw it in `Canvas` with `drawPoints` and rotate it slowly over a 30s period. On biometric success it **contracts, then disperses** outward over 720ms with EaseOutExpo. While unlocking, the dots can drift toward the touch point.
2. **Oversized tight headlines** (Trionn, Temporal, La Petite Jumelle). A 48–64sp Halden title at -0.045em, where the second line is light-weight and teal: "Every key, / *one place.*"
3. **Mono uppercase labels with arrows and underline** (Trionn "START A PROJECT →"). Examples: `COPY PASSWORD →` and `OPEN SITE ↗`. A 1px underline draws from left to right over 220ms on press.
4. **Scramble-text reveal** (Trionn/xmcp style). On reveal, each character of the password cycles through random glyphs from the generator charset for about 300ms and settles left to right with a 25ms stagger. The same effect plays in reverse when the password is hidden. Use a mono font so the width never jumps.
5. **Terminal-style generator** (sharelocal, Temporal's `nozomi.config` window). A `#0A0A0A` panel with a 1px `accentLow` border and a header row of three 6dp grey dots plus a mono filename (`generator.sh`). The body reads `$ generate --len 24 --symbols` with the `$` in `accent`, followed by the output on the next line and a blinking block caret (1s steps). Tapping any flag toggles it.
6. **Wheel-picker / drum numbers** (Mercuryo stats carousel). For password length or vault stats, a vertical snap list where the centre item is white at 32–48sp and the neighbours fade to 20% opacity with a slight blur and scale. Build it with `LazyColumn`, `SnapFlingBehavior` and `graphicsLayer`.
7. **Hairline index list** (launcher mockup, Trionn). A plain text list with full-bleed 1px rules, site name in 20sp Halden, username in 13sp mono grey, and a right-aligned mono index `01 02 03` in `textMuted`. There are no icons or favicons by default, which keeps it typographic.
8. **Thin circular ring** (launcher clock, Cantor8 dotted circle). A 1px ring, or a ring of about 96 dots, around the lock-screen fingerprint area. It can work as the **auto-lock countdown** or the **TOTP 30s timer**, with the arc draining in accent and a mono countdown in the centre.
9. **Dither / noise texture** (xmcp pixel art). A 1-bit ordered-dither (Bayer 4×4) rendering of an abstract shape or the vault sphere for empty states and onboarding. Generate it once as an `ImageBitmap` or with an AGSL `RuntimeShader` (API 33+, fine on a Pixel). The dither can "resolve" from coarse to fine as a loading state.
10. **Dashed meta badges** (xmcp version badge). Small 1px dashed chips such as `v0.1 · LOCAL · AES-256`, made with `PathEffect.dashPathEffect`.
11. **Solid white plus outline button pair** (xmcp, Temporal). The primary button is a full-width white block with black mono label; the secondary is a 1px white outline. Both have 0 radius and 52dp height. On press the colours invert in 120ms.
12. **Per-letter staggered word reveal** (La Petite Jumelle "FROM CONCEPTION TO PRODUCTION"). Giant uppercase words enter letter by letter with a 40dp rise, 8° rotation and fade, staggered by 40ms with EaseOutExpo. Use it once, for the onboarding or unlock headline.
13. **Wireframe hairline object** (La Petite Jumelle cube, Trionn 3D shape). A slowly rotating 1px `#3A3A3A` isometric cube or "vault box" for empty states, drawn with projected lines in `Canvas`.
14. **Concave notch cut-outs** (Mercuryo inverted-corner star between cards). Cut a 4-point concave notch where the detail sheet meets the list, using a `GenericShape` with `cubicTo`. Use it at most once as a signature shape.
15. **Live status dot with pulse** (Temporal). An accent 6dp dot whose ring expands to 8dp and fades over 2.2s, next to `VAULT UNLOCKED` / `SYNCED LOCALLY` mono labels. A "Pixel launcher" style header can show `VAULT / 142 ITEMS` on the left and `LOCKS IN 04:59` on the right.

---

## 9. Reference screenshots (`design/references/`)
- `temporal_mobile.png`, `temporal_mobile_2.png` (terminal window, rails, white and outline buttons), `temporal_desktop.png` (particle sphere, nav labels)
- `cantor8_mobile.png` (dotted ring with fine-line rosette)
- `mercuryo_mobile_2.png` (drum-roll stats), `mercuryo_desktop.png` (concave notch, pills)
- `lapetitejumelle_mobile_2.png` (wireframe cube plus letter reveal), `lapetitejumelle_mobile_type.png` (giant uppercase type)
- `fontzz_desktop.png` (full catalogue)
- `font_pairing_mock.png`: three 412dp mockups comparing Halden+Signal, **Halden+JetBrains Mono (chosen)** and Tessera+JetBrains Mono on `#000`
