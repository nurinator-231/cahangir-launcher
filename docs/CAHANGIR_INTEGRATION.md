# Cahangir server integration

Cahangir Launcher talks to the user's own CahangirAI server (repository `nurinator-231/CahangirAI`, backend 4.1.0,
schema 3). The full description of the joint design (planner runtime decision and measurements, security,
sync, reminder ownership, deployment and rollback) is in CahangirAI `docs/LAUNCHER_INTEGRATION.md`.
The contract both repositories test against is [`contract/launcher-contract.json`](contract/launcher-contract.json)
(identical copy in CahangirAI `docs/contract/`).

## What the launcher does

| Feature | Works offline | Needs the server |
|---|---|---|
| Tasks: add, complete, delete | yes (saved locally, synced later) | for other devices |
| Reminders on this phone (AlarmManager, notification with Done/Snooze) | yes | for other devices |
| "Understand" free text with the shared planner (proposals you confirm) | yes (Rhino, on demand) | no |
| AI chat | no | yes, and a free AI provider enabled on the server |
| Devices list, token rotation, unpair | no | yes |
| Memory (read-only) | shows the last synced copy | to refresh |
| Voice, Google Calendar, Gmail, audio upload | not available: the server has no such features | |

## Where things are

- `core/cahangir/`: pure, unit-tested protocol and rules (address policy, backoff, reminder rules, store, sync engine,
  API client, planner engine, proposals, vault format).
- `data/cahangir/`: Android pieces (repository, SQLite DAO, Keystore vault, JobScheduler sync, alarms and receivers).
- `feature/cahangir/`: pages and `CahangirViewModel`; `assistant/AssistantPanel.kt`: chat.
- `app/src/main/assets/planner/planner.js` and `app/src/test/resources/{planner,contract}/`: copied from CahangirAI by
  `scripts/sync-shared.sh <launcher>`. Do not edit them here; the tests pin their hashes.

## Testing

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

Against a real backend (from a CahangirAI checkout next to this one):

```bash
SKIP_DESKTOP=1 SKIP_ANDROID=1 LAUNCHER_DIR=../cahangir-launcher scripts/integration-test.sh
```

## Not verified yet

Nothing of this integration has run on a phone (no device or emulator was available). See the device checklist
in CLAUDE.md §11.
