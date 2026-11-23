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

- The master product spec (received 2026-11-23) is planned in **[docs/ROADMAP.md](docs/ROADMAP.md)**. Read it.
- **Milestones 0, 1 and 2** (design system plus customization foundation, Home Editor, clock and dock engines) are
  implemented, compile and pass 35 unit tests. The release (R8) build also succeeds.
  **Nothing has been tested on a device or emulator yet** (see §11).
- **Version:** 0.1.0 (versionCode 1); not bumped yet.

### Completed milestones
- Phase 0: toolchain verified, architecture chosen (see §4, §5).
- Phase 1: HOME launcher, live wallpaper window, app drawer with search, launching,
  persistent configurable dock, modular home (enable/disable/reorder), DataStore settings,
  Focus Mode foundation, assistant shortcut + integration boundary, CI workflow, unit tests.

- Spec Milestones 1 and 2: `LauncherConfig` document, theme presets and tokens, Home Editor
  (live preview, undo/redo, save/cancel), clock customization engine, dock with 1–10 apps.

### Next tasks (in order)
1. Verify on the physical Galaxy S25 (or the emulator on a PC with enough disk space): the checklist in §11.
2. **Milestone 3: Applications Panel** with the expand-to-full-screen transition. The plan is in docs/ROADMAP.md §3.
3. Milestones 4–8 as listed in docs/ROADMAP.md (full Applications and folders, drag-and-drop and profiles,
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
├── core/config/             pure Kotlin, unit-tested: LauncherConfig (theme/clock/dock/home), ConfigCodec,
│                            ConfigMigrations, LegacyImport, ConfigEditSession (undo/redo), DockRows
├── core/model/              pure Kotlin, unit-tested: AppKey, FocusState, AppSearch
├── core/system/             Android helpers: SystemActions, MinuteClock (TIME_TICK), WallpaperPalette
├── data/apps/               AppRepository (LauncherApps), IconCache (LRU, byte budget), DefaultAppResolver
├── data/config/             ConfigRepository: typed DataStore of the JSON config + one-time legacy import
├── data/prefs/              LauncherPreferences: runtime Focus state (+ reads the 0.1.0 keys once)
├── designsystem/            ThemeTokens + ThemeResolver (presets); Theme.kt (CahangirColors/Spacing/Radii read
│                            the tokens); GlassCard & components; hand-drawn CahangirIcons
├── feature/home/            HomeScreen (config-driven modules + responsive dock), ClockModule
├── feature/editor/          HomeEditorPanel, EditorSections (Clock/Dock/Modules/Theme/General), EditorControls
├── feature/drawer|focus/    Compose screens
├── assistant/               AssistantClient boundary (Offline impl) + AssistantPanel UI
└── ui/                      LauncherViewModel (state, back stack, editor session), LauncherApp root, AppItem
```

Data flow: `AppRepository.apps` + `ConfigRepository.config` + `LauncherPreferences.focus` → `LauncherViewModel`.
The ViewModel's **`config` is the editor draft while editing, otherwise the saved config**, which gives live preview for free.
`LauncherApp` resolves `ThemeTokens` from `config.theme` (+ wallpaper color) and provides them through
`LocalThemeTokens`, so theme changes repaint immediately. Screens are stateless except for local UI state.

Navigation: a tiny back stack in the ViewModel (`Home → Drawer | Focus`), plus the Home Editor (`EditorUi`)
as a bottom sheet over the live home. All screens are Compose overlays in one Activity.
Back order: assistant → back stack → editor (asks before discarding) → swallowed on Home.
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
- **Customization config:** one JSON document (`launcher_config.json`, schema v2), described in docs/ROADMAP.md §4.
  Rules:
  - Add new fields with defaults; no version bump is needed.
  - A data *transformation* needs a version bump plus a `ConfigMigrations` step plus a test.
  - Never rename `@Serializable` properties or enum constants. Never put secrets in the config.
  - Every new numeric field gets a clamp in `sanitized()`.
- **Runtime prefs** (DataStore Preferences): `focus_active_until`, `focus_distracting_packages`. The 0.1.0 keys
  `home_modules`, `dock_apps`, `dock_size` and `dock_initialized` are imported once by `LegacyImport` and then deleted.
- **Home modules:** `ModuleType` (`clock`, `focus`, `assistant`) is persisted as a string. One instance per type for now.
  To add a module: add a `ModuleType` → render it in `HomeScreen` → add a label and controls in `EditorSections`.
- **Editor rule:** only list controls and categories that actually work. No decorative settings.
- **Theme:** `ThemeResolver.resolve(ThemeConfig, wallpaperPrimary)` → `ThemeTokens`. The 7 presets are only starting
  points; accent, surface opacity, corners, shadow, density, contrast and wallpaper dimming apply on top.
  Components must read `CahangirColors`, `Spacing` and `Radii` (all token-backed), never hardcoded colors.
- **Clock:** system font families only. Seconds tick only while enabled AND resumed.
- **Dock:** 1–10 apps (`DockConfig`). When the apps don't fit, it wraps into balanced rows instead of shrinking.
  "All apps" is always visible, even when the dock is hidden.
- **Icons in UI:** a small hand-drawn vector set (`CahangirIcons`) instead of material-icons-extended.
- **No INTERNET permission** yet. Add it only together with the Phase 4 assistant client.
- `allowBackup=false` for now (dock keys contain per-device user serials).
- Dev network quirk: Java IPv6 connections time out on the development network, so
  `gradle.properties` sets `-Djava.net.preferIPv4Stack=true`.

## 6. Design system

Default preset **Midnight Navy**: navy base `#111B2E`, blue-grey layer `#1B2638`, **one** soft blue accent `#9CC3F0`.
The other presets are Deep Graphite, Ocean Blue, Frosted Glass, Minimal Dark, Light Mist and Adaptive Wallpaper.
Tokens: `CahangirColors` (semantic, token-backed), `Spacing` (4/8/12/16/24/32 × density), `Radii` (14/24/30/28 × corner scale).
Surfaces: `GlassCard` = vertical translucent gradient + 0.5 dp 7 % white hairline, no blur.
Overlays (drawer, settings, focus) are 84–93 % navy so the wallpaper still shows faintly.
Text on the wallpaper gets a soft shadow (`onWallpaper`). Avoid neon, cyan glow, heavy blur,
many accents, continuous animations. Panel transitions are short one-shot fades and slides (≤ 220 ms).

## 7. Android limitations (be honest)

- **Focus Mode does not block apps.** Android has no public API for a normal app to prevent other
  apps from launching. During a session, Cahangir only asks for confirmation before opening
  *distracting* apps from this launcher. The UI states this explicitly. Never claim otherwise.
- `UsageStatsManager` only reports usage (needs the special Usage Access grant) and cannot block.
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
on PRs and on manual dispatch. It skips Markdown-only changes and keeps artifacts for 7 days.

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
- Debug APK is about 32 MB (unminified, includes Compose tooling). Release uses R8 and resource shrinking.
- Focus sessions end silently: there's no notification or alarm at the end yet (Phase 3).
- Dock and module reordering uses up/down buttons in the Home Editor. Drag-and-drop is Milestone 5.
- One instance per module type. Multiple instances need per-instance configs (Milestone 5).
- The adaptive theme falls back to Midnight Navy when the wallpaper provides no colors.
- The swipe-up drawer is still the "All apps" screen until the Applications Panel (Milestone 3) replaces it as the primary entry point.
- The AVD is named `Medium_Phone_API_37.0`, not `Medium_Phone`.
- C: on the university PC is nearly full. A build uses about 170 MB (`app/build`), and the disk ran out once
  during `assembleRelease`. The emulator can't run there. Don't delete anything on that PC without asking.

### Verification log
- 2026-11-23 (university/dev PC): `assembleDebug testDebugUnitTest` **succeeded**. 13/13 unit tests pass.
- 2026-11-23: emulator verification **NOT done**. The emulator refused to start with
  "not enough disk space" because C: had only 0.7 GB free. Still pending: app start, HOME chooser
  listing, wallpaper visibility, drawer, launching, settings persistence, crash check (logcat) and
  performance numbers.
- 2026-11-23 (Milestones 1 and 2): `assembleDebug testDebugUnitTest` **succeeded**. 35/35 unit tests pass (re-run with `--rerun` before the first commit).
  `assembleRelease` (R8 + kotlinx-serialization) **succeeded**: the unsigned release APK is 2.67 MB; the debug APK is 31.9 MB.
- **Device checklist (still pending):**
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
