# Troubleshooting

Find your case by what you see. The server's **log** (button **Log** in its window) often says
what is wrong.

## The installer does not start (Windows)

- **"Windows protected your PC"**: the installer is not signed with a certificate. Click **More
  info**, then **Run anyway**.
- **Microsoft Defender removes it** as a threat, with a name ending in `!ml` (such as
  `Trojan:Win32/Bearfoos.A!ml`): `!ml` is a guess of its machine learning, not a known malware,
  and new unsigned installers set it off. Download it from this repository's Releases page
  only; you can send it to Microsoft as a false positive
  ([Submit a file](https://www.microsoft.com/wdsi/filesubmission)), or restore it from Windows
  Security > Virus & threat protection > Protection history.
- **It refuses to install**: the server needs Windows 10 or 11, 64-bit.

## The server does not start

- **Windows**: start it from the Start menu (**DRISS**).
- **`UnsupportedClassVersionError`** (Linux, macOS): the Java that runs it is older than 17.
  `java -version` says which one; install Java 17 or later, or give the full path of a newer
  `java`.
- **"JNA could not be loaded"** in the log (Linux, macOS): `lib/` is not next to `driss.jar`.
  Unpack the zip again and keep its folder as it is.

## No icon

- **GNOME** has no notification area: the server runs without an icon. To open its window,
  open DRISS again from the applications' menu, or use the app: **menu ⋮ > Bring server to front**.
- **Windows** may hide it behind the **^** arrow of the notification area.

## The app cannot connect

The app says **Cannot reach …**, or nothing happens.

1. **Is the server listening?** Its window says *Listening*. *Port … unavailable*: another
   program uses the port, often a second DRISS server; stop it. *No network found*: the computer
   is not connected. *Waiting for macOS's Accessibility permission* (DRISS.app): it listens once
   DRISS is turned on in *Privacy & Security > Accessibility*, see
   [Installing on macOS](install-macos.md).
2. **The address**: type the one shown in the server's window. If it shows several, take the one
   of the network the phone is on.
3. **The port**: the same in the server's window and in the app (`64788` by default).
4. **The same network**: the phone and the computer must be on the same network. A **guest
   Wi-Fi** often keeps its devices from seeing each other; so may a **VPN** on the phone.
5. **A firewall** on the computer:
   - **Windows**: the installer allows DRISS on **private** networks: set your network as
     private (see [Installing on Windows](install-windows.md)). Typical sign: the server says
     *Listening*, and the app never connects. Another firewall (an antivirus suite) needs its
     own permission for `C:\Program Files\DRISS\DRISS.exe`;
   - **Linux** with a firewall (ufw…): open the port, for example `sudo ufw allow 64788/tcp`
     (the installer opens this port only: do it again if you changed the port);
   - **macOS**: if the firewall is on, allow incoming connections for DRISS (System Settings >
     Network > Firewall > Options…); for **java**, with the zip.
6. **Android 17 and later**: the app needs access to the local network; a banner above the
   touchpad offers to **Allow** it.

Other messages:

| Message | What to do |
|---|---|
| This computer does not accept a new device for now | pairing is closed: from a device already paired, menu ⋮ > Add a device (or the server's window, Devices > Pair a device), then connect again |
| The computer's key has changed | see [Security](security.md#the-computers-key-has-changed) |
| The encrypted connection failed | the server is probably too old: update it, from the same release as the app |
| The server is too old | update the server, from the same release as the app |
| This app is too old | update the app, from the same release as the server |

## No paired device left

Every paired device lost, reset, or the app installed again: pairing stays closed. Forget the
paired devices with `--reset-pairings` (see [Security](security.md#the-paired-devices)); the
next device that connects pairs with the code the computer shows.

## Connected, but nothing is typed and the pointer does not move

- **Linux**: the server has no access to `/dev/uinput`; its log says so. See
  [Installing on Linux](install-linux.md).
- **macOS**: the **Accessibility** permission is missing; its log says so. See
  [Installing on macOS](install-macos.md).
- **Windows**: a window **running as administrator** is in front, possibly one that raised
  itself without asking. **Menu ⋮ > Bring server to front** takes back control; to reach such
  windows, run the installer again and choose *as administrator*. See
  [Installing on Windows](install-windows.md).
- **Windows**: the **lock screen** or a **UAC prompt** is shown. Windows does not let simulated
  input reach them, as administrator or not.

## Wrong characters

- **Check the layouts.** The computer types each character with its active layout: what is
  typed is right whatever the phone's layout, *if* the computer's layout can type it. Keys it
  cannot type are **dimmed** on the phone.
- **"The remote computer could not tell what its keyboard types"**: the server cannot read the
  computer's layout. It happens through a **remote desktop**, in a **virtual machine**, under
  **Wayland outside GNOME** (KDE…). There, the server keeps the last layout it knew: set the
  computer's layout before, or choose the phone's layout by hand (menu ⋮ > My layouts).
- **Korean**: the input method has two modes, hangul and Latin; check which one is on. Switch it
  from the phone with a long press on the space bar. On Linux, only **IBus** is followed, not
  fcitx5.
- To check a layout completely: **Log > File > Check the keyboard…** in the server (see
  [The server](server.md)).

## Some keys or combinations do nothing

The system or the desktop keeps them for itself; they never reach the application:

- **Windows**: Ctrl + Alt + Del, ⊞ + L;
- **macOS**: F11 (Show Desktop); Macs have no Insert key;
- **GNOME**: Meta + F12, and other shortcuts of the desktop;
- your own desktop shortcuts, wherever they are set.

## A remote desktop, a virtual machine

A server running on the host does not drive a **virtual machine's window**: the virtual machine
ignores simulated input. **Run the server inside the virtual machine.** The same goes for a
remote desktop window: run the server on the remote computer. A **VNC client** (TigerVNC…), on
the other hand, takes what DRISS types; the layout is then the remote computer's.

## An update failed (Windows)

The server's window says why. *Invalid signature*: the downloaded installer is not the one its
authors signed, and nothing was installed. Otherwise, the details are in the server's log
(lines starting with `update:`) and in `C:\Program Files\DRISS\update\update.log`. Installing
the new version by hand, from the Releases page, always works.

## Still stuck

Open an [issue](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/issues) with: the versions (the app: Settings >
About; the server: its window), the computer's system and desktop, the phone and its Android
version, what you did, what happened, and the server's log (Log > File > Copy all).
