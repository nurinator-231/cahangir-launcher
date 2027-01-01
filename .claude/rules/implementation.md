---
paths:
  - "app/src/**"
---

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
- `allowBackup=false` for now (dock keys contain per-device user serials).
- Dev network quirk: Java IPv6 connections time out on the development network, so
  `gradle.properties` sets `-Djava.net.preferIPv4Stack=true`.
