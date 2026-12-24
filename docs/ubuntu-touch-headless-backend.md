# Ubuntu Touch: headless backend

The `coreapp-autostart` watchdog (a phone-fleet payload) ran `lomiri-app-launch` every 2 minutes
whenever coreapp wasn't running. Each relaunch put the whole UI in the foreground. The backend
service replaces it: the same binary runs with no window and holds the watch connection, and it
gives way to the UI whenever the user opens the app.

## How it works

- The single-instance lock is `~/.cache/coreapp.thomasredstone/single-instance.lock`
  (`InstanceLock`). Whichever process holds it owns the BLE connection.
- **Backend** (`COREAPP_HEADLESS=1`, started by `coreapp-backend.service`) waits for the lock,
  polling every 2s, then runs libpebble3 with no UI. When `ui-handoff-request` appears next to the
  lock, the backend deletes it and exits 0. The kernel releases the lock on exit. systemd restarts
  the backend 3s later, and it goes back to waiting.
- **UI** (launched from the app drawer): if the lock is free, it takes it. If the lock is held, it
  writes `ui-handoff-request` and waits up to 15s. If the lock still isn't free after that, it exits
  1, as before.
- When the UI closes, the backend gets the lock back within one poll.

`coreapp-backend.sh` runs the installed click under the click's own AppArmor profile
(`aa-exec -p coreapp.thomasredstone_coreapp_<version>`), so the backend has the same Bluetooth,
network and file access as the UI, and no more.

## Install / uninstall

Files are in `ubuntuTouchApp/systemd/`. `install.sh` runs as root, in the phone-fleet payload
style:

- `install.sh`:
  - disables `coreapp-autostart.timer`;
  - moves `coreapp-watchdog.sh`, `coreapp-autostart.service` and `.timer` into
    `~phablet/.local/share/coreapp-watchdog-backup/`;
  - installs `~/.local/bin/coreapp-backend.sh` and `~/.config/systemd/user/coreapp-backend.service`;
  - enables and starts the service.
- `install.sh uninstall`:
  - stops and removes the backend;
  - restores the watchdog files from the backup;
  - re-enables the timer.

If coreapp is deployed by phone-fleet, remove the `coreapp-autostart` payload from the manifest
in the same change. Otherwise the next sync reinstalls the watchdog.

## Dependencies and caveats

- **`com.canonical.qtmir lifecycle-exempt-appids` must still include coreapp** (the
  `coreapp-lifecycle-exempt` payload). The backend is outside qtmir's control, but the UI isn't:
  without the exemption, the UI is SIGSTOPped when backgrounded. A stopped process still holds
  the lock, so the backend can't take over and the watch goes silent.
- **Click upgrades:** the backend keeps running the old version until it restarts. Open the UI
  once (the handoff restarts it), or run `systemctl --user restart coreapp-backend`.
- **Notification bridge:** the backend runs under the same `coreapp.thomasredstone_coreapp_<version>`
  AppArmor label as the UI, so one `bridge-ctl allow` should cover both. Check this on the device.
- Logs: `journalctl --user -u coreapp-backend`.
