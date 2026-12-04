<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

<div align="center">

<img src="../../design/logo-mark.svg" alt="DD-Remote" width="84" />

# DD-Remote

언제 어디서나 컴퓨터, 태블릿 또는 다른 휴대전화에서 Android 휴대전화의 앱을 사용하세요.<br />
루팅 불필요 · VPN 슬롯 미사용 · 별도 서버 불필요

[다운로드](https://github.com/ybblab/DD-Remote/releases) · [공식 웹사이트](https://dd-remote.ybblab.com)

[![License](https://img.shields.io/badge/license-Apache--2.0-2563EB?style=flat-square)](../../LICENSE)
![Host](https://img.shields.io/badge/host-Android_13%2B-22A06B?style=flat-square)
![Controller](https://img.shields.io/badge/controller-macOS_%C2%B7_Windows_%C2%B7_Linux_%C2%B7_Android_%C2%B7_iOS-16181D?style=flat-square)

[简体中文](../../README.md) · [English](README.en.md) · [日本語](README.ja.md) · **한국어** · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [हिन्दी](README.hi.md) · [Bahasa Indonesia](README.id.md) · [Português (Brasil)](README.pt-BR.md) · [Русский](README.ru.md)

<br />

<img src="../../assets/images/host-home.zh.png" width="250" alt="Android 호스트" />&nbsp;&nbsp;&nbsp;&nbsp;<img src="../../assets/images/controller-home.zh.png" width="250" alt="컨트롤러의 가상 데스크톱" />

</div>

## 주요 기능

- **휴대전화가 잠겨 있어도 원격 사용.** 앱은 독립된 가상 디스플레이에서 실행되며, 실제 화면은 꺼진 상태로 유지되고 휴대전화 스피커에서 미디어 소리가 나오지 않습니다.
- **루팅 불필요.** 무선 디버깅, 네트워크 디버깅, Shizuku, 루트 권한 중 하나를 선택할 수 있습니다.
- **허용한 앱만 사용.** 선택하지 않은 앱은 화면이 전송되지 않으며 원격 입력도 받지 않습니다.
- **가능하면 직접 연결.** 같은 Wi-Fi에서는 로컬 네트워크로 직접 연결하고, 다른 네트워크에서는 WebRTC로 P2P 연결을 시도합니다. 직접 연결할 수 없으면 암호화된 릴레이를 사용합니다.
- **별도 서버 불필요.** Tailscale이 내장되어 별도로 설치할 필요가 없으며, VPN 슬롯을 사용하지 않고 DD-Remote 계정도 필요하지 않습니다.
- **다섯 플랫폼에서 같은 인터페이스.** macOS, Windows, Linux, Android, iOS의 컨트롤러가 동일한 인터페이스를 사용합니다.

## 작동 원리

<p align="center"><img src="../../assets/images/how-it-works.zh.svg" width="880" alt="컨트롤러와 Android 호스트 간의 입력 및 영상 전송 경로" /></p>

<p align="center"><img src="../../assets/images/network-paths.zh.svg" width="880" alt="같은 Wi-Fi에서의 직접 연결, P2P 연결, 암호화된 릴레이의 세 가지 경로" /></p>

호스트는 Android의 shell 사용자 권한으로 엔진을 실행합니다. 엔진은 가상 디스플레이를 만들고, 하드웨어로 영상을 인코딩하며, 입력을 주입합니다. Tailscale은 기기가 서로를 찾도록 돕고, 영상은 기기 사이에서 암호화됩니다. 자세한 내용은 [아키텍처 안내(영어)](../en/remote.md)를 참고하세요.

## 보안

- 페어링하려면 보안 확인 코드를 대조하고 일회용 페어링 코드를 입력한 다음 접근 비밀번호로 인증해야 합니다.
- 비밀번호를 연속해서 5번 틀리면 해당 컨트롤러가 자동으로 삭제됩니다.
- 원격 사용 중에는 휴대전화에 상시 알림이 표시되며, 한 번 탭하면 연결을 끊을 수 있습니다. 알림을 닫으면 원격 사용이 종료됩니다.
- 연결 및 민감한 권한 관련 기록은 휴대전화에 암호화되어 저장되며 수정하거나 삭제할 수 없습니다.

취약점은 [SECURITY.md](../../SECURITY.md)의 안내에 따라 비공개로 신고해 주세요.

## 시작하기

1. [Releases](https://github.com/ybblab/DD-Remote/releases)에서 다운로드하세요. 제어할 휴대전화(Android 13 이상)에는 `Host`를, 조작에 사용할 기기에는 `Controller`를 설치합니다.
2. [공식 웹사이트의 안내](https://dd-remote.ybblab.com/download/)에 따라 권한을 부여하고 기기를 페어링합니다. iOS에서는 [자체 서명 설치(영어)](../en/ios-install.md)가 필요합니다.

## 소스에서 빌드

```sh
scripts/build-tsnet.sh                                    # Tailscale
host/android/gradlew -p host/android :app:assembleDebug   # Android Host
scripts/build-macos.sh                                    # macOS Controller
```

다른 플랫폼과 테스트는 [빌드 안내(영어)](../en/build.md)를 참고하세요.

| 디렉터리 | 내용 |
| --- | --- |
| `host/android/` | 호스트 앱, 엔진, 가상 데스크톱, 내장 Tailscale |
| `controller/web/` | 모든 컨트롤러가 공유하는 제어 페이지 |
| `controller/core/` | 공용 Go 코어 |
| `controller/*/` | 플랫폼별 윈도우 셸 |
| `design/` | 로고와 공용 스타일 |

## 기여하기

이슈와 풀 리퀘스트를 환영합니다. 시작하기 전에 [기여 가이드](../../CONTRIBUTING.md)를 읽어 주세요. 버전별 변경 사항은 [변경 기록(영어)](../en/CHANGELOG.md)에서 확인할 수 있습니다.

## 라이선스

[Apache-2.0](../../LICENSE) · [서드파티 고지](../../NOTICE)

Tailscale은 Tailscale Inc.의 상표입니다. 이 프로젝트는 Tailscale Inc.와 관련이 없습니다.
