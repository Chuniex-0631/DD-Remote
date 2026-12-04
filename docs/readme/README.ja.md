<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

<div align="center">

<img src="../../design/logo-mark.svg" alt="DD-Remote" width="84" />

# DD-Remote

パソコン、タブレット、別のスマートフォンから、いつでもどこでも Android スマートフォンのアプリを使えます。<br />
Root 不要 · VPN 枠を使わない · サーバーの用意不要

[ダウンロード](https://github.com/ybblab/DD-Remote/releases) · [公式サイト](https://dd-remote.ybblab.com)

[![License](https://img.shields.io/badge/license-Apache--2.0-2563EB?style=flat-square)](../../LICENSE)
![Host](https://img.shields.io/badge/host-Android_13%2B-22A06B?style=flat-square)
![Controller](https://img.shields.io/badge/controller-macOS_%C2%B7_Windows_%C2%B7_Linux_%C2%B7_Android_%C2%B7_iOS-16181D?style=flat-square)

[简体中文](../../README.md) · [English](README.en.md) · **日本語** · [한국어](README.ko.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [हिन्दी](README.hi.md) · [Bahasa Indonesia](README.id.md) · [Português (Brasil)](README.pt-BR.md) · [Русский](README.ru.md)

<br />

<img src="../../assets/images/host-home.zh.png" width="250" alt="Android ホスト" />&nbsp;&nbsp;&nbsp;&nbsp;<img src="../../assets/images/controller-home.zh.png" width="250" alt="コントローラーの仮想デスクトップ" />

</div>

## 機能

- **ロック中もリモート操作。** アプリは独立した仮想ディスプレイで動作し、スマートフォンの実画面は点灯せず、本体スピーカーから音も出ません。
- **Root 不要。** ワイヤレスデバッグ、ネットワークデバッグ、Shizuku、Root から選べます。
- **許可したアプリだけを操作。** 選択していないアプリの画面は配信されず、リモート入力も受け付けません。
- **可能な場合は直接接続。** 同じ Wi-Fi では LAN で直接接続し、異なるネットワーク間では WebRTC によるピアツーピア接続を試みます。直接接続できない場合は暗号化された中継を使います。
- **サーバーの用意不要。** Tailscale を内蔵しており、別途インストールする必要はありません。VPN 枠を使わず、DD-Remote のアカウントも不要です。
- **5 つのプラットフォームで共通の操作画面。** macOS、Windows、Linux、Android、iOS のコントローラーで同じインターフェースを使えます。

## 仕組み

<p align="center"><img src="../../assets/images/how-it-works.zh.svg" width="880" alt="コントローラーと Android ホスト間の操作入力と映像の経路" /></p>

<p align="center"><img src="../../assets/images/network-paths.zh.svg" width="880" alt="同じ Wi-Fi での直接接続、ピアツーピア接続、暗号化された中継の 3 つの経路" /></p>

ホストは Android の shell ユーザーとしてエンジンを実行します。エンジンは仮想ディスプレイを作成し、映像をハードウェアでエンコードして操作入力を注入します。Tailscale が端末同士の発見を担い、映像は端末間で暗号化されます。詳しくは[アーキテクチャの説明（英語）](../en/remote.md)をご覧ください。

## セキュリティ

- ペアリングには、セキュリティ確認コードの照合、ワンタイムペアリングコードの入力、アクセスパスワードの認証が必要です。
- パスワードを連続で 5 回間違えると、そのコントローラーが自動的に削除されます。
- リモート操作中はスマートフォンに常駐通知が表示され、ワンタップで切断できます。通知を閉じるとリモート操作が停止します。
- 接続と機密性の高い権限の記録はスマートフォンに暗号化して保存され、編集や削除はできません。

脆弱性は [SECURITY.md](../../SECURITY.md) の手順に沿って非公開で報告してください。

## 使い始める

1. [Releases](https://github.com/ybblab/DD-Remote/releases) からダウンロードし、操作されるスマートフォン（Android 13 以降）に `Host`、操作する端末に `Controller` をインストールします。
2. [公式サイトのガイド](https://dd-remote.ybblab.com/download/)に従って権限を許可し、端末をペアリングします。iOS では[自己署名によるインストール（英語）](../en/ios-install.md)が必要です。

## ソースからのビルド

```sh
scripts/build-tsnet.sh                                    # Tailscale
host/android/gradlew -p host/android :app:assembleDebug   # Android Host
scripts/build-macos.sh                                    # macOS Controller
```

その他のプラットフォームやテストについては[ビルドガイド（英語）](../en/build.md)をご覧ください。

| ディレクトリ | 内容 |
| --- | --- |
| `host/android/` | ホストアプリ、エンジン、仮想デスクトップ、内蔵 Tailscale |
| `controller/web/` | 全コントローラー共通の操作ページ |
| `controller/core/` | 共通の Go コア |
| `controller/*/` | 各プラットフォームのウィンドウシェル |
| `design/` | ロゴと共通スタイル |

## コントリビュート

Issue やプルリクエストを歓迎します。作業を始める前に[コントリビューションガイド](../../CONTRIBUTING.md)をご覧ください。バージョンごとの変更は[変更履歴（英語）](../en/CHANGELOG.md)に記載しています。

## ライセンス

[Apache-2.0](../../LICENSE) · [サードパーティーに関する通知](../../NOTICE)

Tailscale は Tailscale Inc. の商標です。本プロジェクトは Tailscale Inc. とは無関係です。
