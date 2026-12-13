#!/bin/sh
# Zips DRISS.app for macOS, after one change to jpackage's Info.plist: LSUIElement, an app of
# the menu bar, without a Dock icon (macOS reads it at launch, before Java starts: the
# property apple.awt.UIElement, set in main, comes too late for an app). The Info.plist is part
# of the signature: the app is signed ad hoc again, else macOS on arm64 would refuse to start it.
# Called by the Gradle task macApp; runs on macOS.
#
#   sh make-zip.sh <DRISS.app> <output .zip>

set -eu

app=$1
out=$2

# Delete first: the image may come from an earlier run (Gradle keeps it when up to date)
/usr/libexec/PlistBuddy -c 'Delete :LSUIElement' "$app/Contents/Info.plist" 2>/dev/null || true
/usr/libexec/PlistBuddy -c 'Add :LSUIElement bool true' "$app/Contents/Info.plist"
codesign --force --sign - "$app"
rm -f "$out"
# ditto keeps the symbolic links and modes of the app
ditto -c -k --keepParent "$app" "$out"
