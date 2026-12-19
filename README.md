# Thor Touch

**A real RDP desktop for the AYN Thor — with a keyboard and trackpad built for the second screen.**

[![Download the signed release](https://img.shields.io/badge/download-v0.2.2%20signed%20APK-a8c7fa)](https://github.com/hicclyoth/thor-touch/releases/tag/v0.2.2)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-7bda9a)](LICENSE)

![Thor Touch on a two-screen handheld: a full Windows desktop on the top screen, and the night-theme touch keyboard on the lower screen](design/screens/hero.png)

<sub>UI preview. The Windows desktop shown in the top screen is illustrative.</sub>

Thor Touch is a standalone Android RDP client for the AYN Thor's two-screen layout. The **top screen is your whole Windows desktop**; the **lower screen is a touch-only control deck**: a large trackpad with scroll rails, a full keyboard, modifier keys, zoom, and settings. Nothing is mirrored or streamed through a cloud host — it speaks RDP directly to your PC with FreeRDP.

It is a separate app (`io.github.hicclyoth.thortouch`), so it installs beside Thor RDP as a fallback. **v0.2.2 is the current signed release.** It carries the v0.2.1 connection fix and adds pointer-centred zoom, wider/quieter scroll zones, a single scroll-start haptic tick, and fixes for zoom-out framing and sideways rail movement.

## Download and install

1. Open the **[v0.2.2 release](https://github.com/hicclyoth/thor-touch/releases/tag/v0.2.2)** and download **ThorTouch-0.2.2.apk** (or the arm64-only build).
2. On the Thor, allow installs from your browser/file manager when Android asks.
3. Open **Thor Touch**. It scans your local network for TCP 3389 and lists any Windows PCs that answer.
4. Tap **Connect**, enter the PC's Windows account name and password, then connect.

The first connection needs a Windows PC with Remote Desktop enabled and reachable over your LAN. Thor Touch does not change Windows or your router, and does not send credentials to any third-party service. Passwords you choose to remember are stored on the Thor in the app's local database.

## What is in the box

| | |
|---|---|
| **Top screen** | The full Windows desktop at 1920×1080 — scale mode, touch, pinch and mouse pointer all remain the remote PC's own session. |
| **Trackpad** | Drag to move; tap = left-click; hold + drag = grab; two-finger tap = right-click. Wide, deliberately quiet vertical and horizontal scroll rails; a haptic tick says you've entered one, then scrolling stays silent. They only scroll after a drag along the rail's axis. Hints last five seconds, then get out of the way. |
| **Keyboard** | Phone-style letter keys plus `123`, `#+=` symbol pages and a PC keys page: Esc, Tab, Home/End, arrows, Del, PgUp/PgDn, Win and Ctrl+Alt+Del. Ctrl/Alt/Shift latch for the next key; double-tap to lock. |
| **Zoom** | `Zoom − % + Fit` on the deck. Zoom is a relative step from Fit up to 400%. When zoomed beyond Fit the desktop pans around a pointer held at the centre of the view. Fit clears the offset and returns to the whole desktop. |
| **Home** | A purpose-built landing screen: saved PCs, Add by IP, live /24 port-3389 scanning, a clear scan state and a scan-scope explanation. |
| **Themes** | **Night** is the default dark theme. Ember (warm dark), Paper (warm light) and Mist (cool light) are included. |
| **Placement** | Auto puts the controls in a top bar for the keyboard and a right rail for the trackpad. Settings can force Right or Top. |
| **No gamepad** | No joystick/A/B mapping, no floating gamepad toolbar. Physical controller presses are ignored. |

The deck is a real Android `Presentation` on the second display. Displays are discovered at runtime (the larger built-in panel is the desktop, the smaller built-in panel is the deck), with no persisted display numbers or pixel layout. If only one screen is present, the inherited software-keyboard fallback is used rather than crashing.

## Screens

| Home + local discovery | Night keyboard |
|---|---|
| ![Home screen showing a found PC on the local network](design/screens/home-night-found.png) | ![Night theme keyboard with zoom controls](design/screens/theme-night-keyboard.png) |

The full interactive previews are in [`design/`](design/): [home and discovery](https://hicclyoth.github.io/thor-touch/design/home-discovery.html), [bottom deck](https://hicclyoth.github.io/thor-touch/design/thor-touch-design.html), and the [theme board](https://hicclyoth.github.io/thor-touch/design/themes.html). Those HTML files are the design reference; the Android implementation lives in [`client/src/main/java/com/iiordanov/bVNC/thor/`](client/src/main/java/com/iiordanov/bVNC/thor/).

## Build from source

Requirements: Git, PowerShell, curl.exe and tar.exe, **JDK 17**, **Android SDK Platform 36**, and **SDK Build-Tools 35.0.0**. No Android Studio is needed. The wrapper uses Gradle 8.13.

```powershell
./thor-prepare.ps1
./thor-build.ps1 -JavaHome C:/path/to/jdk17 -AndroidSdk C:/path/to/android-sdk -Configuration Debug
```

For a signed release, point Gradle at a keystore that stays **outside** this repository:

```powershell
$env:THOR_RELEASE_STORE_FILE = 'C:/secure/thor-touch-release.jks'
$env:THOR_RELEASE_STORE_PASSWORD = '<store password>'
$env:THOR_RELEASE_KEY_ALIAS = 'thortouch'
$env:THOR_RELEASE_KEY_PASSWORD = '<key password>'
./thor-build.ps1 -JavaHome C:/path/to/jdk17 -AndroidSdk C:/path/to/android-sdk -Configuration Release
```

Outputs are under `app/build/outputs/apk/`: `arm64-v8a` for Thor, `x86_64` for an emulator, and a universal APK. The APK's signing certificate SHA-256 for v0.2.2 is `07be6dec6e351348b3308e8a87eeef8139af2374c2a8430f374f065d06cbbefd`. Keep the keystore safe: future updates must use the same key. More detail is in [BUILDING.md](BUILDING.md).

### Repository map

| Path | What it is |
|---|---|
| `app/` | Android application entry point, Home/Setup manifests, launcher icon and bundled fonts. |
| `client/` | The shared Android UI layer: new Thor home, setup and bottom deck, plus the inherited RemoteCanvas RDP UI. |
| `engine/` | FreeRDP Java wrapper, JNI libraries, and the inherited upstream build recipes. |
| `common/` | Shared helpers used by the client and engine. |
| `keygen/` | The inherited SSH key generator library kept as a build dependency. |
| `design/` | The design reference, screenshots, hero, and self-contained HTML previews. |
| `licenses/`, `THIRD_PARTY_NOTICES.md`, `LICENSE`, `COPYRIGHT-*` | Required third-party and GPL notices. |

The inherited VNC/SPICE/Opaque application flavours and their build files have been removed. What remains is one RDP app with one clear screen deck.

## Verification and status

- The v0.2.2 release configuration compiles successfully; the release is signed and `apksigner` verifies its v1 and v2 signatures.
- Lint vital passes for the release build. The APK's package, version, label, launcher and signing certificate are recorded in [docs/RELEASE-VERIFICATION.md](docs/RELEASE-VERIFICATION.md).
- **Smoke-tested on a physical AYN Thor.** The v0.2.1 connection fix was installed over adb and reached Windows sign-in on the top screen with the touch deck on the lower screen. v0.2.2 was then tested on the same unit: zooming in to 125% and back out to 100% returned the full desktop; a sideways drag from the vertical rail did not scroll, while a vertical drag from the same rail did. Keyboard, horizontal rail, audio and wider discovery QA are still open — if something fails, open an issue with the build number and a logcat snippet.
- The inherited native FreeRDP dependencies are the publisher's prebuilt version-17 archive. See [BUILDING.md](BUILDING.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for provenance; they were not rebuilt or security-audited for this release.

## Licence and credits

Thor Touch is **GPL-3.0-or-later**. It is a derivative of [Dasionz/thor-rdp](https://github.com/Dasionz/thor-rdp) v0.1.1, which builds on [iiordanov/remote-desktop-clients](https://github.com/iiordanov/remote-desktop-clients) (aRDP/bVNC) and FreeRDP. Upstream licence files and notices remain in the repository. IBM Plex fonts are included under the SIL Open Font License.

Thor Touch is an independent project and is not affiliated with Microsoft or AYN.
