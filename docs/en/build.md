<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# Build from source

[简体中文](../zh-CN/build.md) · [Back to README](../../README.md)

Run these commands from the repository root. The Go modules specify the toolchain version in their `go.mod` files. The build copies the shared pages and assets from `controller/web/` and `design/`.

| Target | Requirements | Build command |
| --- | --- | --- |
| Android Host | JDK 17, Android SDK 35, NDK 28.2.13676358, CMake 3.22.1, Go | `scripts/build-tsnet.sh`, then `host/android/gradlew -p host/android :app:assembleDebug` |
| Android Controller | JDK 17, Android SDK 35, NDK 28.2.13676358, Go | `scripts/build-android-controller.sh debug` |
| macOS Controller | macOS, Xcode tools, Go | `scripts/build-macos.sh` |
| iOS Simulator Controller | macOS, Xcode, iOS Simulator SDK, Go | `scripts/build-ios.sh simulator` |
| iOS device Controller | macOS, Xcode, iOS SDK, Go | [Sign and install on a device](ios-install.md#sign-and-install-with-xcode-on-a-mac) |
| Windows Controller | Go, .NET 10 SDK | `scripts/build-windows.sh x64` |
| Linux Controller | Linux, Go, a C compiler, pkg-config, GTK 3 and WebKitGTK 4.1 development packages | `scripts/build-linux.sh` |

The Android builds use the Gradle Wrapper. Set `ANDROID_HOME` or point the project's local `local.properties` at the installed SDK. Android APKs are under the corresponding module's `app/build/outputs/apk/`. Other local controller builds are under `build/`.

```sh
(cd controller/core && go vet ./...)
```

GitHub Actions packages official distributions from the public release tag with `scripts/dist.sh`. Get the packages and checksums from [GitHub Releases](https://github.com/ybblab/DD-Remote/releases). The iOS IPA requires [self-signing](ios-install.md).
