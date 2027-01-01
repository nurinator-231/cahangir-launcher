# CLAUDE.md — Cahangir Launcher

Persistent project memory for Claude Code sessions. **Read this first. Update it whenever an
architectural decision, milestone or known problem changes.**

## 1. Purpose and vision

Cahangir Launcher is a native Android HOME launcher: a calm, modular, premium "personal control
environment". It will later integrate with the Cahangir personal assistant ecosystem.

Core philosophy: **Calm Control + Modular**. The user decides what appears on the home screen;
nothing is forced. It is powerful because it gives control, not because it shows many features.

Primary target device: Samsung Galaxy S25 (Android 15 at launch, now on One UI 8 / Android 16).
System navigation gestures must never be altered.

**`assistant/` is a second app in this repository** ("Cahangir Asistan", no launcher code): see assistant/README.md.

## 2. Current status

### Requirements status (audit 2026-11-29; "device" = verified on the S25, "unit" = automated tests only)
| Area | Status | Notes |
|---|---|---|
| One Android app (old `com.cahangir.assistant` removed) | DONE (device) | unassigned reminders alert in the launcher (`LegacyApp` guard) |
| Pairing, sync v2, offline queue, Keystore vault | DONE (device) | |
| Tasks: create / edit / complete / delete | DONE (device) | edit dialog: title, deadline, priority, estimate |
| Reminders: create / edit / delete / snooze, single alert, ownership | DONE (device) | |
| Persistent alarm: ring, Stop, Snooze, over lock screen | PARTIAL | device: ring, Stop, Snooze, lock screen (17:25 run). Missing on device: notification swipe, 2 close alarms, reboot, time-zone, permission denial |
| Task start / end / completion alerts | PARTIAL (unit) | calendar-item alerts (`ItemAlerts` + `ItemAlarms`): events, sessions, timed deadlines ring at start or N min before; defaults in Alarms, per item in its editor. Not yet device-tested |
| Calendar edited by hand (add / edit / delete / drag, weekly "only this day") | PARTIAL (CI) | Plan page: "+" chooser, tap any item to edit, hold + drag in Day view (5-min steps); overdue rows Done / Tomorrow / Edit. Not yet device-tested |
| Yearly reminders, birthdays/anniversaries at 00:00 | DONE (device) | special-date manager page: NOT STARTED (low priority per user) |
| Planner engine (priority, deadline, deps, breaks, capacity, replan, undo, no duplicates) | DONE (unit + device) | 41 planner tests, 47 fixtures |
| Plan page (preview diff, undo, banner, session actions) | PARTIAL | device-tested except "Busy then, move it" and Week tab |
| Planner NLU (az/en) | PARTIAL (unit) | server pipeline `/api/assistant/command` (4.3.0, not deployed): create/complete/postpone/move/delete, free-time and plan questions, clarification, confirmation; offline: planner.js parse preview |
| Timetable OCR + Timetable page + version diff + planner fixed events | PARTIAL (unit) | on-device OCR page (feature/timetable); server OCR (Tesseract, optional) → Workspace › Sources review → keep/skip lessons → new timetable version (old kept inactive) |
| Home ↔ Applications finger-driven | DONE (device) | PR #6; 99th pct frame 31-38 ms |
| Full S25 UI/UX audit + redesign (fewer words, unified buttons) | NOT STARTED | |
| Home + Tools customization (reorder, hide/restore, persistent) | PARTIAL | home modules: drag/resize/hide; 1–3 scrolling home screens with a fixed dock (unit); Tools entries are not reorderable/hideable |
| Native widgets (AppWidgetHost) | PARTIAL (build only) | Tools › Widgets: add (system bind dialog + widget setup), reorder, 3 heights, remove; widgets stack below the home grid. Never run on a device |
| Daily Briefing, Knowledge Base, Automation, Analytics, File Search | NOT STARTED | Memory page is read-only |
| Azerbaijani voice (STT/TTS) | PARTIAL (build only) | mic = the phone's speech recognizer (RecognizerIntent az-AZ, no RECORD_AUDIO), transcript goes through the same command pipeline; quality depends on the phone's recognizer; TTS speaks answers to voice questions (platform TextToSpeech, 2026-12-13) |
| "Hey Cahangir" voice wake | PARTIAL (build only, not tested on a phone) | `wake/` + `feature/wake/WakeSetupPage.kt`, branch claude/hey-cahangir-wake (2026-12-14). On the phone, offline: Silero VAD (sherpa-onnx 2.0.4 AAR, pinned download) → MFCC + prefix DTW against the user's 9 enrolment takes (3 phrases × 3) → optional CAM++ voiceprint (30 MB, downloaded during setup, SHA-256 checked). Where it listens is a choice on its setup page (`WakeMode`): everywhere (default, `WakeService` foreground microphone service with notification, paused with the screen off; user's choice 2026-12-15) or only on the bare home screen (`HomeWake`, no notification). Wake opens the existing voice panel. Weak in loud noise. TTS falls back to a Turkish voice with ə→e, x→h, q→g. See docs/VOICE_WAKE.md |
| Windows companion | NOT STARTED | contract-first, after Android + backend |
| Cahangir Workspace (C logo): Today ribbon, reminders/birthdays/holidays, Sources inbox, waking hours, progress | DONE (unit + render), not device-tested | 2026-12-10, see §2 "Workspace" |
| Backend schema v4 in production | BLOCKED | needs the user's go-ahead + sudo restart (backup + rehearsal first) |

**S25 UI audit findings (2026-11-29, screenshots of Home, Tools, Cahangir menu, Applications, Settings, Tasks, Plan):**
- Two hubs split the product: Tools (layout/theme/games/focus) vs the C-logo menu (chat, tasks, devices…). Plan, Alarms,
  Timetable are not reachable from Tools; Plan only via Tasks. → Make Tools the single, grouped, customizable hub
  (Plan & tasks · Assistant · Home · System), keep the C menu as a short assistant shortcut.
- Too much text: subtitles repeat titles (menu, Settings two-line subtitles), Tools has 4× "On home" chips + a paragraph,
  "182 apps" line, Focus appears twice in Tools. → one-line labels, icons, details on second level.
- Dead entry: "Flight Mode · Not available yet" (violates "no decorative controls") → hide until it exists.
- Visual language is consistent (navy glass, blue accent, rounded tiles); Applications grid is clean; keep it.
- Performance: Home↔Applications frames OK (median 5 ms at 120 Hz); 2-3 janky frames per open remain (first reveal frame).

**Next (in order):** S25 UI audit of every screen (done, see above) → Timetable (OCR + page + planner) → task start/end alerts → remaining alarm device tests →
UI redesign/customization → widgets → Daily Briefing → Knowledge Base → Analytics → Automation → File Search → voice.

- The master product spec (received 2026-11-23) is planned in **[docs/ROADMAP.md](docs/ROADMAP.md)**. Read it.
- **Milestones 0–3** plus paged All apps, folders and custom order are implemented, compile and pass 99 unit tests; the release (R8) build succeeds.
  Milestone 3 (2026-11-24): the Applications Panel with the All apps tile inside its grid, the full-screen
  Applications screen that expands out of the panel, the "Cahangir design language" refresh (lit-edge surfaces,
  section headers, redesigned clock/Focus/assistant cards), dock row modes, and Focus pause/resume.
  **2026-11-24 (Galaxy S25 audit round 2, tested on the device):**
  - **Free home layout:** modules sit on a grid (`HomeGrid`, 4×6 by default, 4–5 × 4–8), and are moved by dragging
    and resized by a corner handle in edit mode, with a live snapped preview; invalid drops snap back; undoable.
  - The top-right button is now **Tools** (add/remove home items, Edit layout, Theme, Wallpaper, Games, Focus, Settings).
  - **Settings** is a category page; each category opens alone in the live-preview editor (no tab row).
  - **Games** get their own place (Games tile + chip, system category + user marks) and leave All apps.
  - **Drag one app onto another** in All apps to create a folder (named after a shared category); drop onto a
    folder to join it, onto Games to mark it as a game, between apps to move.
  - One UI-style long-press card with app shortcuts and Uninstall; search at the bottom of All apps.
  - 82 unit tests pass.
  **2026-11-27 (redesign Phase 2, branch `feature/cahangir-launcher-redesign`, not yet tested on a device):**
  - **Assistant capsule** replaces the assistant card: `[C logo] Assistant [mic]`, three separate ≥ 48 dp targets
    (logo → Cahangir menu, label → text chat, mic → voice). At one grid column only the logo fits; it opens the menu
    and offers "Open chat" and "Voice" as TalkBack actions. Grid resizing is unchanged.
  - **Cahangir menu** (`Hub.Cahangir`): quick Chat and Voice actions, then Flight Mode, AI Assistant, Memory,
    Tasks & Reminders, Devices, System Status, Settings. AI Assistant opens the existing offline chat, Settings the
    existing Settings page; the other five open honest "not available yet" pages (`Hub.CahangirInfo`).
  - **Voice-unavailable panel:** explains that voice is not connected; no recording, no microphone permission.
  - **Home section titles** ("Your applications" + Edit, "Dock") are off by default; schema 4 switches them off
    once for existing configs; both remain switchable in Settings.
  - **Dock height:** the dock's vertical-padding control is now labelled "Dock height" and shows the resulting row height.
  - 99 unit tests pass.
  **2026-11-28 (CahangirAI integration, branch `claude/wizardly-pasteur-hedvcd`, not yet tested on a device):**
  - Real connection to the user's CahangirAI server (backend 4.1.0, schema 3, contract v1): pairing with a single-use
    code or the admin token (neither stored), Keystore-encrypted credential, token rotation, unpair.
  - **Tasks & Reminders** work offline (local SQLite cache = durable outbox) and sync with protocol v2 (JobScheduler,
    jittered backoff, no polling). **Reminder ownership:** this phone alerts only for reminders whose
    `notify_devices` lists it; per-reminder "Notify on this phone" switch.
  - **Offline planner:** the unmodified shared `planner.js` runs on Rhino ("Understand" → proposals the user confirms).
  - Cahangir menu: Tasks, Devices, System Status, Memory (read-only) and AI chat are real; Flight Mode and voice stay
    honest "not available" (the server has no speech-to-text).
  - 138 unit tests pass (1 live-server test runs only against a backend); release (R8) build succeeds.
  - Full description: [docs/CAHANGIR_INTEGRATION.md](docs/CAHANGIR_INTEGRATION.md).
  **2026-12-01 (QR device approval, branch `ccr-9cbf2cc8-u43000`, not yet tested on a device):**
  - Devices › **Add a device**: scan the QR code a new device shows (e.g. Copilot) with the ML Kit **Google code
    scanner** (runs in Play services: **no CAMERA permission**, the launcher never sees frames) or paste its link;
    sign in as the **owner** (CahangirAI account password + 2FA; device-bound owner session, ~10 min, memory only);
    review the server's details (name, app, key fingerprint, permissions, expiry, existing-device warning); approve
    (with a permission subset and a name) or reject. Contract v1 gained `owner_login`, `pairing_inspect/approve/reject`
    and `pairing_payload` (needs CahangirAI 4.2.0 / schema 5).
  - Owner errors (`ApiError.Owner`) never count as a lost device credential; the code is also read from the
    `X-Cahangir-Error` header because the JDK's HttpURLConnection drops 401 bodies in streaming mode (found by the
    live test).
  - 170 unit tests pass, including `OwnerApprovalIntegrationTest` against a real local CahangirAI 4.2.0.
    Release APK 5.20 MB unsigned (code scanner +0.7 MB).
  **2026-12-10 (master directive, branch `claude/elegant-cori-kp5wrs`, NOT tested on a device; needs CahangirAI 4.3.0 /
  schema 6 for the server features, which is NOT deployed):**
  - **Workspace** (`feature/cahangir/WorkspacePage.kt`, `Hub.Workspace`): the C logo opens it; "More" stacks the old
    Cahangir menu. Today = `TimeRibbon` (busy = solid raised slabs, planned work = accent slabs, free = wells carved into
    the bar, all-day birthdays/holidays = flags above the bar that never take time), computed by the server
    (`/api/planning/availability`) or, offline, by planner.js `dayAgenda` (`SavedMark` says which). Reminders with
    Birthdays and Holidays as separate tabs; Sources inbox (text, file, timetable photo → review → import);
    waking hours per weekday; week progress.
  - **Universal command input:** home chat box and mic → `AssistantPanel` → `CahangirRepository.command` →
    `/api/assistant/command`. Replies (`core/cahangir/Command.kt`, unit-tested): saved on the server only when the server
    says so; offline/404 → planner.js preview, saved **on this phone** only after confirmation. Voice = system
    recognizer (`assistant/VoiceInput.kt`). `VoicePanel.kt` was removed.
  - **Depth components** (`designsystem/Depth.kt`): `Keycap` (raised key, sinks when pressed/selected), `TimeRibbon`,
    `SavedMark`, `KeyRow`, `Hairline`.
  - **Home:** `HomeLayout.pages` (1–3) scrolls the module grid under a fixed dock; `HomeSwipe` (pure, unit-tested)
    decides leftover drags (up at the bottom → Applications, down at the top → shade). `HomeLayout.widgets` +
    `data/widgets/WidgetHost.kt` + Tools › Widgets.
  - Sync covers birthdays/holidays/schedules (`LocalStore.SYNCED`, re-pull once via `ensureEntitySet`).
  - planner.js re-synced from CahangirAI (time_behavior, waking windows). **Rule learned:** the launcher's copy had the
    yearly/birthday parsing that CahangirAI lacked; it is now canonical there. Never edit the launcher copy alone.
  - 198 unit tests pass (2 live skipped); debug + release build; release APK 5.95 MB unsigned.
  **2026-12-11 (glass QR popup, same branch, NOT tested on a device):** Devices › Add a device › "Scan QR code" now
  opens `ScanPromptPopup` (`feature/cahangir/ScanPrompt.kt`): a glass card over a deck of two plates, a viewfinder
  carved into the glass (faint made-up QR, lit corners, one scan-beam sweep on open, no loop), "Open scanner" (lit key),
  "Paste link", "Not now". The Devices page blurs behind it (Android 12+) and is hidden from TalkBack. Presentation only:
  "Open scanner" calls the unchanged `scanPairingCode` (Google code scanner, no CAMERA permission) and the unchanged
  approval flow follows. No protocol, backend or contract change. Back closes the popup before leaving Devices
  (`ScanPromptTest`, Robolectric). The green is the theme accent turned 52° (`companionOf`), not a new token.
  `Keycap(fill = true)` makes the cap fill a weighted key (default off: existing keys unchanged).
  **2026-12-11 (QR join, the other side; same branch, NOT tested on a device):** a phone that is NOT connected opens
  Devices with `JoinPromptPopup` (`feature/cahangir/JoinPrompt.kt`): server address (remembered after the first time,
  then the code appears at once) → this phone's own QR code on a light tile in the glass viewfinder, its key (4 groups,
  same as the approver's review screen), a countdown → another device approves → "Connected". It is Copilot's protocol,
  unchanged (`core/cahangir/SelfPairing.kt`): ECDSA P-256 key in the Android Keystore (`data/cahangir/DeviceKey.kt`,
  Ed25519 is not in the Keystore on API 29; the server accepts both), `POST /api/pairing/requests`, signed claims with
  increasing timestamps, token once. Scopes requested: sync, ai, devices.read. On a connected phone, "Add a device" (one
  row) opens the scan popup. Contract: `pairing_create` + `pairing_claim` (auth `none` / `device_key`), byte-identical in
  CahangirAI. New dependency: ZXing core 3.5.4 (QR encoder only, +0.06 MB release). No backend code change (production
  4.2.0 already serves both endpoints).
  **2026-12-12 (one-scan join with invites; same branch, NOT tested on a device):** the user joined a second phone by
  typing the server address and asked for scanning only. Now: connected phone › Devices › Add a device › **Invite a
  phone** (owner sign-in) → `InvitePromptPopup` shows `cahangir://join?v=1&u=<server>&i=<invite>&s=<secret>`; the new
  phone's popup opens on **Scan invite** → "Join this server?" (address shown) → joined. Server: CahangirAI 4.3.0
  `/api/pairing/invites` (+ status, cancel, redeem), table `pairing_invites` in schema 6. With a 4.2.0 server the
  invite falls back to an address-only code (two scans, nothing typed). "Enter address" stays as the manual path.
  **2026-12-12 (calendar Plan, calmer All apps and Workspace, real widgets; same branch, NOT tested on a device):**
  - **Plan page** = a calendar (layout idea from Teams, drawn in our glass): month as a glass slab with markers per day
    (deadline / fixed event / planned session / reminder), raised selected day, next month on a carved plane, swipe for
    months, a handle folds it to the selected week; Agenda (selected day + 6, "Nothing planned") or Day (timeline, lanes,
    now line); lit "Make plan" / "Update plan" key, ⋮ (unfinished → tomorrow, undo, timetable), "+" = command sheet.
    `PlanScreen` is stateless (`PlanActions`); the page reads planner.js dayAgenda per day (`agendaDays`, one session).
  - **All apps:** no title, no back arrow (swipe down / Back closes); the top is the filter chips + ⋮; ⋮ = app count,
    order, Arrange apps, Hidden apps, Layout (an Applications-only glass sheet: columns, rows, icon size, names, games,
    categories). It no longer opens the Home editor. Search is a slim carved pill.
  - **Workspace:** no back arrow; destinations as a 3×2 glass tile grid (each once); no "Open plan"/"Manage reminders"
    duplicates; the inner reminders tab is "Alerts"; "More" lists only Memory, System status, Settings (`CahangirMenu.more`).
  - **Widgets are on the home grid** like modules: placed, moved and resized in edit mode within the sizes their app
    declares (`WidgetSpans` from AppWidgetProviderInfo: min / min-resize, max-resize on Android 12+, resize directions,
    target cells), told their exact size (`updateAppWidgetSize`). Old stacked widgets are placed once from `heightDp`.
  **2026-12-13 (Calendar hub, smart schedule, premium motion; branch `claude/premium-calendar-hub`, NOT tested on a device, checked by CI only; pairs with CahangirAI `feature/smart-schedule` = 4.4.0 / schema 7):**
  - **C-logo menu** = grab handle + "Cahangir" header, Chat/Voice quick actions, one featured **Calendar** card (free time
    today, next item; opens the Calendar page = the old Workspace), then Flight Mode, Memory, Devices, System status,
    Settings. The AI Assistant and Tasks & Reminders rows are gone (Chat/Voice cover the first, Calendar the second);
    `CahangirMenu.more` is removed. Flight Mode is back (restored from `075309e`).
  - **Calendar page:** destinations Plan, Tasks, Timetable, Alarms; new **Goals** section (weekly hours per goal, category,
    priority, deadline) with "today's free time" suggestions from planner.js `suggestFreeTime`; "Add" creates a task + a
    confirmed plan block. Goals sync as entity `goals` (prefix `gol`); a 4.2.0 server ignores them, so they stay pending on
    the phone until the server runs 4.4.0. Tasks never send `goal_id` (an old server could reject it).
  - **Timetable bug fixed:** the Sources timetable photo was server-only (4.3.0 endpoint, 404 on production 4.2.0), so
    nothing was saved. It now uses the on-device reader (Timetable page → local events → sync). Today's ribbon is computed
    locally first; the server's day is used only when nothing is pending.
  - **Learning:** `PlanBridge.history()` sends the title, so durations are learned per subject; "Done now (N min)" while a
    session runs records the real elapsed time.
  - **Motion:** spring presses (`Motion.pressSpring/releaseSpring`), finger-following, interruptible sheets
    (`designsystem/Gestures.kt` `SheetDrag`: drag + nested scroll, fling or 33 % to dismiss, scrim follows), spring
    shared-axis page transitions, predictive Back peek (`BackPeek`: the page shrinks and follows the edge, cancel restores).
  - **Voice:** answers to a voice question are spoken with the platform TextToSpeech (az-AZ when installed); no new dependency.
  - Tests: `SheetReleaseTest`, `SmartPlannerTest` (smart.json on Rhino), updated `CahangirMenuTest`.
  **2026-12-19 (branch `claude/home-desktop`, on top of `claude/focus-lock`; NOT tested on a device):** dock recent strip
  (‹/› key at the dock's left, the strip unrolls right in the dock's own surface, pulling on feeds older apps out
  like paper; `RecentApps`, Usage access), folders inside folders (`AppFolder.parent`, ≤ 3 levels), home sections for
  2–3 screens (`HomeSections`, `SectionedHome`: names, glass panels, settle, fold, dots, optional roll), the home desktop
  (`Desktop`, `DesktopLayer`: apps, folders and files lying freely, desktop menu on a long press, lasso selection, tidy,
  snap), lesson dialogs as glass popups (`GlassDialog`), the glass app search moved to Focus (All apps keeps a small
  flat pill). Focus guard (same base): the clock stands still during an emergency exit, the app list is fixed once a
  session starts, a guard on/off switch.
  **2026-12-19, after the user's #103 test (same branch, NOT tested on a device):** every desktop icon owns one grid cell
  (`Desktop.blocked/settled`, run in `HomeLayout.sanitized`: never on a module, widget or another icon; snapping is
  always on); no grid item runs over a screen's edge (`HomeGrid.onOnePage`), so sections never cut a widget; section
  panels, strip and dots show only while scrolling (dots moved into the strip); the roll is per item
  (`HomeSections.rollPose`, `rollLayer` + `LocalRollFrame`: items wind onto a roller at the top/bottom edge); folders
  opened on home rename in place and take apps out (Edit / long press; from a desktop folder the app lands next to it);
  desktop New › folder / text / Word document (`NewFiles`, `DesktopFiles`: Cahangir's own files folder + FileProvider
  `${applicationId}.files`; txt opens in the built-in glass note editor, Open with… for other apps); widgets are told
  their size once per size, with the Android 12 size list, and the host view's own padding removed (it cut widgets);
  widget picker grouped by app with a search and undistorted previews; All apps tile drawn and touched like an app icon;
  recent strip closes without overshoot and opens with a right swipe on the dock; search result cards regrouped.
  Rule learned: Compose `AppWidgetHostView` update blocks run on every recomposition, so never call
  `updateAppWidgetSize` there without checking the size changed.
  **2026-12-20 (branch `claude/calendar-full-edit`, on top of `claude/liquid-glass`; NOT tested on a device):** the user
  asked for full hand editing and a smart calendar. Everything in the calendar opens, edits and deletes by hand: "+" adds
  events, tasks, reminders, **lessons, birthdays, holidays**; birthdays/holidays show in the Plan agenda (Kotlin adds them,
  `withInfo`, planner.js unchanged) and open their editors (`InfoEditors.kt`); a long press on an agenda item opens
  `ItemMenu` (edit, next free time, open the day, delete). Timetable: add/edit lesson (`LessonDialog`, upper/lower week),
  clear all (history, restorable), paste a new timetable. **Imports merge, never rebuild** (`ImportMerge`: same = skipped,
  changed = updated), new kinds `ad günü` / `bayram`, birthdays/holidays written as other kinds are recognised
  (`SmartKinds`), `# yeni cədvəl` = whole new timetable; `misfiled()` finds old ones. **No overlaps:** drags and edits go
  through `saveIfFree` → `timeClashes` (events + sessions) with "Next free time" (`FreeSlot`), sessions on fixed time move
  by themselves (`moveSessionsOffFixedNow`), the Plan page lists a day's overlaps with Fix. **"Update plan"** shows only when
  a planner dry run (`planNeed`) finds a change, with the reason. **Voice** listens in the panel (`SpeechRecognizer`), ends
  on silence or as soon as "…-ı aç" is heard (`CommandEnd`), falls back to RecognizerIntent. Tests: `SmartCalendarTest`.
  Server side on CahangirAI `claude/calendar-smart` (holiday names, weekly clash check), not deployed.
  **2026-12-01 (Flight Mode, branch `claude/cahangir-flight-desktop-qeae2y`, never merged; restored on 2026-12-13 in `claude/premium-calendar-hub`, not yet tested on a device):**
  - Cahangir menu › **Flight Mode** is real: radar-first vertical panels (radar, scanner connection, telemetry,
    measurements, SIMULATED flight, events, diagnostics), navigation drawer (≡ or left-edge swipe past the
    system Back inset), active-section tracking, read from **Cahangir Copilot**'s local API v1 (not CahangirAI).
    Pairing with a 6-digit Copilot code; token in `CopilotVault` (Keystore). Polls only while visible + resumed.
  - 195 unit tests pass (1 skipped = live CahangirAI server; `CopilotLiveTest` runs only with `COPILOT_URL`).
  - Full description: [docs/FLIGHT_MODE.md](docs/FLIGHT_MODE.md).
- **Version:** 0.1.0 (versionCode 1); not bumped yet.
  **2026-12-14 (branch `claude/air-in-flight-mode`, not merged, not device-tested):** Flight Mode opens on a new
  **Cahangir AIR · distance** panel (Copilot 0.4+ `/api/v1/air/status`, fixtures `air_status_*.json`); top status
  follows the panel on screen. Matches Copilot 0.4.1, whose scanner is off by default. See docs/FLIGHT_MODE.md.
  **2026-12-15 (branch `claude/copilot-intro-scene`, from `claude/integration-dec14`, not merged, not device-tested):**
  opening Flight Mode plays Copilot's entry scene (logo builds, jet flies the trail, logo bursts into green particles
  that draw the Flight panels' edges, then the panels fade in). `feature/flight/intro/`: `IntroShaders.kt` holds the
  same GLSL as cahangir-copilot `copilot/web/intro/intro.js` (change both together), `IntroRenderer.kt` is a
  GLES 2.0 port of its timing and camera, `FlightIntro.kt` the overlay (GLSurfaceView on top, tap skips). Assets in
  `app/src/main/assets/intro/` come from cahangir-design `copilot-cockpit/intro/assets` (logo v3.1 with the trail
  notch fixed). No scene with animations off or TalkBack; Back, leaving the app or any GL error shows the panels at
  once; 9 s safety. See docs/FLIGHT_MODE.md › Entry scene.
  **2026-12-14 (branch `claude/home-widgets-depth`, from `claude/stable-apk-signing`, not merged, not device-tested):**
  - Long-press a home module or native widget → its menu: *Resize or move* (only that item gets the move/resize
    controls, saved at once, Back/Done/tap outside ends it), *Settings* (modules), *Remove*. `HomeItemActions`,
    `homeItemLongPress` (Initial pass, so it works over AppWidgetHostView; `LongPressClaim` keeps the apps panel's
    app menu and the empty-space editor long-press from firing on the same press).
  - Cahangir day widgets: `ModuleType.DAY_TIME` (time left today, free time left, day ring + ribbon) and `NEXT_UP`
    (now / next item with countdown). Data: `HomeGlance.of(DayRibbon, nowMin)` from `CahangirViewModel.workspace.today`
    (server availability or local planner.js agenda), refreshed on resume and every 15 min while home is resumed. Added from
    Tools → Add to home (not in the default layout). Test: `HomeGlanceTest`.
  - Applications closed by swiping **up** now leaves through the top (`AppsExpansion.exitUp`) and home rises in.
  - Depth layers: background darkest (`overlayTop/Bottom` darker), buttons lighter (`raisedTop/Bottom`), popups/menus
    lightest (`surfaceRaised`, new `surfaceRaisedBottom` for `GlassLevel.Solid`). Disabled `PillButton`/`OutlinePill`/
    `ChoiceChip`/`IconTile`/`Keycap` look flat and faded; buttons that did nothing on empty input are now disabled.
  **2026-12-14 (branch `claude/integration-dec14`, from `claude/stable-apk-signing`, not merged):** one APK with
  `claude/home-widgets-depth` + `claude/admin-device-removal` + `claude/hey-cahangir-wake` merged in (only conflict:
  strings.xml, both sides kept; `openVoiceFromWake` also ends home arranging). Re-merge if those branches move.

### Completed milestones
- Phase 0: toolchain verified, architecture chosen (see §4, §5).
- Phase 1: HOME launcher, live wallpaper window, app drawer with search, launching,
  persistent configurable dock, modular home (enable/disable/reorder), DataStore settings,
  Focus Mode foundation, assistant shortcut + integration boundary, CI workflow, unit tests.

- Spec Milestones 1 and 2: `LauncherConfig` document, theme presets and tokens, Home Editor
  (live preview, undo/redo, save/cancel), clock customization engine, dock with 1–10 apps.
- Spec Milestone 3 (+ design refresh): see docs/ROADMAP.md §3.
- 2026-12-16 (`claude/launcher-customize`, on top of `claude/wake-everywhere`): folders and the Games tile drag
  in All apps (move only; long-press menu Open/Rename/Delete), drag-reorder inside an open folder and drag out of the
  card to take an app out, home Apps panel / dock drag-reorder and panel↔dock moves (swap when full) via
  `HomeIconDrag` + pure `IconMoves` (unit-tested), day widget ribbon: tap a block to see title, time and status.
- 2026-12-16, same branch, 13-item customization round (CI builds #67–#79, all compile + unit tests in CI only, none
  yet checked on the S25): day modes (`DayModes`, per-mode panel set, auto from the plan, mode chip), one-tap Start on
  plan blocks, mindful pause (`PauseConfig`), home gestures (`GesturesConfig`, `HomeActionsService` = lock / recents /
  screenshot only, user-enabled), drag from All apps to panel/dock + layout lock, layout backup/restore (SAF file,
  `ConfigCodec`), universal search (apps, contacts on demand, settings, plan, calculator), calendar merge + pen layer,
  pinch zoom and task alarms, evening wrap-up + warm dim (`EveningConfig`), notification dots/previews and opt-in quiet
  batches (`NotificationsService`, `NotificationRules`; content in memory / held prefs only, never in backups),
  icon shapes / 3D light / monochrome / icon packs (`IconsConfig`, `IconRenderer`, `IconPacks`), All apps folders on
  the panel and dock (`HomeFolders` sentinel `AppKey`, `HomeFolder.kt`), Settings › Privacy (`PrivacySection`).

- Calendar voices, week clear, notes and page windows (2026-12-26, branch `claude/calendar-voices`, from #120):
  - **How an item speaks up** (`core/cahangir/AlertKinds`, `ItemAlerts`): alarm, said once, or silent. By kind: waking and
    going to sleep ring; lessons are said when they start; "go somewhere" items 30 min and events 10 min before;
    sessions, deadlines and reminders at their time; meals stay silent. The notification stays in every case. Every
    editor can change it per item. The `#cahangir v1` list takes `alarm` / `səsli` / `səssiz` and `N dəq əvvəl`
    (`docs/import-format.md`). A choice saved per item before this build is kept.
  - **Clear this week** (`WeekReset`, `WeekClearDialog`): Plan ⋮, always asks, counts per part, lessons off by default,
    weekly things skip only that week, finished and repeating ones stay; undo until the next clear.
  - **Notes on calendar items** (`CalendarNotes`, `NotesUi`): long-press or editor, copied or shared as text. Synced
    entity `calendar_notes`; it needs server schema 9 (CahangirAI `claude/calendar-notes`, not deployed). Until then notes
    stay on the phone and are not counted as waiting to sync.
  - **Pages in Recents** (`CahangirPagesActivity`): one document window per page, Focus and Chat included; the last 4 hidden
    windows are kept alive. Not there on purpose: home, All apps, Tools, Widgets, Settings.
  - Fixed on the way: Delete in an item's long-press menu did nothing; "replan" / "open item" asked from home got lost
    (`ui/PageRequests`).
  - Fixed: a rare crash at start, there since 2026-12-19 (b612e9f). `LauncherViewModel` filled `_swipeShortcuts` from a worker thread that could
    run before the field existed. A field filled from an `init` launch must stand above that `init`.
  - Tests start home and every page for real (`ui/PageWindowsTest`, with an in-memory `FakeKeyStore`).

### Next tasks (in order)
0. On the S25: Devices › Add a device: scan Copilot's QR (and a portal-made test request), owner sign-in with 2FA,
   approve/reject, expired code, Back during review, TalkBack on the review screen; Play services scanner download.
1. Finish the S25 checklist in §11 (as the *default* home: app shortcuts, Home key behaviour), including the
   Cahangir integration items (pairing, alarms, notifications, Rhino speed on first use).
   Then: ownership in the Windows CahangirAI app; measure Rhino on a low-memory phone (fallback candidate:
   androidx.javascriptengine).
2. Next from the device audit: drag from All apps onto home, notification badges (opt-in NotificationListener),
   themed monochrome icons, layout lock, home gestures (double-tap), layout backup/restore, folders on home,
   Graphics-memory pass on a release build. (Done 2026-12-16 on `claude/launcher-customize`, see milestones.)
3. Milestones 5–8 as listed in docs/ROADMAP.md (full Applications and folders, drag-and-drop and profiles,
   gestures and Quick Panel, Focus and assistant, performance and accessibility on the S25).
   Focus enforcement stays honest: blocking only through the user-enabled focus guard (§7), **no Device Owner**.

## 3. Toolchain (verified 2026-11-23)

| Component | Version | Notes |
|---|---|---|
| Gradle (wrapper) | 9.9.2 | wrapper jar SHA-256 checked; distribution SHA-256 pinned in `gradle-wrapper.properties` |
| Android Gradle Plugin | 9.5.2 | AGP 9 has built-in Kotlin: do **not** apply `org.jetbrains.kotlin.android` |
| Kotlin (Compose compiler plugin) | 2.4.21 | |
| kotlinx-serialization-json | 1.13.0 (plugin = Kotlin 2.4.21) | structured config; it ships its own R8 rules (release build verified) |
| Compose BOM | 2026.09.00 (Compose 1.12.1, Material3 1.4.0) | BOM 2026.11.x / Compose 1.13 needs compileSdk **37.1**; only 37.0 is installed |
| compileSdk / targetSdk | 37 (Android 17, stable) | |
| minSdk | 29 (Android 10) | |
| JDK | Android Studio JBR 25.0.4 locally; Temurin 21 in CI | Java bytecode target 17 |
| Build tools | 36.0.0 | |

| Rhino (org.mozilla:rhino) | 1.9.2 | runs the shared planner.js; 1.9.x is the first line with regex lookbehind; keep rules in `proguard-rules.pro` |

Other libraries: core-ktx 1.19.1, activity-compose 1.13.0, lifecycle 2.11.1, datastore-preferences 1.3.0, JUnit 4.13.2.
All versions live in `gradle/libs.versions.toml`.

**Upgrading Compose to 1.13+** requires installing SDK Platform 37.1 (ask the user first), then
bumping `composeBom` and `compileSdk`.

## 4. Architecture

A **single `:app` module** with clear packages. Multi-module was rejected for now: it would add
build overhead on an 8 GB machine without real benefit at this size. Split into modules
only when a package grows a real reuse or build-time reason.

```
com.cahangir.launcher
├── CahangirApplication.kt   AppContainer: manual DI (no DI framework yet)
├── MainActivity.kt          the single HOME activity; handles Home intent → goHome()
├── core/config/             pure Kotlin, unit-tested: LauncherConfig (theme/clock/dock/home), AppsConfig
│                            (AppsPanelConfig, AppsScreenConfig, DockRows), HomeGrid (home module grid placement),
│                            ConfigCodec, ConfigMigrations, LegacyImport, ConfigEditSession (undo/redo)
├── core/model/              pure Kotlin, unit-tested: AppKey, FocusState (pause/resume), AppSearch, AppList,
│                            CahangirMenu (menu entries/availability/destinations, capsule layout rule, HubStack, BackOrder)
├── core/cahangir/            pure Kotlin, unit-tested: ServerAddress (http policy), Backoff, ReminderRules (ownership,
│                            DST-safe recurrence = planner.js), LocalStore (+ RowDao: outbox/ack/conflict rules),
│                            SyncEngine (protocol v2), CahangirApi (+ HttpTransport, UrlConnectionTransport),
│                            PlannerEngine (Rhino), Proposals, VaultCodec (AES-GCM format)
├── core/system/             Android helpers: SystemActions, MinuteClock (TIME_TICK), WallpaperPalette
├── data/apps/               AppRepository (LauncherApps), IconCache (LRU, byte budget), DefaultAppResolver
├── data/config/             ConfigRepository: typed DataStore of the JSON config + one-time legacy import
├── data/cahangir/            Android: CahangirRepository (state flows, pairing, sync, chat), SqliteRowDao, TokenVault
│                            (Keystore), SyncScheduler + SyncJobService (JobScheduler), ReminderAlarms + receivers
├── data/prefs/              LauncherPreferences: runtime Focus state (+ reads the 0.1.0 keys once)
├── designsystem/            ThemeTokens + ThemeResolver (presets); Theme.kt (CahangirColors/Spacing/Radii read
│                            the tokens); GlassCard & components; hand-drawn CahangirIcons
├── feature/home/            HomeScreen (layout, gestures), HomeModules (Focus, Assistant cards), AppSurfaces
│                            (AppsPanel + All apps tile, Dock, fallback All apps), ClockModule
├── feature/apps/            ApplicationsScreen (search, categories, sort, hidden), AppsExpansion (reveal transition)
├── feature/editor/          HomeEditorPanel (+ live preview of the real Dock/AppsPanel), EditorSections
│                            (Clock/Apps panel/Dock/Modules/Applications/Theme/General), EditorControls
├── feature/focus/           FocusScreen
├── feature/hub/             Hubs.kt: ToolsSheet (top-right Tools hub) and SettingsPage (category list); WidgetsPage
├── data/widgets/            WidgetHost (AppWidgetHost: bind, configure, create views)
├── feature/cahangir/        CahangirMenu.kt (menu sheet, info page), CahangirViewModel (Cahangir data/UI state, separate from
│                            LauncherViewModel), TasksPage, ConnectionPages (Devices, Status, Memory), CahangirWidgets
├── assistant/               AssistantPanel (universal command sheet: text + voice, replies, previews), VoiceInput (RecognizerIntent)
└── ui/                      LauncherViewModel (state, back stack, editor session), LauncherApp root, AppItem
```

Data flow: `AppRepository.apps` + `ConfigRepository.config` + `LauncherPreferences.focus` → `LauncherViewModel`.
The ViewModel's **`config` is the editor draft while editing, otherwise the saved config**, which gives live preview for free.
`LauncherApp` resolves `ThemeTokens` from `config.theme` (+ wallpaper color) and provides them through
`LocalThemeTokens`, so theme changes repaint immediately. Screens are stateless except for local UI state.

Navigation: a tiny back stack in the ViewModel (`Home → Apps | Focus`), a stack of hub pages (`Hub`: Tools, Settings,
Cahangir menu, Cahangir info page; `HubStack`), plus the Home Editor (`EditorUi`) as a bottom sheet over the live home.
All screens are Compose overlays in one Activity.
Back order (`LauncherViewModel.back()` → `BackOrder.next`, unit-tested): top hub page (Settings returns to the hub that
opened it: Tools or the Cahangir menu; an info page returns to the menu) → voice panel → text chat → arrange mode →
back stack → editor (asks before discarding) → swallowed on Home. Chat and Voice opened from the menu replace it.
The system Home action resets the overlays but keeps an open editor, so unsaved work is never lost.
While editing, the home screen is inert (no launches, no gestures), and tapping an element selects its editor section.

## 5. Important implementation decisions

- **HOME registration:** `MainActivity` has MAIN + HOME + DEFAULT (+ LAUNCHER, so it can be opened
  for testing from another launcher). `singleTask`, `clearTaskOnLaunch`, `stateNotNeeded`,
  `excludeFromRecents`, `taskAffinity=""`, `resumeWhilePausing`. It never makes itself the default
  launcher; Settings only opens `Settings.ACTION_HOME_SETTINGS`.
- **Wallpaper:** theme parent `Theme.DeviceDefault.Wallpaper.NoTitleBar` with
  `windowShowWallpaper=true` and a transparent window background. The system draws the real
  (and live) wallpaper behind the window; the app never reads wallpaper pixels and needs no
  permission. **Do not use `windowIsTranslucent`.** Compose roots have no background; only small
  top and bottom gradient scrims plus translucent cards are drawn.
- **Edge-to-edge:** `enableEdgeToEdge` with transparent dark system bars; insets via `systemBarsPadding`.
  Home-screen gestures (swipe up → All apps, long-press → Home Editor) happen in content, away from system gesture edges,
  and are disabled while editing. Every gesture also has a visible button.
- **Package visibility:** `<queries>` for MAIN/LAUNCHER plus DIAL, SENDTO smsto, VIEW https,
  STILL_IMAGE_CAMERA (only to suggest the first dock). **No `QUERY_ALL_PACKAGES`.**
- **App list:** `LauncherApps.getActivityList` across all `profiles` (work profile supported);
  `LauncherApps.Callback` reloads on package changes (event driven, no polling). Launch through
  `LauncherApps.startMainActivity`; failures emit a toast and refresh the list.
- **App identity:** `AppKey(package, class, userSerial)` encoded `pkg/cls#serial`. Dock entries
  that no longer resolve are hidden, not deleted (they return if the app is reinstalled).
- **Icons:** loaded lazily per item off the main thread (IO, parallelism 4), rasterised to 56 dp,
  cached in a 12 MB byte-bounded LRU, evicted per package on change.
- **Clock:** `ACTION_TIME_TICK` broadcast plus refresh on resume. No timers, coroutine loops or wake locks.
- **Customization config:** one JSON document (`launcher_config.json`, schema v4), described in docs/ROADMAP.md §4.
  v2 → v3 appends the `apps_panel` module to existing home layouts (it carries the All apps tile).
  v3 → v4 sets `home.showSectionLabels` and `appsPanel.showHeader` to `false` (the new defaults); a stored `true` can't be
  told apart from a deliberate choice, so both are switched off once and stay switchable in Settings.
  Rules:
  - Add new fields with defaults; no version bump is needed.
  - A data *transformation* needs a version bump plus a `ConfigMigrations` step plus a test.
  - Never rename `@Serializable` properties or enum constants. Never put secrets in the config.
  - Every new numeric field gets a clamp in `sanitized()`.
- **Runtime prefs** (DataStore Preferences): `focus_active_until`, `focus_paused_remaining`, `focus_distracting_packages`, `focus_locked`.
  Guard settings/state: SharedPreferences `cahangir_guard` (limits, allowed chats, pass, held notifications; never backed up).
  Upper/lower week reference: SharedPreferences `cahangir_timetable` `upper_monday` (default 2026-12-21). The 0.1.0 keys
  `home_modules`, `dock_apps`, `dock_size` and `dock_initialized` are imported once by `LegacyImport` and then deleted.
- **Home grid:** every module has `col/row/colSpan/rowSpan` (cells). `HomeGrid.place` (run by `sanitized()`) keeps
  valid positions, repairs overlaps and places new/old-config modules in the first free space; per-type size limits
  in `HomeGrid.spec`. Edit-mode gestures read the *current* module via `rememberUpdatedState` (stale captures broke
  move-after-resize once). The resize handle uses `systemGestureExclusion()`: near the right edge, One UI's Back
  gesture otherwise steals the drag (seen on the S25).
- **Tools / Settings / Cahangir menu:** `Hub` (`None/Tools/Settings/Cahangir/CahangirInfo`) is the top of a hub-page stack
  in the ViewModel; Back pops one page (see Back order above).
- **Scan popup** (`ScanPromptPopup`): an in-tree overlay (not a Dialog window), wrapped with the page in a Box; its
  `BackHandler` registers when it appears, so it wins over `LauncherApp`'s. State `CahangirViewModel.scanPrompt` (memory
  only), cleared when Devices leaves composition and on unpair. The card scrolls, so short screens / large fonts never
  squeeze its keys (found by the test at 320×470 px).
- **QR join** (this phone = new device): the open request (its QR payload holds the one-time secret) lives only in
  `CahangirRepository.join` (memory) and the ViewModel; never in the vault, SQLite, DataStore or logs (`JoinRequest` and
  `ClaimOutcome.Approved` hide secrets in `toString`). The token is written to the vault BEFORE any other call (it is
  handed out once). `TokenVault.Identity.lastServer/lastServerLan` remember the address (not a secret) across unpairing.
  A refused claim signature is reported as "check the clock" (the key is ours). The live code is drawn dark on light
  (`QR_PAPER`/`QR_INK`, fixed, not theme colours) with a 4-module quiet zone; the scan beam fades off it after one sweep.
  A Robolectric render of the whole popup decoded back to the exact payload with ZXing.
- **Join invites:** `JoinLink` (core, contract `join_payload`, same examples as the backend's reference parser) parses
  and builds the join QR. The invite secret lives only in memory (`Invite`/`JoinLink.toString` hide it). The new phone
  shows the server address and asks before contacting it (a foreign QR must not silently point the phone elsewhere).
  Redeem signs `cahangir-invite-redeem:v1\n{invite}\n{device}` with the Keystore key, so key-token recovery works later.
  An open invite is cancelled when its popup closes. The inviting phone polls the invite status every 2 s while shown.
- **Grid items:** `HomeGrid` treats modules and widgets alike (`occupied`, `specOf`, `move`, `resize`, `place`); a widget's
  grid id is `w:<appWidgetId>` (`HomeWidget.gridId`), so edit-mode moves go through the same editor session (undo, Save,
  Cancel). Modules win placement conflicts; a widget with no room stays unplaced ("waiting for space") and adding one adds
  a home screen when needed (≤ 3). In edit mode a sibling layer above the AndroidView takes the touches (topmost sibling
  wins in Compose), so a widget never reacts while being dragged.
- **Options menus** (`designsystem/Menus.kt`): a screen's own actions only, never repeated from the screen; the menu is
  the raised tone composited over the opaque base (a translucent menu let text read through, seen in a render).
- **Assistant capsule:** `AssistantModule` in `HomeModules.kt`; `AssistantCapsule.layoutFor(colSpan)` = `LOGO_ONLY` at one
  column, else `FULL`. The capsule container is not clickable; each target is its own ≥ 48 dp button, disabled in edit mode.
- **Cahangir menu honesty:** `CahangirMenu.availability` — entries without a working screen open their explanation page. Flight Mode has a real screen again (restored 2026-12-13); only Memory depends on the server connection.
  Voice opens the command sheet in voice mode (system recognizer through `RecognizerIntent`; the launcher never records
  audio and has no `RECORD_AUDIO`).
- **Command replies honesty** (`Command.parse`, tested): `Saved.SERVER` only for `executed` + `saved=server`; offline items are
  previewed first and labelled "saved on this phone"; a lost server session is reported, never silently re-run.
- **Widgets:** no `BIND_APPWIDGET` (the system bind dialog asks); configure results come through `MainActivity.onActivityResult`
  (AppWidgetHost has no Activity Result API form); cancelled adds delete their id; host listens only between onStart/onStop.
  Widget ids are device-local (config is never backed up). Compose pitfall: `return@key` inside `key {}` produced a method
  D8 cannot dex (`$$$$$NON_LOCAL_RETURN$$$$$`); use `if (...) key(...) { }`.
- **Games:** `AppsScreenConfig.isGame` = system `CATEGORY_GAME` (0) or `markedGames`, minus `unmarkedGames`.
  `separateGames` (default on) moves them to a Games tile/chip; search still finds them.
- **Drag-and-drop in All apps:** `AppItem` with an `AppDrag` uses a custom gesture (tap = launch, long-press = menu,
  long-press + move = drag). One `AppDrag` per cell is cached; a new instance would restart the gesture mid-drag.
- **Home modules:** `ModuleType` (`clock`, `focus`, `assistant`, `apps_panel`) is persisted as a string. One instance per type for now.
  To add a module: add a `ModuleType` → render it in `HomeScreen` → add a label and controls in `EditorSections`.
- **Editor rule:** only list controls and categories that actually work. No decorative settings.
- **Theme:** `ThemeResolver.resolve(ThemeConfig, wallpaperPrimary)` → `ThemeTokens`. The 7 presets are only starting
  points; accent, surface opacity, corners, shadow, density, contrast and wallpaper dimming apply on top.
  Components must read `CahangirColors`, `Spacing` and `Radii` (all token-backed), never hardcoded colors.
- **Clock:** system font families only. Seconds tick only while enabled AND resumed.
- **Dock:** 1–10 apps (`DockConfig`). `DockRows` picks balanced rows (Auto: ≤ 5 per row, so 6 → 3+3, 7 → 4+3,
  10 → 5+5; One row; Two rows) and adds rows when the width is too small. Icon size is never reduced to fit.
  "Dock height" in the editor sets `verticalPaddingDp` (0–24 dp, field name unchanged); the value shown is
  `DockConfig.rowHeightDp()` (icon + item padding + labels + 2 × padding), which can never be below the icon size.
- **Applications Panel:** `columns × rows` positions = chosen apps + the All apps tile, which is always a fixed grid
  cell: the last one by default, or the first one (`AppsPanelConfig.tileFirst`). First run fills it from the user's
  default calendar/maps/gallery/email/music/contacts/clock/settings apps.
- **All apps is always reachable by a visible control:** the panel tile, an optional dock button, or a fallback
  button that appears when both are hidden (`LauncherConfig.hasVisibleAllAppsEntry()`). Swipe up is only a shortcut.
- **Expansion transition:** `AppsExpansion` reveals the full-screen Applications surface with a rounded clip growing
  from the panel's window bounds (300 ms, one-shot, draw-phase only). The home content fades out under overlays so it
  never ghosts through translucent surfaces; the wallpaper still shows.
- **Text on the wallpaper follows the wallpaper** (`WallpaperColors.HINT_SUPPORTS_DARK_TEXT`), not the theme:
  `wallpaperText`, `wallpaperAccent` and the scrims. Cards follow the theme.
- **Hidden apps** are excluded from Applications and search, listed under the "Hidden" filter and in the editor.
- **All apps is paged horizontally** (`HorizontalPager`, `beyondViewportPageCount = 0`: only the visible page is composed).
  Rows per page: auto-fit or 3–8; columns: auto or 3–6. Search and filters show a flat paged result list.
- **Folders** (`AppsScreenConfig.folders`): create from an app's menu (named in a dialog), add via "Add to folder…",
  remove via the folder sheet; an app is in at most one folder; an emptied folder is deleted; deleting a folder puts its
  apps back in its place. Folder ids are stable strings; names are user text (max 40, never empty).
- **Custom order** (`AppSort.CUSTOM` + `order`, item ids `a:<appKey>` / `f:<folderId>`): arrange mode = tap to pick,
  tap the destination (works across pages; a top layer takes the taps so nothing launches). Any move switches to CUSTOM
  and stores exactly the displayed order; new installs are appended at the end. Pure logic: `AppGrid`, tested.
- **Panel tile position:** `AppsPanelConfig.tileFirst` (first or last cell). Folder dialogs are ViewModel state (`FolderPrompt`).
- **Categories** come from `ApplicationInfo.category` (declared by apps), never invented.
- **Icons in UI:** a small hand-drawn vector set (`CahangirIcons`) instead of material-icons-extended.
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
- `allowBackup=false` for now (dock keys contain per-device user serials).
- Dev network quirk: Java IPv6 connections time out on the development network, so
  `gradle.properties` sets `-Djava.net.preferIPv4Stack=true`.

## 6. Design system

Default preset **Midnight Navy**: navy base `#111B2E`, blue-grey layer `#1B2638`, **one** soft blue accent `#9CC3F0`.
The other presets are Deep Graphite, Ocean Blue, Frosted Glass, Minimal Dark, Light Mist and Adaptive Wallpaper.
Tokens: `CahangirColors` (semantic, token-backed), `Spacing` (4/8/12/16/24/32 × density), `Radii` (14/24/30/28 × corner scale),
`Sizes` (48 dp touch targets), `Motion` (140/220/300 ms, emphasized easing), `CahangirType.eyebrow` (uppercase section labels).
**3D glass material** (`designsystem/Glass.kt`, `Modifier.glass(shape, opacity, level)`; no blur, no 3D engine), drawn in five
cached layers: a stepped contact shadow drawn only *outside* the shape (so translucent glass never goes muddy), a body gradient,
a specular sheen from a top-left light, an inner top glow, and a bevelled rim (light top edge → dark lower rim = thickness).
Levels: `Card`, `Raised` (tiles, All apps, chips), `Solid`. Depth order (back to front = dark to light): page/overlay
background darkest → `Card` → `Raised` buttons lighter → `Solid` popups, menus and dialogs lightest. Only things that act
look raised; a disabled control or a row without an action uses `Card` (flat). Apply `glass()` *before* `clip(shape)`. Strength = `ThemeConfig.glassDepth`
(0–1.5, editor "Glass depth (3D)"). Pressed cards/tiles sink slightly (`pressDepth`, 140 ms one-shot, draw phase only).
Dark-glass presets become denser (≥ 80 %) on wallpapers that report themselves bright, so light text keeps its contrast.
Components: `GlassCard`, `IconTile`, `SectionHeader`, `ChoiceChip`, `OutlinePill`, `PillButton`, `Monogram`, `EmptyState`,
`CahangirTextField`, `MenuRow` (icon tile, title, subtitle, status under the text, chevron), `StatusChip`. The layout reference is the Figma Make mockup the user supplied on 2026-11-24 (not in the repo).
**The user's own system wallpaper is the background. Never ship or use the mockup's background photo.**
Overlays (drawer, settings, focus) are 84–93 % navy so the wallpaper still shows faintly.
Text on the wallpaper gets a soft shadow (`onWallpaper`). Avoid neon, cyan glow, heavy blur,
many accents, continuous animations.
**No "AI slop" (the user's rule, 2026-12-19):** no decorative gradients (colour sweeps, accent→green rims, radial glows),
no halos or glows around arcs, keys or fields, no lit edges that mean nothing. Colour carries state (in use, selected,
drop target) as one solid accent; depth comes from the glass material and plain shadows. Check every new screen for this. Panel transitions are short one-shot fades and slides (≤ 220 ms); the one
longer transition is the 300 ms Applications expansion (`Motion.EXPAND`).

### One-line home (the default look since 2026-12-26, approved from the prototype; branch `claude/bir-xett`)
The whole launcher is a column of pages, and **one line** bends into each page's instrument: Home = the day dial, Apps = the
letters, Focus = the time ring, Flight = the horizon, Cahangir (always meant to be last) = the C of the logo. Swipe up/down =
pages, left/right = the screens beside a page. `core/config/LineConfig.kt` holds every choice (defaults only, so no schema
bump; `enabled=false` = the classic home, untouched).
- `feature/line/`: `LineGeometry` (one bend described by x, y, angle, length, curvature; mixing two bends is the page turn),
  `LineState` (springs, read in the draw phase only), `LineStage` (slots, gestures), `LinePaint` (all drawing), `DialPage`,
  `InstrumentPages`, `SidePages`. `ui/LineHome.kt` connects them. The old home grid is the **Board** (left of Home), All apps
  is the Apps page: the same two composables serve both homes (`board` / `grid` in `LauncherContent`).
- **Movement stays on the finger.** `Glide` is one frame loop per number: `follow` under a finger, `to` for the spring.
  Never start a new `animate()` per touch event: its first frame stands still, so in APK #128 the hand stood until the
  finger stopped. What moves is read while drawing (`state.lit`, `stage.finger`), never in composition; `front` (which
  screen is active) changes only on arrival; side screens and neighbour app pages are composed at rest (`state.quiet`).
- **Who gets a touch on an instrument: `LineIntent.turnsPage`** (pure, tested). Along the line = the instrument, across it =
  the page. The Focus ring turns only by its knob or after a rest exactly on it, the horizon only after a rest: a page
  swipe must never change a value (user, 2026-12-26). Lists hand over at their ends through `LineDrag.nested`. Compare consumed scroll with a distance, never `!= Offset.Zero` (a pager at its end reports -0.0).
- The press detector for empty places lies *behind* a page's content; around it, holding an app also opened Customise.
- A page's own colour brings its ground with it (`LineTheme.groundOf`); never write a page's colour into a drawing.
  Defaults: Focus blue, Cahangir orange (user, 2026-12-26). Colours are the first group in Customise; Back keeps changes.
- Both looks from both sides: `HomeLookChoice` (top of Settings, end of Customise, the classic home's long-press menu).
- Look: `designsystem/LineTheme.kt` makes all tokens of a page from its ground + accent. `CahangirColors.Flat` = plain fills,
  no gradients, gloss or carved wells: check it in every custom drawing. Mix colours with `blend` (sRGB); Compose's `lerp`
  is Oklab and its first steps from black are invisible. Glass is an option (`line.glass`); off = no wallpaper bitmap in memory.
- Font: Albert Sans (variable, OFL, `assets/licenses`).
- Customise = `EditorSection.LINE` (`feature/editor/LineSection.kt`), changes the page in front; hold an empty place.
- `core/system/CrashGuard.kt` + `ui/SafeHome.kt`: two crashes right after a start (or any four) within two minutes start a
  plain app list instead of home.
- `core/system/FrameMeter.kt`: memory and late frames by place, shown in System Status with a copy button. Ask the user for
  that text before guessing about smoothness or RAM.
- **The phone runs the minified `fast` build; unit tests don't.** Since AGP 9 a `-keep class X` no longer keeps its
  constructor: anything created by name needs `{ <init>(); }`. ML Kit's registrars lost theirs (scanner crash, photo of the
  timetable silently unread). `scripts/check-registrars.sh` guards it in CI, and a push to `device/**` walks the minified APK on
  an emulator (`scripts/device/walk.py`; pictures and log on `look/device-<name>`). Its frame times mean nothing (software GPU).
- `render/LineRenderTest.kt` starts the real MainActivity and walks through every page with real swipes. A push to `look/**`
  puts the pictures on the branch `look/renders` (render.yml): **look at them before calling a design change done.**
- **A touch is followed to its end (`LineDrag.open/close`, `follow`).** In APK #134 a page turned from inside a list waited for
  that list to say it was over, which never came when the next swipe began or the phone turned: the page stood half way and
  took no touches. `LineState.settle()` runs when the last finger leaves, `STRANDED_MS` is the last guard. The test
  `fastSwipesAlwaysEndOnAScreen` (seeded random swipes, some cancelled; upright and on its side) must stay at 0.
- **On its side** (`LineSpace.wide`, w > 1.12 h) the instrument stands right and the words left. A page asks `LineSpace` for
  its places by name (`wordsX`, `arcY`, `ringX`, `keysY`...), never for design numbers, so it doesn't know how the phone is
  held. `Modifier.sidesPadding()` keeps clear of the camera and the keys; `OverlaySurface` has it already. The Board scrolls there.
- **Tomorrow on the dial:** the hand held at the end of the day (`LineState.atEdge`, 480 ms) opens tomorrow (`ahead`), at its
  beginning today again. **Living line** (`LineConfig.alive`): `plugged` fills the
  line to the battery when the charger comes, the last 15 minutes before an item are drawn as the way to it, letters with an
  app newer than a day carry a point (`LineState.fresh`). It never swings (2026-12-27).
- **Folders** (`ui/FolderWindow.kt`): one window for every folder (Apps, Folders screen, dock, Board, inside a folder). It grows
  out of the tapped tile (`FolderDoor`) in the launcher's own window and lies over the pages (`FolderHost`, `LocalFolders`);
  pages stand still meanwhile. Never open one from a page's own state: Apps clears its state whenever it comes to the front.
- **Focus from the calendar** (`core/cahangir/FocusMarks`, `data/cahangir/FocusAlarms`, `ItemAlerts.Rule.focus`): `fokus` on a
  line of a `#cahangir v1` list or the switch in an item's editor. Kept on this phone only, one alarm for the next start, each
  item begins once (an emergency exit stays an exit), a running session is only ever made longer.
- **Memory:** the speaker model of "Hey Cahangir" is read only after the words matched and let go after 20 s, the voice
  detector 45 s after listening ends; the detector itself is only made while something can be heard (`SoundGate`). **Memory** (user's first priority): icons are plain bitmaps, 6 MB in memory, drawn once into
  PNG files (`IconFiles`); `Bitmap.copy(HARDWARE)` opens a second graphics connection (+14 MB, #139). Fading a whole page needs
  `CompositingStrategy.ModulateAlpha`, or each page is drawn into a 10 MB copy first. No `Dialog` where an overlay does: it is a second
  window with its own buffers. `MemoryProbe.tidy` collects at rest. Measure with a push to `device/mem` (this build against the commit
  in `scripts/device/mem-old.txt`, 160 fake apps, who holds what); the phone's own numbers are in System Status.
- **Coming back home shows nothing being made** (user, 2026-12-27: "Home loads again, other launchers never do"). Nothing may
  move by itself when home returns; the line draws itself once in its life (`!line.swiped`). Android does end the process, so
  everything home shows is on this phone: app list (`AppListFile`), icons (`IconFiles`, `IconCache.pin`), today and tomorrow
  (`HomePlanFile`); `HomeReady` holds the first frame until they are read (700 ms at most). Something new on home must join them.
- **Battery** (user, 2026-12-27: "a launcher must not use the battery"): at rest no frames, no timers, no sensors. The plan is
  counted only through `refreshForHome` (something changed, a new day, or 30 min since the server was asked); a sync that failed
  is not tried again at every return; `NotificationHub` keeps notes one by one and publishes only while home is seen; the horizon
  rests 25 s after the last touch. `UseLog` counts time, processor, server calls and process ends on the phone and is part of the
  copied System Status text. Measure with a push to `device/power` (`scripts/device/power.py`, old commit in `power-old.txt`).
- Not measured on a phone yet: TalkBack order; frame rate and RAM since #128 (see FrameMeter).

### Cahangir Liquid (2026-12-19; the glass option and the classic home use it)

The user approved this theme on 2026-12-19 and asked that all future work keep it. Reference page (owner only):
https://claude.ai/artifact/EGtJeCT6jCVX7yE1Pvhk9Y. Code: `designsystem/LiquidGlass.kt` (+ `Glass.kt`, `data/wallpaper/OwnWallpaper.kt`,
`feature/editor/LiquidSection.kt`). Settings: Theme › Liquid glass (`ThemeConfig.liquid`, `LiquidConfig`).

- **Every glass surface goes through `Modifier.glass(shape, opacity, level)`.** Never draw your own panel background, blur or
  rim; never call `liquidGlass` directly. New screens pick a `GlassLevel` and get the liquid look, the fallbacks and the
  user's settings for free.
- **Real light bending.** Glass reads the launcher's own wallpaper (Android gives no app the system wallpaper's pixels),
  drawn by `LiquidWallpaper`. Each surface is ONE draw call: a rectangle painted with the shared AGSL `LIQUID_AGSL` (edge
  refraction, colour split, 3D dome shading, one light from the top left) whose input is the wallpaper bitmap mapped to the
  surface's screen position. Android 10-12 paint the pre-blurred bitmap plus tint (frosted, no bending). Text and icons are
  drawn after it.
- **Performance rules (learned from APK #108, which stuttered with 63 live blurs):** never give a glass surface its own
  RenderEffect, offscreen GraphicsLayer or live blur; never write Compose state inside a draw block (it redraws every frame).
  Blur is done once per picture/frost value off the main thread on small copies (`buildBlurs`) and shared. One RuntimeShader
  for the app (`LiquidShader`), uniforms set just before each draw. A surface redraws only when it moves or its look changes.
- **Defaults are the user's own values** (theme lab, 2026-12-19): refraction 1.00, edge 23 dp, frost 1 dp, colour split
  0.04, height 1.00, mode Regular. "Reset glass to my defaults" returns to them. Don't change these defaults without asking.
- **Depth ladder (user's rule): what lies underneath is darker, what is on top is lighter.** Page darkest → `Card` (panels,
  dock, cards) → `Raised` (keys, tiles) → `Solid` (popups, menus, sheets, dialogs: lightest and densest, so nothing under them
  reads through). Tints come from the theme tokens (`glassTop`, `raisedTop`, `surfaceRaised`); keep that order.
- **Not iOS.** The user wants our own glass, not a copy of iPhone's: Midnight-blue tint from the theme, the edge light starts
  at the top-left corner and fades out (no white ring all the way round), neutral black shadows, B612 type. No AI slop (see
  above): no decorative gradients, glows or lit edges that mean nothing.
- **Modes:** Regular (controls clear, cards tinted for reading), Clear (most see-through), Solid (no bending, no blur: the
  original 3D slab). **Fallbacks:** Android 13+ full liquid; Android 10-12 frosted (pre-blurred picture, no bending); Solid
  mode, live wallpapers or no launcher wallpaper picked: the 3D slab.
- Keep the number of glass surfaces on one screen modest and never animate glass continuously. On memory pressure the icon
  cache shrinks (`CahangirApplication.onTrimMemory`).

### Home: moving items, New at the press, own wallpaper placement (2026-12-20, user's asks)
- Holding a module or widget (edit mode or Arrange): every other finger on the grid scrolls the screens (`GridDragScroll`,
  an Initial-pass handler on the grid column), and the held item near the top or bottom edge scrolls them too. The item
  is drawn and dropped with the scroll added, so it stays under its finger. Other fingers never press anything while an
  item is held. Such a scroll settles at a screen's start.
- Long press on empty home space › New (folder, text, Word, Widget, Section) and Add file put the new thing at the
  pressed cell (`HomeSpots` → `HomeSpot`; `HomeGrid.findFreeNear`, `Desktop.added(near = …)`). Section inserts a new,
  empty screen right after the pressed one (`HomeGrid.insertPage`), at most 3 screens.
- Theme › Liquid glass › Position and size: the own wallpaper is placed like a phone's wallpaper picker (`WallpaperFrame`,
  `WallpaperPlacer`): drag, pinch, Size slider, double tap; below "fill" the rest of the screen is a soft, darker copy.
  The picked picture is kept (≤3072 px) and only the screen-sized cut is loaded by the home (`OwnWallpaper.render`
  decodes just the visible region), so RAM stays as before.

## 7. Android limitations (be honest)

- **Focus blocking (changed 2026-12-19 at the user's request: "once Focus is on it must not close until the time is up",
  daily app limits, only chosen chats notify).** A *locked* session (`FocusState.locked`, default on) can't be paused or
  ended; distracting apps are blocked in the launcher always, and elsewhere only while the user has turned on
  `FocusGuardService` (a separate, documented accessibility service: window-state events, package name only, no window
  content; it sends the phone HOME and the launcher shows `GuardBlockCard`). The only way out is the emergency exit
  (double-tap then hold, `GuardRules.Pass`, ≤ 30 min, ends on return home after using an app or on screen off); the
  session's end time does not move. Daily limits use `UsageStatsManager` events (Usage access) for counting; loosening a
  limit starts tomorrow. During a locked session the listener hides distracting apps' notifications (held, delivered at
  the end) except `allowedChats` (shortcut id or chat name). Honest limits, stated in the UI: the user can always turn
  the guard off in Android's settings; Android plays a hidden notification's first sound before the listener sees it.
  No Device Owner/Device Admin, no blocking of Settings. Code: `core/guard`, `data/guard`, `core/system/FocusGuardService`.
- No undocumented AccessibilityService tricks and no bypassing of security restrictions.
- Expanding the notification shade from a home swipe needs hidden APIs, so it is not implemented.

## 8. Performance requirements and measurements

Requirements: fast cold start, low idle memory and CPU, no background services, no polling, no
continuous animations, lazy lists, efficient icon loading, no heavy blur.

Measured (emulator, debug build: not representative of release performance):
- See §11 for the latest measurements. Release-build baselines on the S25 are still **TODO**.

How to measure:
```
adb shell am start -W -n com.cahangir.launcher/.MainActivity        # TotalTime = cold/warm start
adb shell dumpsys meminfo com.cahangir.launcher | findstr TOTAL      # PSS
adb shell dumpsys gfxinfo com.cahangir.launcher reset   # then scroll the drawer, then:
adb shell dumpsys gfxinfo com.cahangir.launcher         # janky frames
adb shell top -n 1 | findstr cahangir                   # idle CPU
```
Measure performance on `assembleRelease` (R8 enabled) builds only. Debug Compose is much slower.

**Opening apps fast (2026-12-18, branch `claude/instant-app-launch` from `claude/launcher-customize`, CI only, NOT tested
on the S25).** The user wants apps to open the moment an icon is tapped, as on One UI Home. Rules from that work:
- **The phone runs the `fast` build type, not debug.** `fast` = release (R8, not debuggable) signed with the fixed debug
  key, so it installs as an update over the debug APK and keeps data; `-dontobfuscate` (proguard-fast.pro) keeps crash
  logs readable; `src/main/baseline-prof.txt` lists all launcher code so ART compiles it ahead of time. CI builds both
  and uploads `cahangir-launcher-fast-<run>`. A non-debuggable app cannot be backed up with `run-as`: back up with the
  debug build still installed, or use the launcher's own layout backup file. Reinstalling a debug APK over it works.
- **Nothing on the launcher's main thread may wait in onPause:** Android resumes the opened app only after the
  launcher paused. "Hey Cahangir" used to join the microphone thread there (MicCapture.stop, up to 1 s);
  `WakeListener.stop` now uses `MicCapture.stop(wait = false)`, and a new capture waits ≤ 300 ms for the old one.
- `WakeService.startIfEnabled` no longer restarts a running listener on every return to home; only the setup page
  passes `reload = true` (a setting changed).
- Taps launch with the icon's screen rect as source bounds and `ActivityOptions.makeClipRevealAnimation` (the public
  open-from-icon animation Launcher3 uses without system permission; One UI's own remote animation needs
  `CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS`, signature-only). `AppItem.pressFeedback` sinks the icon on finger-down.
- **Back from an app (2026-12-19, user on APK #81: "first app opens fast, the next one needs ~1 s"):** a Home intent
  that arrives without window focus closes All apps at once (`goHome(instant)`, `AppsExpansion.closeNow`) instead of
  its 300 ms animation, as Launcher3 does; `WakeListener.start` reads the profile, loads the engine and opens the
  AudioRecord on its worker thread (it used to do the profile JSON and AudioRecord on the main thread 0.7 s after
  returning home). `LaunchTrace.resumed` logs resume/first-frame times and main-thread stalls > 48 ms for 2 s.
- 2026-12-19, #82 on the phone, screen recording (show taps): after a return home the finger was on Chrome from 0.80 s,
  the icon did not sink and no long-press menu came, Chrome opened at 1.55 s: the touch reached the launcher ~0.7 s
  late. PC was offline, so #83 makes `LaunchTrace` also write Downloads/cahangir-suret-qeydi.txt (MediaStore, no
  permission) on every onStop, and runs a main-thread watchdog for 3 s after each return: a stall > 60 ms is logged
  with the main thread's stack. "touch reached the launcher N ms after the finger" separates a busy launcher from
  the system holding the touch (gesture navigation).
- **Result of the trace file (2026-12-19, 218 lines from the S25):** after a swipe home the launcher is resumed at the
  start of the gesture, draws its first frame in 2–10 ms and is never busy (one 138 ms stall, inside the system's
  `IWindowSession.relayout2` binder call); touches reach it 0–6 ms after the finger. But window focus, and with it any
  touch, comes ~810 ms after the home intent (median of 13 returns). Touches before that are taken by One UI's gesture
  handler (One UI Home runs the swipe-home animation for every launcher). This is system-side for a third-party
  launcher; the launcher cannot shorten it. Options are the user's own phone settings (animation scales, Reduce
  animations, 3-button navigation), none verified here.
- Keyboard over home after a quick swipe out of an app (user report 2026-12-19): the launcher now clears Compose focus
  on stop (`LifecycleStartEffect` in LauncherApp) and the manifest has `stateAlwaysHidden`.
- 2026-12-19 comparison video (One UI Home vs Cahangir, same phone): One UI grows each app out of its icon; Cahangir's
  apps opened from the middle, so One UI 8 ignores `makeClipRevealAnimation` for a third-party home. Launches now use
  `ActivityOptions.makeCustomAnimation` with a generated 5×10 grid of scale-up window animations
  (res/anim/launch_from_c*_r*.xml, `LaunchAnims.nearest`), clip reveal only as fallback. Not yet seen on the phone.
  A second trace file showed window focus ~60–75 ms after a return (was ~810 ms) after the user changed phone settings.
- #86 on the phone: still no growth from the icon (user, 2026-12-19), so One UI 8 also ignores
  `makeCustomAnimation` for these launches. The launcher now draws it itself (`LaunchCard.kt`): a rounded card with the
  app's icon grows from the icon to full screen in 240 ms in the launcher window (above everything), the app is asked
  to open at 35 % (its first window takes ~60–150 ms) with only a fade-in, and the card is removed on onStop. It plays
  only when the tap opens at once (`LauncherViewModel.launchesAtOnce`: no mindful pause / Focus question), and only
  for AppItems in the main window. Folder sheets and search still use the system animation.
- #87 confirmed on the phone (user, 2026-12-19): apps now open out of the icon ("not like Samsung's, but it is there").
  Next round: the folder sheet (a Dialog) also opens through the card (rect via `positionOnScreen`), and coming back
  home plays the card in reverse, from full screen into the icon of the app opened last (within 5 min, only if that
  icon is still on screen), as a stand-in for One UI's close-into-icon, which a third-party home cannot drive.
- Measure: `adb logcat -s CahangirLaunch ActivityTaskManager` → `finger up → open request N ms`,
  `onPause took N ms`, and the system's `Displayed <app>: +N ms` (compare with the same app from One UI Home).

## 9. Build and test

Requirements: Android Studio's bundled JBR (JDK 25) or any JDK 17+. SDK Platform 37.0 and Build-Tools 36.0.0.
`local.properties` (ignored by git) must contain `sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk`.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"   # per terminal session
.\gradlew.bat assembleDebug testDebugUnitTest
.\gradlew.bat installDebug                                         # with an emulator or device attached
```
APK: `app/build/outputs/apk/debug/app-debug.apk`. Unit tests: `app/src/test/` (pure `core/config` and `core/model` logic, including theme resolution).
Release check: `.\gradlew.bat assembleRelease` (R8). Check that there are at least 500 MB free first.
CI: `.github/workflows/android-build.yml` builds the debug APK and runs tests on push to `main`,
on PRs and on manual dispatch. It also runs on `claude/**` branches, skips Markdown-only changes and keeps artifacts (`cahangir-launcher-debug-<run>`) for 14 days. Optional secret `DEBUG_KEYSTORE_BASE64` (a base64 debug keystore) gives every build the same signature so APKs install as updates.

VS Code: `.vscode/settings.json` (git-ignored, machine-local) points the Java extension at the JBR.

## 10. Rules for future Claude Code sessions

1. `git pull` first. GitHub is the source of truth, and work happens on two computers (university and home).
2. Never commit `local.properties`, keystores, tokens, API keys, passwords or build outputs.
3. Never put Cahangir backend admin tokens or any secret in the app. Never modify the backend project.
4. Ask before installing software, changing system or global settings or env vars, destructive git
   operations, pushing, paid services or using credentials. Report what will be committed before pushing.
5. Don't jump phases. Keep Focus Mode claims honest. No `QUERY_ALL_PACKAGES` without justification.
6. No new dependency without a clear reason. Prefer platform APIs.
7. Never claim a build, test or performance result that wasn't actually observed.
8. Never change the user's default launcher.
9. Keep this file current: status, decisions, known problems, next tasks.

## 11. Known problems and verification log

- Compose pinned at 1.12.1 because Compose 1.13 needs compileSdk 37.1 (see §3).
- Debug APK is about 34 MB (unminified, includes Compose tooling). Release uses R8 and resource shrinking.
- Focus sessions end silently: there's no notification or alarm at the end yet (Phase 3).
- Home modules are moved and resized by dragging in edit mode (`HomeGrid`). Dock and Applications Panel apps are still
  reordered with up/down buttons in their editor sections.
- In All apps, an app can be dragged onto another app (new folder), onto a folder, onto Games, or between apps; arrange
  mode (tap-to-place) still works. Apps drag from All apps onto the panel/dock; folders are put on the panel/dock from
  the folder's menu (not by drag yet).
- Notification batching can't stop the first sound: Android plays it before the listener can cancel. The page offers
  a button to set the app to Silent in Android's own settings.
- No favorites or recent apps yet.
- Cahangir integration not verified on a device: Keystore vault, SQLite DAO, JobScheduler, alarms, notifications and
  Rhino on ART are compiled and (for the pure parts) unit-tested, but never run on Android. No emulator was available.
- The Windows CahangirAI app still alerts for every reminder (no ownership there yet), so a reminder owned by this
  phone can alert on Windows too while that app runs.
- Server device list still has the old app's device (`sm-s931b_29f27271`) and a stale `sm-s931b_604615b9`; they are
  harmless (no reminder is assigned to them). Revoke them from Devices only with the user's OK.
- Release APK grew from 3.11 MB to 4.49 MB with Rhino (keep rules keep its whole runtime package).
- **Flight Mode (2026-12-01):** `core/flight` + `data/flight` + `feature/flight`, see docs/FLIGHT_MODE.md. Copilot's contract
  fixtures live in `app/src/test/resources/copilot/` (copied unchanged from cahangir-copilot `docs/api/fixtures`). Flight
  Mode uses fixed cockpit colours (`FlightColors`, shared with Copilot's desktop) instead of the launcher theme. Strings in
  `res/values/strings_flight.xml`. Release APK 4.88 MB unsigned.
- Unmerged branches `feature/launcher-gestures-dates` → `feature/timetable` → `wip/depth-transition-tools` (2026-12-01) touch
  `Hubs.kt`, `LauncherApp.kt`, `LauncherViewModel.kt` and `strings.xml`; Flight Mode changes those files only by a few lines
  (Hub.Flight, the overlay, two menu strings), so merging should need at most small manual conflict fixes.
- Robolectric screenshots don't redraw after a simulated tap; interactive states were verified via the semantics tree.
- Swipe up → All apps is detected by a drag gesture on the home screen plus a nested-scroll connection (for modules
  that scroll). It hasn't been recorded as verified on the S25 yet.
- Focus has no session history yet, and no end-of-session notification.
- One instance per module type. Multiple instances need per-instance configs (Milestone 5).
- The adaptive theme falls back to Midnight Navy when the wallpaper provides no colors.
- The AVD is named `Medium_Phone_API_37.0`, not `Medium_Phone`.
- C: on the university PC is nearly full. A build uses about 170 MB (`app/build`), and the disk ran out once
  during `assembleRelease`. The emulator can't run there. Don't delete anything on that PC without asking.

### QR approval integration (2026-12-04, branch `integration/qr-pairing`)
- `integration/qr-pairing` = `feature/timetable` (`a6331a6`, what the S25 runs: timetable, gestures, reminders) + PR #8
  (`7f21add`, QR device approval). Merge commit `cca8559`; only conflicts: two independent dependency lines (ML Kit text
  recognition, Google code scanner), both kept. Diff vs `feature/timetable` = exactly PR #8's 20 files (+959/−13).
- Contract: `docs/contract/launcher-contract.json`, the test copy and CahangirAI PR #7 (`43e93c5`) are byte-identical
  (SHA-256 `ef475803…`).
- Tests (this PC, JDK 21, Gradle cache `C:\Users\user\.gradle-cahangir`): 179/179 — 177 unit + the 2 live tests
  (`OwnerApprovalIntegrationTest`, `SyncIntegrationTest`) against a DISPOSABLE local CahangirAI 4.2.0 / schema 5 started from
  PR #7 (temp data dir, test owner created only there). CahangirAI PR #7 backend suite: 106/106. Copilot PR #1 live
  registration test against the same disposable server: passed.
- APK `E:\CAHANGIR\builds\2026-12-04-qr-integration\cahangir-launcher-0.1.0-qr-cca8559-debug.apk`
  (versionCode 1, 0.1.0, debug, v2-signed by `e4bfb6f3…e514` = the key of the S25 install of 2026-12-01 18:38, verified
  live 2026-12-04). Permissions identical to the installed APK (no CAMERA: the scanner runs in Play services).
- **Installed on the S25 2026-12-04 15:23** (in place, procedure below). Production runs **4.2.0 / schema 5** since
  16:48; the **real QR approval worked** 17:00: the S25 approved Copilot `copilot-e676a9e6f9d3` (`devices.read`), and the
  phone keeps syncing with its existing token (`launcher-sm-s931b-1940f54a`, legacy full scopes).
- PR #8 merged to `main` (`56acdfa`). This file's branch `release/s25-installed-2026-12-04` = the installed source
  (`cca8559`, identical code) merged with `main`; it brings #6/#7 (gestures, yearly reminders, timetable, crash fix) to
  `main`. CI on `integration/qr-pairing` (`7280239`, build + unit tests): green.
- Not on `main`, not installed: `feature/apps-panel-design` (One UI depth transition, Tools hub, Applications redesign;
  197 unit tests, NOT verified on the device), `claude/cahangir-flight-desktop-qeae2y` (Flight Mode client for Copilot's
  local API, not device-tested). Ecosystem overview: `CahangirAI/docs/ECOSYSTEM.md`.
- No release signing key exists (every install so far was debug-signed). The `gradle-9.x.keystore` files in
  `recovery-20261130\private-signing-backup` are Gradle configuration-cache secret-key stores (435 bytes, no certificate),
  NOT APK signing keys.

### Safe S25 update procedure (do not uninstall, do not clear data)
1. Connect the S25; `adb devices` lists `RFGL80ANT0K`.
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

### S25 update 2026-12-04 15:23: QR-only build installed (procedure above, all checks passed)
- Installed = pulled base.apk: cert `e4bfb6f3…e514`, same as the QR APK (SHA-256 `E43C11C1…7C26`); package, versionCode 1,
  versionName 0.1.0 and the permission list identical. `install -r` Success; firstInstallTime unchanged (in place).
- Backup `E:\CAHANGIR\builds\2026-12-04-s25-update\backup-pre-qr.tar` (111 KB) verified usable: extracted,
  SQLite integrity ok, 14 rows (2 tasks, 10 reminders, 2 plan blocks), 0 pending, 0 sync errors, config JSON parses.
- After: launcher runs, no crash in the crash buffer, home layout intact (screenshot `after-home.png`), same 14 row ids,
  0 pending; Dec 7 00:00 yearly reminder still exact (`window=0`, `exactAllowReason=permission`), SCHEDULE_EXACT_ALARM allow.
- At install time the server was unreachable from the phone (already before the update, last sync 2026-12-03 17:42):
  the active VPN was "Athena" (`com.kin.athena`) and Android runs one VPN at a time. The user switched to Tailscale
  (phone `100.89.226.106`); afterwards a forced sync reached production 4.2.0 at 16:58 with the existing token, and the
  real QR approval of Copilot worked at 17:00. If sync stops again, check that Tailscale (not another VPN) is active.

### Verification log
- 2026-12-12 (cloud session, calendar Plan / All apps / Workspace / widgets): `testDebugUnitTest assembleDebug
  assembleRelease` **succeeded**: 248 tests, 0 failed, 4 skipped (live). New: `PlanCalendarTest`, `PlanScreenTest`
  (Robolectric), `WidgetGridTest`, `CahangirMenuTest.moreListsOnlyWhatTheWorkspaceLacks`. Temporary renders (not
  committed) of Plan (Agenda, Day) and All apps (grid, ⋮, Layout) found and fixed: wrapped hour labels, the now line past
  the edge, the month too tall in Day view (now folded to the week), a see-through menu, unaligned sort rows, a too-dark
  search pill. Not rendered: the Workspace tiles, a real widget (Robolectric has no widget providers). Release APK 6.17 MB;
  no new permission (still no BIND_APPWIDGET). **No device.** Device checklist: Plan (swipe months, fold, Day view, + opens
  the command sheet), All apps ⋮ and Layout, Workspace tiles, a resizable widget (e.g. Clock/Calendar) resized to its
  limits, a fixed-size widget that refuses to resize, widgets after a reboot.
- 2026-12-12 (cloud session, join invites): launcher `testDebugUnitTest assembleDebug assembleRelease` **succeeded**:
  232 tests, 0 failed, 4 skipped (live). Against a DISPOSABLE local CahangirAI 4.3.0 (temp data dir, test owner, stopped
  and deleted afterwards): `SelfPairingTest.liveOneScanJoinWithAnInvite` (owner invite → join QR → parse → redeem with an
  ECDSA P-256 key → whoami; status "used" with the name; second redeem refused; cancel), the QR-request live test,
  `OwnerApprovalIntegrationTest` and `SyncIntegrationTest` **passed**. A temporary render of the invite popup decoded
  back to the exact join link with ZXing. CahangirAI: pytest 167 passed, migration rehearsal 4.2.0 → 4.3.0 15/15.
  Release APK 6.09 MB. **No device, nothing deployed.** One-scan needs 4.3.0 on the server; with 4.2.0 the fallback is
  two scans. Device checklist: S25 › Add a device › Invite a phone → sign in → QR; second phone › Devices › Scan invite
  → Join → Connected on both; expiry after 3 min; Cancel closes and cancels; a random QR is refused with a message.
- 2026-12-11 (cloud session, QR join): `testDebugUnitTest assembleDebug assembleRelease` **succeeded**: 220 tests, 0 failed,
  3 skipped (live). With a DISPOSABLE local CahangirAI 4.3.0 (temp data dir, test owner, stopped afterwards; the pairing
  endpoints are those of 4.2.0): `SelfPairingTest.liveJoinApprovedByAnotherLauncher` (ECDSA P-256 request → another
  launcher's owner session inspects/approves → claim → token → whoami/capabilities; second claim = consumed),
  `OwnerApprovalIntegrationTest` and `SyncIntegrationTest` **passed**. CahangirAI pytest 156 passed (new
  `test_launcher_self_pairing_with_ecdsa_key`). Release APK 6.05 MB. **No device, nothing deployed.** Device checklist:
  a second phone (or the S25 after Unpair › keep data) opens Devices → its QR popup; the S25 scans it via Add a device →
  sign in → approve → the other phone shows Connected and syncs; expiry after 2 min; Not now / Back; wrong address.
- 2026-12-11 (cloud session, glass QR popup): `testDebugUnitTest assembleDebug assembleRelease` **succeeded**: 206 tests,
  0 failed, 2 skipped (live); `ScanPromptTest` 8/8 (open, Back closes the popup before Devices' Back, Open scanner /
  Paste link / Not now / scrim, reopen, 320×470 px screen). Release APK 5.99 MB unsigned. Merged release manifest: no
  CAMERA, no RECORD_AUDIO. A temporary Robolectric render (not committed) found narrow keys in the weighted row
  (fixed: `Keycap(fill)`), a sparse QR glyph and a hard-edged beam glow (fixed). **No device, nothing deployed.**
  Device checklist: Devices › Scan QR code → popup on the real wallpaper (blur behind on One UI), Open scanner →
  Google scanner → Copilot's QR → owner sign-in → approve; Back with the popup open; Not now; TalkBack.
- 2026-12-10 (cloud session, master directive): launcher `testDebugUnitTest assembleDebug assembleRelease` **succeeded**:
  198 tests, 0 failed, 2 skipped (live). Release APK 5.95 MB. Merged manifest: no RECORD_AUDIO, no QUERY_ALL_PACKAGES, no
  BIND_APPWIDGET. A temporary Robolectric render (not committed) of the Today ribbon, flags, SavedMark and Keycaps found
  hollow busy slabs (fixed: solid). CahangirAI: pytest 155 passed, node 52 passed, migration rehearsal 4.2.0 → 4.3.0 15/15.
  **No device, no emulator, nothing deployed.** Device checklist: Workspace on the real wallpaper; command sheet text + mic
  (Samsung recognizer in Azerbaijani); offline preview → save on phone → sync after the server upgrade; widgets (bind dialog,
  a configurable widget, reorder, remove, reboot); 2–3 home screens scroll with the dock fixed; swipe up at the bottom and
  down at the top; Sources (needs 4.3.0).
- 2026-11-23 (university/dev PC): `assembleDebug testDebugUnitTest` **succeeded**. 13/13 unit tests pass.
- 2026-11-23: emulator verification **NOT done**. The emulator refused to start with
  "not enough disk space" because C: had only 0.7 GB free. Still pending: app start, HOME chooser
  listing, wallpaper visibility, drawer, launching, settings persistence, crash check (logcat) and
  performance numbers.
- 2026-11-23 (Milestones 1 and 2): `assembleDebug testDebugUnitTest` **succeeded**. 35/35 unit tests pass (re-run with `--rerun` before the first commit).
  `assembleRelease` (R8 + kotlinx-serialization) **succeeded**: the unsigned release APK is 2.67 MB; the debug APK is 31.9 MB.
- 2026-11-24 (cloud session, Milestone 3): `assembleDebug testDebugUnitTest assembleRelease` **succeeded** with
  `--rerun-tasks`. 57/57 unit tests pass (59 after the 3D glass pass the same day). Release APK (unsigned) is 2.91 MB. Home, Applications (open and halfway through the
  transition), the editor with a 10-app dock, and Light Mist on a dark wallpaper were rendered with Robolectric native
  graphics (a temporary harness, not committed). Icons were placeholders because Robolectric has no installed apps. That pass found and
  fixed: home text ghosting through overlays, the editor title wrapping, and dark wallpaper text on Light Mist.
- 2026-11-24 (university PC): commit `a058f8a` (from branch `claude/vibrant-cray-sljmq4`) fast-forwarded into `main`.
  `assembleDebug testDebugUnitTest --rerun` **succeeded**. **66/66** unit tests pass.
- 2026-11-24 (Galaxy S25, SM-S931B, Android 17 / One UI 9): the user's debug build of this code was installed and opened
  as a normal app (One UI Home stays the default). It starts (hot start 70 ms), Applications and the Home Editor open,
  and there are no crash-buffer entries. Debug-build memory ≈ 190–200 MB PSS, of which Graphics ≈ 90 MB (main optimization
  target; re-measure on release). Six columns in Applications truncate many labels. Device audit notes are outside the repo,
  in `C:\Users\User\CahangirDeviceAudit` (privacy-guarded `snap.ps1`; ADB works only outside the Claude Code sandbox).
- 2026-11-24 (device-audit improvements, tested on the S25 as a normal app): One UI-style long-press card
  (name + ⓘ, the app's own shortcuts via `LauncherApps.getShortcuts` (only shown while Cahangir is the default home app),
  placement actions, Hide/Uninstall icon row; Uninstall opens the **system** confirmation via `ACTION_DELETE` +
  `REQUEST_DELETE_PACKAGES` (normal permission) and is hidden for non-updated system apps); Applications search moved
  to the bottom (thumb reach, rides above the keyboard). 66/66 tests pass. On device: cold start 273 ms (debug), All apps
  shows 4 auto columns, the card renders, Uninstall showed "Uninstall this app?" and was cancelled, no crash-buffer entries.
  Note: CI and local builds use different debug keys, so switching between them needs an uninstall (settings reset).
- 2026-11-24 (round 2, on the S25 as a normal app): home grid renders; Tools opens; Edit layout shows grid
  dots, frames and handles; resizing the assistant to 2×1 and moving it right worked and persisted after Save;
  All apps shows a Games tile (11 games) and a Games chip; dragging Aves onto Bakcell created "Folder" with both;
  Settings page and single-category Clock editor open; no crash-buffer entries. 82/82 unit tests pass.
- 2026-11-27 (cloud session, Phase 0 of the redesign): branch `feature/cahangir-launcher-redesign` created from
  `origin/main` at `c5a70d8`. `testDebugUnitTest assembleDebug --rerun-tasks` **succeeded**: **82/82** unit tests pass
  (22 classes, 0 skipped); debug APK 34.4 MB. No device or emulator was available in that environment.
- 2026-11-27 (cloud session, redesign Phase 2): `testDebugUnitTest assembleDebug --rerun-tasks` **succeeded**:
  **99/99** unit tests pass (27 classes); debug APK 34.6 MB. The merged debug manifest has no `RECORD_AUDIO` and no
  `INTERNET`; its permissions are `REQUEST_DELETE_PACKAGES` and AndroidX Core's app-private
  `com.cahangir.launcher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (added by the library, not by this phase). The capsule (1, 2 and 4 columns), the home screen with the new defaults, the Cahangir menu, an info
  page and the voice panel were rendered with a temporary Robolectric harness (not committed). Its semantics checks
  found 7 separate click targets across the three capsule widths, the two TalkBack actions on the one-column logo,
  and no enabled target in edit mode. The render found and fixed: "Assistant" truncated at 2 columns, and menu
  titles squeezed by the status chip. No device was available.
- 2026-11-28 (cloud session, CahangirAI integration): `testDebugUnitTest assembleDebug assembleRelease` **succeeded**:
  138 unit tests pass (35 classes, 1 skipped = live test). `SyncIntegrationTest` against a real local CahangirAI backend
  **passed** (offline edits, ownership, duplicate push, two-device edits, delete vs edit, rejection, rotation, unpair,
  1,200-row batch). All 33 planner fixtures equal Node's output on Rhino. Release APK 4.49 MB unsigned. No device.
- 2026-11-29 (Galaxy S25, Android 17, backend 4.1.0 on Debian): `main` (`a3b035c`) debug build installed (signed with the
  university PC's debug key `930b216c…`; older builds used other keys, so this needed one uninstall). **Pairing crashed**:
  `SecurityException: ACCESS_NETWORK_STATE required for jobs with a connectivity constraint` (SyncScheduler). Fixed by
  declaring `ACCESS_NETWORK_STATE` (normal permission). With the fix, verified on the device: pairing with a single-use code,
  Keystore vault (no plaintext), task create/complete/delete, reminder create/Done/delete, offline create → sync ~35 s after
  reconnect, reminder alarm + notification (inexact without "Alarms & reminders": due 14:09, shown 14:13), Done from the
  notification, ownership switch (alarm + `notify_devices` follow it), unpair-keep-data and re-pair. AI chat: clean 503
  message (no free provider). Not tested: snooze, reboot/time-zone re-arm, "Understand", New token.
- 2026-11-29 (S25, branch `fix/app-identity-folders`): two Applications defects reproduced and fixed on the device.
  (1) Icons/names mixed up after moves: `AppIcon` used `produceState(cached, key) { if (value == null) ... }`, which keeps
  the previous app's bitmap when a slot is reused; now `rememberLoadedFor` (state scoped to the key) plus `key(...)` on every
  per-app cell. Guarded by `AppIdentityTest` (Robolectric + Compose UI test, test-only deps). (2) Folders "did not open":
  `OverlaySurface` is a Column, so the folder sheet (a second child after a fillMaxSize Column) got 0 px height; it now
  overlays inside a Box (`FolderOverlay`). Verified on the S25: create (drag Bixby onto Bolt), open, close, reopen, survives an
  app update/restart, delete puts the apps back; icons matched labels after every move. 142 unit tests pass.
  Rule: never add an overlay as a sibling inside `OverlaySurface`/a Column; wrap content and overlay in a Box.
- 2026-11-29 (S25, launcher only; old app uninstalled): branch `feature/plan-complete` (alarm + schedule engine + launcher-only
  reminders + Plan completion). 160 unit tests pass (1 skipped = live server). **Verified on the device:** reminder edit re-arms
  AlarmManager to the exact new minute; the alarm rang on time with ONE notification and ONE `USAGE_ALARM` player (launcher only);
  Snooze 10 min stopped sound/service and re-armed (+10 min), server `done=0`; Delete cancelled the pending alarm and synced
  `deleted=1`; unassigned "Fokus" shows "Notifies on this phone (default)" and fired no stale alert; "Understand" created tasks
  with duration/deadline/priority; Make plan → explained, split, deadline-respecting preview; Save, Undo, re-plan; completing a
  task removed its session at once; "Update plan" banner; re-plan said "Nothing to change" (no duplicates; deterministic block ids
  on the server); plan_blocks synced. Fixed after the device run: free time today, session actions by state, Sunday→Monday
  sessions shown as unplanned.
- **Device checklist for the next S25 session (resume here):** install `main` with `adb install -r` (never uninstall/clear);
  Plan: "Busy then, move it" shows Moved old→new; Week tab; task edit (deadline change → Update plan → moved diff); Tasks/Plan
  look on the real wallpaper. Alarm: lock-screen full-screen alarm; notification can't be swiped away / alarm keeps ringing;
  two reminders one minute apart; reboot with a pending alarm (needs the user's OK to reboot); time-zone change re-arm;
  notification permission denied → honest fallback; exact-alarm access revoked → inexact + status text. Delete server test
  tasks "CGTEST essay"/"CGTEST read chapter" from the app afterwards.
- **Device checklist (still pending):**
  - Cahangir: pair with a pairing code; tasks/reminders offline then sync; a reminder alert on time (with and without
    "Alarms & reminders"), after reboot and after a time-zone change; Done/Snooze from the notification; notification
    permission denial; unpair removes alerts; "Understand" speed on first use; chat errors without AI providers
  - Phase 2 on the S25: capsule taps (logo / label / mic never trigger each other), menu stagger, Back order through
    menu → Settings/info pages, TalkBack actions on the one-column logo, labels hidden after the upgrade, Dock height
  - app shortcuts in the long-press card once Cahangir is the default home app
  - the panel tile expands into Applications and Back collapses into the panel; swipe up still works
  - first-run panel suggestion picks sensible default apps on One UI
  - category chips show One UI's category names; hide/unhide works; Newest sort
  - All apps pages swipe smoothly; folders create/rename/delete; arrange mode across pages; memory with many apps
  - the 3D glass (sheen, rim, contact shadow) looks right on the real wallpaper at Glass depth 0 %, 100 % and 150 %
  - launcher starts; the HOME chooser lists Cahangir; the wallpaper is visible
  - the drawer opens and apps launch
  - the editor opens from the top-right button and from a long-press on home
  - every clock and dock control previews live
  - Save persists across a restart; Cancel and Undo/Redo work
  - Back while editing asks before discarding; no app launches while editing
  - a 10-app dock wraps into rows
  - all 7 theme presets are readable on the real wallpaper
  - system fonts look right on One UI
  - logcat is clean
