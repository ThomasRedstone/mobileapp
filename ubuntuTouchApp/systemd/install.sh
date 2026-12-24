#!/bin/bash
# Installs the coreapp backend user service and retires the coreapp-autostart watchdog, which
# relaunched the whole UI into the foreground. Run as root (phone-fleet payload style).
#   install.sh            install
#   install.sh uninstall  remove the backend and restore the watchdog from its backup
set -euo pipefail

PHABLET_HOME="/home/phablet"
BIN_DIR="${PHABLET_HOME}/.local/bin"
UNIT_DIR="${PHABLET_HOME}/.config/systemd/user"
BACKUP_DIR="${PHABLET_HOME}/.local/share/coreapp-watchdog-backup"
WATCHDOG_FILES=(
  "${BIN_DIR}/coreapp-watchdog.sh"
  "${UNIT_DIR}/coreapp-autostart.service"
  "${UNIT_DIR}/coreapp-autostart.timer"
)
DIR="$(cd "$(dirname "$0")" && pwd)"
PHABLET_UID="$(id -u phablet)"

as_phablet() {
  sudo -u phablet DBUS_SESSION_BUS_ADDRESS="unix:path=/run/user/${PHABLET_UID}/bus" \
    XDG_RUNTIME_DIR="/run/user/${PHABLET_UID}" "$@"
}

install_backend() {
  as_phablet systemctl --user disable --now coreapp-autostart.timer 2>/dev/null || true
  mkdir -p "$BACKUP_DIR"
  for f in "${WATCHDOG_FILES[@]}"; do
    if [ -e "$f" ]; then
      cp -p "$f" "$BACKUP_DIR/"
      rm -f "$f"
    fi
  done
  chown -R phablet:phablet "$BACKUP_DIR"

  mkdir -p "$BIN_DIR" "$UNIT_DIR"
  install -m 755 -o phablet -g phablet "${DIR}/coreapp-backend.sh" "${BIN_DIR}/coreapp-backend.sh"
  install -m 644 -o phablet -g phablet "${DIR}/coreapp-backend.service" "${UNIT_DIR}/coreapp-backend.service"
  as_phablet systemctl --user daemon-reload
  # A running UI keeps the lock; the backend waits for it rather than fighting over the watch.
  as_phablet systemctl --user enable --now coreapp-backend.service
  echo "coreapp-backend: installed; watchdog backed up to ${BACKUP_DIR}"
}

uninstall_backend() {
  as_phablet systemctl --user disable --now coreapp-backend.service 2>/dev/null || true
  rm -f "${BIN_DIR}/coreapp-backend.sh" "${UNIT_DIR}/coreapp-backend.service"
  for f in "${WATCHDOG_FILES[@]}"; do
    if [ -e "${BACKUP_DIR}/$(basename "$f")" ]; then
      cp -p "${BACKUP_DIR}/$(basename "$f")" "$f"
    fi
  done
  as_phablet systemctl --user daemon-reload
  if [ -e "${UNIT_DIR}/coreapp-autostart.timer" ]; then
    as_phablet systemctl --user enable --now coreapp-autostart.timer
  fi
  echo "coreapp-backend: removed; watchdog restored where a backup existed"
}

case "${1:-install}" in
  install) install_backend ;;
  uninstall) uninstall_backend ;;
  *) echo "usage: $0 [install|uninstall]" >&2; exit 2 ;;
esac
