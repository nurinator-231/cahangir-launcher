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
in docs/HISTORY.md §11.

## Approving new devices by QR (2026-12-01, CahangirAI 4.2.0 / schema 5)

Devices › **Add a device** approves a new Cahangir device (for example Copilot on Windows) with the same central
CahangirAI rules as the browser portal:

1. **Scan** with ML Kit's Google code scanner (`play-services-code-scanner`): the camera UI runs in Google Play
   services, so this launcher has **no CAMERA permission** and never receives camera frames. Or paste the pairing link.
2. The payload (`cahangir://pair?v=1&r=…&s=…&f=…`) is parsed locally (`PairingPayload`); anything else is refused
   before any network call. It holds no credential.
3. **Owner sign-in** (`POST /api/account/device-login`, with this phone's bearer token): the CahangirAI account's
   password and 2FA code. The returned owner session (~10 min) is bound to this phone on the server and kept only
   in memory. Revoking the phone ends it.
4. **Review** (`/api/pairing/inspect`): what the *server* knows about the request: name, type, app, version, key
   fingerprint (compare with the new device's screen), requested permissions, expiry, requesting address, and a
   warning when it would replace an existing device.
5. **Approve** (optionally fewer permissions, another name) or **reject** (`/api/pairing/approve|reject`). Only one
   decision ever succeeds; a second one shows "already approved or rejected".

Errors: expired (410), invalid (404 `invalid_challenge`), already decided (409), key mismatch (409
`fingerprint_mismatch`), throttled (429), offline, server too old (404 without a code). Owner errors (401 with
`session_required | invalid_credentials | mfa_required | mfa_invalid`, body or `X-Cahangir-Error` header) never
unpair this phone.
