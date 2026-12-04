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

## 2. Current status

### Requirements status (audit 2026-12-01; "device" = verified on the S25, "unit" = automated tests only, "code" = written, not tested)
| Area | Status | Notes |
|---|---|---|
| One Android app (old `com.cahangir.assistant` removed) | DONE (device) | unassigned reminders alert in the launcher (`LegacyApp` guard) |
| Pairing, sync v2, offline queue, Keystore vault | DONE (device) | |
| Tasks: create / edit / complete / delete | DONE (device) | edit dialog: title, deadline, priority, estimate |
| Reminders: create / edit / delete / snooze, single alert, ownership | DONE (device) | |
| Persistent alarm: ring, Stop, Snooze, over lock screen | PARTIAL | device: ring, Stop, Snooze, lock screen (17:25 run). Missing on device: notification swipe, 2 close alarms, reboot, time-zone, permission denial |
| Task start / end / completion alerts | NOT STARTED | sessions have no start/end notification yet |
| Yearly reminders, birthdays/anniversaries at 00:00 | DONE (device) | special-date manager page: NOT STARTED (low priority per user) |
| Planner engine (priority, deadline, deps, breaks, capacity, replan, undo, no duplicates) | DONE (unit + device) | 41 planner tests, 47 fixtures |
| Plan page (preview diff, undo, banner, session actions) | PARTIAL | device-tested except "Busy then, move it" and Week tab |
| Planner NLU (az/en) | PARTIAL | rule-based parse works; no "what should I do today?" answers, no plan commands from text |
| Timetable OCR + Timetable page + version diff + planner fixed events | PARTIAL (unit) | `a6331a6`: ML Kit OCR, `Timetable.parse` (unit-tested), diff, 5 local versions, weekly events. Not run on the S25 with the user's real photo yet (user will provide it). Missing: per-field OCR source/confidence shown to the user |
| Home ↔ Applications finger-driven | PARTIAL | 2026-12-01: rebuilt as the One UI depth transition (`DepthMotion`, direction-aware: swipe down / up from Applications each move the right way; cancel/reverse). Unit-tested; see §11 for device status |
| Home swipe down → notification shade | DONE (device) | re-checked 2026-12-01 on the S25 (focus → NotificationShade) |
| Applications cross-page drag crash ("Cannot round NaN value") | DONE (device) | fixed in `a6331a6`; 2026-12-01: 5 cross-page variants on the S25, no crash; dropbox has no crash after the fix was installed |
| Full S25 UI/UX audit + redesign (fewer words, unified buttons) | NOT STARTED | |
| Home + Tools customization (reorder, hide/restore, persistent) | PARTIAL | home modules: drag/resize/hide exist; Tools entries are not reorderable/hideable |
| Native widgets (AppWidgetHost) | NOT STARTED | |
| Daily Briefing, Knowledge Base, Automation, Analytics, File Search | NOT STARTED | Memory page is read-only |
| Azerbaijani voice (STT/TTS) | NOT STARTED | voice panel is an honest "unavailable" page |
| Windows companion | NOT STARTED | contract-first, after Android + backend |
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

**RESUME POINT (2026-12-01):** see "Checkpoint 2026-12-01" at the end of §11 — exact state of every open task.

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
- **Version:** 0.1.0 (versionCode 1); not bumped yet.

### Completed milestones
- Phase 0: toolchain verified, architecture chosen (see §4, §5).
- Phase 1: HOME launcher, live wallpaper window, app drawer with search, launching,
  persistent configurable dock, modular home (enable/disable/reorder), DataStore settings,
  Focus Mode foundation, assistant shortcut + integration boundary, CI workflow, unit tests.

- Spec Milestones 1 and 2: `LauncherConfig` document, theme presets and tokens, Home Editor
  (live preview, undo/redo, save/cancel), clock customization engine, dock with 1–10 apps.
- Spec Milestone 3 (+ design refresh): see docs/ROADMAP.md §3.

### Next tasks (in order)
0. On the S25: Devices › Add a device: scan Copilot's QR (and a portal-made test request), owner sign-in with 2FA,
   approve/reject, expired code, Back during review, TalkBack on the review screen; Play services scanner download.
1. Finish the S25 checklist in §11 (as the *default* home: app shortcuts, Home key behaviour), including the
   Cahangir integration items (pairing, alarms, notifications, Rhino speed on first use).
   Then: ownership in the Windows CahangirAI app; measure Rhino on a low-memory phone (fallback candidate:
   androidx.javascriptengine).
2. Next from the device audit: drag between dock / panel / All apps, drag inside open folders, notification
   badges (opt-in NotificationListener), themed monochrome icons, Graphics-memory pass on a release build.
3. Milestones 5–8 as listed in docs/ROADMAP.md (full Applications and folders, drag-and-drop and profiles,
   gestures and Quick Panel, Focus and assistant, performance and accessibility on the S25).
   Focus enforcement stays honest: **no AccessibilityService blocking, no Device Owner**.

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
├── feature/hub/             Hubs.kt: ToolsSheet (top-right Tools hub) and SettingsPage (category list)
├── feature/cahangir/        CahangirMenu.kt (menu sheet, info page), CahangirViewModel (Cahangir data/UI state, separate from
│                            LauncherViewModel), TasksPage, ConnectionPages (Devices, Status, Memory), CahangirWidgets
├── assistant/               AssistantPanel (chat through the server's AI router) + VoicePanel (voice-unavailable state)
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
- **Runtime prefs** (DataStore Preferences): `focus_active_until`, `focus_paused_remaining`, `focus_distracting_packages`. The 0.1.0 keys
  `home_modules`, `dock_apps`, `dock_size` and `dock_initialized` are imported once by `LegacyImport` and then deleted.
- **Home grid:** every module has `col/row/colSpan/rowSpan` (cells). `HomeGrid.place` (run by `sanitized()`) keeps
  valid positions, repairs overlaps and places new/old-config modules in the first free space; per-type size limits
  in `HomeGrid.spec`. Edit-mode gestures read the *current* module via `rememberUpdatedState` (stale captures broke
  move-after-resize once). The resize handle uses `systemGestureExclusion()`: near the right edge, One UI's Back
  gesture otherwise steals the drag (seen on the S25).
- **Tools / Settings / Cahangir menu:** `Hub` (`None/Tools/Settings/Cahangir/CahangirInfo`) is the top of a hub-page stack
  in the ViewModel; Back pops one page (see Back order above).
- **Assistant capsule:** `AssistantModule` in `HomeModules.kt`; `AssistantCapsule.layoutFor(colSpan)` = `LOGO_ONLY` at one
  column, else `FULL`. The capsule container is not clickable; each target is its own ≥ 48 dp button, disabled in edit mode.
- **Cahangir menu honesty:** `CahangirMenu.availability` — only AI Assistant (offline chat) and Settings lead to working
  screens; every other entry opens its explanation page. Voice always leads to `VoicePanel` (unit-tested). No networking,
  no microphone APIs, no `RECORD_AUDIO`.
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
- **Home ↔ Applications transition (`AppsExpansion` + `DepthMotion`, measured on One UI 2026-12-01):** two modes.
  (1) *Depth* (swipes and buttons): Home recedes (moves with the finger, scale → 0.92, gone by 55 %), Applications comes
  forward from the other side (scale 0.92 → 1, offset 10 % of the height, fades in from 25 %), the surface dims linearly.
  `travel` (+1 = Applications below, -1 = above) is set from the finger: a swipe up on home and a swipe down in Applications
  use +1, a swipe up in Applications uses -1, so the motion always matches the gesture. Never one fixed "rise" again.
  (2) *Panel reveal* (tap the panel's All apps tile): a rounded clip grows from the panel's bounds. A swipe always closes
  with Depth. All of it is draw-phase only (`graphicsLayer`); the wallpaper never moves.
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
    SCHEDULE_EXACT_ALARM (never requested automatically). No RECORD_AUDIO, no USE_EXACT_ALARM, no foreground service.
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
Levels: `Card`, `Raised` (tiles, All apps, chips), `Solid`. Apply `glass()` *before* `clip(shape)`. Strength = `ThemeConfig.glassDepth`
(0–1.5, editor "Glass depth (3D)"). Pressed cards/tiles sink slightly (`pressDepth`, 140 ms one-shot, draw phase only).
Dark-glass presets become denser (≥ 80 %) on wallpapers that report themselves bright, so light text keeps its contrast.
Components: `GlassCard`, `IconTile`, `SectionHeader`, `ChoiceChip`, `OutlinePill`, `PillButton`, `Monogram`, `EmptyState`,
`CahangirTextField`, `MenuRow` (icon tile, title, subtitle, status under the text, chevron), `StatusChip`. The layout reference is the Figma Make mockup the user supplied on 2026-11-24 (not in the repo).
**The user's own system wallpaper is the background. Never ship or use the mockup's background photo.**
Overlays (drawer, settings, focus) are 84–93 % navy so the wallpaper still shows faintly.
Text on the wallpaper gets a soft shadow (`onWallpaper`). Avoid neon, cyan glow, heavy blur,
many accents, continuous animations. Panel transitions are short one-shot fades and slides (≤ 220 ms); the one
longer transition is the 300 ms Applications expansion (`Motion.EXPAND`).

## 7. Android limitations (be honest)

- **Focus Mode does not block apps.** Android has no public API for a normal app to prevent other
  apps from launching. During a session, Cahangir only asks for confirmation before opening
  *distracting* apps from this launcher. The UI states this explicitly. Never claim otherwise.
- `UsageStatsManager` only reports usage (needs the special Usage Access grant) and cannot block.
- No undocumented AccessibilityService tricks and no bypassing of security restrictions.
- Swipe down on home opens the notification shade via `StatusBarManager.expandNotificationsPanel` called reflectively with the
  normal `EXPAND_STATUS_BAR` permission (`SystemActions.expandNotifications`); it returns false if a future Android refuses it.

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
  mode (tap-to-place) still works. There is no drag between dock, panel and All apps, and folders can't be put on the
  home panel or dock.
- No favorites or recent apps yet.
- Cahangir integration not verified on a device: Keystore vault, SQLite DAO, JobScheduler, alarms, notifications and
  Rhino on ART are compiled and (for the pure parts) unit-tested, but never run on Android. No emulator was available.
- The Windows CahangirAI app still alerts for every reminder (no ownership there yet), so a reminder owned by this
  phone can alert on Windows too while that app runs.
- Server device list still has the old app's device (`sm-s931b_29f27271`) and a stale `sm-s931b_604615b9`; they are
  harmless (no reminder is assigned to them). Revoke them from Devices only with the user's OK.
- Release APK grew from 3.11 MB to 4.49 MB with Rhino (keep rules keep its whole runtime package).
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
- APK `C:\Users\user\CahangirBuilds\2026-12-04-qr-integration\cahangir-launcher-0.1.0-qr-cca8559-debug.apk`
  (versionCode 1, 0.1.0, debug, v2-signed by `e4bfb6f3…e514` = the key of the S25 install of 2026-12-01 18:38, verified
  live 2026-12-04). Permissions identical to the installed APK (no CAMERA: the scanner runs in Play services).
- NOT installed on the S25 yet. Production runs 4.1.0 / schema 3: QR approval shows "server too old" (404) until 4.2.0 is
  deployed; pairing, sync, reminders are unaffected.
- No release signing key exists (every install so far was debug-signed). The `gradle-9.x.keystore` files in
  `recovery-20261130\private-signing-backup` are Gradle configuration-cache secret-key stores (435 bytes, no certificate),
  NOT APK signing keys.

### Apps panel design (2026-12-04, branch `feature/apps-panel-design` = `integration/qr-pairing` + design)
- Commits: `a27d836` (One UI depth transition both directions, arrangeable Tools hub), `c557e89` (Apps Panel grows into
  Applications on swipe; minimal Applications top bar: filters + one Sort/Arrange/Settings menu, no title/count/back
  button; slim centred search pill that widens while typing), `a22ebdc` (no -0.0 offsets).
- Build + tests (low-memory config, Roblox was running on the PC): 197 tests, 0 failures, 2 skipped (live). APK
  `C:\Users\user\CahangirBuilds\2026-12-04-apps-panel-design\cahangir-launcher-0.1.0-design-debug.apk`
  (same certificate `e4bfb6f3…e514`, identical permissions).
- NOT verified visually or on the S25. First device checks: system Back closes Applications (the on-screen back arrow is
  gone); swipe up on home grows the panel into Applications and follows the finger; swipe down AND up in Applications
  close it in the finger's direction; cancel mid-gesture; Tools › Arrange (move / hide / restore / reset) persists after
  a restart; search pill widens and the keyboard does not cover it; drag an app across pages and into a folder.

### Safe S25 update procedure (do not uninstall, do not clear data)
1. Connect the S25; `adb devices` lists `RFGL80ANT0K`.
2. Confirm the installed certificate is still `e4bfb6f3…e514`: pull `pm path com.cahangir.launcher` and run
   `apksigner verify --print-certs` (if it differs: STOP, an update would require an uninstall).
3. Back up app data first: `adb exec-out run-as com.cahangir.launcher tar -cf - databases files shared_prefs > backup.tar`
   (keep it on C:).
4. Check Tasks & Reminders shows no "waiting to sync" (nothing only on the phone).
5. `adb install -r <apk>` (QR-only build first, the design build after its device checks; both are versionCode 1, so
   `-r` replaces in place). Never `uninstall`, never `pm clear`.
6. Open the launcher: layout, folders, Tasks, reminders present; Devices shows "Connected"; `dumpsys alarm` still has
   the next yearly reminder as exact (`window=0`).
7. Rollback if something is wrong: `adb install -r` the previous APK
   (`C:\Users\user\CahangirBuilds\2026-12-04-qr-integration\...` or the 2026-12-01 interim build); same key, same data.

### S25 update 2026-12-04 15:23: QR-only build installed (procedure above, all checks passed)
- Installed = pulled base.apk: cert `e4bfb6f3…e514`, same as the QR APK (SHA-256 `E43C11C1…7C26`); package, versionCode 1,
  versionName 0.1.0 and the permission list identical. `install -r` Success; firstInstallTime unchanged (in place).
- Backup `C:\Users\user\CahangirBuilds\2026-12-04-s25-update\backup-pre-qr.tar` (111 KB) verified usable: extracted,
  SQLite integrity ok, 14 rows (2 tasks, 10 reminders, 2 plan blocks), 0 pending, 0 sync errors, config JSON parses.
- After: launcher runs, no crash in the crash buffer, home layout intact (screenshot `after-home.png`), same 14 row ids,
  0 pending; Dec 7 00:00 yearly reminder still exact (`window=0`, `exactAllowReason=permission`), SCHEDULE_EXACT_ALARM allow.
- NOT verified: the Devices "Connected" state. The server is unreachable from the phone, and this was already true before
  the update (last sync 2026-12-03 17:42). The phone has no Tailscale address because the active VPN is
  "Athena" (`com.kin.athena`); Android runs one VPN at a time. Port 100.114.91.32:8000 timed out from the phone. The user
  must switch the VPN to Tailscale (not changed by Claude). The QR pairing flow on the device is not yet exercised either.

### Verification log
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

### Checkpoint 2026-12-01 (new drive E:\CAHANGIR; resume here)
Machine setup on this PC: JDK `E:\Android\jdk-21`, SDK `E:\Android\Sdk` (platform 37.0, build-tools 36.0.0), adb
`E:\Android\Sdk\platform-tools\adb.exe`, `GRADLE_USER_HOME=E:\gradle-home`, `local.properties` → `sdk.dir=E\:/Android/Sdk`.
Build: `JAVA_HOME=/e/Android/jdk-21 GRADLE_USER_HOME=/e/gradle-home ./gradlew testDebugUnitTest assembleDebug` (Git Bash).
`gh` is NOT logged in on this PC (PR/issue audit needs `gh auth login` by the user). adb needs the sandbox disabled.
Device data safety: before any drag/drop test on the S25, back up `files/datastore/launcher_config.json` with
`adb exec-out run-as com.cahangir.launcher cat …` and restore it afterwards (a drop changes the user's real layout and
switches the sort to Custom). Use `MSYS_NO_PATHCONV=1` for adb paths in Git Bash.

**Reinstall 2026-12-01 (user-authorized):** the S25 build was signed by the university PC's debug key (`930b216c…`),
which this PC does not have. After a full backup (`C:\Users\user\CahangirBackups\2026-12-01-before-reinstall\app-data.tar`,
0 pending rows) the app was uninstalled and reinstalled signed with THIS PC's key `C:\Users\user\.android\debug.keystore`
(SHA-256 `e4bfb6f3…`). Config, folders, cache DB and alarm prefs were restored with `run-as` (the Keystore-bound vault can't
be). Re-paired with a pairing code → new device id `launcher-sm-s931b-1940f54a`; the 4 yearly reminders were switched to
"Notify on this phone" (they pointed at the old id `launcher-sm-s931b-12eb02de` and would never have rung); "Alarms &
reminders" (SCHEDULE_EXACT_ALARM) restored with `appops set … allow` → the Dec 7 00:00 alarm is exact again (verified in
`dumpsys alarm`: window=0, exactAllowReason=permission). The old device still appears on the server ("samsung SM-S931B
(Launcher) · synced Yesterday"): revoke it only with the user's OK.
**Signing rule from now on:** every build installed on the S25 must be signed with the `e4bfb6f3…` key (C: drive). Back it up;
the university PC's `930b216c…` key no longer matches the phone. A key mismatch means uninstall = data loss.

**Workspace disk:** E: (external Toshiba USB HDD) logs bad blocks (Event IDs 7/153/51 on 2026-11-30 and 12-01); a Gradle read
hung in the kernel (unkillable daemon). The user chose to keep working on E:. Push work early; keep backups and keys on C:.

Branches: launcher `feature/timetable` (3 commits ahead of `main`, unmerged; this session's work is on top of it);
CahangirAI `feature/yearly-dates` (2 ahead, unmerged). Copilot is a separate repo: never mix it in.

| # | Requirement | Status | Exact next step |
|---|---|---|---|
| 1 | Home → Apps depth transition, Apps → Home by swipe down AND up in the finger's direction, cancel/reverse | see §11 log 2026-12-01 | user's own feel-check on the S25; then frame-time profiling on a release build |
| 2 | Applications cross-page drag crash | DONE (device) | none (regression: `PagedGrid` never places `Offset.Unspecified`) |
| 3 | Home swipe down → notification shade | DONE (device) | none |
| 4 | Full One UI Home research | PARTIAL | done 2026-12-01 (S25, finger held mid-gesture + screenshots): swipe up/down/up-in-Apps/cancel (→ `DepthMotion`); widget long-press = resize frame + card (name, Edit, Info · Create stack, Remove, Settings). Todo: empty-space long-press (page edit), widget picker, folder open/close motion, Home settings, Finder |
| 5 | Premium minimal UI redesign (navy, blue glow, glass, subtle 3D) | NOT STARTED | apply the 2026-11-29 audit list (§2): single Tools hub, one-line labels, hide Flight Mode |
| 6 | Functional, customizable Home/Tools widgets | PARTIAL | Tools entries reorder/hide; then AppWidgetHost |
| 7 | Planner NLU, realistic schedules, conflict validation, adaptive replanning, self-validation, minimal-change replan | PARTIAL | engine + replan done (unit + device); next: NLU answers/commands ("what should I do today?"), a validation pass after every plan |
| 8 | Timetable OCR + page + versions + planner | PARTIAL (unit) | run with the user's photo on the S25; add OCR source/confidence per field |
| 9 | Daily Briefing, Knowledge Base, Automation, Analytics, File Search | NOT STARTED | Daily Briefing first (needs plan + reminders + timetable) |
| 10 | Windows Companion | NOT STARTED | architecture doc only after Android + backend contracts settle |
| 11 | Reliable alarms, reminders, unified notifications, duplicate-notification prevention | PARTIAL | device checklist above (swipe-away, two close alarms, reboot, TZ, permission denial); task start/end alerts NOT STARTED |
| 12 | Birthday / Special Date Manager | PARTIAL | yearly reminders done (device); manager page NOT STARTED (low priority by user) |
| 13 | Azerbaijani STT/TTS | NOT STARTED | research on-device options; no RECORD_AUDIO until designed |
| 14 | CahangirAI schema v4: backup, rehearsal, rollback | BLOCKED | needs the user's go-ahead + sudo; never touch production without backup + rehearsal on a copy |
| 15 | Gmail / Google Calendar / messaging | NOT STARTED | after schema v4 |
| 16 | Offline queue integrity | DONE (unit + device) | — |
| 17 | Animation performance profiling | PARTIAL | debug numbers only; measure `gfxinfo` on `assembleRelease` |
