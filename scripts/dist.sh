#!/bin/sh
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0
#
# Builds release files on GitHub Actions into dist/<version>/ with distinct Host vs Controller naming:
#   DD-Remote-Host-<version>-android.apk                the host, on the Android phone
#   DD-Remote-Controller-<version>-android.apk          the controller on another Android phone or tablet
#   DD-Remote-Controller-<version>-macos-universal.dmg  the macOS controller
#   DD-Remote-Controller-<version>-windows-x64.exe      the Windows controller installer
#   DD-Remote-Controller-<version>-linux-<arch>.tar.gz  the Linux controller (unpack, run install.sh); built on Linux
#   DD-Remote-Controller-<version>-ios.ipa              the iPhone and iPad controller, unsigned: SideStore or AltStore
#                                                       signs it with the user's own Apple ID
# plus SHA256SUMS and, for release versions, the release.json update manifest.
# Usage: scripts/dist.sh [android|android-controller|macos|ios|windows|linux|all]   (default: all; "all" leaves out
# linux on other systems, since it is built on Linux)
#
# The Android files are release builds signed with the key named by DDREMOTE_KEYSTORE, DDREMOTE_KEYSTORE_PASSWORD,
# DDREMOTE_KEY_ALIAS and DDREMOTE_KEY_PASSWORD. Without them they are debug builds, named ...-debug.apk, for
# testing only.
set -eu
if [ "${GITHUB_ACTIONS:-}" != true ]; then
  printf '%s\n' 'Distribution packages are built by GitHub Actions. Use the platform build commands for development.' >&2
  exit 1
fi
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
version=$(tr -d '[:space:]' < "$root/VERSION")
out="$root/dist/$version"
what=${1:-all}
mkdir -p "$out"

android() {
  "$root/scripts/build-tsnet.sh"
  if [ -n "${DDREMOTE_KEYSTORE:-}" ]; then
    (cd "$root/host/android" && ./gradlew -q :app:assembleRelease)
    cp "$root/host/android/app/build/outputs/apk/release/app-release.apk" "$out/DD-Remote-Host-$version-android.apk"
  else
    (cd "$root/host/android" && ./gradlew -q :app:assembleDebug)
    cp "$root/host/android/app/build/outputs/apk/debug/app-debug.apk" "$out/DD-Remote-Host-$version-android-debug.apk"
  fi
}

android_controller() {
  if [ -n "${DDREMOTE_KEYSTORE:-}" ]; then
    "$root/scripts/build-android-controller.sh" release
    cp "$root/controller/android/app/build/outputs/apk/release/app-release.apk" "$out/DD-Remote-Controller-$version-android.apk"
  else
    "$root/scripts/build-android-controller.sh" debug
    cp "$root/controller/android/app/build/outputs/apk/debug/app-debug.apk" "$out/DD-Remote-Controller-$version-android-debug.apk"
  fi
}

windows() (
  command -v makensis >/dev/null 2>&1 || { echo "Windows packaging requires NSIS (makensis)" >&2; exit 1; }
  "$root/scripts/build-windows.sh" x64
  stage=$(mktemp -d "$root/build/windows/setup.XXXXXX")
  trap 'rm -rf "$stage"' 0
  name="DD-Remote-Controller-$version-windows-x64.exe"
  set -- "-DVERSION=$version" "-DPE_VERSION=${version%%-*}" "-DPAYLOAD=$root/build/windows/DD-Remote" "-DOUTPUT=$stage/$name"
  if [ -n "${DDREMOTE_WINDOWS_PFX:-}" ]; then set -- "$@" -DSIGN_INSTALLER; fi
  makensis -V2 -WX "$@" "$root/controller/windows/installer.nsi"
  mv "$stage/$name" "$out/$name"
  rm -f "$out/DD-Remote-Controller-$version-windows-x64.zip"
)

linux() {
  "$root/scripts/build-linux.sh"
  arch=$(uname -m)
  tar -C "$root/build/linux" -czf "$out/DD-Remote-Controller-$version-linux-$arch.tar.gz" DD-Remote
}

macos() {
  "$root/scripts/build-macos.sh"
  stage=$(mktemp -d)
  cp -R "$root/build/macos/DD-Remote.app" "$stage/"
  ln -s /Applications "$stage/Applications"
  rm -f "$out/DD-Remote-Controller-$version-macos-universal.dmg"
  image="$out/DD-Remote-Controller-$version-macos-universal.dmg"
  hdiutil create -quiet -volname "DD-Remote" -srcfolder "$stage" -format UDZO "$image"
  rm -rf "$stage"
  if [ "${DDREMOTE_MACOS_IDENTITY:-}" = ybblab ]; then
    codesign --timestamp=none --sign "$DDREMOTE_MACOS_IDENTITY" "$image"
    codesign --verify --strict "$image"
  elif [ -n "${DDREMOTE_MACOS_IDENTITY:-}" ]; then
    : "${DDREMOTE_MACOS_NOTARY_KEY:?Set the Apple notary API key file}"
    : "${DDREMOTE_MACOS_NOTARY_KEY_ID:?Set the Apple notary API key ID}"
    : "${DDREMOTE_MACOS_NOTARY_ISSUER:?Set the Apple notary API issuer ID}"
    codesign --timestamp --sign "$DDREMOTE_MACOS_IDENTITY" "$image"
    xcrun notarytool submit "$image" --wait --key "$DDREMOTE_MACOS_NOTARY_KEY" \
      --key-id "$DDREMOTE_MACOS_NOTARY_KEY_ID" --issuer "$DDREMOTE_MACOS_NOTARY_ISSUER"
    xcrun stapler staple "$image"
    xcrun stapler validate "$image"
  fi
}

ios() {
  DDREMOTE_IOS_IDENTITY= DDREMOTE_IOS_PROFILE= "$root/scripts/build-ios.sh" device
  stage=$(mktemp -d)
  mkdir "$stage/Payload"
  cp -R "$root/build/ios/device/DD-Remote.app" "$stage/Payload/"
  rm -f "$out/DD-Remote-Controller-$version-ios.ipa"
  (cd "$stage" && zip -qr -X "$out/DD-Remote-Controller-$version-ios.ipa" Payload)
  rm -rf "$stage"
}

case "$what" in
  android) android ;;
  android-controller) android_controller ;;
  macos) macos ;;
  ios) ios ;;
  windows) windows ;;
  linux) linux ;;
  all)
    android; android_controller; macos; ios; windows
    if [ "$(uname -s)" = Linux ]; then linux; fi
    ;;
  *) echo "usage: $0 [android|android-controller|macos|ios|windows|linux|all]" >&2; exit 2 ;;
esac

(cd "$out" && find . -maxdepth 1 -type f ! -name SHA256SUMS ! -name release.json -exec basename {} \; | sort | xargs shasum -a 256 > SHA256SUMS)
case "$version" in
  *-dev) ;;
  *)
    rm -f "$out/release.json"
    python3 "$root/scripts/release-manifest.py" "$root" "$out"
    ;;
esac
printf 'Wrote %s\n' "$out"
ls -1 "$out"
