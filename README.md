# Thor Touch

A touch-first RDP client for the **AYN Thor**: the Windows desktop on the top screen, and a purpose-built keyboard and trackpad console on the bottom screen.

> **Status:** early design — the Thor RDP baseline is imported and the two-screen design is ready for review. The new interface is not implemented yet and there is no APK yet.

**Live previews:** [hicclyoth.github.io/thor-touch](https://hicclyoth.github.io/thor-touch/) · **Repo:** [hicclyoth/thor-touch](https://github.com/hicclyoth/thor-touch)

## Design previews

- **Home screen + local RDP discovery:** [design/home-discovery.html](design/home-discovery.html)
- **Bottom screen (trackpad, keyboard, Settings):** [design/thor-touch-design.html](design/thor-touch-design.html)
- **Four colour themes at a glance:** [design/themes.html](design/themes.html)

The HTML files are self-contained — download and open them in a browser. Use the selector at the top to try themes, keyboard pages, control-bar positions and screen states. The controls inside the mockups also work.

![Night theme — Android-style keyboard with top controls](design/screens/theme-night-keyboard.png)

![Night theme — local RDP discovery home screen](design/screens/home-night-found.png)

![Four colour themes compared](design/screens/theme-board.png)

## What this will be

- **RDP only** — it reuses the working FreeRDP connection path from Thor RDP. No VNC, no streaming service, no Windows/RDP reconfiguration.
- **A separate app** — app name, package ID, icon, signing key and repository are ours. Thor RDP stays installed as a fallback.
- **Home + local discovery** — a real landing screen before connecting: `Saved` computers, `Add by IP`, and a local /24 scan for hosts with TCP 3389 open. Includes scanning, found, no-results and saved states.
- **Touch only** — no joystick, no A/B mouse buttons, no on-screen gamepad hints.
- **A big trackpad** on 5/6 of the bottom screen, with a vertical scroll strip on its right edge and a horizontal scroll strip across its bottom. Scroll labels and gesture hints show for the first 5 seconds, then fade to a barely-visible grip line.
- **A phone-style keyboard** on the full bottom-screen width: familiar `q w e r t y u i o p` rows, Shift in row three, backspace in its usual place, a wide Space bar and a bottom-right Enter. Ctrl, Alt, Esc and Tab sit in a thin strip above the keys; arrows, Home/End and a **press-once Win key** are on the **Keys** page.
- **Controls that can move** — Auto puts a top bar above the keyboard and a right rail beside the trackpad. Settings can also force **Right** or **Top** for both.
- **Zoom** — `Zoom − 100% + Fit` controls the top-screen view. Above 100%, the top view pans to follow the pointer; pinch zoom comes later.
- **Themes** — **Night** (default dark), **Ember** (warm dark), **Paper** (warm light), **Mist** (cool light).
- **No display-ID hardcoding** and no fixed pixel layouts. Displays are discovered at runtime and the layout is proportional.

**Settings** (not a vague "More") holds clear options: controls position, pointer speed, scroll direction, haptic tick, release stuck keys, end session.

## Design language

Not stock Android and not the generic "AI dashboard" look. The direction is a **pocket-instrument console**:

- **Palette:** cool/warm near-black surfaces, warm paper, ink outlines, one signal accent. No gradients, glows or glass.
- **Type:** IBM Plex Sans for interface text and IBM Plex Mono for labels and numbers.
- **Layout:** hard 1px rules, sparse copy, real Android-sized touch targets, no marketing headlines inside the app.
- **Themes:** Night is the previous cool-dark direction; Ember, Paper and Mist reuse the same layout in three other finishes.

More detail and review questions are in [design/README.md](design/README.md).

## Current baseline

This repository starts from **Thor RDP 0.1.1** at commit `0b730bc` and keeps its GPL-3.0-or-later licence and credits. Baseline changes already in this repo:

- Application ID: `io.github.hicclyoth.thortouch`
- App label: **Thor Touch**
- New icon
- New application-ID checks for the Thor-specific display and input paths
- Old Joystick/A/B welcome text replaced with a neutral development-build notice
- Repository documentation, fonts and design previews

The baseline compiles locally; see [baseline verification](docs/BASELINE-VERIFICATION.md). That debug build is only a build check, not a deliverable APK.

Still to implement: the actual home/discovery screen and bottom-screen UI, display-role routing, zoom hooks, horizontal scroll, removal of the inherited gamepad mapping, and the final signed APK.

## Screens

Published AYN Thor specs list a 6″ 1080×1920 120 Hz top display and a 3.92″ 1080×1240 60 Hz bottom display — **1920×1080** and **1240×1080** in landscape.

Planned display selection:

1. Read the active built-in displays from `DisplayManager` on every start/configuration change.
2. Use the larger built-in panel for the Windows desktop.
3. Show the bottom controls as a `Presentation` on the other built-in panel.
4. Never hardcode or persist a numeric display ID.
5. Build layout from weights/fractions and live density — not 1920/1240 pixels.
6. Offer a Swap option if a firmware reports the two panels in an unexpected order.

## Repository map

- [design/](design/) — self-contained HTML previews, screenshots, fonts and design notes
- [docs/](docs/) — provenance, baseline verification and inherited notes
- [freeaRDP-app/](freeaRDP-app/), [bVNC/](bVNC/), [remoteClientLib/](remoteClientLib/) — inherited Thor RDP application modules
- [THOR_BUILD.md](THOR_BUILD.md) — inherited build steps

## Licence and credits

Thor Touch is a GPL-3.0-or-later derivative. It is based on [Dasionz/thor-rdp](https://github.com/Dasionz/thor-rdp) v0.1.1, which builds on [iiordanov/remote-desktop-clients](https://github.com/iiordanov/remote-desktop-clients) (aRDP/bVNC) and FreeRDP. Upstream licence files and notices remain in the repository. IBM Plex fonts are included under the SIL Open Font License in [design/fonts/](design/fonts/). This is an independent project and is not affiliated with Microsoft or AYN.
