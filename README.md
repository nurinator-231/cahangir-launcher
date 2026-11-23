# Cahangir Launcher

A calm, modular, lightweight Android home screen. It's built natively with Kotlin and Jetpack Compose, and it will later connect to the Cahangir personal assistant.

You decide what appears on your home screen. Your wallpaper stays visible, and the interface stays quiet.

> Status: **Phase 1 (foundation), version 0.1.0.** It's an early private development build.

## What it can do today

- **A real Android home app.** Android offers it as a choice of default home app. It never makes itself the default, and system navigation gestures are unchanged.
- **Your real wallpaper,** including live wallpapers. The launcher uses the system wallpaper window instead of copying an image.
- **App drawer.** Swipe up on the home screen or tap the grid button. You get a lazy-loaded icon grid, search that ignores accents and capital letters, and launching. Apps in a work profile appear too, and the list updates automatically when apps are installed or removed.
- **Home Editor.** Tap the sliders icon at the top right, or long-press the home screen. Every change previews live on your real home screen. You get Undo/Redo, Save and Cancel (Cancel asks before discarding), per-section resets and "restore all defaults". Tapping an element on the home screen jumps to its settings.
- **Clock engine.**
  - Presets: Minimal, Elegant, Digital, Editorial, Futuristic, Classic, Monospaced.
  - Typography: system font, size, weight, letter spacing, line height.
  - Format: 12/24-hour, seconds, date style, weekday, compact layout.
  - Appearance and position: color, accent date, opacity, shadow, glass background, alignment, width, vertical position.
- **Dock.**
  - Holds 1–10 apps and wraps into balanced rows when they don't fit, instead of shrinking the icons.
  - Apps are added from the editor or by long-pressing an app, and can be reordered and removed.
  - You can change icon size, spacing, height, width, corners, background (glass/solid/none), opacity, shadow, labels and alignment.
- **Themes.**
  - Seven presets: Midnight Navy, Deep Graphite, Ocean Blue, Frosted Glass, Minimal Dark, Light Mist, and Adaptive Wallpaper (colors taken from your wallpaper).
  - Adjustable on top of any preset: accent color, surface opacity, corner radius, shadows, density, text contrast and wallpaper dimming.
- **Modular home.** The clock, Focus card and assistant shortcut can be shown, hidden, removed, re-added and reordered, with size and alignment where it makes sense. Module spacing and side margins are adjustable.
- **General settings.** The system's default-home-app chooser and the wallpaper picker are available from the editor.
- **Focus Mode (foundation).** You can run timed sessions and mark apps as *distracting*. During a session the launcher asks for confirmation before opening those apps.
  **It does not block apps.** Android doesn't let normal apps do that.
- **Cahangir assistant shortcut.** The panel and the integration boundary exist, but the assistant isn't connected yet. The app has no internet permission.

## Technology

Kotlin 2.4 · Jetpack Compose (BOM 2026.09.00) · Material 3 (styled with a custom theme) · AndroidX DataStore + kotlinx-serialization (versioned JSON config) · Coroutines/Flow · `LauncherApps` platform API · Gradle 9.9 (wrapper) with Kotlin DSL and a version catalog · AGP 9.5 · compileSdk/targetSdk 37, minSdk 29 · GitHub Actions.

It's one app module with packages for the design system, data, features and core. See [CLAUDE.md](CLAUDE.md) for the architecture and the reasons behind the main decisions.

## Development setup

1. Install Android Studio. Its bundled JDK (`jbr`) is enough, though any JDK 17 or newer also works.
2. In Android Studio's SDK Manager, install **SDK Platform 37.0** and **Build-Tools 36.0.0**.
3. Clone the repo and create `local.properties`. Git ignores this file, so never commit it:
   ```properties
   sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk
   ```
4. Point your terminal at a JDK:
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   ```

## Build

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
```
The debug APK ends up at `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions also builds the debug APK on every push to `main`. Download it from the run's **Artifacts** section (`cahangir-launcher-debug`).

## Run in the emulator

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -list-avds
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd Medium_Phone_API_37.0
.\gradlew.bat installDebug
adb shell am start -n com.cahangir.launcher/.MainActivity
```
To try it as your home screen, press Home and pick **Cahangir**, or go to *Settings → Apps → Default apps → Home app*. Switching back works the same way.

## Current limitations

- Focus Mode doesn't block or restrict apps, and nothing notifies you when a session ends.
- No usage statistics yet, because the Usage Access permission isn't requested.
- The assistant isn't connected, and there's no voice input yet.
- There's no drag-and-drop or free resizing yet. Reordering uses buttons in the Home Editor; drag-and-drop is planned for Milestone 5.
- The Applications Panel and folders aren't built yet (Milestones 3–4). See [docs/ROADMAP.md](docs/ROADMAP.md).
- Compose is held at 1.12, because 1.13 needs SDK Platform 37.1.
- Performance hasn't been measured on a release build or on the Galaxy S25 yet.
