# Gungi Tactics
An original Arabic-first offline tactical stacking board game. This is an independent prototype, not the official game or anime adaptation.

- 9×9 board; 16 pieces per side; six classes with custom geometric icons.
- Fixed opening; two Scouts in reserve; friendly stacking up to tier 3; capture requires sufficient height.
- Play against the computer (three difficulties) or local two-player.
- Android WebView runs bundled content offline; no internet permission or external dependencies at runtime.
- Rules inside the app. Winning means capturing the opposing Commander or leaving the opponent without a legal action.

## Build
Use Android platform 33, build tools 33.0.2 and ECJ 3.38.0.
Set ANDROID_JAR, BUILD_TOOLS and ECJ_JAR, then run `bash build.sh`.
The GitHub Actions workflow builds a debug/test-signed APK. Keep the same keystore for future upgrades.
Run `node test-engine.js` for engine tests.

## v0.1.1
The Android package is rebuilt with version code 2 and published from the isolated `gungi-tactics` GitHub branch. Game mechanics are unchanged. The checked-in APK was signed with the existing local test key. CI creates its own test signing key, so if Android reports a signature mismatch when installing a CI artifact, keep using the published APK or uninstall the CI build first (which removes local game progress).
