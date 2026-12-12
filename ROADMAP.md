# Roadmap

What is planned, in order, with no dates: DRISS is maintained on spare time, and plans
change. An idea, or a wish for one of the items below: open an issue (see
[`CONTRIBUTING.md`](CONTRIBUTING.md)).

## Next release: 2.2

- **Windows: the server becomes a real program**, with its own installer: no Java to install,
  the firewall allows DRISS and nothing else, started at session opening if you want it, with
  the rights you choose. macOS and Linux keep the zip for now: their packages come next.
- **Updates in one tap**, on the phone and on Windows. Both check GitHub for a newer release
  (this can be turned off). The app never offers a version that could no longer talk to one of
  your computers: it asks to update their server first, since the phone may be their only
  keyboard and mouse.
- **Vibration length in the settings**, for the keyboard and the touchpad: some phones do not
  let a short vibration be felt.

## Then

- **macOS: `DRISS.app`**, with updates in one tap, if the Accessibility permission survives
  them.
- **Linux: a package in `/opt/driss`**, x64 and arm64 (Raspberry Pi), with updates in one tap.
- **An encrypted connection** between the app and the server: today it travels in clear, the
  password included (see [Security](docs/security.md)). Decided; how is still to be designed.

## Later, maybe

- **Bluetooth as a fallback**: the phone switches for a while to a real Bluetooth keyboard and
  mouse, for what the server cannot reach (the login screen, administrator windows, UAC,
  Ctrl + Alt + Del), then back to Wi-Fi. The server gives the phone the computer's layout
  beforehand.
- **Pairing by QR code**, and finding the computer on the local network: no address to type.
- **Custom keyboards** to drive an application by its shortcuts (a media center, an editor),
  shared as files.
- **Multimedia keys**, and the phone's volume buttons.
- **Wake-on-LAN**: wake the computer from the phone.
- **An iPhone app**: the app's logic is already shared, in Kotlin Multiplatform.

## Not planned

- **Google Play**: DRISS is published on GitHub, with its updates in the app.
- **Typing before the system starts** (BIOS, UEFI, disk encryption PIN): no server runs, and
  Bluetooth is not there yet either.

The keyboard itself is [Funcboard](https://github.com/boolgasoft/funcboard-android-keyboard-library),
a library with its own repository.
