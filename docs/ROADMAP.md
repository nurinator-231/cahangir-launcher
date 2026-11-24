# Cahangir Launcher roadmap

This document turns the master product specification into a plan. It covers the audit of what exists, the parts of the spec that conflict with each other or with Android, the milestones and the main risks.
Status: **2026-11-24: Milestones 1–3 are implemented and build (57 unit tests). Device verification is still pending.**

## 1. Audit (Milestone 0, done)

At 0.1.0 the project had:
- a working HOME activity,
- the live wallpaper window,
- a swipe-up app drawer with search,
- a dock of 2–6 apps,
- three on/off home modules,
- the Focus confirmation foundation,
- an offline assistant boundary,
- a CI workflow,
- 13 unit tests.

**Main limitation found.** Customization was stored as flat Preferences strings (`home_modules = "clock:1,…"`, `dock_apps = "a|b"`). That shape could not hold clock, dock, theme, panel, folder or profile models. **Fixed in Milestone 1** by a versioned config document (see §4).

**Bugs and gaps found:**
- Colors were constants. A theme change could not reach the components that had already been drawn.
- The settings screen was a flat list with no preview and no way to undo.
- The dock maximum was 6; the spec asks for 10.

All three are fixed.

**Not verified:** no build has run on a device or emulator yet. The emulator can't start on the university PC because of low disk space. Real-device testing is planned for the Galaxy S25.

## 2. Contradictions and technical limits in the spec

| Spec item | Reality / decision |
|---|---|
| "Recently used applications" | Reliable data needs `UsageStatsManager` and the user's Usage Access grant. Plan: an opt-in setting. Without the grant, the launcher can only remember apps launched from Cahangir itself, and that is what it will do by default. |
| Calendar/agenda module | Needs the `READ_CALENDAR` runtime permission. It will be requested only when the user adds the module. No permission is requested before that. |
| Weather module | There is no free, keyless and private weather source without network access. The module will be "integration-ready": a clearly labelled "not connected" state and no fake data. The launcher still has no INTERNET permission. |
| Tasks/reminders | The source of truth is the existing Cahangir backend, which is out of scope until Milestone 7 and later. Local-only reminders would need `POST_NOTIFICATIONS` plus alarms. This is deferred; nothing fake will be shown. |
| "Font family" freedom | Only system font families are offered (Sans, Condensed, Serif, Mono, Typewriter). They cost no APK size and raise no licensing questions. Bundled or downloadable fonts would need assets or Google Play Services; this can be reconsidered later. |
| 10 dock apps on a phone | 10 × 50 dp icons do not fit on one row on a phone. The dock wraps into balanced rows instead of shrinking the icons (`DockRows`). |
| Launcher gestures vs. system gestures | Edge swipes belong to the system. Launcher gestures will be limited to taps, long-presses and swipes in the content area. Expanding the notification shade needs hidden APIs, so it is not done. |
| Focus "stronger restriction" | No AccessibilityService blocking, no Device Owner, no usage-stats "blocking". The confirmation behavior stays, and it is clearly described in the app. |
| Battery information | Possible (sticky `ACTION_BATTERY_CHANGED`, no permission). It's planned with the module framework. |
| "Do not require swipe-up for all apps" vs. the existing drawer | The Applications Panel (Milestone 3) becomes the primary entry point. Swipe-up stays available as an optional gesture, and there is always a visible **All apps** button. |
| Testing on the university PC | The disk is too small for the emulator. Testing uses CI builds plus the physical S25. Nothing on the PC is deleted to make room. |

## 3. Milestones

| # | Milestone | Status |
|---|---|---|
| 0 | Repository audit | ✅ |
| 1 | Design tokens and themes, structured config and persistence, schema migration, Home Editor with live preview, undo/redo, save/cancel | ✅ builds; device verification pending |
| 2 | Clock customization engine; dock with 1–10 apps, responsive rows and full appearance controls | ✅ builds; device verification pending. Drag-to-reorder for the dock is planned for Milestone 5 |
| 3 | **Applications Panel** on home (All apps tile inside the grid), full-screen Applications with the expand-from-panel transition, design-language refresh | ✅ builds; device verification pending |
| 4 | Folders, app reordering, paged All apps; then drag-and-drop, folder styles, favorites, recent apps | folders, custom order (tap-to-place) and horizontal paging ✅ (2026-11-24); the rest is next |
| 5 | Advanced editor: drag-and-drop (dock, panel, modules), resizing, saved layout profiles (Daily, University, Focus, custom) | |
| 6 | Gesture assignments, Quick Panel, animation refinement, reduced motion | |
| 7 | Focus: pause, history, focus layout profile. Assistant: boundary, connection status (no network yet) | |
| 8 | Profiling on the S25 (cold/warm start, memory, jank, battery), accessibility audit, bug fixing | |

### Milestone 3 (done 2026-11-24)
- **Model:** `AppsPanelConfig` (apps, columns 3–6, rows 1–4, icon size, row spacing, labels, header, surface) and
  `AppsScreenConfig` (columns auto/3–6, icon size, labels, sort, category filters, hidden apps), plus `ModuleType.APPS_PANEL`.
  **Schema 3:** existing layouts get the panel module appended (migration + tests).
- **Placement rule:** the All apps tile is a real grid item, always last (`capacity − 1` app slots). All apps stays reachable
  by a visible control whatever is hidden (`hasVisibleAllAppsEntry()` plus a fallback button).
- **Transition:** a draw-phase clip reveal that grows from the panel's bounds (`AppsExpansion`). This replaces the planned
  `SharedTransitionLayout`, which would have required both sides inside `AnimatedVisibility` (the panel would leave the
  home layout) and an experimental API.
- **Applications:** search, system categories, A–Z/Newest sort, hidden apps (with a Hidden filter), empty states, and
  long-press actions (panel, dock, hide, distracting, info).
- **Dock:** row modes Auto/One row/Two rows, row spacing, optional All apps button. `DockRows` tests cover all counts 1–10, narrow widths and balance.
- **Design refresh:** lit-edge surfaces, raised tiles, eyebrow section headers, a signature clock (date label above,
  caption), Focus card with inline start/pause/resume/end, assistant card with an honest "not connected" state.
- **Editor:** Apps panel and Applications sections. Dock and panel sections show a live preview using the real components.
- **Focus:** pause/resume (paused sessions don't ask before launches).
- **3D glass material:** contact shadow, sheen, inner glow and bevelled rim on every surface, user-adjustable "Glass depth";
  dark glass becomes denser on bright wallpapers for contrast.

## 4. Customization data architecture

- `core/config/LauncherConfig` is one `@Serializable` document. It holds `theme`, `clock`, `dock`, `home` (modules with stable string IDs, visibility, size and alignment), `appsPanel` and `applications`, and has a `schemaVersion` (currently 3).
- It is persisted in `files/datastore/launcher_config.json` through a typed DataStore (`data/config/ConfigRepository`). Writes are atomic.
- **Robustness:**
  - Unknown keys and unknown enum values are ignored or defaulted.
  - Module types are stored as strings, so modules written by a newer version survive a downgrade.
  - Every value is clamped by `sanitized()`.
  - A file that can't be read at all is replaced by defaults and logged; the app never crashes on it.
- **Migrations:** `ConfigMigrations` holds numbered JSON steps. The 0.1.0 Preferences keys are imported once by a DataStore `DataMigration` (`LegacyImport`), which then deletes the old keys.
- **Editing:** `ConfigEditSession` holds the original, the draft and bounded undo/redo stacks. Slider drags are merged into a single undo step. The UI renders the draft (live preview); Save persists it and Cancel discards it, after asking if anything changed.
- **Export/import (future):** the JSON document is the format. It contains no secrets and no system data.
- **Runtime state is separate:** the Focus session and distracting apps stay in Preferences (`LauncherPreferences`).
- Room is not justified yet. Folders (Milestone 4) are still small structured data; Room will be re-evaluated if structures grow large or need queries.

## 5. Risks

- **Performance:** every editor change recomposes the home screen. This is acceptable because it happens only while the user edits; when idle, nothing recomposes except the minute tick (or a per-second tick, only if the user turns seconds on). Nothing has been measured on the S25 yet.
- **Shadows on translucent surfaces** can look muddy. Elevation defaults to 0 on the glass presets.
- **One UI** may alias system font families (e.g. condensed). Fonts must be checked on the S25.
- **`WallpaperManager.getWallpaperColors`** can return null for some live wallpapers. The adaptive theme then falls back to Midnight Navy and says so.
- **Dock entries keyed by user serial:** a backup restored on another device may not resolve. Export/import must remap these.
- **Disk space on the university PC:** builds use about 170 MB. The emulator is not usable there.
