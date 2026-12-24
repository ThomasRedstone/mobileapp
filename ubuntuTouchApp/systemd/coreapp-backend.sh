#!/bin/sh
# Runs the installed click's own binary headless, under the click's own AppArmor profile, with
# the environment coreapp-launch.sh gives the UI. See docs/ubuntu-touch-headless-backend.md.
set -eu
PKG=coreapp.thomasredstone
CLICK_DIR="/opt/click.ubuntu.com/$PKG/current"
VERSION="$(basename "$(readlink -f "$CLICK_DIR")")"

cd "$CLICK_DIR"
export COREAPP_DIR_NAME="$PKG"
export TMPDIR="$HOME/.cache/$PKG/tmp"
export APP_ID="${PKG}_coreapp_${VERSION}"
export COREAPP_HEADLESS=1
exec aa-exec -p "$APP_ID" -- coreapp/bin/coreapp
