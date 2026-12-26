# Installing the server on Windows

The DRISS server runs on the computer you want to drive. On Windows, it types and moves the mouse
as a physical keyboard and mouse would.

It needs **Windows 10 or 11, 64-bit** (on a PC with an ARM processor, Windows 11 runs it through
its x64 emulation). It brings its own Java: there is nothing to install first.

## 1. Install

Download `DRISS-server-<version>-setup-win64.exe` from the
[Releases](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases) page (the
app on the phone must come from the same release), and run it.

**"Windows protected your PC"**: the installer is not signed with a certificate (it costs a
yearly fee that this free project does not pay yet), and Windows does not know it. Click **More
info**, then **Run anyway**.

Windows asks for an administrator's confirmation, then the installer asks one question:

- **Start DRISS when I log in**, ticked by default;
  - **with my usual rights**: the usual choice;
  - **as administrator**: to reach the windows that run as administrator too, see below.

Change your mind later by running the installer again.

The installer puts DRISS in `C:\Program Files\DRISS`, adds it to the Start menu, and allows it
through **Windows Defender Firewall** on private networks. Your home network must be set as
private (Settings > Network & internet > your connection > Private network). It then starts the
server and shows its window, with the address to type in the app.

The server's icon is in the notification area (it may be hidden behind the ^ arrow): a double
click opens its window. Closing that window stops the server; the Start menu starts it again, and
shows its window. Started when you log in, DRISS stays in the notification area, without its
window.

### Two DRISS.exe in the Task Manager

This is normal: there is **one server, in two processes**. The first `DRISS.exe` only starts the
second one and waits for it to end (hardly any memory, a couple of threads); the second one is the
server. Both are the same file, `C:\Program Files\DRISS\DRISS.exe`: **one firewall rule covers
them**, the installer's or, with another firewall, the one you make for that file.

### What the installer sets up

For those who want to know, or to check:

- the folder `C:\Program Files\DRISS`: `DRISS.exe` and its Java. Only an administrator can
  change what is there, which matters as soon as the server runs as administrator;
- the scheduled task **DRISS** (Task Scheduler, Windows key, type `Task Scheduler`): it starts
  the server with the rights chosen, at logon if asked. With *as administrator*, Windows starts
  it without asking for a confirmation, which it would ask otherwise at each start. DRISS opened
  from the Start menu goes through this task too, to run as administrator; if you disable or
  delete the task, DRISS opens with your usual rights;
- the scheduled task **DRISS update**: it installs an update without asking for a confirmation,
  see section 2;
- the firewall rule **DRISS**: `DRISS.exe` may receive connections (TCP, private and domain
  networks). On any port: the port can be changed in the server's window.

- the folder `C:\ProgramData\DRISS`: the computer's key and the paired devices, common to every
  account of the computer (see [Security](security.md#where-the-keys-are)).

The settings of the server (port) are kept in your user account.

## 2. Updates

The server checks once a day whether a new version is out (on this repository's releases). When
there is one, it says so in the notification area, and its window shows **Install**:

1. it downloads the installer and checks its **signature**: only an installer signed by DRISS's
   authors is installed;
2. the task *DRISS update* installs it, without asking anything;
3. the server stops for a few seconds, then comes back by itself, with the same rights.

To be told nothing, untick **Check for updates** in the server's window. Installing a newer
installer by hand does the same, and keeps your choices.

What the update did is written in the server's log, its lines starting with `update:`; also in
`C:\Program Files\DRISS\update\update.log`.

## 3. Uninstall

Settings > Apps > Installed apps > **DRISS** > Uninstall. It stops the server, and removes the
folders, the two tasks and the firewall rule: the computer's key and the paired devices go
too. The settings stay in your user account.

## Windows running as administrator

Windows does not let a program type into a window that runs with higher rights than its own.
Running with your usual rights, the DRISS server therefore **cannot reach windows running as
administrator**: the keyboard and the mouse stop there, without a message.

**Some of these windows raise themselves, without asking.** No UAC prompt appears, nothing says
the window runs as administrator: Windows elevates it on its own. For example, right click >
Properties on a network connection, in the network connections of the Control Panel. As long as
such a window is in front, **DRISS seems frozen**: the pointer no longer moves, the keys do
nothing. Close it with the physical mouse if there is one.

Without a physical keyboard or mouse, take back control from the app: **menu ⋮ > Bring server
to front**. The server's window comes in front of the raised one, and DRISS works again. This
does not close the raised window, but it lets you go on. A window that raises itself is the
sign that the server should run as administrator.

The way out: **run the installer again** and choose **as administrator**. The server then
starts as administrator at each logon, without a confirmation, and the installer restarts it
that way at once.

Even then, some things stay out of reach, by Windows' own design:

- the **secure desktop**: the UAC prompt ("Do you want to allow this app…") and the lock screen;
- **Ctrl + Alt + Del** and **⊞ + L**: Windows keeps them for itself; DRISS cannot send them.

## What DRISS follows on Windows

**The input language**: when you switch it on the computer, the phone offers the matching
keyboard. **The Korean input method** (hangul or Latin) is followed too, and can be switched
from the phone.

Something does not work: see [Troubleshooting](troubleshooting.md).
