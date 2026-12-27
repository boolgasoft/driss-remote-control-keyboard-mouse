# The server

The server runs on the computer you drive, in the notification area (the menu bar on macOS). A
**double click on its icon** opens its window; under GNOME, which has no notification area,
open DRISS again from the applications' menu, or use the app (**menu ⋮ > Bring server to front**).

**Closing the window stops the server** (it asks first). Opened by hand, just installed or just
updated, the server shows its window; started with the session, it does not. Opening DRISS again
while it runs shows its window.

**A new device** connecting for the first time: the server shows a code, by itself, above the
other windows; type it on the device (see [Security](security.md)). The server's windows all
have **D.R.I.S.S.** at the start of their title.

## Its window

- **The state**: *Listening* when the server waits for the app. *Port … unavailable*: another
  program uses the port, often a second DRISS server. *No network found*: the computer is not
  connected.
- **Address for the device**: the address to type in the app, with a **Copy** button. A computer
  connected to several networks (Wi-Fi and cable, a virtual machine…) shows several: take the
  one of the network the phone is on.
- **Port** (`64788` by default), and **Change** to set another one. The server must be restarted
  for a new port to apply, and the app given the same port.
- **Devices**: the phones and tablets paired with the computer, their last connection; **Remove**
  one, or **Pair a device** (pairing open for 5 minutes). See [Security](security.md).
- **Log**: what the server did, see below.
- **Update**: a new version, when there is one: **Install** it (Windows and Linux, installed
  with the installer; macOS, the app), or **View** its release page. **Check for updates**: once
  a day, on this repository's releases; untick it to be told nothing, or untick and tick it
  again to check right away. See
  [Installing on Windows](install-windows.md#2-updates),
  [Installing on Linux](install-linux.md#updates) and
  [Installing on macOS](install-macos.md#updates).

The settings (port) are kept from one start to the next.

## The log

The **Log** window shows what the server wrote: its version, its connections, the layout of the
computer when it changes, and its errors. Its **File** menu can reload it, save it to a file,
copy it, or clear it. When you report a problem, the log is what helps most.

The log is a file, `driss.log`, in a folder `driss-<user>` of the computer's temporary folder.

## Check the keyboard

**Log > File > Check the keyboard…** checks that the computer types what the phone sends, in its
current layout:

1. switch the computer to the layout to check (a plain layout: not an input method mode, such
   as Korean in hangul mode);
2. click **Start**, then **do not touch anything**, the phone included, until the end.

The check types each character of the layout and reads it back, then the special keys, the
modifiers and the mouse. It changes nothing. The result says how many passed; a few
combinations "taken by the system" are normal (F11 on a Mac, Meta + F12 under GNOME…): the
desktop keeps them for itself. The details go to the log.

## What the server follows

At each key, the server reads the computer's **active layout**, and types with it: switch the
layout on the computer, and the phone's characters still come out right. It also tells the phone,
which can offer the matching keyboard (see [Keyboard](keyboard.md)). Where the layout cannot be
read (a remote desktop, Wayland outside GNOME…), the server keeps the last one it knew.
