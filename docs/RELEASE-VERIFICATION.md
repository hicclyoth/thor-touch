# Thor Touch v0.2.2 — release verification

Date: 2026-12-19 (Asia/Manila)

v0.2.2 is the current release. It includes the v0.2.1 connection hotfix and the
first round of touch-deck refinements:

- **Pointer-centred zoom:** when zoomed beyond Fit, the desktop pans around the
  remote pointer instead of letting the pointer drift towards a screen edge.
  Zooming back to Fit now clears that offset, so 100% shows the whole desktop
  rather than a half-blank view.
- **Direction-gated scroll rails:** touching a rail alone no longer starts a
  scroll. A vertical rail scrolls only after a mostly vertical drag; a
  sideways/diagonal move away from the rail is ignored. The horizontal rail is
  symmetrical. Both rails are now **72 dp** wide (up from 48 dp) and their lines
  are much fainter/invisible.
- **Scroll-start haptic:** entering a rail gives one short haptic tick; further
  movement in that gesture does not vibrate again. Two-finger scrolling gets one
  tick when it starts moving. The existing Haptic tick setting still controls this.

## Release checks

- `:app:assembleRelease` — **BUILD SUCCESSFUL**, including `lintVitalRelease`
- `apksigner verify` — **Verifies**, v1 and v2 signatures present
- Signing certificate DN — `CN=Clyoth, OU=Thor Touch, O=hicclyoth, L=Manila, ST=Metro Manila, C=PH`
- Signing certificate SHA-256 — `07be6dec6e351348b3308e8a87eeef8139af2374c2a8430f374f065d06cbbefd`
- Signing key — RSA 4096-bit; the private key is outside Git and is not in the APK
- Package — `io.github.hicclyoth.thortouch`, versionCode `4`, versionName `0.2.2`
- Launcher activity — `com.iiordanov.bVNC.thor.ThorHomeActivity`
- Target SDK — 36; min SDK — 21
- Native ABIs in the universal APK — arm64-v8a, armeabi-v7a, x86, x86_64

## Release artefacts

| Asset | Size (bytes) | SHA-256 |
|---|---:|---|
| `ThorTouch-0.2.2.apk` (universal) | 61,362,767 | `c11819bb7858c9ca756320757206bef71ef7478222d335f41df815de2bb9e1a0` |
| `ThorTouch-0.2.2-arm64-v8a.apk` | 32,514,253 | `c809d7148f2065d3b1de5ab56a2aa4a9ec5f97bde16cc5d44eb1f81f1949312f` |
| `ThorTouch-0.2.2-x86_64.apk` | 33,094,793 | `bcedc665c091f98b3bc396cffbb352c6a79a68afc1fca24d664ecfbad3429f49` |

Asset names are the names used on the GitHub release. The arm64-v8a build is
the recommended download for a physical AYN Thor.

## Physical Thor testing

The app was installed with `adb install -r` on an AYN Thor (Android 15, 1920×1080
top display and 1240×1080 lower display):

- **v0.2.1 connection hotfix:** the saved PC connected; the RDP certificate
  prompt was accepted, Windows sign-in appeared on the top display, and the
  touch deck appeared on the lower display. `RdpCommunicator:
  OnConnectionSuccess` was logged; there was no fatal exception.
- **v0.2.2 zoom-out case:** with the pointer near the bottom, zooming in to 125%
  and backing out to 100% returned the full desktop with no blank strip. Before
  this fix the same sequence left the view panned with a large black band.
- **v0.2.2 rail gating:** from the deck, a sideways swipe that started in the
  vertical rail left the desktop unchanged; a vertical swipe from the same rail
  scrolled it. The rail grip and boundary lines were verified to be faint at the
  new 72 dp width.

Not covered by this pass: keyboard pages and latched modifiers, horizontal-rail
scroll, haptic feel in the hand (the code path and setting were checked, not a
measured vibration), pointer speed, audio, long-session stability, and local
discovery on other Wi-Fi networks.

## Earlier releases

- **v0.2.1** fixed the v0.2.0 connection crash. v0.2.0 was withdrawn because its
  `Utils.isRdp()` only recognised package names containing `rdp`; Thor Touch's
  own package therefore threw `IllegalStateException: App type must be one of
  VNC, RDP, SPICE or Opaque` in `RemoteConnectionFactory.build`.

The Windows desktop shown in the README hero is an illustrative UI preview, not
a capture of a user's PC. Native FreeRDP libraries are prebuilt upstream binaries;
see [BUILDING.md](../BUILDING.md) for provenance and known limits.
