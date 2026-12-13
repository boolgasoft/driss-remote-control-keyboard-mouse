#!/bin/sh
# Signs DRISS.app, in a zip made by ditto, with our self-signed certificate: always the same
# one, so that macOS keeps the Accessibility permission across updates (it ties it to the
# app's designated requirement: identifier and certificate). Runs on Linux (WSL on Windows):
# unpacking the zip on Windows would lose the app's symbolic links and modes. Called by the
# Gradle task signMacApps, before the update signature (Ed25519).
#
#   DRISS_P12_PASSWORD=... sh sign-app.sh <rcodesign> <certificate .p12> <root hash> <zip>
#
# The zip is replaced by the signed one only if the app then carries the identifier
# boolgasoft.driss and a certificate whose hash is <root hash>. POSIX sh, and python3 for the
# zip (unzip and zip are not always there; python3 is).

set -eu

rcodesign=$1
p12=$2
root=$3
zip=$4
: "${DRISS_P12_PASSWORD:?the password of the certificate, in DRISS_P12_PASSWORD}"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# the password in a file only we can read: not on the command line, visible to others
umask 077
printf '%s' "$DRISS_P12_PASSWORD" >"$work/password"

python3 - unpack "$zip" "$work/app" <<'EOF'
import os, stat, sys, zipfile
_, zip_path, dest = sys.argv[1:]
with zipfile.ZipFile(zip_path) as z:
    for i in z.infolist():
        mode = i.external_attr >> 16
        path = os.path.join(dest, i.filename)
        if stat.S_ISLNK(mode):
            os.makedirs(os.path.dirname(path), exist_ok=True)
            os.symlink(z.read(i).decode(), path)
        elif i.is_dir():
            os.makedirs(path, exist_ok=True)
        else:
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, "wb") as f:
                f.write(z.read(i))
            os.chmod(path, stat.S_IMODE(mode) if mode else 0o644)
EOF

[ -d "$work/app/DRISS.app" ] || { echo "no DRISS.app in $zip" >&2; exit 1; }
"$rcodesign" sign --p12-file "$p12" --p12-password-file "$work/password" "$work/app/DRISS.app" \
    >"$work/sign.log" 2>&1 || { cat "$work/sign.log" >&2; exit 1; }

requirement=$("$rcodesign" print-signature-info "$work/app/DRISS.app" 2>/dev/null | grep -m 1 'designated') || true
case $requirement in
    *'identifier "boolgasoft.driss"'*"certificate root = H\"$root\""*) ;;
    *) echo "unexpected designated requirement: $requirement" >&2; exit 1 ;;
esac

python3 - pack "$work/app" "$work/signed.zip" <<'EOF'
import os, stat, sys, zipfile
_, src, zip_path = sys.argv[1:]
with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as z:
    for top, dirs, files in os.walk(src):
        dirs.sort()
        for name in sorted(dirs) + sorted(files):
            path = os.path.join(top, name)
            arc = os.path.relpath(path, src).replace(os.sep, "/")
            st = os.lstat(path)
            if stat.S_ISLNK(st.st_mode):
                info = zipfile.ZipInfo(arc)
                info.create_system = 3
                info.external_attr = (stat.S_IFLNK | 0o755) << 16
                z.writestr(info, os.readlink(path), zipfile.ZIP_STORED)
            elif stat.S_ISDIR(st.st_mode):
                info = zipfile.ZipInfo(arc + "/")
                info.create_system = 3
                info.external_attr = (stat.S_IFDIR | 0o755) << 16 | 0x10
                z.writestr(info, b"")
            else:
                z.write(path, arc)
EOF

mv "$work/signed.zip" "$zip"
echo "signed for macOS: $(basename "$zip")"
