# Thor Touch v0.2.0 — release verification

Date: 2026-12-19 (Asia/Manila)

This is the first signed release of Thor Touch. It was built from the repository
tag `v0.2.0`, then verified on the build machine with JDK 17, Android SDK Platform
36 and Build-Tools 35.0.0.

## Result

- `:app:assembleDebug` — **BUILD SUCCESSFUL**
- `:app:assembleRelease` — **BUILD SUCCESSFUL**, including `lintVitalRelease`
- `apksigner verify` — **Verifies**, v1 and v2 signatures present
- Signing certificate DN — `CN=Clyoth, OU=Thor Touch, O=hicclyoth, L=Manila, ST=Metro Manila, C=PH`
- Signing certificate SHA-256 — `07be6dec6e351348b3308e8a87eeef8139af2374c2a8430f374f065d06cbbefd`
- Signing key — RSA 4096-bit; the private key is deliberately outside Git and is not in the APK
- Package — `io.github.hicclyoth.thortouch`, versionCode `2`, versionName `0.2.0`
- Launcher activity — `com.iiordanov.bVNC.thor.ThorHomeActivity`
- Target SDK — 36; min SDK — 21
- Native ABIs in universal APK — arm64-v8a, armeabi-v7a, x86, x86_64

## Release artefacts

| Asset | Size (bytes) | SHA-256 |
|---|---:|---|
| `ThorTouch-0.2.0.apk` (universal) | 61,362,217 | `caa66b1c8c76a5cafbc12ce77d286424b78cb4326296e723247922d9ab6cade1` |
| `ThorTouch-0.2.0-arm64-v8a.apk` | 32,513,708 | `35a7df3a8e7f3a7bd9565dfbd50078fc4db0509362b694b860b919540f673b3b` |
| `ThorTouch-0.2.0-x86_64.apk` | 33,094,235 | `c46dc29da6522ae25d331c598b02c8d0dc8304a0912389074e8d21068a993a86` |

Asset names are the names used on the GitHub release. The arm64-v8a build is
the recommended download for a physical AYN Thor.

## Scope and remaining device QA

This verification covers the build, package metadata, APK signature and the
release lint task. **It does not prove behavior on a physical AYN Thor.** No Thor
or Windows host was available to the build environment for this pass. The
following still need a real-device check:

- both displays appear on the expected built-in panels and the deck receives input;
- RDP login, certificate prompting, desktop rendering and audio;
- keyboard scancode/Unicode pages, latched modifiers, pointer speed, scroll rails;
- zoom/Fit and pointer-follow panning;
- local discovery on the user's Wi-Fi router (including Android local-network restrictions on newer versions);
- install/update with the same signing key.

The Windows desktop shown in the README hero is an illustrative UI preview, not
a capture of a user's PC. Native FreeRDP libraries are prebuilt upstream binaries;
see [BUILDING.md](../BUILDING.md) for provenance and known limits.
