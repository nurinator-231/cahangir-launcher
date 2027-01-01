---
paths:
  - "app/src/main/java/**/designsystem/**"
  - "app/src/main/java/**/feature/**"
  - "app/src/main/java/**/ui/**"
  - "app/src/main/res/**"
  - "app/src/test/java/**/render/**"
---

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
