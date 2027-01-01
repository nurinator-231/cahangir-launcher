### Safe S25 update procedure (do not uninstall, do not clear data)
1. Connect the S25; `adb devices` lists the phone (device ids: see the private notes, never in this repository).
2. Confirm the installed certificate is still `e4bfb6f3…e514`: pull `pm path com.cahangir.launcher` and run
   `apksigner verify --print-certs` (if it differs: STOP, an update would require an uninstall).
3. Back up app data first: `adb exec-out run-as com.cahangir.launcher tar -cf - databases files shared_prefs > backup.tar`
   (keep it with the builds in `E:\CAHANGIR\builds\`; the user keeps all Cahangir files on E:).
4. Check Tasks & Reminders shows no "waiting to sync" (nothing only on the phone).
5. `adb install -r <apk>` (QR-only build first, the design build after its device checks; both are versionCode 1, so
   `-r` replaces in place). Never `uninstall`, never `pm clear`.
6. Open the launcher: layout, folders, Tasks, reminders present; Devices shows "Connected"; `dumpsys alarm` still has
   the next yearly reminder as exact (`window=0`).
7. Rollback if something is wrong: `adb install -r` the previous APK
   (`E:\CAHANGIR\builds\2026-12-04-qr-integration\...` or the 2026-12-01 interim build); same key, same data.
