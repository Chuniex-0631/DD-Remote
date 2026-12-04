<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# iPhone 和 iPad 自签安装

[English](../en/ios-install.md) · [返回 README](../../README.md)

DD远程在 iOS / iPadOS 16+ 上是 **Controller（控制端）**。要被操作的 Android 手机另装 Host。GitHub Release 中的 `DD-Remote-Controller-<版本>-ios.ipa` 是未签名的安装包。

## 用 SideStore 或 AltStore Classic 安装 IPA

1. 按 [README 的下载说明](../../README.md#下载与安装)选择 IPA，并核对同一版本的 `SHA256SUMS`。请智能体代下载时，让它告诉你校验结果和文件保存位置。
2. 在设备上按 [SideStore 官方指南](https://docs.sidestore.io/docs/installation/install.html)或 [AltStore Classic 官方指南](https://faq.altstore.io/altstore-classic)设置自签工具。在该工具内导入 IPA，使用你自己的 Apple 账户签名安装。
3. 打开 DD远程控制端，确认能进入首页或登录页面。免费 Apple 账户的开发描述文件签发后 7 天过期。按照所用工具的流程在过期前续签。SideStore 安装和续签需要按其指南连接 Wi-Fi 并启用本地 VPN。AltStore Classic 续签需要可连接运行中的 AltServer，通常通过同一 Wi-Fi 或 USB。 [Apple 账户说明](https://developer.apple.com/help/account/basics/about-your-developer-account) · [AltServer 说明](https://faq.altstore.io/altstore-classic/altserver)

## 用 Mac 的 Xcode 签名并安装

这条路径从源码构建并安装 `.app`，适合能在连接目标设备的 Mac 上运行命令的智能体。Mac 需要安装完整的 Xcode 和[构建所需的 Go](build.md)。

1. 在 Xcode 的 **Settings → Accounts** 登录自己的 Apple 账户，把 iPhone 或 iPad 连到 Mac 并完成信任配对。按设备提示开启[开发者模式](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device)。
2. 如果本机还没有对应的开发描述文件，在 Xcode 创建一个空 iOS App 工程。在 **Signing & Capabilities** 里启用自动管理签名，选择自己的 Team，填写该 Team 下明确的 Bundle Identifier。选中目标真机并运行一次，让 Xcode 为它生成开发证书和描述文件。Xcode 16 起把下载的描述文件存放在 `~/Library/Developer/Xcode/UserData/Provisioning Profiles/`。 [Apple 真机运行说明](https://developer.apple.com/documentation/xcode/running-your-app-in-simulator-or-on-a-device) · [Xcode 描述文件位置](https://developer.apple.com/documentation/xcode-release-notes/xcode-16-release-notes)
3. 在仓库根目录操作。先用下列命令查看本机的签名身份和设备，选择与目标设备及描述文件匹配的开发身份。Apple 账户密码、验证码和设备密码在 Xcode 或设备系统界面输入。

   ```sh
   security find-identity -v -p codesigning
   xcrun devicectl list devices
   ```

4. 将命令中的签名身份、描述文件路径和设备 ID 换成本机的值。构建脚本会从描述文件读取 Bundle Identifier 和签名权限。

   ```sh
   DDREMOTE_IOS_IDENTITY='Apple Development: Your Name (TEAMID)' \
     DDREMOTE_IOS_PROFILE='/path/to/profile.mobileprovision' \
     scripts/build-ios.sh device &&
   codesign --verify --strict 'build/ios/device/DD-Remote.app' &&
   xcrun devicectl device install app --device 'YOUR_DEVICE_ID' 'build/ios/device/DD-Remote.app'
   ```

5. 由设备所有者处理首次启动时的系统确认并打开应用。如提示开发者不受信任，在设备的 **设置 → 通用 → VPN 与设备管理** 中选择自己的开发者条目，按系统提示确认。智能体可以报告安装命令的结果，并请设备所有者确认首页是否打开。免费 Personal Team 过期后，使用同一 Team 和 Bundle Identifier 重新生成描述文件，再签名并覆盖安装。
