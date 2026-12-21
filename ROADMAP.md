# Roadmap

What is planned, in order, with no dates: DRISS is maintained on spare time, and plans
change. An idea, or a wish for one of the items below: open an issue (see
[`CONTRIBUTING.md`](CONTRIBUTING.md)).

## Next

Since 2.4, the connection between the app and the server is encrypted, and each device is
paired with the computer by a code shown on its screen, in place of the password (see
[Security](docs/security.md)).

- **Linux: type at the login screen**, the server running as a system service, before anyone
  logs in: for computers with no keyboard and no Bluetooth. The session password then travels
  through the encrypted connection.
- **Windows: type at the login screen too**, and in administrator prompts (UAC) without running
  the server as administrator: a system service, as remote-control tools do. After Linux.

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
