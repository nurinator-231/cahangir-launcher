# Flight Mode

Cahangir menu › **Flight Mode**: the ESP32-S3 proximity scanner's radar and telemetry plus a clearly labelled
flight simulation, read from **Cahangir Copilot** on the local network. Monitoring only: nothing here controls
an aircraft or the scanner.

```
ESP32-S3 ──GET /d (Copilot only)──▶ Cahangir Copilot (PC) ──/api/v1 (read-only, LAN)──▶ Flight Mode (S25)
```

The launcher never talks to the ESP32 and never calls its `/t`. Copilot's API: `cahangir-copilot/docs/API.md`.
Shared colours/status words: `cahangir-copilot/docs/DESIGN.md` (`feature/flight/FlightTheme.kt` here).

## Cahangir AIR (since 2026-12-14)

Flight Mode opens on **Cahangir AIR · distance**: the real AIR device (ESP32-S3 + one fixed HC-SR04 beam) as
Copilot 0.4+ normalizes it at `GET /api/v1/air/status`. Ultrasonic distance, **not radar**: a fixed beam with
AIR's zone bands, the current distance, reading, zone (decided by AIR), sensor, distance-over-time chart (gaps
for invalid readings, never 0) and device facts. AIR is read on the same tick as the scanner snapshot; its
failure never changes the Copilot link, an older Copilot (404) stops the AIR requests, and live AIR keeps the
1 s polling even when the scanner is off. The top-bar status follows the device on screen (AIR on its panel,
the scanner elsewhere). Fixtures: `air_status_*.json` (copied from Copilot).

```
Cahangir AIR ──GET /api/v1/telemetry (Copilot only)──▶ Copilot ──/api/v1/air/status──▶ Flight Mode
```

## Screen

AIR first, then a vertical list of panels in this fixed order: **Cahangir AIR · distance, Main radar, Scanner
connection, Live telemetry, Scan data · measurements, Flight simulation, Event log, System diagnostics**
(`FlightSection`).

- **Menu:** the ≡ button, or a rightward swipe starting at the left edge. The swipe zone starts *past* the
  system Back-gesture inset (`DrawerGeometry.edgeZone`): a swipe from the very edge is still Android's Back.
  The gesture is claimed only once it is clearly horizontal, so vertical scrolling is unaffected. The drawer is
  58 % wide (min 220 dp, max 400 dp; 626 px on the S25), dims and blocks the panels; tap outside, swipe left
  or Back closes it.
- **Active section:** the panel under a focus line at 30 % of the list height, with 48 px hysteresis; at the
  end of the list the last visible panel wins (`SectionTracker`, unit-tested). Choosing a section in the menu
  scrolls smoothly to it, closes the menu and pins it as active until the user scrolls by hand, so the observer
  never fights the animation.
- **Honest states:** LIVE / SIMULATED / STALE / DISCONNECTED / NOT CONFIGURED come from Copilot. The phone
  additionally stops calling data live when Copilot's last answer is older than 3 s (`FlightPolling.effectiveLive`).
  Not-live data stays visible, dimmed, marked "(last)", with no zone; a card on the radar says why.
- Animations: radar sweep eased between polls (only while live), drawer 220/180 ms. With animations off in
  Android settings everything snaps.

## Entry scene (since 2026-12-15)

Opening Flight Mode plays the same entry scene as Cahangir Copilot's desktop start-up (about 5.6 s): a spark on the
horizon, the three towers rise, the jet takes off along the trail and climbs out, the ring sweeps, glint and wordmark,
afterburner, the jet leaves and the logo bursts into green particles that draw the edges of the Flight panels;
then the panels fade in.

- Code: `feature/flight/intro/`. `IntroShaders.kt` is the GLSL from cahangir-copilot `copilot/web/intro/intro.js`,
  byte for byte; `IntroRenderer.kt` ports its timing, camera and particle targets to OpenGL ES 2.0 (units are dp,
  like CSS pixels there; at most 2 pixels per dp). Change the scene in both repos together.
- Assets: `app/src/main/assets/intro/` (logo.webp, meta.png = reveal order + layer ids, jet.webp, burner.webp,
  wordmark.png, geo.json), built by cahangir-design `copilot-cockpit/intro/build_assets.py`.
- `FlightModeScreen` keeps the panels hidden (and untappable) until the particles have drawn them; the top bar and
  each panel report their bounds through `Modifier.introTarget` / `LocalIntroTargets` only while the scene runs.
- A tap anywhere (or the SKIP label) jumps to the jet leaving. Back closes Flight Mode at once. No scene with
  animations off in Android settings or with TalkBack; leaving the app, a GL error or a 9 s safety timer show the
  panels immediately.
- The scene is a `GLSurfaceView` with `setZOrderOnTop(true)`, added 320 ms after opening so the panel's own open
  animation has settled, and removed when the scene ends.

## Connection and polling

- Settings: host, port (8765) and a 6-digit pairing code shown by Copilot (Settings › Pair a phone). The
  returned token is stored with the address in `CopilotVault` (AES-GCM, Android Keystore, own key alias,
  excluded from backups). Only private, Tailscale and loopback addresses are accepted (`CopilotAddress`).
- Polling runs **only while Flight Mode is visible and the launcher is resumed** (lifecycle observer in
  `FlightModeScreen`): snapshot every 1 s while live, 2.5 s when not live, 2/4/8/15 s backoff when Copilot is
  unreachable, stopped when pairing is required. Events and simulation every 2nd tick, history every 3rd,
  diagnostics every 5th. A network change triggers an immediate retry. No service, no wake lock, no job.
- Android keeps mobile data as the default network on a Wi-Fi without internet (e.g. the ESP32's own access
  point). Requests are therefore opened on the Wi-Fi/Ethernet/VPN network whose subnet contains the Copilot
  address (`FlightRepository.openOnLocalNetwork`). Uses the already-declared ACCESS_NETWORK_STATE; no new
  permissions.

## Code

| Where | What |
|---|---|
| `core/flight/` (pure, unit-tested) | models, `FlightParser`, `CopilotApi`, `CopilotAddress`, `FlightController` (one session's data), `FlightPolling`, `SectionTracker`, `DrawerGeometry` |
| `data/flight/` | `FlightRepository` (polling loop, network selection, pairing), `CopilotVault` |
| `feature/flight/` | `FlightModeScreen` (scaffold, drawer, edge swipe, tracking), `FlightSections` (panels), `FlightCanvas` (radar, charts), `FlightTheme`, `FlightViewModel` |
| `app/src/test/resources/copilot/` | Copilot's contract fixtures (copied unchanged from Copilot `docs/api/fixtures`) |

Tests: `FlightCoreTest.kt` (parser on Copilot's fixtures, address rules, tracker, drawer, polling, controller
with a fake Copilot), `FlightModeUiTest` (Robolectric/Compose: radar first, drawer by button and edge swipe,
selection scrolls + highlights + closes, scrolling updates the active section, Back/scrim/swipe close, stale
never shown live, setup flow, SIMULATED labels), `CopilotLiveTest` (end-to-end against a running Copilot;
skipped without `COPILOT_URL`).

## Not verified yet

- **Not run on the Galaxy S25** (no device in the build environment): touch feel of the edge swipe next to
  One UI's Back gesture, real frame rate, battery, network binding on the ESP32 access point, Keystore.
- Not tested with the real ESP32 hardware; only Copilot's SIMULATED source and its `tools/fake_esp32.py`.
- Phone ↔ PC traffic through the ESP32's soft-AP (both as stations of `Radar-ESP32`) is untested.
