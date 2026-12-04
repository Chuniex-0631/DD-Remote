<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# Self-sign DD-Remote on iPhone and iPad

[简体中文](../zh-CN/ios-install.md) · [Back to README](../../README.md)

DD-Remote is a **Controller** on iOS and iPadOS 16 or later. Install the Host separately on the Android phone you want to control. GitHub Releases supplies an unsigned `DD-Remote-Controller-<version>-ios.ipa`.

## Install the IPA with SideStore or AltStore Classic

1. Download the IPA from [GitHub Releases](https://github.com/ybblab/DD-Remote/releases) and verify it against `SHA256SUMS` from the same release. If an agent downloads the file for you, ask for the verification result and saved path.
2. Follow the official [SideStore guide](https://docs.sidestore.io/docs/installation/install.html) or [AltStore Classic guide](https://faq.altstore.io/altstore-classic) to set up the signing tool on your device. Import the IPA into that tool and sign and install it with your own Apple Account.
3. Open DD-Remote Controller and check that it reaches the home or sign-in screen. Development provisioning profiles for free Apple Accounts expire seven days after issuance. Refresh the app before then using your signing tool's instructions. SideStore requires Wi-Fi and its local VPN when installing or refreshing apps. AltStore Classic needs access to a running AltServer, typically over the same Wi-Fi network or USB. [Apple Account documentation](https://developer.apple.com/help/account/basics/about-your-developer-account) · [AltServer documentation](https://faq.altstore.io/altstore-classic/altserver)

## Sign and install with Xcode on a Mac

This builds and installs the `.app` from source. An agent can do this from a Mac connected to the target device. The Mac needs full Xcode and the [Go toolchain used by the project](build.md).

1. Sign in to your Apple Account in **Xcode → Settings → Accounts**, connect your iPhone or iPad to the Mac, and pair and trust it. Follow the device's prompts to enable [Developer Mode](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device).
2. If a matching development provisioning profile is missing, create a blank iOS App project in Xcode. In **Signing & Capabilities**, enable automatic signing, select your Team, and set an explicit bundle identifier for that team. Select the real device and run the project once to generate the development certificate and profile. Xcode 16 and later store downloaded profiles in `~/Library/Developer/Xcode/UserData/Provisioning Profiles/`. [Running on a device](https://developer.apple.com/documentation/xcode/running-your-app-in-simulator-or-on-a-device) · [Xcode profile location](https://developer.apple.com/documentation/xcode-release-notes/xcode-16-release-notes)
3. Work from the repository root. List local signing identities and devices, then choose the development identity that matches the profile and the target device. Enter Apple Account credentials, verification codes, and device passcodes directly in Xcode or on the device.

   ```sh
   security find-identity -v -p codesigning
   xcrun devicectl list devices
   ```

4. Substitute your own identity, provisioning profile path, and device ID. The build script takes the bundle identifier and entitlements from the profile.

   ```sh
   DDREMOTE_IOS_IDENTITY='Apple Development: Your Name (TEAMID)' \
     DDREMOTE_IOS_PROFILE='/path/to/profile.mobileprovision' \
     scripts/build-ios.sh device &&
   codesign --verify --strict 'build/ios/device/DD-Remote.app' &&
   xcrun devicectl device install app --device 'YOUR_DEVICE_ID' 'build/ios/device/DD-Remote.app'
   ```

5. The device owner handles any prompts on first launch and opens the app. If iOS reports an untrusted developer, select your own developer entry under **Settings → General → VPN & Device Management** and follow the device prompts. The agent can report the installation result and ask the device owner to confirm that the app reached its home screen. After a free Personal Team profile expires, regenerate the profile and install over the existing app using the same Team and bundle identifier.
