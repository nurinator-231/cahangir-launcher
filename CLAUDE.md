# CLAUDE.md — Cahangir Launcher

Persistent project memory for Claude Code sessions. **Read this first.** Keep this file under 200 lines: rules only.
Dated notes and test logs go to `docs/HISTORY.md`.

## 1. Purpose and vision

Cahangir Launcher is a native Android HOME launcher: a calm, modular, premium "personal control
environment". It will later integrate with the Cahangir personal assistant ecosystem.

Core philosophy: **Calm Control + Modular**. The user decides what appears on the home screen;
nothing is forced. It is powerful because it gives control, not because it shows many features.

Primary target device: Samsung Galaxy S25 (Android 15 at launch, now on One UI 8 / Android 16).
System navigation gestures must never be altered.

## 2. Current status and where things are written

The default look is the one-line home ("Bir xətt"), approved by the user on 2026-12-26; its branch is `claude/bir-xett`.

- `docs/HISTORY.md`: requirements status, milestones, next tasks, known problems, verification logs (old §2 and §11).
- `docs/ROADMAP.md`: the plan of the master product spec. `docs/CAHANGIR_INTEGRATION.md`, `docs/FLIGHT_MODE.md`,
  `docs/VOICE_WAKE.md`, `docs/import-format.md`: one subject each.
- `docs/DEVICE_UPDATE.md`: **read before installing anything on the S25** (never uninstall, never clear data).
- `.claude/rules/` loads by itself with matching files: `implementation.md` (§5), `cahangir-integration.md` (contract, sync,
  pairing), `design-system.md` (§6, the one-line home, no "AI slop"), `performance.md` (§8, opening apps fast, measuring).
  Before planning a change in one of these areas, read its file first.
- Server address and device ids: see the private notes, never in this repository.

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
