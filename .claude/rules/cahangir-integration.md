---
paths:
  - "app/src/**/core/cahangir/**"
  - "app/src/**/data/cahangir/**"
  - "app/src/**/feature/cahangir/**"
  - "docs/contract/**"
  - "app/src/test/resources/contract/**"
---

## 5b. CahangirAI integration (part of §5)

- **CahangirAI integration (2026-11-28).** Contract: `docs/contract/launcher-contract.json`, byte-identical to CahangirAI's
  copy (and `app/src/test/resources/contract/`). Change both repositories together; `LauncherContractTest` and the backend's
  `test_contract.py` fail on drift. Shared files are copied by CahangirAI `scripts/sync-shared.sh <launcher>`, never edited here.
  - Permissions: INTERNET, POST_NOTIFICATIONS (asked only when this phone is chosen as a notifier), RECEIVE_BOOT_COMPLETED,
    SCHEDULE_EXACT_ALARM (never requested automatically). No USE_EXACT_ALARM. RECORD_AUDIO (asked on its setup page), a
    microphone foreground service and SYSTEM_ALERT_WINDOW (only for opening the voice panel from another app; asked on
    the setup page, no overlay drawn) exist only for "Hey Cahangir" (docs/VOICE_WAKE.md).
  - Network: `ServerAddress` allows https anywhere, http only for Tailscale (100.64/10, `*.ts.net`) and loopback, and for home
    networks only with explicit consent. The NSC must permit cleartext because it can't express IP ranges; the app enforces it.
    No redirects are followed (they could carry the bearer token).
  - Credential: `TokenVault`, AES-256-GCM key in the Android Keystore, file in private storage, excluded from backups.
  - Store: one SQLite table of JSON documents per (entity, id) so unknown server columns are kept. Data-loss rules live in
    `LocalStore` (tested): acks never clear newer edits, remote rows never overwrite pending edits silently, tombstones are
    removed only after the server acknowledged them, rejected rows are parked.
  - Sync: JobScheduler, not WorkManager (no extra dependency and no initialisation at launcher cold start).
  - **One Android app (decided 2026-11-29):** Cahangir Launcher is the only Android app. The old CahangirAI app
    (`com.cahangir.assistant`) is deprecated and was uninstalled from the S25; do not develop or test it.
  - Ownership: a reminder whose `notify_devices` lists devices alerts only on them. An unassigned one (`null`, e.g. made
    by the server or the desktop) alerts on the launcher, except while `com.cahangir.assistant` is still installed
    (`LegacyApp`, migration guard; re-checked on package add/remove and `PACKAGE_FULLY_REMOVED`). Delete `LegacyApp` and its
    `<package>` query once no device has the old app.
  - Persistent alarms (Part 16): `AlarmService` (foreground, mediaPlayback) rings until Stop/Snooze/Done, `AlarmActivity`
    over the lock screen, `AlarmPolicy` (per-reminder style > quiet hours > default), `setAlarmClock` when exact alarms
    are allowed. Snooze never completes a reminder. Editing a reminder clears snooze/firedAt and re-arms.
  - Plan page (`PlanPage`, `PlanBridge`): previews are confirmed before saving, the last change can be undone, the preview
    shows new / moved / removed / kept sessions with duration, priority and reason. Completing or deleting a task removes its
    future sessions at once (`PlanUpkeep`); a changed task or event after the last confirmed plan shows "Update plan".
    Tasks are editable (title, deadline, priority, estimate) from Tasks and Plan.
  - Calendar by hand (`ItemEditor.kt`): everything Cahangir can add, the user can too. Events are local-first `events`
    rows (`source=launcher`); a weekly event's single-day change goes to `exceptions.moved` / `cancelled` (same format the
    server's day overrides use, read by planner.js `expandEvents`). A session moved by hand is pinned (`locked=1`).
  - Calendar-item alerts are device-local (SharedPreferences `cahangir_item_alerts`, nothing synced): one default per kind
    and an override per item (`events:<id>`, `plan_blocks:<id>`, `tasks:<id>`), one AlarmManager alarm (request code 3),
    rung through `AlarmService` with keys `alert:<entity>:<id>:<start>` and the same `AlarmPolicy` (quiet hours, style).
  - Timetable OCR text: ML Kit's Latin model has no "ə" (prints "?" or "7") and drops ş ı ğ ç ö ü. `AzText.repair`
    restores them for timetable titles and teachers; stored events are repaired once (`az_text_repair_v1`).
  - Planner: lazy Rhino engine, time zone set per call (a Context otherwise keeps its first zone), released after 60 s idle.
    `PlannerEquivalenceTest` runs the 33 shared fixtures and checks the asset's SHA-256 against the fixtures.
  - Chat history is in memory only (≤ 30 messages, last 8 sent), cleared on unpair.
  - **QR approval** (`core/cahangir/PairingPayload`, `PairingApproval`, `feature/cahangir/ApprovePairing.kt`): the QR
    secret and the owner session live only in memory (ViewModel / repository field), never in DataStore, SQLite,
    logs or saved state. Scanning authorizes nothing; the server decides. `PairingPayloadTest` checks the parser
    against the shared contract examples (same as the backend and the portal).
