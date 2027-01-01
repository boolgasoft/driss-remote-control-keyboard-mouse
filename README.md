# DRISS

*Droid Remote Input Simulator System*

[![Build](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/actions/workflows/build.yml/badge.svg)](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/actions/workflows/build.yml)

Your Android phone as the keyboard and mouse of your computer, over Wi-Fi. A real desktop
keyboard (Ctrl, Alt, the F keys, the arrows, Esc) and a touchpad, in the scripts of the world.

**Cross-platform**: the server runs on any PC or Mac (Windows, Linux, macOS), a Raspberry Pi
included. Made for computers without a keyboard (a Kodi media center, an HTPC, a Raspberry Pi
under the TV) and for those who type in two scripts on the same computer.

## Download

DRISS 2.5, free. You need **two things**: the app on the phone, and the server on the computer.

| For | Download | Then |
|---|---|---|
| **Android** phone or tablet (6.0 or later) | [**The app** (.apk)](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases/download/2.5/driss-2.5.apk) | [Install the app](docs/app.md) |
| **Windows** 10 or 11, 64-bit | [**Server for Windows** (.exe)](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases/download/2.5/DRISS-server-2.5-setup-win64.exe) | [Install on Windows](docs/install-windows.md) |
| **Mac** | [**Server for Mac, Apple chip** (.zip)](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases/download/2.5/DRISS-server-2.5-macos-arm64.zip)<br>[**Server for Mac, Intel** (.zip)](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases/download/2.5/DRISS-server-2.5-macos-x64.zip) | [Install on macOS](docs/install-macos.md) |
| **Linux** PC, 64-bit | [**Server for Linux PC** (.run)](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases/download/2.5/DRISS-server-2.5-linux-x64.run) | [Install on Linux](docs/install-linux.md) |
| **Raspberry Pi** 3, 4 or 5, 64-bit system | [**Server for Raspberry Pi** (.run)](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases/download/2.5/DRISS-server-2.5-linux-arm64.run) | [Install on Linux](docs/install-linux.md) |

Another system (32-bit Raspberry Pi), or another version: [all the files](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases).

<p align="center">
  <img src="docs/images/app-korean.png" width="180" alt="The app in the Graphite theme, with the Korean keyboard">
  &nbsp;
  <img src="docs/images/app-arabic.png" width="180" alt="The app in the Full Moon theme, with the Arabic keyboard">
  &nbsp;
  <img src="docs/images/app-function-keys.png" width="180" alt="The app in the Aurora Lite theme, with the function keys">
</p>

**Free and open source** (Apache 2.0): no ads, no subscription, every key included.

In daily use since 2024. Maintained on spare time: issues and pull requests are read, but answers may take a while.

## How it works

DRISS has two parts: the **app** on the phone, and a small **server** on the computer (with its
own Java on Windows, macOS and Linux; Java 17 or later on a 32-bit Raspberry Pi). Together,
they do what a Bluetooth keyboard cannot:

- **Characters, not key positions.** A Bluetooth keyboard sends key positions, which the
  computer reads with its own layout: a Korean phone would type nonsense on a French PC. The
  DRISS server types the *characters* you type on the phone, whatever the computer's layout.
- **The phone follows the computer.** The server reads the computer's input language and tells
  the phone, which offers the matching keyboard.
- **Over Wi-Fi, encrypted.** One phone for all your computers, from anywhere in the room; each is
  paired once, with a code it shows.

## Features

- **A desktop keyboard**: modifiers, F keys, arrows, Esc, combinations such as Ctrl + Alt + T.
- **103 keyboard layouts in 73 languages** (see below).
- **It follows the computer**: when the computer switches its input language, the phone switches
  its keyboard too; from the phone, you can switch the computer's input method (Korean: hangul or
  Latin).
- **A touchpad**: move, click, drag, scroll, with one or two fingers; the mouse buttons can be
  locked down; Ctrl + click and Ctrl + wheel.
- **Cross-platform**: a Java server for Windows, Linux and macOS (PC, Mac, Raspberry Pi), an
  Android app on the phone.
- **Linux, X11 and Wayland**: the server types through the kernel (`uinput`), with no X11
  workaround.

## Languages and scripts

**103 keyboard layouts in 73 languages**: the Latin, Cyrillic, Greek, Armenian and Georgian
scripts; the **right-to-left** scripts (Arabic, Persian, Urdu, Kurdish, Hebrew); the **scripts of
India** (Devanagari, Bengali, Gujarati, Tamil, Telugu, Kannada, Malayalam); Thai, Lao, Khmer,
and Korean (hangul).

- DRISS sends **Unicode characters**, not keys: the computer types each one with its own
  layout. A French phone drives a Russian PC.
- It follows the computer's **input language**, and the **Korean input method** (hangul or
  Latin).
- **Accents and diacritics** in a long press on each key.
- The app and the server speak **English, French and Arabic**, the Arabic interface right to
  left.

<details>
<summary>The 73 languages</summary>

Afrikaans, Albanian, Arabic, Armenian, Azerbaijani, Basque, Belarusian, Bengali, Bulgarian,
Catalan, Central Kurdish (Sorani), Church Slavonic, Croatian, Czech, Danish, Dutch, English,
Esperanto, Estonian, Finnish, French, Galician, Georgian, German, Greek, Gujarati, Hawaiian,
Hebrew, Hindi, Hungarian, Icelandic, Indonesian, Italian, Kannada, Kazakh, Khmer, Korean,
Kyrgyz, Lao, Latvian, Lithuanian, Macedonian, Malay, Malayalam, Marathi, Mongolian, Nepali,
Norwegian Bokmål, Persian, Polish, Portuguese, Romanian, Russian, Sakha (Yakut), Serbian,
Slovak, Slovenian, Spanish, Swahili, Swedish, Tagalog, Tajik, Talysh, Tamil, Telugu, Thai,
Turkish, Ukrainian, Urdu, Uzbek, Vietnamese, Welsh, Zulu.

Some have several layouts: French (AZERTY, BÉPO, Ergo-L, Canadian and Swiss QWERTY/QWERTZ),
English (US, UK, India, and Shavian), Bengali, Hindi, Nepali, Serbian, Turkish…
</details>

## Getting started

[Download](#download) the server and the app, **of the same version**, then:

1. install the server on the computer: [Windows](docs/install-windows.md) ·
   [Linux](docs/install-linux.md) · [macOS](docs/install-macos.md);
2. install the app on the phone and add the computer: [The app](docs/app.md);
3. pair it: the first time, type in the app the code the computer shows ([Security](docs/security.md)).

The whole documentation: [`docs/`](docs/README.md).

## Security

The connection is encrypted (TLS), and only the devices paired with the computer, with a code
shown on its screen, can drive it. See [Security](docs/security.md).

## Tested on

| System | Versions |
|---|---|
| Windows | 10, 11 (64-bit) |
| Linux | Debian 12 (GNOME, X11 and Wayland; LXDE); Raspberry Pi OS (LXDE, X11) |
| macOS | 14 |
| Android | 9, 10, 11 (LineageOS 18.1, tablet), 6 and 17 (emulator); the app runs on 6.0 and later |

## Limitations

- On Linux, the computer's layout is followed under X11 and GNOME only; the Korean input method
  through IBus only.
- Windows keeps its secure desktop (UAC, lock screen), Ctrl + Alt + Del and ⊞ + L for itself,
  and windows running as administrator unless the server does too.
- Some desktops keep a few combinations for themselves.
- Through a remote desktop or a virtual machine window, run the server on the other machine.
- DRISS types through its server, which starts with the session: it cannot type in the BIOS, nor
  on the login screen.

Details and workarounds: [Troubleshooting](docs/troubleshooting.md). What is planned:
[Roadmap](ROADMAP.md).

## Building

One Gradle build for everything; see [`BUILD.md`](BUILD.md).

## Funcboard

The keyboard of the app is a library of its own, which knows nothing of DRISS: a desktop keyboard
to put in your own Android application. See
[github.com/boolgasoft/funcboard-android-keyboard-library](https://github.com/boolgasoft/funcboard-android-keyboard-library).

## License

[Apache License 2.0](LICENSE). See [`NOTICE`](NOTICE) for the work DRISS builds on.
