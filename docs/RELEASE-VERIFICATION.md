# Thor Touch v0.2.1 — release verification

Date: 2026-12-19 (Asia/Manila)

This is the **connection hotfix** release. v0.2.0 could fail as soon as a user
tapped Connect because the inherited app-type check only recognised package
names containing `rdp`. Thor Touch's package (`io.github.hicclyoth.thortouch`)
therefore threw `IllegalStateException: App type must be one of VNC, RDP, SPICE
or Opaque` in `RemoteConnectionFactory.build`. v0.2.1 teaches `Utils.isRdp()`
about our package and was verified on a physical AYN Thor.

## Release checks

- `:app:assembleRelease` — **BUILD SUCCESSFUL** (including `lintVitalRelease`)
- `apksigner verify` — **Verifies**, v1 and v2 signatures present
- Signing certificate DN — `CN=Clyoth, OU=Thor Touch, O=hicclyoth, L=Manila, ST=Metro Manila, C=PH`
- Signing certificate SHA-256 — `07be6dec6e351348b3308e8a87eeef8139af2374c2a8430f374f065d06cbbefd`
- Signing key — RSA 4096-bit; the private key is outside Git and is not in the APK
- Package — `io.github.hicclyoth.thortouch`, versionCode `3`, versionName `0.2.1`
- Launcher activity — `com.iiordanov.bVNC.thor.ThorHomeActivity`
- Target SDK — 36; min SDK — 21
- Native ABIs in the universal APK — arm64-v8a, armeabi-v7a, x86, x86_64

## Release artefacts

| Asset | Size (bytes) | SHA-256 |
|---|---:|---|
| `ThorTouch-0.2.1.apk` (universal) | 61,362,032 | `d98f4a580d1a1a52f3920aebf1f6737d0d30ce9a83abaf6379c479062a4d4d48` |
| `ThorTouch-0.2.1-arm64-v8a.apk` | 32,513,520 | `dbc856e6d940be6a9ed91c9f9dd61ad836cdc055806c0ecbd54448891d324570` |
| `ThorTouch-0.2.1-x86_64.apk` | 33,094,057 | `9d5427b8decf202e0ea3ee1067fa908af456d4cdd790d9b4e7bb5243915b281d` |

Asset names are the names used on the GitHub release. The arm64-v8a build is
the recommended download for a physical AYN Thor.

## Physical Thor smoke test

After installing the fixed build over v0.2.0 with `adb install -r` on an AYN
Thor (Android 15, 1080×1920 top display and 1240×1080 lower display):

- Home launched from the earlier saved connection (192.168.1.3) and the saved
  card was visible.
- Tapping **Connect** opened `RemoteCanvasActivity` without the v0.2.0 crash.
- The RDP server certificate prompt appeared on the top display; accepting it
  reached the Windows sign-in screen on the top display.
- The lower display showed the touch deck (`Presentation`) with the Night
  right-hand control rail and the 5-second hints having faded to the grip line.
- `adb logcat` showed `RdpCommunicator: OnConnectionSuccess` and no fatal
  exception after the hotfix.

This is a smoke test, not a full QA pass. Still to verify on hardware: keyboard
scancode/Unicode pages and latched modifiers, pointer speed, scroll rails,
zoom/Fit and pointer-follow panning, audio, long-session stability, local
discovery over a live Wi-Fi network, and update installs over time.

The Windows desktop shown in the README hero is an illustrative UI preview, not
a capture of a user's PC. Native FreeRDP libraries are prebuilt upstream binaries;
see [BUILDING.md](../BUILDING.md) for provenance and known limits.
