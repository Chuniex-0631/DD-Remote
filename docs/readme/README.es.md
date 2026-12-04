<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

<div align="center">

<img src="../../design/logo-mark.svg" alt="DD-Remote" width="84" />

# DD-Remote

Usa las aplicaciones de tu teléfono Android desde un ordenador, una tableta u otro teléfono, estés donde estés.<br />
Sin necesidad de root · Deja libre la ranura de VPN · Sin configurar un servidor

[Descargar](https://github.com/ybblab/DD-Remote/releases) · [Sitio web](https://dd-remote.ybblab.com)

[![License](https://img.shields.io/badge/license-Apache--2.0-2563EB?style=flat-square)](../../LICENSE)
![Host](https://img.shields.io/badge/host-Android_13%2B-22A06B?style=flat-square)
![Controller](https://img.shields.io/badge/controller-macOS_%C2%B7_Windows_%C2%B7_Linux_%C2%B7_Android_%C2%B7_iOS-16181D?style=flat-square)

[简体中文](../../README.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · **Español** · [Deutsch](README.de.md) · [Français](README.fr.md) · [हिन्दी](README.hi.md) · [Bahasa Indonesia](README.id.md) · [Português (Brasil)](README.pt-BR.md) · [Русский](README.ru.md)

<br />

<img src="../../assets/images/host-home.zh.png" width="250" alt="Host de Android" />&nbsp;&nbsp;&nbsp;&nbsp;<img src="../../assets/images/controller-home.zh.png" width="250" alt="Escritorio virtual en el controlador" />

</div>

## Funciones

- **Acceso remoto con el teléfono bloqueado.** Las aplicaciones se ejecutan en una pantalla virtual aislada. La pantalla física permanece apagada y el audio multimedia no sale por los altavoces del teléfono.
- **Sin necesidad de root.** Puedes usar la depuración inalámbrica, la depuración de red, Shizuku o root.
- **Solo las aplicaciones que autorices.** Las aplicaciones que dejes sin seleccionar no se transmiten ni aceptan entradas remotas.
- **Conexión directa cuando es posible.** Conéctate directamente en la misma red Wi-Fi o de punto a punto por Internet con WebRTC. Si falla la conexión directa, se utiliza un relé cifrado.
- **Sin configurar un servidor.** Tailscale viene integrado, así que no tienes que instalarlo por separado. La ranura de VPN queda libre y no necesitas una cuenta de DD-Remote.
- **Una interfaz en cinco plataformas.** El controlador ofrece la misma interfaz en macOS, Windows, Linux, Android e iOS.

## Cómo funciona

<p align="center"><img src="../../assets/images/how-it-works.zh.svg" width="880" alt="Rutas de la entrada y del vídeo entre el controlador y el host de Android" /></p>

<p align="center"><img src="../../assets/images/network-paths.zh.svg" width="880" alt="Tres rutas de red disponibles, con conexión Wi-Fi local, conexión de punto a punto y relé cifrado" /></p>

El host ejecuta el motor con el usuario shell de Android. El motor crea una pantalla virtual, codifica el vídeo por hardware e inyecta las entradas. Tailscale ayuda a los dispositivos a encontrarse y el vídeo se cifra entre ambos. Consulta la [guía de arquitectura (en inglés)](../en/remote.md).

## Seguridad

- Para vincular un dispositivo, comprueba el código de seguridad, introduce el código de vinculación de un solo uso y autentícate con la contraseña de acceso.
- Tras cinco intentos fallidos consecutivos, se elimina automáticamente el controlador.
- Durante el acceso remoto, una notificación persistente en el teléfono permite desconectarse con un toque. Si cierras la notificación, se detiene el acceso remoto.
- Los registros de conexiones y permisos sensibles se guardan cifrados en el teléfono y no se pueden modificar ni borrar.

Informa de las vulnerabilidades en privado según las indicaciones de [SECURITY.md](../../SECURITY.md).

## Primeros pasos

1. Descarga los instaladores desde [Releases](https://github.com/ybblab/DD-Remote/releases). Instala `Host` en el teléfono (Android 13 o posterior) y `Controller` en el dispositivo desde el que lo controlarás.
2. Sigue la [guía del sitio web](https://dd-remote.ybblab.com/download/) para conceder permisos y vincular los dispositivos. En iOS, se requiere la [instalación con firma propia (en inglés)](../en/ios-install.md).

## Compilación desde el código fuente

```sh
scripts/build-tsnet.sh                                    # Tailscale
host/android/gradlew -p host/android :app:assembleDebug   # Android Host
scripts/build-macos.sh                                    # macOS Controller
```

Consulta la [guía de compilación (en inglés)](../en/build.md) para otras plataformas y las pruebas.

| Directorio | Contenido |
| --- | --- |
| `host/android/` | Aplicación host, motor, escritorio virtual y Tailscale integrado |
| `controller/web/` | Página de control compartida por todos los controladores |
| `controller/core/` | Núcleo compartido en Go |
| `controller/*/` | Ventanas específicas de cada plataforma |
| `design/` | Logotipos y estilos compartidos |

## Cómo contribuir

Puedes abrir incidencias y enviar pull requests. Lee la [guía de contribución](../../CONTRIBUTING.md) antes de empezar. Consulta el [registro de cambios (en inglés)](../en/CHANGELOG.md) para ver el historial de versiones.

## Licencia

[Apache-2.0](../../LICENSE) · [Avisos de terceros](../../NOTICE)

Tailscale es una marca de Tailscale Inc. Este proyecto no está afiliado a Tailscale Inc.
