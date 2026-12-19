# Thor Touch — design notes

This folder holds the visual design reference for Thor Touch. The Android app now implements these screens; the HTML files remain self-contained, interactive previews (and may differ slightly from the Kotlin/Java implementation). Start with the rendered [hero](screens/hero.png).

**Live previews:** [hicclyoth.github.io/thor-touch](https://hicclyoth.github.io/thor-touch/)

## Open the previews

- **Home + local RDP discovery:** [`home-discovery.html`](home-discovery.html)
- **Bottom screen (trackpad / keyboard / Settings):** [`thor-touch-design.html`](thor-touch-design.html)
- **Theme gallery:** [`themes.html`](themes.html)
- **Full-size captures:** [`screens/`](screens/)

Open the HTML files directly in a browser. No server or internet connection is required. The top preview bar chooses the theme and other preview states; controls inside the mockups also work.

Query parameters:

```text
thor-touch-design.html?theme=night&mode=trackpad&placement=auto
thor-touch-design.html?theme=paper&mode=keyboard&placement=auto&page=letters
thor-touch-design.html?theme=ember&mode=trackpad&hints=0
thor-touch-design.html?theme=night&settings=1
home-discovery.html?theme=night&state=found
home-discovery.html?theme=night&state=saved
home-discovery.html?theme=night&state=scanning&progress=96
home-discovery.html?theme=paper&state=empty
```

Add `&shot=1` to render only the screen at its target resolution:

- bottom screen: **1240 × 1080 px**
- home/top screen: **1920 × 1080 px**

## Design language — "pocket instrument"

The first pass looked too much like a generic AI dashboard; the generic Material-only pass looked too much like stock Android. The current direction is a **pocket-instrument console**:

- **Reference points:** Braun/Teenage Engineering handhelds, Playdate, pocket scientific instruments.
- **Base palette:** warm paper or cool near-black surfaces, ink-coloured rules, one signal accent. No glows, gradients or glass cards.
- **Type:** IBM Plex Sans for content, IBM Plex Mono for small labels, numbers and IP addresses.
- **Composition:** hard 1px rules, big unambiguous numbers, generous blank space where a trackpad belongs, short real labels — no slogans or marketing copy inside the app.
- **Font files:** [`fonts/`](fonts/) (SIL Open Font License; licences included).

### Themes

| Theme | Finish | Background | Accent |
|---|---|---|---|
| **Night** (default) | Cool dark | `#101214` | pale blue `#a8c7fa` |
| **Ember** | Warm dark, cream controls | `#171914` | orange `#f06a33` |
| **Paper** | Warm light | `#efe8d8` | orange `#ee5b25` |
| **Mist** | Cool light | `#e9eff0` | ink blue `#205f8a` |

Night is the restored dark direction. The layout is identical across themes; only colour tokens change.

## Bottom screen — what it includes

- **Trackpad mode / Auto:** 5/6 trackpad on the left, 1/6 controls rail on the right.
  - Main area: drag moves the pointer; tap = left click; press-and-hold then drag = grab; two-finger tap = right click.
  - Right 72 dp strip of the trackpad = vertical scroll. Only a mostly vertical drag scrolls; a sideways move is ignored. The boundary and grip lines are deliberately faint.
  - Bottom 72 dp strip = horizontal scroll; spans the trackpad width and behaves symmetrically.
  - Entering either scroll strip gives one haptic tick, not a tick on every step.
  - The opening hints (gesture text + scroll labels + arrows) show for **5 seconds**. Then only a faint 2 dp grip line and a subtle divider remain. `hints=0` shows that steady state.
- **Keyboard mode / Auto:** controls become a top bar so the keyboard spans the full 5/6+1/6 width, like a phone keyboard.
  - Letter page: `q w e r t y u i o p` / `a s d f g h j k l` / Shift · `z x c v b n m` · backspace / `?123` · comma · Space · period · Enter.
  - `?123`: numbers and common punctuation, with `#+=` for the second symbol page.
  - **Keys** page: Esc, Tab, Home, End, Del, arrows, Win, PgUp/PgDn, Ctrl+Alt+Del. Every key here is a normal press; **Win sends a single press/release** (it can open Start on its own) rather than latching.
  - Strip above every keyboard page: **Esc, Tab, Ctrl, Alt, Keys**. Ctrl and Alt latch for the next key and highlight; Esc and Tab are normal presses. Shift is the familiar up-arrow key on row three.
- **Controls position:** `Auto` (keyboard = top, trackpad = right), `Right`, or `Top`; chosen in Settings.
- **Zoom group:** clear `Zoom` label, `−`, percentage, `+`, and `Fit`. It adjusts the remote-view scale from Fit up to 400%. Beyond Fit, the view pans around a pointer held at the centre; Fit clears the offset and returns to the whole desktop.
- **Settings:** controls position, pointer speed, haptic tick, scroll direction, theme, release stuck keys & mouse buttons, end session. Top app bar has a real back arrow.
- **No gamepad UI.**

## Home screen — before connecting

A full top-screen landing page:

- **Topline:** Thor Touch mark, Wi-Fi/subnet `192.168.1.0/24`, settings icon.
- **Header:** quiet `LOCAL NETWORK` label, `Connect` title, **Add by IP** action.
- **Nearby on Wi‑Fi (left):**
  - Found: numbered host card with the IP in mono type (`192.168.1.3`), `RDP · PORT 3389 · OPEN`, and a Connect button.
  - Scanning: big `Scanning…`, `096 / 254` counter, a progress bar, and Cancel.
  - No results: plain explanation, `Scan network` button, and reminder that only TCP 3389 on this /24 is checked.
- **Saved (right):** empty-state block until a PC has been connected once; in the `saved` state a card appears with `DESKTOP-83FBCG3`, its IP and a Connect button.
- **Scan scope card:** states that only the shared Wi-Fi subnet is scanned for port 3389 and that no account/cloud is involved.
- Matches the bottom-screen themes (Night, Ember, Paper, Mist).
- This illustrates the discovery UX; implementation will need to connect it to the inherited `PortScanDiscovery`/mDNS code and a simpler connection setup flow.

## Display assumptions — not IDs

Published Thor specifications: top 6″ 1080×1920 120 Hz, bottom 3.92″ 1080×1240 60 Hz. In landscape the mock targets are **1920×1080** and **1240×1080**. Both previews are laid out in dp-equivalent units (top ~731×411 dp, bottom ~472×411 dp) and scaled 2.625× for their 1080p captures. These numbers are only for the design preview.

The Android implementation will:

- discover built-in displays through `DisplayManager` on every start and configuration change;
- use the larger built-in display for the desktop and the other built-in display for the deck;
- use a `Presentation` for the second panel;
- never hardcode or persist a numeric display ID;
- build the UI from weights/fractions and live density, not 1240/1080 pixels;
- offer a Swap option if a firmware assigns the panel roles unexpectedly.

## Review questions

1. Which theme should be the default: **Night**, Ember, Paper or Mist? Night is currently selected.
2. Does the keyboard now feel like a normal phone keyboard at full width with top controls?
3. Are the 5-second opening hints right, and is the faint strip enough after they fade?
4. What should change on the home screen: local discovery wording, saved-state layout, or Add-by-IP flow?
5. Any label changes: `Settings`, `Fit`, `Keys`, `Connect`, `Scan again`?
