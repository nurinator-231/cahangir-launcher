---
paths:
  - "app/src/main/**"
  - "app/build.gradle.kts"
  - "app/*.pro"
  - "scripts/device/**"
---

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
