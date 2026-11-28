# UI/UX sweep: findings and fixes

A full pass over every screen, component and control, measured against the ui-ux-pro-max checklist (accessibility, touch, style consistency, layout, type and colour, motion, forms, navigation) and the Android/Compose guidance it ships. The before/after renders come from the Robolectric harness (`app/build/screenshots`), including a 360dp phone at 130% system font.

## System-wide

| # | Finding | Fix |
|---|---|---|
| 1 | `TextMuted` #5A5A5A measured **3.04:1** on black. It was used for real information (metadata, hints, failed-attempt counts), and the WCAG minimum for text is 4.5:1. | Raised to **#7A7A7A (4.89:1)**. The old value is kept as `TextFaint`, for decorative numerals only. |
| 2 | Interactive boundaries (unselected chip outlines, toggle tracks, input underlines) were 1.5–1.9:1. Controls need 3:1. | New `ControlLine` token (#5E5E5E, ≥3:1) used for every control boundary. |
| 3 | Unicode glyphs were standing in for icons (★ ◉ ◌ ⧉ ⌗ ↻ ■ ↗ ←). Several fall back to system fonts, so they render inconsistently. | One vector family, **Lucide**, generated to `VoidIcons` with a 1.5 stroke to match the hairlines. That's 26 icons, and none of the screens use glyphs any more. Terminal characters (`$`, `›`, the block caret) stay because they are typography. |
| 4 | Touch targets were too small: text links were ~34dp tall, chips ~28dp, and back/star/lock controls were bare text. | `IconAction` and `CopyAction` are 48dp with a 20dp glyph. Chips draw 32dp but take touches across 48dp. `ArrowLink` has a 48dp minimum. Settings and health rows are ≥64dp. |
| 5 | Accessibility semantics were missing: no roles, no names on icon controls, and no selected or toggle state. | Every control declares a role (Button, Tab, Switch) and an accessible name or click label. Chips and tabs report selected state. Settings toggles use `toggleable(role = Switch)`. Cycling rows announce their current value. Letter-by-letter headlines read as one word and are marked as headings. The toast is a polite live region, and field errors are exposed with `semantics.error`. |
| 6 | Only the sphere respected "Remove animations". | A system-wide `LocalReducedMotion` flag. With it on, scramble reveals snap, letters and entrances appear in place, the dither orb and grain freeze, the field shake is skipped, and sheets open without sliding. |
| 7 | Large display type clipped or wrapped at big font scales on narrow phones. | `DisplayText` steps its size down to fit on one line. Bottom-tab labels autosize as well, and the stress renders confirm nothing clips. |
| 8 | Arrows were written as text inside button labels ("UNLOCK  →"). | Buttons take a real icon. Forward arrows trail the label and every other icon leads. Busy states show a sweeping accent hairline instead of "…". |

## Interactions added

- **Press feedback everywhere** comes from one `pressScale` modifier: a 3% (buttons) to 10% (icon controls) scale-down in the graphics layer, so surrounding layout never shifts. Buttons also invert, and icon controls flash a square highlight.
- **Copy turns into a check** where your finger is, for 1.4s. Generate's Copy button relabels itself "Copied".
- **The favourite star** fills and bounces with an overshoot, the one celebratory easing in the app.
- **The 2FA code scrambles in** each time it rolls over (digits only), and the ring turns red under 6 seconds.
- **The card face** tilts slightly and its border brightens while it is revealed.
- **A wrong master password** shakes the field (45ms steps), shows an inline error with an alert icon, and the sphere flinches red.
- **Sheets** slide up, have a grab handle, follow your finger, and dismiss past 28% of their height or on a fast fling. The backdrop dims in proportion to how far the sheet is open.
- **The toast** has a check icon and a draining hairline showing how long it has left. Tap it to dismiss.
- **The FAB** collapses from "+ NEW" to "+" while you scroll. **Link arrows** nudge 3dp toward their direction when pressed.
- **Cycling settings** (auto-lock, clipboard) roll their value vertically when changed.
- **The history disclosure** chevron rotates.

## Declutter

- **Vault header:** went from four elements (`VOID / 015 ITEMS`, live dot, `UNLOCKED`, `LOCK ■`) to the wordmark, the live dot and a lock icon. The count already appears as the title's superscript.
- **Vault rows:** dropped the index numbers and trailing arrows, since the A–Z sections already structure the list. Each row is now title, username and an optional type tag.
- **Filter chips:** counts appear only on the selected chip, empty filters hide, and favourites is a star icon.
- **Search:** a magnifier icon and the placeholder "Search N items" replace the "SEARCH" label, with a clear button while typing. Search and filters are hidden entirely when the vault is empty.
- **Detail fields:** each field is one row, with the value on the left and icon actions on the right. The duplicate "edited" line under the monogram is gone, and the timestamps are merged into one footer.
- **Health rows:** the per-row explanations and index numbers are gone (each category's list screen explains itself). Rows are now title, count and chevron, and clear categories show a teal check.
- **Lock screen:** fingerprint is a square button beside UNLOCK instead of a separate text link. The clock dropped its ticking seconds, and the error lives in the field rather than repeating under the sphere.
- **Naming:** the tabs "GEN" and "SYS" are now **Generate** and **Settings**.
- **Discoverability:** a one-time, dismissible hint teaches long-press to copy.

## Checklist status

| Area | Status |
|---|---|
| No emoji or glyph icons; one icon family and stroke weight | ✓ |
| Touch targets ≥48dp; press feedback without layout shift | ✓ |
| Text ≥4.5:1, control boundaries ≥3:1 (dark-only app, measured) | ✓ |
| Roles, names and states for every control; headings; live region | ✓ |
| Reduced motion supported | ✓ |
| 360dp width at 130% font with no clipping | ✓ (stress renders 12–14) |
| Safe areas for status bar, nav bar and IME on every fixed bar and sheet | ✓ |
| Landscape / tablet | Not targeted: personal phone app, portrait |
