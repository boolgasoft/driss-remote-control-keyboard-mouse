# Security

The DRISS server types and moves the mouse on its computer, for anyone who connects to it with
its password.

## Change the password

The server's password is **`azerty`** until you change it: anyone on your network who knows
DRISS could drive your computer.

- On the computer: the server's window, **Password**.
- On the phone: **menu ⋮ > Remote computers**, long press on the computer > **Edit**, the same
  password.

## The connection is not encrypted

What goes between the app and the server, **the password included**, travels in clear on the
network. Someone who can watch your network can read what you type, passwords typed through
DRISS included, and take the server's password.

**Use DRISS on a network you trust**: your home network. Not on a public Wi-Fi, not across the
internet. On Windows, the installer allows the server on **private networks** only.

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
