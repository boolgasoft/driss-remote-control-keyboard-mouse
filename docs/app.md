# The app

The DRISS app turns the phone into the keyboard and touchpad of the computer where the server
runs. It needs **Android 6.0 or later**, and the phone on the same network as the computer.
It does not need Google Play services: it works on Android without them (LineageOS, /e/OS,
GrapheneOS…).

## Install it

Download `driss-<version>.apk` from the
[Releases](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases) page, **from the same release as the
server**, and open it on the phone.

- Android asks to allow the app you downloaded it with (the browser, the file manager) to
  **install unknown apps**: allow it, for this installation at least.
- Google Play Protect may warn about an app it does not know: *More details > Install anyway*.

To update, install the new APK over the old one: the remote computers and the settings are
kept.

**A new version**: at each start, the app asks GitHub whether a new release is out, and says
so in a banner above the touchpad; **✕** hides it until the next version (Settings > About
still shows it). **Install** downloads the new APK and hands it to Android:

- the first time, Android asks to allow DRISS to **install unknown apps**: allow it, come
  back, and tap **Install** again;
- Android checks that the new APK is signed with the same key as the installed app, and asks
  whether to update it; Google Play Protect may offer to scan it first, which can take a while
  on a slow phone (**Install without scanning** skips it);
- the app then closes: open it again. On Android 12 and later, once DRISS has installed itself,
  the next updates may go through without Android's question.

**The servers come first** when the new app could no longer talk to one of your computers: the
banner then names them, and offers only **View** (the release's page). Without a keyboard or a
mouse on that computer, the phone could not even update its server: update the server first
(on Windows and Linux, its window offers **Install**), and the banner then offers the app. A
server updated since keeps its old version here until the app connects to it again. To install
the app all the same: **Settings > About > Update**, then **Update anyway**. Installed without the banner (another
way, an earlier download), the app may be too new for a computer: it says so on connecting.

## Add a computer

Start the server on the computer first: its window shows the address to type.

In the app: **menu ⋮ > Remote computers**, then **New**, and fill in:

| Field | What to type |
|---|---|
| Name | a name of your choice ("Living room") |
| Address | the address shown by the server's window |
| Port | `64788`, unless you changed it in the server |

**Save**, then tap the computer in the list to choose it, and go back to the main screen: the
app connects to it.

**The first time**, the computer shows a six-digit code, and the app asks for it: type it, then
**OK**. "Paired with …" says it worked; the next times, "Connected to …", with the server's
version and the encryption (TLS 1.3, or TLS 1.2 on Android 6 to 9). The first device paired
with a computer needs nothing more; for another one, open pairing first from a device already
paired (**menu ⋮ > Add a device**), then connect the new one. See [Security](security.md).

The computer's entry shows its **Pairing** (paired, with the start of the computer's key, or
not yet) and the **Encryption** of the last connection.

In the list, a **long press** on a computer offers **Use**, **Edit** and **Remove**.

**Android 17 and later** ask for access to the **local network**: without it, the app cannot
reach the computer. If you refused, a banner above the touchpad offers to **Allow** it.

## The main screen

From top to bottom:

- **the mouse buttons**: left, middle, right;
- **the touchpad**, with the **wheel area** on its right edge (see [Touchpad](touchpad.md));
- **the keyboard** (see [Keyboard](keyboard.md)).

The **menu ⋮** offers:

- **Remote computers**: the list of computers, to add one or switch to another;
- **Settings**;
- **Bring server to front**: opens the server's window on the computer (useful under GNOME,
  which has no notification area, or to take back control from a window that blocks DRISS);
- **My layouts**: the keyboard layout of the phone;
- **Add a device**: opens pairing on the computer for 5 minutes, for another phone or tablet
  (see [Security](security.md)).

The app connects when its main screen is shown, and disconnects as soon as you leave it.

## Settings

**Language**: the interface language (English, French, Arabic), or the phone's.

**Appearance**: the theme: **Graphite**, **Full Moon**, **Aurora** (glowing outlines from cyan
to violet on a night blue) or **Aurora Lite** (the same, without the glow).

**Keyboard**:

- **My layouts**: the layouts you use, in order of preference (see [Keyboard](keyboard.md));
- **Follow the remote computer**: when the computer changes its input language, switch to the
  first of your layouts it can handle, without asking;
- **Keyboard height**, **Long press delay** (before a key shows its variants), **Keyboard
  vibration** (in ms, 0 for none; lengthen it if your phone does not let it be felt).

**Pointer and wheel**: pointer speed, wheel width and notch travel, wheel acceleration,
double click delay, long press delay, click tolerance, touchpad vibration. Each setting says
its unit and its default value.

**Options**: **On the lock screen**: if DRISS is open when the screen locks, it comes back on
wake without unlocking. Handy on a phone kept next to the computer; but anyone holding the
phone can then drive the computer. **Check for updates**: asks GitHub at each start, see
[Install it](#install-it); untick it to be told nothing.

**About**: the version, a new version if there is one, and the open source libraries the app
is built on.

## Messages

| Message | Meaning |
|---|---|
| Cannot reach … | the computer does not answer: the server not started, another address or port, a firewall in the way (see [Troubleshooting](troubleshooting.md)) |
| Wrong code | type the code the computer shows again; after 3 tries, it shows a new one |
| This computer does not accept a new device for now | pairing is closed: open it from a device already paired (menu ⋮ > Add a device), or from the server's window (Devices), then connect again |
| Another device is pairing with this computer | wait a moment, then connect again |
| The computer's key has changed | see [Security](security.md#the-computers-key-has-changed) |
| The encrypted connection failed | the server is probably too old: update it, from the same release as the app |
| The server is too old | update the server, from the same release as the app |
| This app is too old | update the app, from the same release as the server |
| The remote computer cannot handle … | the computer's input language and the phone's layout do not match (see [Keyboard](keyboard.md)) |
