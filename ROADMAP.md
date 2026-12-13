# Roadmap

What is planned, in order, with no dates: DRISS is maintained on spare time, and plans
change. An idea, or a wish for one of the items below: open an issue (see
[`CONTRIBUTING.md`](CONTRIBUTING.md)).

## Next

The server becomes a real program on macOS and Linux too, as it is on Windows since 2.2: no
Java to install, and updates in one tap.

- **macOS: `DRISS.app`**, with updates in one tap, if the Accessibility permission survives
  them.
- **Linux: an installer run with `sudo`**, x64 and arm64 (Raspberry Pi), that also gives access
  to `/dev/uinput`; the server runs with your rights, never as root, and updates itself in one
  tap without a password.

## Then

- **An encrypted connection** between the app and the server: today it travels in clear, the
  password included (see [Security](docs/security.md)). With it, **device pairing** in place
  of the password: the first time a phone connects, the computer shows a code, typed on the
  phone; each device is then recognized by its own key.
- **Linux: type at the login screen**, the server running as a system service, before anyone
  logs in: for computers with no keyboard and no Bluetooth. After the encrypted connection,
  since the session password would travel through it.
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
