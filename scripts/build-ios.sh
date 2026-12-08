#!/bin/sh
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0
#
# Builds the iPhone and iPad controller into build/ios/<simulator|device>/DD-Remote.app: the shared Go core bound
# as a framework with gomobile (iOS allows no helper process) and a small Swift window (WKWebView) around it.
# Needs Xcode and Go; gomobile comes at the version controller/core/mobile/go.mod pins.
#   scripts/build-ios.sh [simulator|device]   (default: simulator)
# A simulator build is signed ad hoc and runs in the iOS Simulator. A device build is signed with the identity in
# DDREMOTE_IOS_IDENTITY and the provisioning profile in DDREMOTE_IOS_PROFILE when both are set: it takes its bundle
# identifier and entitlements from the profile, so a free Apple ID's profile for any identifier works. Otherwise it
# is left unsigned, for tools such as SideStore or AltStore that sign it with the user's own Apple ID.
set -eu
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
version=$(tr -d '[:space:]' < "$root/VERSION")
kind=${1:-simulator}
case "$kind" in
  simulator) sdk=iphonesimulator; slice=ios-arm64_x86_64-simulator; target=$(uname -m)-apple-ios16.0-simulator; gomobile_target=iossimulator; platform_name=iPhoneSimulator ;;
  device) sdk=iphoneos; slice=ios-arm64; target=arm64-apple-ios16.0; gomobile_target=ios; platform_name=iPhoneOS ;;
  *) echo "usage: $0 [simulator|device]" >&2; exit 2 ;;
esac
src="$root/controller/ios/DDRemote"
core="$root/build/ios-core/Ddcore.xcframework"
app="$root/build/ios/$kind/DD-Remote.app"
. "$root/scripts/gomobile.sh"

cp "$root/design/ui.css" "$root/controller/core/shell/"; cp "$root/design/logo-controller.svg" "$root/controller/core/shell/logo.svg"
mkdir -p "$root/build/ios-core"
(cd "$root/controller/core/mobile" &&
  gomobile bind -target="$gomobile_target" -iosversion 16.0 -trimpath -ldflags "-s -w" -o "$core" .)

rm -rf "$app"
mkdir -p "$app/licenses"
# The Keychain needs an application identifier even in the Simulator. As Xcode does, a simulator build carries it
# in a section of the program; a device build gets it from its provisioning profile.
link=""
if [ "$kind" = simulator ]; then
  ent="$root/build/ios/$kind/simulator.entitlements"
  cat > "$ent" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>application-identifier</key><string>SIMULATOR.com.ybblab.ddremote.controller</string>
<key>keychain-access-groups</key><array><string>SIMULATOR.com.ybblab.ddremote.controller</string></array>
</dict></plist>
PLIST
  link="-Xlinker -sectcreate -Xlinker __TEXT -Xlinker __entitlements -Xlinker $ent"
fi
xcrun -sdk "$sdk" swiftc -swift-version 5 -O -target "$target" -parse-as-library \
  -F "$core/$slice" -framework Ddcore \
  -framework UIKit -framework WebKit -framework LocalAuthentication -framework Security \
  -framework SystemConfiguration -framework Network -lresolv \
  $link "$src/DDRemote.swift" -o "$app/DDRemote"
cp "$src/Info.plist" "$app/Info.plist"
build_num=$(sed -n 's/.*versionCode = \([0-9][0-9]*\).*/\1/p' "$root/controller/android/app/build.gradle.kts" | head -1)
/usr/libexec/PlistBuddy -c "Set :CFBundleShortVersionString ${version%%-*}" "$app/Info.plist"
/usr/libexec/PlistBuddy -c "Set :CFBundleVersion ${build_num:-1}" "$app/Info.plist"
/usr/libexec/PlistBuddy -c "Set :CFBundleSupportedPlatforms:0 $platform_name" "$app/Info.plist"
/usr/libexec/PlistBuddy -c "Add :DDRemoteVersion string $version" "$app/Info.plist"
cp -R "$src/en.lproj" "$src/zh-Hans.lproj" "$app/"
xcrun actool "$src/Assets.xcassets" --compile "$app" --platform "$sdk" --minimum-deployment-target 16.0 \
  --app-icon AppIcon --target-device iphone --target-device ipad --output-partial-info-plist "$root/build/ios/$kind/icon.plist" >/dev/null
if [ -s "$root/build/ios/$kind/icon.plist" ]; then
  /usr/libexec/PlistBuddy -c "Merge $root/build/ios/$kind/icon.plist" "$app/Info.plist"
fi
# Licences for what the app ships: ours and the core's Go modules.
cp "$root/LICENSE" "$root/NOTICE" "$root/controller/core/mobile/THIRD_PARTY_LICENSES.txt" "$app/licenses/"

if [ "$kind" = simulator ]; then
  codesign --force --sign - "$app" >/dev/null
elif [ -n "${DDREMOTE_IOS_IDENTITY:-}" ] && [ -n "${DDREMOTE_IOS_PROFILE:-}" ]; then
  # codesign does not read a profile, so its entitlements (the application identifier the Keychain needs) are
  # passed on by hand, and the bundle identifier follows the profile's unless the profile is a wildcard.
  profile="$root/build/ios/$kind/profile.plist"; ent="$root/build/ios/$kind/device.entitlements"
  security cms -D -i "$DDREMOTE_IOS_PROFILE" > "$profile"
  /usr/libexec/PlistBuddy -x -c "Print :Entitlements" "$profile" > "$ent"
  appid=$(/usr/libexec/PlistBuddy -c "Print :application-identifier" "$ent")
  bundle=${appid#*.}
  case "$bundle" in *'*'*) ;; *) /usr/libexec/PlistBuddy -c "Set :CFBundleIdentifier $bundle" "$app/Info.plist" ;; esac
  cp "$DDREMOTE_IOS_PROFILE" "$app/embedded.mobileprovision"
  codesign --force --sign "$DDREMOTE_IOS_IDENTITY" --entitlements "$ent" "$app" >/dev/null
fi
printf 'Built %s\n' "$app"
