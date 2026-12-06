# The app

The DRISS app turns the phone into the keyboard and touchpad of the computer where the server
runs. It needs **Android 7.0 or later**, and the phone on the same network as the computer.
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
(on Windows, its window offers **Install**), and the banner then offers the app. Installed without the banner (another
way, an earlier download), the app may be too new for a computer: it says so on connecting.

To be told when a new release is out, add `https://github.com/boolgasoft/driss-remote-control-keyboard-mouse` to
[Obtainium](https://github.com/ImranR98/Obtainium), a free app that follows the releases of
a GitHub repository and installs their APK. Update the server too: the app and the server
come from the same release.

## Add a computer

Start the server on the computer first: its window shows the address to type.

In the app: **menu ⋮ > Remote computers**, then **New**, and fill in:

| Field | What to type |
|---|---|
| Name | a name of your choice ("Living room") |
| Address | the address shown by the server's window |
| Port | `64788`, unless you changed it in the server |
| Password | the server's password (`azerty` until you change it; see [Security](security.md)) |

**Save**, then tap the computer in the list to choose it, and go back to the main screen: the
app connects to it. "Connection established" says it worked.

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
- **My layouts**: the keyboard layout of the phone.

The app connects when its main screen is shown, and disconnects as soon as you leave it.

## Settings

**Language**: the interface language (English, French, Arabic), or the phone's.

**Appearance**: the theme, **Graphite** or **Full Moon**.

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
| Connection refused | the server is not reachable: not started, another address or port, a firewall in the way (see [Troubleshooting](troubleshooting.md)) |
| Wrong password | the password does not match the server's |
| The server is too old | update the server, from the same release as the app |
| This app is too old | update the app, from the same release as the server |
| The remote computer cannot handle … | the computer's input language and the phone's layout do not match (see [Keyboard](keyboard.md)) |
