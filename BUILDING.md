# Building Thor Touch

Thor Touch is a GPL-3.0-or-later derivative of Thor RDP 0.1.1
([Dasionz/thor-rdp](https://github.com/Dasionz/thor-rdp)), which is based on
[iiordanov/remote-desktop-clients](https://github.com/iiordanov/remote-desktop-clients)
at commit `fd308d8596d95e221b388ff0172d7533cb255f31`. It uses real RDP through
FreeRDP, not a video-streaming host. Preserve the upstream `LICENSE`,
`COPYRIGHT-bVNC`, and per-file licence notices when redistributing the app or
source.

## Requirements

Git, PowerShell, `curl.exe` and `tar.exe`, **JDK 17**, **Android SDK Platform 36**,
and **SDK Build-Tools 35.0.0**. The Gradle wrapper downloads Gradle 8.13.
The build uses Android Gradle Plugin 8.13.2 and Kotlin 2.2.21. Android Studio is
not required, and native compilation is not needed for the normal build.

```powershell
# One-time: fetch the pinned upstream dependency archive into the ignored cache.
./thor-prepare.ps1

# Debug build, including the SDK/JDK supplied here.
./thor-build.ps1 -JavaHome C:/path/to/jdk17 -AndroidSdk C:/path/to/android-sdk -Configuration Debug
```

Outputs land in `app/build/outputs/apk/debug/`: `arm64-v8a` (Thor),
`x86_64` (emulator) and a universal APK. `thor-prepare.ps1` pins the dependency
archive and SQLCipher AAR by SHA-256. Optionally pass
`-AndroidNdk C:/path/to/android-ndk-r26d` to strip prebuilt native debug symbols.
It does not rebuild FreeRDP.

## Signed release

A release keystore must live **outside** the repository. The Gradle file reads
four environment variables and signs only when they are present:

```powershell
$env:THOR_RELEASE_STORE_FILE = 'C:/secure/thor-touch-release.jks'
$env:THOR_RELEASE_STORE_PASSWORD = '<store password>'
$env:THOR_RELEASE_KEY_ALIAS = 'thortouch'
$env:THOR_RELEASE_KEY_PASSWORD = '<key password>'
./thor-build.ps1 -JavaHome C:/path/to/jdk17 -AndroidSdk C:/path/to/android-sdk -Configuration Release
```

Release outputs are under `app/build/outputs/apk/release/`.
Without those variables the release task still runs but produces an unsigned
APK. Verify a signed result with:

```powershell
& "$env:ANDROID_HOME/build-tools/35.0.0/apksigner.bat" verify --verbose --print-certs `
  app/build/outputs/apk/release/app-universal-release.apk
```

The v0.2.1 signing certificate SHA-256 is
`07be6dec6e351348b3308e8a87eeef8139af2374c2a8430f374f065d06cbbefd`.
Keep a secure backup of the key and password. Every future update published for
`io.github.hicclyoth.thortouch` must use the same key. The v0.2.1 release key is
not in Git and is not distributed in the APK.

The application ID is `io.github.hicclyoth.thortouch`, separate from Thor RDP
(`dev.thor.freerdp`), so both can be installed. The `arm64-v8a` APK is the
smallest install for Thor; the universal build also supports x86_64 emulators.

## Native backend provenance

The app uses the publisher-provided dependency archive version 17 from
[remote-desktop-clients-libs-17.tar.gz](https://github.com/iiordanov/remote-desktop-clients/releases/download/dependencies/remote-desktop-clients-libs-17.tar.gz),
SHA-256 `ec916db7e3d89a112ef4b9167e6a3ebf82d52f918de2e80dc9a6c8e56e51010e`.
FreeRDP reports version 2.11.7; bundled libcrypto is OpenSSL 1.1.1w
(11 September 2023). These are upstream prebuilt binaries, not a refreshed or
security-audited RDP stack.

The repository retains the upstream build configuration and patches under
`engine/jni/libs/`, including `build-deps.sh` and `build-deps.conf`. Those are a
source-build starting point, not evidence of an exact rebuild of the older
version-17 binaries. The supplied FreeRDP binary reports OpenH264 enabled and
FFmpeg disabled; the current recipe edits configure OpenH264 disabled and
FFmpeg enabled. Native bit-for-bit reproducibility has not been established.
FreeRDP source is at <https://github.com/FreeRDP/FreeRDP/tree/2.11.7>. The
Android Java wrapper has MPL-2.0 notices; the FreeRDP core has its own
Apache-2.0 licence.

Full component sources, acknowledgments and licence texts are in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and
[licenses/SOURCES.md](licenses/SOURCES.md). Keep those files with binary
distributions.

`thor-prepare.ps1` applies upstream Java-only patches 19 and 20 required by the
newer aRDP sources and removes a stale package declaration from the library
manifest. The application build excludes unrelated SPICE/GStreamer native
libraries. The supplied ARM64 FreeRDP libraries have 4 KiB ELF segment alignment;
16 KiB Android page-size support has not been established.

To rebuild native libraries from source instead of using the publisher's
binaries, use the Linux/WSL2 route in the preserved upstream build files and
`engine/jni/libs/build-deps.conf`. That path uses NDK r25c for FreeRDP/OpenH264,
CMake 3.23.0, and additional Linux dependencies; a Windows NDK alone is not a
drop-in replacement.

## What is verified

`docs/RELEASE-VERIFICATION.md` records the checked v0.2.1 release: build result,
APK metadata, signer certificate, hashes and lint result. The connection-fix
build was smoke-tested on a physical AYN Thor (Connect → certificate prompt →
Windows sign-in, with the touch deck visible on the lower display). The rest of
the interaction QA remains open; see that document before treating every
control as device-tested.
