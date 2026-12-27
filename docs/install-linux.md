# Installing the server on Linux

The DRISS server runs on the computer you want to drive. On Linux, it types and moves the mouse
through the kernel (`/dev/uinput`): it works under X11 and Wayland alike, on any desktop.

## With the installer

For a 64-bit system: a PC (`x64`), or an `arm64` computer such as a Raspberry Pi 3, 4 or 5 with
the 64-bit Raspberry Pi OS. `uname -m` tells which: `x86_64` is `x64`, `aarch64` is `arm64`.
Another answer (`armv7l`: the 32-bit Raspberry Pi OS): see [Without the installer](#without-the-installer)
below.

Download `DRISS-server-<version>-linux-<arch>.run` from the
[Releases](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases) page (the app on the phone must come
from the same release), then, in a terminal, in the folder where it is:

```bash
sudo sh DRISS-server-<version>-linux-<arch>.run
```

It asks one question: start DRISS each time you log in. Then it starts DRISS in your session,
whether you run it from a terminal of the session or through `ssh`, and shows its window, with the
address to type in the app. When it has just given you access to
`/dev/uinput`, DRISS has it at once, started by the installer, from the menu or with the
session; your other programs, after the computer restarts (logging out is not enough while
another session of yours stays open, an `ssh` one for instance).

No Java to install: DRISS brings its own.

### What it does

- **The program in `/opt/driss`**, which only root may change. The server itself runs **with
  your rights, never as root**: it needs no more, since `/dev/uinput` reaches every window of
  your session, those run with `sudo` included.
- **An entry in the applications' menu**, for every user.
- **Access to `/dev/uinput`** for you, when you do not have it yet (by default only root has
  it): the `uinput` module loaded at startup, a rule giving the device to a group `uinput`, and
  you in that group. Nothing is changed when you already have access, nor a rule already there.
  Before you install: [what this right means](#what-the-access-to-devuinput-means).
- **The firewall**, only if one is active: the port 64788/tcp opened with `ufw` (Debian,
  Ubuntu), or with `firewalld` (Fedora; not tried yet). Only that port: if you change it in the
  server's window, open the new one yourself, `sudo ufw allow <port>/tcp`.
- **The start with your session**, if you answered yes: `~/.config/autostart/driss.desktop`,
  which every desktop follows (GNOME, LXDE, XFCE…), so DRISS starts whichever you pick at login.
  It starts then without its window (`--hidden`); opened from the applications' menu, it shows it.
  The start of a server installed earlier from the zip is replaced.
- **The updates in one tap** (below): a folder `/var/lib/driss` and a systemd service,
  `driss-update`.
- **A folder `/var/lib/driss/pairing`**: the computer's key and the paired devices, common to
  every account (see [Security](security.md#where-the-keys-are)).

What it adds to the system (the access to `/dev/uinput`, the firewall's rule) is listed in
`/var/lib/driss/added`: the uninstaller offers to remove exactly that.

### Updates

The server checks GitHub for a newer release, at startup then once a day (untick **Check for
updates** in its window to be told nothing). When there is one, its window offers **Install**:
no password asked. The server downloads the new installer and hands it to the service
`driss-update`, which runs as root and installs it **only if it is signed with the DRISS key
and newer** than the installed version; if the new version does not start, the former one is
kept. The server then starts again by itself. What happened is in
`/var/lib/driss/update.log`, and in the server's log.

Installing a newer `.run` by hand does the same, and keeps your choices.

### Uninstalling

```bash
sudo sh /opt/driss/uninstall.sh
```

It removes the program, its menu entry, its updates, the computer's key and the paired devices,
and the start with the session (of every user). Then it asks whether to remove the access to `/dev/uinput` and the firewall's rule that
the installer added: other programs, or DRISS for another user of the computer, may need them.

### What the access to `/dev/uinput` means

Members of the `uinput` group can create a virtual keyboard and mouse. That is what DRISS needs,
but the right is yours, not DRISS's: **any program you run** gets it too, and could type in any
window, a terminal where you ran `sudo` included. It does **not** let a program read what you
type, nor become root. ydotool, Steam Input or input-remapper ask for the same access. The DRISS
server opens that to the network, to the devices paired with it only (see
[Security](security.md)).

**GNOME has no notification area**: the server then runs without an icon. To open its
window, open DRISS again from the applications' menu, or use the app, once connected
(menu ⋮ > Bring server to front).

## Without the installer

On another processor (the 32-bit Raspberry Pi OS, `armv7l`), or to run DRISS without installing
it: the zip `driss-server-<version>.zip`, which runs on any Linux with Java. No updates in one
tap: the server's window shows a new release, and a link to its page.

### 1. Java

The server needs **Java 17 or later**. Check:

```bash
java -version
```

If the command is missing, or says a version below 17, install Java from your distribution. On
Debian, Ubuntu and Raspberry Pi OS:

```bash
sudo apt install default-jre
```

### 2. The server

Download `driss-server-<version>.zip` from the
[Releases](https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases) page (the app on the phone must come
from the same release), then unpack it where you like, for example in your home folder:

```bash
unzip driss-server-<version>.zip
mv driss-server-<version> ~/driss
```

Keep the folder as it is: `driss.jar` needs `lib/` next to it.

### 3. Access to `/dev/uinput`

By default, only root can open `/dev/uinput`. Without access, the server starts but **types
nothing and does not move the mouse**; its log (button **Log** in its window) says so.

**Before you do it: what you are granting.** Members of the `uinput` group can create a virtual
keyboard and mouse. That is what DRISS needs, but the right is yours, not DRISS's: **any
program you run** gets it too, and could type in any window, a terminal where you ran `sudo`
included. It does **not** let a program read what you type, nor become root. ydotool, Steam
Input or input-remapper ask for the same access.

Give it once, with a group of its own:

```bash
echo uinput | sudo tee /etc/modules-load.d/uinput.conf
echo 'KERNEL=="uinput", SUBSYSTEM=="misc", GROUP="uinput", MODE="0660", OPTIONS+="static_node=uinput"' | sudo tee /etc/udev/rules.d/99-uinput.rules
sudo groupadd -f uinput && sudo usermod -aG uinput "$USER"
```

Then **restart the computer** (`sudo reboot`) for the group to apply: logging out and in again
is not enough while another session of yours stays open (`ssh`, for instance).
Check:

```bash
ls -l /dev/uinput     # crw-rw---- 1 root uinput ...
id                    # the list includes uinput
```

What these lines do:

1. load the `uinput` module at every startup;
2. give `/dev/uinput` to the `uinput` group, each time it is created
   (`static_node=uinput` covers the one created at startup, before the module is loaded);
3. create that group and put you in it.

Things to know:

- **Copy the rule exactly.** A single typo (`=` instead of `==`, `OPTION` instead of
  `OPTIONS`) makes udev ignore the whole line, without any message.
- **Keep your own rule in `/etc/udev/rules.d/`**, even if access already seems to work: a rule
  that comes with a package can disappear with an update.
- **Do not use the `input` group** for this: it also lets its members *read* every keyboard and
  mouse, that is, record what is typed.

Anyone who can write to `/dev/uinput` can type anything in any session, and the DRISS server
opens that to the network, to the devices paired with it only (see [Security](security.md)).

#### Undoing it

```bash
sudo gpasswd -d "$USER" uinput
sudo rm /etc/udev/rules.d/99-uinput.rules /etc/modules-load.d/uinput.conf
sudo groupdel uinput
```

Then restart the computer: `sudo reboot`.

### 4. Start the server

```bash
java -jar ~/driss/driss.jar
```

Its window shows the address to type in the app. Closing that window stops the server; its icon,
in the notification area of the panel, opens it again (a double click).

**GNOME has no notification area**: the server then runs without an icon. To open its
window, run the same command again, or use the app, once connected (menu ⋮ > Bring server to
front).

### 5. Start it with the session

On a computer without a keyboard, the server should start on its own.

**Copy each block below whole, and paste it into a terminal**: the commands write the file
themselves (`--hidden`: started without its window). Do not open the file in an editor to type or paste the lines into it: the terminal
replaces `$HOME` and `$(command -v java)` by full paths as it writes the file; the session that
reads the file later does not, and then finds nothing to start.

**LXDE** (Raspberry Pi OS, LXDE on Debian): a line in the session's `autostart` file. Its
folder is `LXDE-pi` on Raspberry Pi OS, `LXDE` elsewhere: set `d` accordingly.

```bash
d=LXDE-pi        # Raspberry Pi OS; LXDE on Debian: d=LXDE
mkdir -p ~/.config/lxsession/$d
[ -f ~/.config/lxsession/$d/autostart ] || cp /etc/xdg/lxsession/$d/autostart ~/.config/lxsession/$d/
echo "@$(command -v java) -jar $HOME/driss/driss.jar --hidden" >> ~/.config/lxsession/$d/autostart
```

Check: `tail -1 ~/.config/lxsession/$d/autostart` shows full paths, without `$`, such as

```
@/usr/lib/jvm/java-17-openjdk-amd64/bin/java -jar /home/you/driss/driss.jar --hidden
```

The copy matters: a new, empty `autostart` file would replace the system one, and the panel and
the desktop would no longer start.

**GNOME, and most other desktops**:

```bash
mkdir -p ~/.config/autostart
cat > ~/.config/autostart/driss.desktop <<EOF
[Desktop Entry]
Type=Application
Name=DRISS server
Exec=$(command -v java) -jar $HOME/driss/driss.jar --hidden
X-GNOME-Autostart-enabled=true
EOF
```

Check: `grep Exec ~/.config/autostart/driss.desktop` shows full paths, without `$`, such as

```
Exec=/usr/lib/jvm/java-17-openjdk-amd64/bin/java -jar /home/you/driss/driss.jar --hidden
```

These commands write the **full path** of the `java` your terminal finds (`$(command -v java)`):
the session that starts the server does not read `~/.bashrc`, and may not find `java` on its own.
Run them in the terminal where `java -version` gives 17 or later; if it gives an older one,
replace `$(command -v java)` by the full path of a newer one.

Run these commands only once: a second line, or a second server, finds its port taken and says
so in its window ("Port 64788 unavailable").

## What DRISS follows on Linux

- **The active layout** is read under X11 (any desktop) and under GNOME (X11 and Wayland): when
  you switch it on the computer, the phone offers the matching keyboard. Under Wayland outside
  GNOME (KDE…), it is not read: the phone keeps the layout chosen on it.
- **The Korean input method** (hangul or Latin) is followed through **IBus** only; fcitx5 is not.

Something does not work: see [Troubleshooting](troubleshooting.md).
