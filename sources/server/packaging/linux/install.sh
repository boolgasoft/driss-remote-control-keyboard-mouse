#!/bin/sh
# The installer of the DRISS server for Linux: this script, followed by an archive of the
# program (jpackage's app-image, with its Java). Built by the Gradle task linuxInstaller
# (packaging/linux/make-run.sh). POSIX sh only: sh is dash on Debian.
#
#   sudo sh DRISS-server-<version>-linux-<arch>.run     install, or install again over it
#
# It installs into /opt/driss, which only root may change, and the server runs with the rights
# of the user (group uinput), never as root. It also gives the user access to /dev/uinput and
# opens the port in the firewall if one is active; what it adds to the system is listed in
# /var/lib/driss/added, for the uninstaller (/opt/driss/uninstall.sh) to offer to remove it.
#
# Updates need no password: the server drops the new .run in /var/lib/driss/incoming, and
# driss-update.path starts, as root, /opt/driss/bin/DRISS --update, which checks the signature
# and the version, then runs the .run with --system-update (see Updater.kt).

set -u

VERSION='@VERSION@'
ARCH='@ARCH@'
PORT=64788
APP=/opt/driss
STATE_DIR=/var/lib/driss
STATE=$STATE_DIR/added
LOG=$STATE_DIR/update.log
MENU=/usr/local/share/applications/driss.desktop
MARK='# Added by the DRISS installer: see /var/lib/driss/added.'

self=$0

say() { printf '%s\n' "$*"; }
die() { printf 'DRISS: %s\n' "$*" >&2; exit 1; }

# A yes/no question on the terminal; the default when nobody can answer.
ask() {
    # a terminal that can be opened (not only the file /dev/tty, there without one)
    if (: </dev/tty >/dev/tty) 2>/dev/null; then
        if [ "$2" = y ]; then printf '%s [Y/n] ' "$1" >/dev/tty; else printf '%s [y/N] ' "$1" >/dev/tty; fi
        read -r answer </dev/tty || answer=
        case $answer in
            [Yy]*) return 0 ;;
            [Nn]*) return 1 ;;
        esac
    fi
    [ "$2" = y ]
}

machine() {
    case $(uname -m) in
        x86_64 | amd64) echo x64 ;;
        aarch64 | arm64) echo arm64 ;;
        *) uname -m ;;
    esac
}

# ---- the program -------------------------------------------------------------------------

# The archive, unpacked into $APP.new.
unpack() {
    line=$(awk '/^__DRISS_PAYLOAD__$/ { print NR + 1; exit }' "$self")
    [ -n "$line" ] || die "this file is damaged: download it again"
    rm -rf "$APP.new"
    mkdir -p "$APP.new" || die "$APP.new could not be created"
    if ! tail -n "+$line" "$self" | tar -xzf - -C "$APP.new" --no-same-owner; then
        rm -rf "$APP.new"
        die "the archive could not be unpacked: download the file again"
    fi
    if [ ! -x "$APP.new/bin/DRISS" ]; then
        rm -rf "$APP.new"
        die "the archive is incomplete: download the file again"
    fi
    chown -R root:root "$APP.new"
    chmod -R go-w "$APP.new"
}

# $APP.new in place of $APP, checked by starting it (--version); the former one put back if
# the new one does not start. True when the new one is in place.
replace() {
    rm -rf "$APP.old"
    if [ -d "$APP" ]; then
        mv "$APP" "$APP.old" || return 1
    fi
    # without what jpackage's launcher leaves to its children (started from a server, or from
    # the updater): a launcher that finds _JPACKAGE_LAUNCHER does not start the program it is in
    if mv "$APP.new" "$APP" && env -u _JPACKAGE_LAUNCHER -u LD_LIBRARY_PATH "$APP/bin/DRISS" --version >/dev/null 2>&1; then
        rm -rf "$APP.old"
        return 0
    fi
    rm -rf "$APP.failed"
    [ -d "$APP" ] && mv "$APP" "$APP.failed"
    [ -d "$APP.old" ] && mv "$APP.old" "$APP"
    rm -rf "$APP.failed" "$APP.new"
    return 1
}

# ---- what concerns the whole system ------------------------------------------------------

note_added() {
    grep -qx "$1" "$STATE" 2>/dev/null || echo "$1" >>"$STATE"
}

# Runs a command as $user (installing from root for that user).
as_user() {
    if [ "$user" = root ]; then
        "$@"
    elif command -v runuser >/dev/null 2>&1; then
        runuser -u "$user" -- "$@"
    else
        sudo -u "$user" -H -- "$@"
    fi
}

# Access to /dev/uinput for $user: the module loaded at startup, a udev rule, the group uinput.
# Nothing when the user already has it (a rule of one's own, the group input of Raspberry Pi
# OS...), and no file already there is changed.
setup_uinput() {
    [ -e /dev/uinput ] || modprobe uinput 2>/dev/null
    if as_user test -w /dev/uinput 2>/dev/null; then
        say "Access to /dev/uinput: $user has it already."
        return
    fi
    modprobe uinput 2>/dev/null
    if [ ! -e /etc/modules-load.d/uinput.conf ]; then
        printf '%s\nuinput\n' "$MARK" >/etc/modules-load.d/uinput.conf
        note_added modules-load
    fi
    if ! getent group uinput >/dev/null; then
        groupadd uinput || die "the group uinput could not be created"
        note_added group
    fi
    if [ ! -e /etc/udev/rules.d/99-uinput.rules ]; then
        printf '%s\nKERNEL=="uinput", SUBSYSTEM=="misc", GROUP="uinput", MODE="0660", OPTIONS+="static_node=uinput"\n' \
            "$MARK" >/etc/udev/rules.d/99-uinput.rules
        note_added udev-rule
    fi
    if command -v udevadm >/dev/null 2>&1; then
        udevadm control --reload-rules 2>/dev/null
        udevadm trigger --subsystem-match=misc --sysname-match=uinput 2>/dev/null
    fi
    if ! id -nG "$user" | tr ' ' '\n' | grep -qx uinput; then
        usermod -aG uinput "$user" || die "$user could not be added to the group uinput"
        note_added "member $user"
        relogin=1
    fi
    say "Access to /dev/uinput: given to the group uinput, $user in it."
}

# The port, if a firewall is active: ufw (Debian, Ubuntu), or firewalld (Fedora: not tried).
setup_firewall() {
    if command -v ufw >/dev/null 2>&1 && ufw status 2>/dev/null | grep -q '^Status: active'; then
        if ufw allow "$PORT/tcp" comment DRISS >/dev/null; then
            note_added ufw
            say "Firewall (ufw): port $PORT/tcp open for DRISS."
        fi
    elif command -v firewall-cmd >/dev/null 2>&1 && firewall-cmd --state >/dev/null 2>&1; then
        mkdir -p /etc/firewalld/services
        cat >/etc/firewalld/services/driss.xml <<EOF
<?xml version="1.0" encoding="utf-8"?>
<!-- Added by the DRISS installer: see /var/lib/driss/added. -->
<service>
  <short>DRISS</short>
  <description>DRISS server: a phone as the keyboard and mouse of this computer.</description>
  <port protocol="tcp" port="$PORT"/>
</service>
EOF
        firewall-cmd --reload >/dev/null 2>&1
        if firewall-cmd --permanent --add-service=driss >/dev/null && firewall-cmd --reload >/dev/null; then
            note_added firewalld
            say "Firewall (firewalld): port $PORT/tcp open for DRISS."
        fi
    fi
}

# The updates in one tap: the folder the servers drop a new version into, and the systemd units
# that install it as root.
# The computer's key and the paired phones, common to every account: the server of each one
# reads the key and replaces the list (written aside, then renamed: the folder must be writable,
# and not sticky). Removed at uninstall, like everything DRISS added.
setup_pairing() {
    mkdir -p "$STATE_DIR/pairing"
    chmod 777 "$STATE_DIR/pairing"
}

setup_updates() {
    mkdir -p "$STATE_DIR/incoming" "$STATE_DIR/update"
    chmod 755 "$STATE_DIR"
    chmod 1733 "$STATE_DIR/incoming"
    chmod 700 "$STATE_DIR/update"
    touch "$LOG"
    chmod 644 "$LOG"
    if ! command -v systemctl >/dev/null 2>&1 || [ ! -d /run/systemd/system ]; then
        say "No systemd: the updates will not install themselves (download them from the Releases)."
        return
    fi
    cat >/etc/systemd/system/driss-update.path <<EOF
$MARK
[Unit]
Description=DRISS: a new version dropped by a server

[Path]
PathExists=$STATE_DIR/incoming/request

[Install]
WantedBy=multi-user.target
EOF
    cat >/etc/systemd/system/driss-update.service <<EOF
$MARK
[Unit]
Description=DRISS: installs a new version, if signed and newer

[Service]
Type=oneshot
ExecStart=$APP/bin/DRISS --update
EOF
    systemctl daemon-reload
    systemctl enable --now driss-update.path >/dev/null 2>&1 || say "driss-update.path could not be started: the updates will not install themselves."
}

# The entry of the applications' menu, for every user.
write_menu_entry() {
    mkdir -p "$(dirname "$MENU")"
    cat >"$MENU" <<EOF
[Desktop Entry]
Type=Application
Name=DRISS
Comment=DRISS server: your phone as the keyboard and mouse of this computer
Exec=$APP/start.sh
Icon=$APP/lib/DRISS.png
Terminal=false
Categories=Utility;
EOF
    chmod 644 "$MENU"
}

# ---- the start with the session, for $user -----------------------------------------------

# Removes the user's start of DRISS: ours, and that of a server installed by hand from the zip
# (java -jar .../driss.jar, often a line of lxsession's autostart), which this installation
# replaces.
remove_autostart() {
    for file in "$home"/.config/lxsession/*/autostart; do
        [ -f "$file" ] || continue
        if grep -q -e "$APP/bin/DRISS" -e 'driss\.jar' "$file"; then
            grep -v -e "$APP/bin/DRISS" -e 'driss\.jar' "$file" >"$file.driss"
            cat "$file.driss" >"$file"
            rm -f "$file.driss"
        fi
    done
    rm -f "$home/.config/autostart/driss.desktop"
    for file in "$home"/.config/autostart/*.desktop; do
        [ -f "$file" ] || continue
        if grep -q '^Exec=.*driss\.jar' "$file"; then rm -f "$file"; fi
    done
}

# Starts DRISS with the session of $user: a .desktop file of ~/.config/autostart, which every
# desktop follows (GNOME, XFCE, KDE..., and LXDE through lxsession), so that DRISS starts
# whichever desktop the user picks at login.
write_autostart() {
    as_user mkdir -p "$home/.config/autostart"
    as_user tee "$home/.config/autostart/driss.desktop" >/dev/null <<EOF
[Desktop Entry]
Type=Application
Name=DRISS
Comment=DRISS server
Exec=$APP/start.sh --hidden
Icon=$APP/lib/DRISS.png
Terminal=false
X-GNOME-Autostart-enabled=true
EOF
    say "Started with the session of $user."
}

# ---- the servers that run --------------------------------------------------------------

# The servers started from $APP, of every user, and the one $user started from the zip
# (java -jar .../driss.jar), which would keep the port: stopped before the program changes.
stop_servers() {
    pkill -f "^$APP/(bin/DRISS|lib/runtime/bin/java)" 2>/dev/null
    pkill -u "$user" -f 'driss\.jar' 2>/dev/null
    i=0
    while pgrep -f "^$APP/(bin/DRISS|lib/runtime/bin/java)" >/dev/null 2>&1 && [ $i -lt 20 ]; do
        sleep 0.5
        i=$((i + 1))
    done
}

# The variables of the graphical session of $user, one per line (DISPLAY=:0...), read from one
# of its processes: the installer may run from a terminal of the session as well as from ssh.
# From a process that knows its desktop, if there is one: without XDG_CURRENT_DESKTOP, the
# server does not see that it runs under GNOME, and reads the wrong keyboard layout.
session_environment() {
    found=
    for pid in $(pgrep -u "$user"); do
        vars=$(tr '\0' '\n' <"/proc/$pid/environ" 2>/dev/null \
            | grep -E '^(DISPLAY|XAUTHORITY|WAYLAND_DISPLAY|XDG_RUNTIME_DIR|XDG_CURRENT_DESKTOP|XDG_SESSION_TYPE|DBUS_SESSION_BUS_ADDRESS|LANG)=')
        printf '%s\n' "$vars" | grep -qE '^(DISPLAY|WAYLAND_DISPLAY)=' || continue
        if printf '%s\n' "$vars" | grep -q '^XDG_CURRENT_DESKTOP='; then
            printf '%s\n' "$vars"
            return 0
        fi
        [ -n "$found" ] || found=$vars
    done
    [ -n "$found" ] || return 1
    printf '%s\n' "$found"
}

# Starts the server in the graphical session of $user, if there is one; false otherwise.
# setsid -f: the server in a session of its own, and runuser done at once; otherwise runuser
# stays, tied to the installer's terminal (ssh), and takes the server with it when it closes.
start_server() {
    vars=$(session_environment) || return 1
    # shellcheck disable=SC2046 # one word per variable, none with a space
    as_user env -i HOME="$home" USER="$user" LOGNAME="$user" PATH=/usr/local/bin:/usr/bin:/bin \
        $(printf '%s\n' "$vars" | tr '\n' ' ') setsid -f "$APP/bin/DRISS" </dev/null >/dev/null 2>&1
}

# ---- the update, by driss-update.service (root) --------------------------------------------

system_update() {
    stamp() { printf '%s %s\n' "$(date '+%Y-%m-%dT%H:%M:%S')" "$*" >>"$LOG"; }
    ( unpack ) 2>>"$LOG" || { stamp "failed: the archive could not be unpacked"; exit 1; }
    if replace; then
        write_menu_entry
        stamp "installed DRISS $VERSION"
    else
        stamp "failed: DRISS $VERSION did not start, the former version is kept"
        exit 1
    fi
}

# ---- main ---------------------------------------------------------------------------------

[ "$(machine)" = "$ARCH" ] || die "this installer is for $ARCH, and this computer is $(uname -m): download the right one."
[ "$(id -u)" -eq 0 ] || die "the installation needs root: sudo sh $self"

case ${1:-} in
    '') ;;
    --system-update) system_update; exit 0 ;;
    *) die "unknown option $1. Install: sudo sh $self" ;;
esac

user=${SUDO_USER:-root}
home=$(getent passwd "$user" | cut -d: -f6)
[ -n "$home" ] && [ -d "$home" ] || die "no home folder for $user"

say "DRISS $VERSION, server for Linux ($ARCH), into $APP"
relogin=0
autostart=0
mkdir -p "$STATE_DIR"

unpack
stop_servers
replace || die "DRISS $VERSION does not start on this computer: nothing changed."
write_menu_entry
setup_updates
setup_pairing
setup_uinput
setup_firewall

remove_autostart
if ask "Start DRISS each time $user logs in?" y; then
    write_autostart
    autostart=1
fi

say ""
say "DRISS $VERSION is installed. To uninstall it: sudo sh $APP/uninstall.sh"
# runuser reads the user's groups again: a server started here has uinput at once, even in a
# session opened before the user was added to it (whose own programs do not, until the next
# one, and not even then while another session of the user stays open: start.sh makes up for it)
if start_server; then
    say "DRISS is started in the session of $user."
elif [ "$autostart" = 1 ]; then
    say "DRISS will start when $user logs in."
else
    say "Start DRISS from the applications' menu."
fi
if [ "$relogin" = 1 ]; then
    say "DRISS has the access to /dev/uinput; other programs of $user, after the computer restarts."
fi
say "You may delete $self: it is not needed anymore."
exit 0
# shellcheck disable=SC2317 # the mark of the payload, after exit: never run
__DRISS_PAYLOAD__
