<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

<div align="center">

<img src="../../design/logo-mark.svg" alt="DD-Remote" width="84" />

# DD-Remote

Utilisez les applications de votre téléphone Android depuis un ordinateur, une tablette ou un autre téléphone, où que vous soyez.<br />
Accès root facultatif · L’emplacement VPN reste libre · Aucun serveur à configurer

[Télécharger](https://github.com/ybblab/DD-Remote/releases) · [Site officiel](https://dd-remote.ybblab.com)

[![License](https://img.shields.io/badge/license-Apache--2.0-2563EB?style=flat-square)](../../LICENSE)
![Host](https://img.shields.io/badge/host-Android_13%2B-22A06B?style=flat-square)
![Controller](https://img.shields.io/badge/controller-macOS_%C2%B7_Windows_%C2%B7_Linux_%C2%B7_Android_%C2%B7_iOS-16181D?style=flat-square)

[简体中文](../../README.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Deutsch](README.de.md) · **Français** · [हिन्दी](README.hi.md) · [Bahasa Indonesia](README.id.md) · [Português (Brasil)](README.pt-BR.md) · [Русский](README.ru.md)

<br />

<img src="../../assets/images/host-home.zh.png" width="250" alt="Hôte Android" />&nbsp;&nbsp;&nbsp;&nbsp;<img src="../../assets/images/controller-home.zh.png" width="250" alt="Bureau virtuel dans le contrôleur" />

</div>

## Fonctionnalités

- **Accès à distance avec le téléphone verrouillé.** Les applications s’exécutent sur un écran virtuel isolé. L’écran physique reste éteint et le son des médias ne sort pas des haut-parleurs du téléphone.
- **Accès root facultatif.** Choisissez le débogage sans fil, le débogage réseau, Shizuku ou l’accès root.
- **Uniquement les applications autorisées.** Les applications non sélectionnées ne sont pas diffusées et ne reçoivent aucune commande à distance.
- **Connexion directe lorsque c’est possible.** Connectez-vous directement sur le même réseau Wi-Fi ou de pair à pair sur Internet avec WebRTC. Si la connexion directe échoue, les données transitent par un relais chiffré.
- **Aucun serveur à configurer.** Tailscale est intégré, sans installation séparée. L’emplacement VPN reste libre et aucun compte DD-Remote n’est requis.
- **Une interface commune à cinq plateformes.** Le contrôleur utilise la même interface sous macOS, Windows, Linux, Android et iOS.

## Fonctionnement

<p align="center"><img src="../../assets/images/how-it-works.zh.svg" width="880" alt="Chemins empruntés par les commandes et la vidéo entre le contrôleur et l’hôte Android" /></p>

<p align="center"><img src="../../assets/images/network-paths.zh.svg" width="880" alt="Trois modes de connexion par Wi-Fi local, de pair à pair et par relais chiffré" /></p>

L’hôte lance le moteur avec l’utilisateur shell d’Android. Le moteur crée un écran virtuel, encode la vidéo matériellement et injecte les commandes. Tailscale permet aux appareils de se trouver, et le flux vidéo est chiffré entre eux. Consultez le [guide d’architecture (en anglais)](../en/remote.md).

## Sécurité

- Pour associer un appareil, vérifiez le code de sécurité, saisissez le code d’association à usage unique, puis authentifiez-vous avec le mot de passe d’accès.
- Cinq tentatives consécutives avec un mot de passe incorrect entraînent la suppression automatique du contrôleur.
- Pendant l’accès à distance, une notification persistante sur le téléphone permet de se déconnecter d’un geste. Fermer cette notification met fin à l’accès à distance.
- Les journaux de connexion et d’utilisation des autorisations sensibles sont chiffrés sur le téléphone. Ils ne peuvent être ni modifiés ni supprimés.

Signalez les vulnérabilités en privé en suivant les instructions de [SECURITY.md](../../SECURITY.md).

## Prise en main

1. Téléchargez les fichiers depuis [Releases](https://github.com/ybblab/DD-Remote/releases). Installez `Host` sur le téléphone (Android 13 ou version ultérieure) et `Controller` sur l’appareil qui le pilotera.
2. Suivez le [guide du site officiel](https://dd-remote.ybblab.com/download/) pour accorder les autorisations et associer les appareils. Sur iOS, [vous devez signer l’application vous-même (guide en anglais)](../en/ios-install.md).

## Compilation depuis les sources

```sh
scripts/build-tsnet.sh                                    # Tailscale
host/android/gradlew -p host/android :app:assembleDebug   # Android Host
scripts/build-macos.sh                                    # macOS Controller
```

Consultez le [guide de compilation (en anglais)](../en/build.md) pour les autres plateformes et les tests.

| Dossier | Contenu |
| --- | --- |
| `host/android/` | Application hôte, moteur, bureau virtuel et Tailscale intégré |
| `controller/web/` | Page de commande commune à tous les contrôleurs |
| `controller/core/` | Noyau Go partagé |
| `controller/*/` | Enveloppes de fenêtre propres à chaque plateforme |
| `design/` | Logos et styles partagés |

## Contribuer

Les signalements et les pull requests sont les bienvenus. Lisez le [guide de contribution](../../CONTRIBUTING.md) avant de commencer. Consultez le [journal des modifications (en anglais)](../en/CHANGELOG.md) pour suivre les versions.

## Licence

[Apache-2.0](../../LICENSE) · [Mentions relatives aux composants tiers](../../NOTICE)

Tailscale est une marque de Tailscale Inc. Ce projet n’est pas affilié à Tailscale Inc.
