<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

<div align="center">

<img src="../../design/logo-mark.svg" alt="DD-Remote" width="84" />

# DD-Remote

Use os apps do seu celular Android em um computador, tablet ou outro celular, de onde estiver.<br />
Sem precisar de root · A vaga de VPN fica livre · Sem configurar um servidor

[Baixar](https://github.com/ybblab/DD-Remote/releases) · [Site oficial](https://dd-remote.ybblab.com)

[![License](https://img.shields.io/badge/license-Apache--2.0-2563EB?style=flat-square)](../../LICENSE)
![Host](https://img.shields.io/badge/host-Android_13%2B-22A06B?style=flat-square)
![Controller](https://img.shields.io/badge/controller-macOS_%C2%B7_Windows_%C2%B7_Linux_%C2%B7_Android_%C2%B7_iOS-16181D?style=flat-square)

[简体中文](../../README.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [हिन्दी](README.hi.md) · [Bahasa Indonesia](README.id.md) · **Português (Brasil)** · [Русский](README.ru.md)

<br />

<img src="../../assets/images/host-home.zh.png" width="250" alt="Host para Android" />&nbsp;&nbsp;&nbsp;&nbsp;<img src="../../assets/images/controller-home.zh.png" width="250" alt="Área de trabalho virtual no Controlador" />

</div>

## Recursos

- **Acesso remoto com o celular bloqueado.** Os apps rodam em uma tela virtual isolada. A tela física permanece apagada e o áudio de mídia não sai pelos alto-falantes do celular.
- **Sem precisar de root.** Escolha entre depuração sem fio, depuração de rede, Shizuku ou root.
- **Somente os apps que você permitir.** Apps que não forem selecionados não têm a tela transmitida nem recebem comandos remotos.
- **Conexão direta quando disponível.** Conecte-se diretamente na mesma rede Wi-Fi ou ponto a ponto pela internet com WebRTC. Se a conexão direta falhar, o app usa um retransmissor criptografado.
- **Sem configurar um servidor.** O Tailscale vem integrado e dispensa uma instalação separada. A vaga de VPN fica livre e você não precisa de uma conta do DD-Remote.
- **Uma interface em cinco plataformas.** O Controlador usa a mesma interface no macOS, Windows, Linux, Android e iOS.

## Como funciona

<p align="center"><img src="../../assets/images/how-it-works.zh.svg" width="880" alt="Caminhos dos comandos e do vídeo entre o Controlador e o Host para Android" /></p>

<p align="center"><img src="../../assets/images/network-paths.zh.svg" width="880" alt="Três caminhos de conexão pela mesma rede Wi-Fi, ponto a ponto e por retransmissão criptografada" /></p>

O Host executa o motor como usuário shell do Android. O motor cria uma tela virtual, codifica o vídeo por hardware e injeta comandos. O Tailscale ajuda os dispositivos a se encontrarem, e o vídeo é criptografado entre eles. Veja o [guia de arquitetura (em inglês)](../en/remote.md).

## Segurança

- Para parear os dispositivos, confira o código de segurança, digite o código de pareamento de uso único e autentique-se com a senha de acesso.
- Cinco tentativas consecutivas com senha incorreta removem automaticamente o Controlador.
- Durante o acesso remoto, uma notificação persistente no celular permite desconectar com um toque. Dispensar a notificação encerra o acesso remoto.
- Os registros de conexão e de permissões sensíveis ficam criptografados no celular e não podem ser alterados nem excluídos.

Comunique vulnerabilidades em particular, conforme as instruções de [SECURITY.md](../../SECURITY.md).

## Primeiros passos

1. Baixe os instaladores em [Releases](https://github.com/ybblab/DD-Remote/releases). Instale o `Host` no celular (Android 13 ou posterior) e o `Controller` no dispositivo que usará para controlá-lo.
2. Siga o [guia do site oficial](https://dd-remote.ybblab.com/download/) para conceder permissões e parear os dispositivos. No iOS, [é necessário assinar o app por conta própria (guia em inglês)](../en/ios-install.md).

## Compilar a partir do código-fonte

```sh
scripts/build-tsnet.sh                                    # Tailscale
host/android/gradlew -p host/android :app:assembleDebug   # Android Host
scripts/build-macos.sh                                    # macOS Controller
```

Consulte o [guia de compilação (em inglês)](../en/build.md) para outras plataformas e testes.

| Diretório | Conteúdo |
| --- | --- |
| `host/android/` | App Host, motor, área de trabalho virtual e Tailscale integrado |
| `controller/web/` | Página de controle compartilhada por todos os Controladores |
| `controller/core/` | Núcleo compartilhado em Go |
| `controller/*/` | Estruturas de janela específicas de cada plataforma |
| `design/` | Logotipos e estilos compartilhados |

## Como contribuir

Issues e pull requests são bem-vindos. Leia o [guia de contribuição](../../CONTRIBUTING.md) antes de começar. Veja o [registro de alterações (em inglês)](../en/CHANGELOG.md) para acompanhar as versões.

## Licença

[Apache-2.0](../../LICENSE) · [Avisos de terceiros](../../NOTICE)

Tailscale é uma marca comercial da Tailscale Inc. Este projeto não é afiliado à Tailscale Inc.
