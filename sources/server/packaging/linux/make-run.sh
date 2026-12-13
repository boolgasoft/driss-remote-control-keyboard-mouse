#!/bin/sh
# Builds the Linux installer of the server: install.sh, then a tar.gz of the program
# (jpackage's app-image, with uninstall.sh and start.sh at its root). Called by the Gradle task
# linuxInstaller; runs on Linux.
#
#   sh make-run.sh <app-image dir> <packaging/linux dir> <version> <arch> <output .run>

set -eu

image=$1
packaging=$2
version=$3
arch=$4
out=$5

stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT

cp -a "$image/." "$stage/"
cp "$packaging/uninstall.sh" "$stage/uninstall.sh"
chmod 644 "$stage/uninstall.sh"
cp "$packaging/start.sh" "$stage/start.sh"
chmod 755 "$stage/start.sh"

mkdir -p "$(dirname "$out")"
sed -e "s/@VERSION@/$version/" -e "s/@ARCH@/$arch/" "$packaging/install.sh" >"$out"
# root's files once installed: the archive records no owner of this machine
tar -czf - -C "$stage" --owner=0 --group=0 --numeric-owner . >>"$out"
echo "built $out"
