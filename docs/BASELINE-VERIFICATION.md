# Baseline verification

Date: 2026-12-19 (Asia/Manila)

This is the source baseline before the Thor Touch UI is implemented. It is the
inherited Thor RDP interface with the app identity changed; it is **not** a
deliverable APK and it has **not** been installed on the Thor.

## Build

Command run from the repository root with the local JDK 17 and Android SDK:

```powershell
.\thor-build.ps1 -JavaHome <jdk-17> -AndroidSdk <android-sdk> -Configuration Debug
```

Result:

```text
BUILD SUCCESSFUL in 5m 19s
138 actionable tasks: 138 executed
```

Outputs (ignored by git, not committed):

- `freeaRDP-app/build/outputs/apk/debug/freeaRDP-app-arm64-v8a-debug.apk`
- `freeaRDP-app/build/outputs/apk/debug/freeaRDP-app-x86_64-debug.apk`
- `freeaRDP-app/build/outputs/apk/debug/freeaRDP-app-universal-debug.apk`

The universal debug APK has SHA-256
`37D682E1F2066DEF50E0716CC909728FE8EBDE140E01B616AEE5B7D0968D9286`.
It is debug-signed with the local Android debug key only.

## Manifest check with aapt2

```text
package: name='io.github.hicclyoth.thortouch' versionCode='1' versionName='0.1.0-touch-baseline'
targetSdkVersion:'36'
application-label:'Thor Touch'
launchable-activity: name='com.undatech.opaque.ConnectionGridActivity' label='Thor Touch'
native-code: 'arm64-v8a' 'armeabi-v7a' 'x86' 'x86_64'
```

The new package ID is separate from Thor RDP's `dev.thor.freerdp`, so the two
apps can be installed side by side. The working Windows RDP host was not
modified.

Remaining before a device test: implement the new bottom-screen UI, remove the
inherited gamepad mapping, add zoom and horizontal scrolling, then create and
sign the release APK.
