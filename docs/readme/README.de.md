<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

<div align="center">

<img src="../../design/logo-mark.svg" alt="DD-Remote" width="84" />

# DD-Remote

Nutze die Apps auf deinem Android-Smartphone von einem Computer, Tablet oder einem anderen Smartphone aus, wo immer du bist.<br />
Kein Root nötig · VPN-Platz bleibt frei · Kein eigener Server nötig

[Download](https://github.com/ybblab/DD-Remote/releases) · [Website](https://dd-remote.ybblab.com)

[![License](https://img.shields.io/badge/license-Apache--2.0-2563EB?style=flat-square)](../../LICENSE)
![Host](https://img.shields.io/badge/host-Android_13%2B-22A06B?style=flat-square)
![Controller](https://img.shields.io/badge/controller-macOS_%C2%B7_Windows_%C2%B7_Linux_%C2%B7_Android_%C2%B7_iOS-16181D?style=flat-square)

[简体中文](../../README.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · **Deutsch** · [Français](README.fr.md) · [हिन्दी](README.hi.md) · [Bahasa Indonesia](README.id.md) · [Português (Brasil)](README.pt-BR.md) · [Русский](README.ru.md)

<br />

<img src="../../assets/images/host-home.zh.png" width="250" alt="Android-Host" />&nbsp;&nbsp;&nbsp;&nbsp;<img src="../../assets/images/controller-home.zh.png" width="250" alt="Virtueller Desktop im Controller" />

</div>

## Funktionen

- **Fernzugriff bei gesperrtem Smartphone.** Apps laufen auf einem separaten virtuellen Bildschirm. Der physische Bildschirm bleibt dunkel und Medienton wird nicht über die Lautsprecher des Smartphones ausgegeben.
- **Kein Root nötig.** Du kannst zwischen WLAN-Debugging, Netzwerk-Debugging, Shizuku und Root wählen.
- **Nur freigegebene Apps.** Nicht ausgewählte Apps werden weder übertragen noch nehmen sie Eingaben aus der Ferne an.
- **Direktverbindung, wenn möglich.** Im selben WLAN erfolgt die Verbindung direkt im lokalen Netz. Über das Internet wird eine Peer-to-Peer-Verbindung per WebRTC versucht, mit einem verschlüsselten Relay als Ausweichroute.
- **Kein eigener Server nötig.** Tailscale ist integriert und muss nicht separat installiert werden. Der VPN-Platz bleibt frei und du brauchst kein DD-Remote-Konto.
- **Eine Oberfläche auf fünf Plattformen.** Der Controller nutzt unter macOS, Windows, Linux, Android und iOS dieselbe Oberfläche.

## Funktionsweise

<p align="center"><img src="../../assets/images/how-it-works.zh.svg" width="880" alt="Eingabe- und Videowege zwischen Controller und Android-Host" /></p>

<p align="center"><img src="../../assets/images/network-paths.zh.svg" width="880" alt="Drei Verbindungswege über dasselbe WLAN, per Peer-to-Peer oder über ein verschlüsseltes Relay" /></p>

Der Host führt die Engine als Android-Shell-Benutzer aus. Die Engine erstellt einen virtuellen Bildschirm, kodiert das Videobild per Hardware und speist Eingaben ein. Tailscale hilft den Geräten, sich gegenseitig zu finden. Der Videostream ist zwischen den Geräten verschlüsselt. Details findest du in der [Architekturbeschreibung (Englisch)](../en/remote.md).

## Sicherheit

- Vergleiche zum Koppeln den Sicherheitsprüfcode, gib den einmaligen Kopplungscode ein und bestätige das Zugriffspasswort.
- Fünf falsche Passworteingaben in Folge führen dazu, dass der Controller automatisch entfernt wird.
- Während des Fernzugriffs zeigt das Smartphone eine dauerhafte Benachrichtigung an. Ein Antippen beendet die Verbindung. Beim Wegwischen der Benachrichtigung wird der Fernzugriff beendet.
- Protokolle zu Verbindungen und sensiblen Berechtigungen werden verschlüsselt auf dem Smartphone gespeichert und lassen sich weder bearbeiten noch löschen.

Melde Sicherheitslücken vertraulich gemäß [SECURITY.md](../../SECURITY.md).

## Erste Schritte

1. Lade die Installationsdateien unter [Releases](https://github.com/ybblab/DD-Remote/releases) herunter. Installiere `Host` auf dem Smartphone (Android 13 oder neuer) und `Controller` auf dem Gerät, von dem aus du es steuerst.
2. Folge der [Anleitung auf der Website](https://dd-remote.ybblab.com/download/), um Berechtigungen zu erteilen und die Geräte zu koppeln. Unter iOS ist eine [Installation mit eigener Signatur (Englisch)](../en/ios-install.md) erforderlich.

## Aus dem Quellcode bauen

```sh
scripts/build-tsnet.sh                                    # Tailscale
host/android/gradlew -p host/android :app:assembleDebug   # Android Host
scripts/build-macos.sh                                    # macOS Controller
```

Hinweise zu weiteren Plattformen und Tests findest du in der [Build-Anleitung (Englisch)](../en/build.md).

| Verzeichnis | Inhalt |
| --- | --- |
| `host/android/` | Host-App, Engine, virtueller Desktop und integriertes Tailscale |
| `controller/web/` | Gemeinsame Steuerseite für alle Controller |
| `controller/core/` | Gemeinsamer Go-Kern |
| `controller/*/` | Plattformspezifische Fensterhüllen |
| `design/` | Logos und gemeinsame Stile |

## Mitwirken

Issues und Pull Requests sind willkommen. Lies vorab den [Leitfaden zur Mitarbeit](../../CONTRIBUTING.md). Änderungen pro Version findest du im [Änderungsprotokoll (Englisch)](../en/CHANGELOG.md).

## Lizenz

[Apache-2.0](../../LICENSE) · [Hinweise zu Drittanbietern](../../NOTICE)

Tailscale ist eine Marke von Tailscale Inc. Dieses Projekt steht in keiner Verbindung zu Tailscale Inc.
