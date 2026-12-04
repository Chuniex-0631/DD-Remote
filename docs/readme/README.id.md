<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

<div align="center">

<img src="../../design/logo-mark.svg" alt="DD-Remote" width="84" />

# DD-Remote

Gunakan aplikasi di ponsel Android Anda dari komputer, tablet, atau ponsel lain, kapan saja dan di mana saja.<br />
Tanpa root · Slot VPN tetap tersedia · Tanpa menyiapkan server

[Unduh](https://github.com/ybblab/DD-Remote/releases) · [Situs resmi](https://dd-remote.ybblab.com)

[![License](https://img.shields.io/badge/license-Apache--2.0-2563EB?style=flat-square)](../../LICENSE)
![Host](https://img.shields.io/badge/host-Android_13%2B-22A06B?style=flat-square)
![Controller](https://img.shields.io/badge/controller-macOS_%C2%B7_Windows_%C2%B7_Linux_%C2%B7_Android_%C2%B7_iOS-16181D?style=flat-square)

[简体中文](../../README.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [हिन्दी](README.hi.md) · **Bahasa Indonesia** · [Português (Brasil)](README.pt-BR.md) · [Русский](README.ru.md)

<br />

<img src="../../assets/images/host-home.zh.png" width="250" alt="Host Android" />&nbsp;&nbsp;&nbsp;&nbsp;<img src="../../assets/images/controller-home.zh.png" width="250" alt="Desktop virtual di Pengontrol" />

</div>

## Fitur

- **Akses jarak jauh saat ponsel terkunci.** Aplikasi berjalan di layar virtual yang terpisah. Layar fisik tetap mati dan audio media tidak keluar dari pengeras suara ponsel.
- **Tanpa root.** Pilih salah satu dari proses debug nirkabel, debug jaringan, Shizuku, atau root.
- **Hanya aplikasi yang Anda izinkan.** Aplikasi yang tidak dipilih tidak ditayangkan dan tidak menerima input jarak jauh.
- **Koneksi langsung jika tersedia.** Hubungkan secara langsung di jaringan Wi-Fi yang sama atau antarperangkat melalui internet dengan WebRTC. Jika koneksi langsung gagal, aplikasi menggunakan relai terenkripsi.
- **Tanpa menyiapkan server.** Tailscale sudah terintegrasi. Anda tidak perlu memasangnya secara terpisah, slot VPN tetap tersedia, dan akun DD-Remote tidak diperlukan.
- **Satu antarmuka untuk lima platform.** Pengontrol menggunakan antarmuka yang sama di macOS, Windows, Linux, Android, dan iOS.

## Cara kerja

<p align="center"><img src="../../assets/images/how-it-works.zh.svg" width="880" alt="Jalur input dan video antara Pengontrol dan Host Android" /></p>

<p align="center"><img src="../../assets/images/network-paths.zh.svg" width="880" alt="Tiga jalur koneksi melalui Wi-Fi yang sama, koneksi peer-to-peer, dan relai terenkripsi" /></p>

Host menjalankan mesin sebagai pengguna shell Android. Mesin membuat layar virtual, mengodekan video dengan perangkat keras, dan menyuntikkan input. Tailscale membantu perangkat saling menemukan dan aliran video dienkripsi antarperangkat. Lihat [panduan arsitektur (bahasa Inggris)](../en/remote.md).

## Keamanan

- Untuk memasangkan perangkat, cocokkan kode verifikasi keamanan, masukkan kode pemasangan sekali pakai, dan autentikasi dengan kata sandi akses.
- Lima kali salah memasukkan kata sandi secara berturut-turut akan menghapus Pengontrol secara otomatis.
- Selama akses jarak jauh berlangsung, notifikasi tetap tampil di ponsel. Ketuk sekali untuk memutuskan sambungan. Akses jarak jauh berhenti ketika notifikasi ditutup.
- Log koneksi dan izin sensitif disimpan secara terenkripsi di ponsel dan tidak dapat diubah atau dihapus.

Laporkan kerentanan secara privat sesuai petunjuk di [SECURITY.md](../../SECURITY.md).

## Memulai

1. Unduh dari [Releases](https://github.com/ybblab/DD-Remote/releases). Pasang `Host` di ponsel (Android 13 atau lebih baru) dan `Controller` di perangkat yang akan Anda gunakan untuk mengontrolnya.
2. Ikuti [panduan di situs resmi](https://dd-remote.ybblab.com/download/) untuk memberikan izin dan memasangkan perangkat. Di iOS, [Anda perlu menandatangani sendiri aplikasi (panduan berbahasa Inggris)](../en/ios-install.md).

## Membangun dari kode sumber

```sh
scripts/build-tsnet.sh                                    # Tailscale
host/android/gradlew -p host/android :app:assembleDebug   # Android Host
scripts/build-macos.sh                                    # macOS Controller
```

Lihat [panduan build (bahasa Inggris)](../en/build.md) untuk platform lain dan pengujian.

| Direktori | Isi |
| --- | --- |
| `host/android/` | Aplikasi Host, mesin, desktop virtual, dan Tailscale terintegrasi |
| `controller/web/` | Halaman kontrol bersama untuk semua Pengontrol |
| `controller/core/` | Inti Go bersama |
| `controller/*/` | Kerangka jendela khusus tiap platform |
| `design/` | Logo dan gaya bersama |

## Berkontribusi

Kami menerima laporan masalah dan pull request. Baca [panduan kontribusi](../../CONTRIBUTING.md) sebelum memulai. Lihat [catatan perubahan (bahasa Inggris)](../en/CHANGELOG.md) untuk riwayat versi.

## Lisensi

[Apache-2.0](../../LICENSE) · [Pemberitahuan pihak ketiga](../../NOTICE)

Tailscale adalah merek dagang Tailscale Inc. Proyek ini tidak berafiliasi dengan Tailscale Inc.
