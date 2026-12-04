# iOS

The iPhone and iPad controller. The shared core is linked in as a library (`../core/mobile`, bound with gomobile
as an xcframework; iOS allows no helper process) and the same pages show in WKWebView (`../README.md`).
`scripts/build-ios.sh [simulator|device]` builds `build/ios/<kind>/DD-Remote.app` with Xcode's tools, no Xcode
project needed. A device build is signed with `DDREMOTE_IOS_IDENTITY` and `DDREMOTE_IOS_PROFILE` when set, taking
its bundle identifier and entitlements from the profile; otherwise it is unsigned, as in the release `.ipa` that
SideStore or AltStore Classic signs. See the [iOS self-signing guide](../../docs/en/ios-install.md) for setup and installation.

- Bundle `com.ybblab.ddremote.controller`, iOS and iPadOS 16 and later.
- State: Application Support, kept out of backups, sealed with a key in the Keychain (this device only).
- Owner check for the page's lock: Face ID, Touch ID or the passcode.
- iOS suspends apps in the background, so a session pauses while the app is not in front and resumes after.
