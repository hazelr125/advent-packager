# Advent Packager
Offline Android app to create, share and open `.advent` calendars. See spec.md and plan.md.

## Build without installing anything
Push this folder to a GitHub repo. The Actions workflow runs tests and builds a debug APK (Actions tab, Artifacts).

## Build locally
Android Studio: File > Open > this folder. Or CLI: install JDK 17 + Android SDK, run `gradle wrapper` once, then `./gradlew testDebugUnitTest assembleDebug`.

## Before F-Droid
Replace LICENSE with full GPL-3.0 text, add screenshots to fastlane/metadata, add ktlint/detekt, tag v1.0.0.
