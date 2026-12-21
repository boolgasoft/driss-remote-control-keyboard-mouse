#!/bin/sh
# Uninstalls the DRISS server for Linux: sudo sh /opt/driss/uninstall.sh
#
# Put in /opt/driss by each version's installer, so it always knows what that version
# installed. Removes the program, the units of the updates, the menu entry and the start with
# the session of every user; then offers to remove what the installer added to the system and
# listed in /var/lib/driss/added (access to /dev/uinput, the firewall's rule): other programs, or
# other users, may need it, hence the question. POSIX sh only.

set -u

APP=/opt/driss
STATE_DIR=/var/lib/driss
STATE=$STATE_DIR/added
MENU=/usr/local/share/applications/driss.desktop
PORT=64788

say() { printf '%s\n' "$*"; }
die() { printf 'DRISS: %s\n' "$*" >&2; exit 1; }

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

added() { grep -qx "$1" "$STATE" 2>/dev/null; }

[ "$(id -u)" -eq 0 ] || die "uninstalling needs root: sudo sh $0"

# the servers, of every user
pkill -f "^$APP/(bin/DRISS|lib/runtime/bin/java)" 2>/dev/null

# the updates
if command -v systemctl >/dev/null 2>&1; then
    systemctl disable --now driss-update.path >/dev/null 2>&1
    rm -f /etc/systemd/system/driss-update.path /etc/systemd/system/driss-update.service
    systemctl daemon-reload 2>/dev/null
fi
rm -rf "$STATE_DIR/incoming" "$STATE_DIR/update" "$STATE_DIR/update.log"
# the computer's key and the paired phones
rm -rf "$STATE_DIR/pairing"

# the start with the session and the menu, for every user with a home folder
getent passwd | while IFS=: read -r _ _ _ _ _ home _; do
    [ -d "$home" ] || continue
    for file in "$home"/.config/lxsession/*/autostart; do
        [ -f "$file" ] || continue
        if grep -q "$APP/bin/DRISS" "$file"; then
            grep -v "$APP/bin/DRISS" "$file" >"$file.driss"
            cat "$file.driss" >"$file"
            rm -f "$file.driss"
        fi
    done
    rm -f "$home/.config/autostart/driss.desktop"
done
rm -f "$MENU"

say "DRISS is removed from $APP."

# what the installer added to the system, on request
members=$(sed -n 's/^member //p' "$STATE" 2>/dev/null | tr '\n' ' ' | sed 's/ $//')
if added modules-load || added udev-rule || added group; then
    # the installer set up the access itself: removing it concerns the whole computer
    if ask "Remove the access to /dev/uinput that the DRISS installer set up for this computer? Other programs may need it." n; then
        if added udev-rule; then rm -f /etc/udev/rules.d/99-uinput.rules; fi
        if added modules-load; then rm -f /etc/modules-load.d/uinput.conf; fi
        if added group; then
            groupdel uinput 2>/dev/null
        else
            for name in $members; do gpasswd -d "$name" uinput >/dev/null 2>&1; done
        fi
        if command -v udevadm >/dev/null 2>&1; then udevadm control --reload-rules 2>/dev/null; fi
        sed -i -e '/^modules-load$/d' -e '/^udev-rule$/d' -e '/^group$/d' -e '/^member /d' "$STATE"
        say "Access to /dev/uinput removed: restart the computer for it to apply."
    fi
elif [ -n "$members" ]; then
    # the access was there already: only the users the installer put in the group
    if ask "Remove $members from the group uinput (added by the DRISS installer)? Other programs they run may need it." n; then
        for name in $members; do gpasswd -d "$name" uinput >/dev/null 2>&1; done
        sed -i -e '/^member /d' "$STATE"
        say "Removed from the group uinput: $members (from their next session)."
    fi
fi
if added ufw || added firewalld; then
    if ask "Remove the firewall's rule for DRISS (port $PORT/tcp)?" y; then
        if added ufw && command -v ufw >/dev/null 2>&1; then
            ufw delete allow "$PORT/tcp" >/dev/null 2>&1
        fi
        if added firewalld && command -v firewall-cmd >/dev/null 2>&1; then
            firewall-cmd --permanent --remove-service=driss >/dev/null 2>&1
            rm -f /etc/firewalld/services/driss.xml
            firewall-cmd --reload >/dev/null 2>&1
        fi
        sed -i -e '/^ufw$/d' -e '/^firewalld$/d' "$STATE"
        say "Firewall's rule removed."
    fi
fi
if [ ! -s "$STATE" ]; then
    rm -f "$STATE"
    rmdir "$STATE_DIR" 2>/dev/null
fi

# last: this script is in $APP
rm -rf "$APP" "$APP.old" "$APP.new" "$APP.failed"
exit 0
