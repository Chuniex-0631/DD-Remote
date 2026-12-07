<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# DD远程的架构与使用边界

[English architecture and protocol reference](../en/remote.md) · [返回 README](../../README.md)

## 被控端与控制端

Android 被控端以 Android shell 身份运行引擎，在独立虚拟屏幕创建桌面和启动允许的应用。手机实体屏幕可以保持锁定。控制端接收画面及符合系统条件的音频，并把触控、按键等输入送回虚拟屏幕。

引擎支持无线调试、网络调试、Shizuku 和 Root 四种启动方式。无线调试适合一般未 Root 的手机。Root 方式仅用于启动时切换到 shell 身份。

被控端在 `host/android/`。各平台共用 `controller/web/` 的控制页面和 `controller/core/` 的 Go 核心，各平台窗口负责显示页面和处理系统交互。共用样式和标志来自 `design/`。

![Android 引擎、虚拟屏幕与控制端的关系示意](../../assets/images/how-it-works.zh.svg)

## 连接、配对与隐私

被控端启动远程后，可以让同一 Wi-Fi 上的控制端发现并连接。选择 Tailscale 方式跨网时，使用两端内置的 Tailscale 登录并发现设备（手机只接受与自己登录同一用户的设备：同一 tailnet 里其他人的设备、从别的 tailnet 共享进来的设备和带标签的设备会被直接拒绝，并记为已拦截的连接），再尝试 WebRTC 点对点传输，必要时回退到经 Tailscale 的加密连接。网络切换时控制端尝试恢复会话。DD远程无需自建中转服务器。

使用局域网时，两端连接同一 Wi‑Fi，在控制端扫码或输入 6 位配对码。使用 Tailscale 账号时，两端登录同一账号并在 Android 上开启远程控制，设备会自动出现在「我的设备」。首次连接时，按提示核对设备并输入配对码。

在 Android 上选择「添加设备」→「免登录」，生成 Tailcat 一次性邀请。控制端可以跨网扫码或粘贴邀请码，两端核对短校验码后，由 Android 机主允许配对。临时配对入口只接受配对请求，3 分钟后失效。配对成功后，控制端的公钥会加入常规连接的放行名单。已配对的设备优先走可达的局域网，必要时经 Tailcat 跨网。如果无法打通直连，公共中继会转发加密流量。

配对需要核对设备的安全校验码并使用一次性配对码，已配对的控制端可以撤销。被控端要求远程通知可用，并可在首页停止会话。受 Android 系统保护的内容可能无法出现在远程画面，音频转发也受播放策略及虚拟屏幕的应用运行状态限制。漏洞报告请见 [SECURITY.md](../../SECURITY.md)。

![从局域网直连到经 Tailscale 回退的连接路线示意](../../assets/images/network-paths.zh.svg)

## 界面示例

以下配图使用示例数据。

| 被控端首页 | 控制端虚拟桌面 |
| --- | --- |
| ![安卓被控端首页](../../assets/images/host-home.zh.png) | ![控制端虚拟桌面](../../assets/images/controller-home.zh.png) |

- [设备列表](../../assets/images/controller-devices.zh.png)和[链路与画质设置](../../assets/images/controller-settings.zh.png)
- [静默媒体播放](../../assets/images/quiet-media.zh.png)
- [安全配对](../../assets/images/security-pair.zh.png)、[访问解锁](../../assets/images/security-unlock.zh.png)和[安全提醒](../../assets/images/security-alerts.zh.png)

更多技术细节见[英文传输与协议文档](../en/remote.md)和[控制端架构](../../controller/README.md)。
