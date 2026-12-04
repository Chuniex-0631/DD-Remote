#!/bin/sh
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0
#
# Builds the Android controller (controlling an Android device from another Android phone or tablet): the shared
# Go core bound as an AAR with gomobile, and the small app around it. Needs Go, Java 17 and the
# Android SDK and NDK; gomobile comes at the version controller/core/mobile/go.mod pins.
#   scripts/build-android-controller.sh [debug|release]   (default: debug)
# The APK lands in controller/android/app/build/outputs/apk/<type>/; scripts/dist.sh packages it for release.
set -eu
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
type=${1:-debug}
export ANDROID_HOME=${ANDROID_HOME:-$HOME/Library/Android/sdk}
export ANDROID_NDK_HOME=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}
. "$root/scripts/gomobile.sh"
mkdir -p "$root/build/android-core"
cp "$root/design/ui.css" "$root/controller/core/shell/"; cp "$root/design/logo-controller.svg" "$root/controller/core/shell/logo.svg"
(cd "$root/controller/core/mobile" &&
  gomobile bind -target=android/arm64,android/amd64 -androidapi 26 -javapkg com.ybblab.ddremote.controller \
    -trimpath -ldflags "-s -w" -o "$root/build/android-core/ddcore.aar" .)
case "$type" in
  debug) task=assembleDebug ;;
  release) task=assembleRelease ;;
  *) echo "usage: $0 [debug|release]" >&2; exit 2 ;;
esac
"$root/host/android/gradlew" -q -p "$root/controller/android" ":app:$task"
printf 'Built %s\n' "$(ls "$root/controller/android/app/build/outputs/apk/$type/"*.apk)"
