# Android

The Android controller: controlling an Android device from another Android phone or tablet. The shared core is
linked in as a library (`../core/mobile`, bound with gomobile) and the same pages show in a WebView
(`../README.md`). `scripts/build-android-controller.sh [debug|release]` builds it; it uses the host's Gradle
wrapper and version catalog.

- Package `com.ybblab.ddremote.controller`, Android 8 and later, arm64 and x86_64.
- State: the app's no-backup files, sealed with a key wrapped by Android Keystore. No cloud backup.
- Android hides network interfaces and their changes from native code, so the app hands them to the core.
- Owner check for the page's lock: fingerprint, face or the screen lock. The system Back closes what is open, then
  goes back to the phone list.
