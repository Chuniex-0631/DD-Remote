#!/bin/sh
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0
#
# Installs DD-Remote for this user: the app into ~/.local/share/DDRemote/app, with a menu entry and icon.
# Run it from the unpacked folder. Run it with --remove to take the app away again (your sign-in stays in
# ~/.local/share/DDRemote/tailnet until you sign out in the app).
set -eu
here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
data=${XDG_DATA_HOME:-$HOME/.local/share}
app="$data/DDRemote/app"
id=com.ybblab.ddremote.controller
if [ "${1:-}" = "--remove" ]; then
  rm -rf "$app" "$data/applications/$id.desktop" "$data/icons/hicolor/scalable/apps/$id.svg"
  echo "Removed DD-Remote."
  exit 0
fi
rm -rf "$app"
mkdir -p "$app" "$data/applications" "$data/icons/hicolor/scalable/apps"
cp -R "$here/dd-remote" "$here/ddremote-core" "$here/licenses" "$app/"
cp "$here/$id.svg" "$data/icons/hicolor/scalable/apps/$id.svg"
sed "s|@EXEC@|$app/dd-remote|" "$here/$id.desktop" > "$data/applications/$id.desktop"
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$data/applications" >/dev/null 2>&1 || true
echo "Installed DD-Remote. Open it from your applications menu, or run $app/dd-remote"
