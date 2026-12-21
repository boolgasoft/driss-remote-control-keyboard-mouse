# Security

The DRISS server types and moves the mouse on its computer, for the devices paired with it
(phones, tablets). The connection is encrypted, and a device must be paired once, with a code
the computer shows, before it can drive it.

## Pairing

Each device has its **own key**, made by the app at its first connection, in Android's Keystore:
it never leaves the device, not even in a backup. Each computer has its own key too, made by
the server at its first start.

The first time a device connects, the computer shows a **six-digit code**; type it in the app.
Both sides then keep the other's key: the device knows the computer, the computer knows the
device. The code never travels on the network: a device placed between them, or one that
watches the network, cannot learn it, nor pass itself off as one of them.

- A code is valid for **2 minutes**, and allows **3 tries**; then the computer shows another.
  After **9 wrong codes**, pairing closes.
- Pairing is open **while no device is paired**. After that, it opens for **5 minutes** on
  request, and closes again as soon as one device has paired:
  - from a device already paired: **menu ⋮ > Add a device**;
  - or from the computer: the server's window, **Devices > Pair a device**.

  Then connect the new device again: refused a moment before, it does not try again by itself.
- While pairing is closed, an unknown device is refused: *This computer does not accept a new
  device for now*.
- A device already paired whose entry for the computer was made anew in the app (removed, then
  added) asks for a code again, even with pairing closed: it learns the computer's key again.

The name the computer shows for a device is the one given to it in Android's settings (*About
phone > Device name*), or its model.

## The encrypted connection

The app and the server talk through **TLS 1.3**; on Android 6 to 9, which have no TLS 1.3,
through **TLS 1.2**, restricted to its strong settings (ECDHE key exchange, AES-GCM or
ChaCha20). The app shows which one in the computer's entry, and when it connects. Each side
checks that the other presents the key kept at pairing; the dates of the certificates are not
checked, only the keys count.

Nothing ever travels in clear: an app from before encryption is only told to update, and
an app whose server is too old says so, and never connects without encryption.

The server is still meant for a **local network**: your home network, not across the internet.
On Windows, the installer allows it on **private networks** only.

## "The computer's key has changed"

The app shows it when the computer no longer presents the key kept at pairing.

- **DRISS was installed again on that computer** (uninstalling removes its key), or its key
  was removed: tap **Pair again**, and type the code the computer shows.
- **Otherwise**, another device may be pretending to be the computer: tap **Cancel**, and do
  not go on.

## The paired devices

The server's window, **Devices**, lists them: their name, their last connection and the start
of their key. **Remove** forgets one; if it is connected, it is cut off at once. The window
also shows the start of the computer's own key, to compare with the one the app shows in the
computer's entry.

**No paired device left** (lost, reset): forget them all, and the next device that connects
pairs with a code. In a terminal of the computer, or through ssh:

- **Windows**, in a *Command Prompt* (`cmd`):
  `"C:\Program Files\DRISS\DRISS.exe" --reset-pairings`
- **Linux**: `/opt/driss/bin/DRISS --reset-pairings`
- **macOS**: `/Applications/DRISS.app/Contents/MacOS/DRISS --reset-pairings`

The computer's key stays: a device that knew it pairs again without the warning above. If
pairing had closed after wrong codes, restart the server.

## Where the keys are

The computer's key (`server-key.p12`) and the list of paired devices (`phones.txt`) are in:

| System | Folder |
|---|---|
| Windows | `C:\ProgramData\DRISS` |
| Linux | `/var/lib/driss/pairing` (with the installer), else `~/.local/share/driss` |
| macOS | `~/Library/Application Support/DRISS` |

On Windows and Linux, the folder is **common to every account** of the computer: a device paired
in one session drives the others too, and the installer opens it to every local account. Any
local account can therefore read the computer's key and change the list (pair a device, remove
one). On macOS, each account has its own. Uninstalling removes the folder.

## The phone is the keyboard

- Whoever holds the unlocked phone, with DRISS open, drives the computer.
- **Settings > Options > On the lock screen**: when on, DRISS comes back on wake **without
  unlocking the phone**. Handy for a phone kept next to the computer; but then anyone holding the
  phone can drive the computer. It is off by default.

## On Linux

The server needs to write to `/dev/uinput`, which lets it type in any session. Give that right
to a group of its own, as the installer does (see [Installing on Linux](install-linux.md)), rather than the
`input` group, which also lets its members read every keyboard.

The right goes to you, not to DRISS: **any program you run** can then type in any window, a
terminal where you ran `sudo` included. It cannot read what you type. To take it back, see
*Undoing it* in the same page.

## Updates

The app, at each start, and the server, once a day, ask GitHub whether a new release is out:
one request to this repository's releases, which carries nothing about you. GitHub sees the
phone's or the computer's internet address, as for any visit. Untick **Check for updates** in
the app's settings (Options) or in the server's window to stop it.

On Windows, **Install** downloads the new installer and installs it as administrator, without a
confirmation: through the task *DRISS update*, which only installs an installer **signed by
DRISS's authors**, and only a newer version. A tampered download, or a program trying to slip in
another installer, is refused.

On Linux, the same through the service *driss-update*, which runs as root: the server drops the
new installer in `/var/lib/driss/incoming`, where any user may drop a file but not read nor remove
the others'; the service installs only an installer signed by DRISS's authors, newer than the
installed version, and ignores anything else dropped there. The server itself never runs as
root.

## Reporting a vulnerability

Not in a public issue: see [`SECURITY.md`](../SECURITY.md).
