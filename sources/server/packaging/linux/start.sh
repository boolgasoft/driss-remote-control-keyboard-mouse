#!/bin/sh
# Starts DRISS from the applications' menu and with the session: /opt/driss/start.sh [--hidden]
# (--hidden: without its window, with the session)
#
# A user just added to the group uinput gets it only in the programs started after a new
# login; but systemd's manager of the user (systemd --user) lives as long as one of the user's
# sessions does (ssh, another login), and the desktop it starts inherits its former groups.
# So when this process lacks the group uinput that /etc/group gives the user, DRISS is started
# through sg, which takes the group from /etc/group without a password, for a member. POSIX sh.

APP=/opt/driss

has_group() { id -nG | tr ' ' '\n' | grep -qx uinput; }
member() { getent group uinput | cut -d: -f4 | tr ',' '\n' | grep -qx "$(id -un)"; }

if [ -e /dev/uinput ] && [ ! -w /dev/uinput ] && ! has_group && member \
    && command -v sg >/dev/null 2>&1; then
    exec sg uinput -c "exec $APP/bin/DRISS $*"
fi
exec "$APP/bin/DRISS" "$@"
