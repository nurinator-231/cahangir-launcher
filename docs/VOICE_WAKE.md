# "Hey Cahangir" voice wake

Say **"Hey Cahangir"**, **"Ay Cahangir"** or **"Ae Cahangir"**; the voice panel opens and listens for the command
("saat 4-də boşammı?", "bu gün saat 5-də işim var"), which goes through the normal command pipeline (CahangirAI when
paired, the phone's planner otherwise). Setup: Cahangir menu → **Hey Cahangir**.

## Why this design (checked 2026-12-14)

| Option | Result |
|---|---|
| Picovoice Porcupine | Free-tier AccessKeys stopped working on 2026-06-30, no non-commercial tier. Rejected (paid key). |
| sherpa-onnx open-vocabulary keyword spotter (English GigaSpeech 3.3M) | Did not detect "hey cahangir" in tests with Turkish synthetic voices; an English ASR heard the phrase as different words each time. Rejected. |
| Vosk Azerbaijani | No Azerbaijani model exists. |
| Server-side (CahangirAI) | Server is an Intel Atom D525 without AVX: no ONNX/whisper there; and streaming the mic to the server all day is worse for privacy and battery. Rejected. |
| **Personal templates (chosen)** | MFCC + dynamic time warping against the user's own 9 takes, plus an optional speaker embedding check. No training, no key, works offline, learns the user's own pronunciation. |

Prototype (Python, same maths, synthetic Turkish voices, so the numbers are only indicative): quiet room 15/15 wakes,
0/30 false wakes on other sentences; another voice saying the phrase woke it 12/15 without the voice check and was
separated by the voiceprint (same voice cosine ≥ 0.41, other voice ≤ 0.26). At 10 dB white noise only 1/15 woke:
**loud noise is the known weak point.**

## Pipeline (all on the phone)

1. Where it listens (`WakeMode`, a choice on the setup page). On 2026-12-15 the user first chose home screen only, then,
   since the phone's default home app is Samsung One UI, "Samsung-da da dinləsin": `BACKGROUND` is now the default.
   - `HOME_SCREEN`: `HomeWake`, owned by `MainActivity`, listens only while `WakeBus.homeInFront` is true:
     the launcher is resumed and shows its bare home screen (no hub page, panel, drawer, Focus, editor or widget
     picker). It runs inside the activity while it is in front, so there is **no foreground service and no
     notification** (Android still shows its green mic dot). Opening anything, switching app, Recents or screen off
     stops it at once; it starts again 0.7 s after the bare home screen is back.
   - `BACKGROUND` (default): `WakeService`, a foreground service of type microphone with its notification. It pauses
     while the screen is off and while a launcher panel uses the mic. `MainActivity.onResume` calls
     `WakeService.startIfEnabled`, which only starts it in this mode and otherwise stops it. Android 14+ forbids starting
     a microphone service from the background or at boot, so after a reboot (or if Samsung stops it) Cahangir must be
     opened once. A wake inside another app opens the panel by itself only with "appear on top" (SYSTEM_ALERT_WINDOW,
     asked on the setup page, no overlay is drawn); otherwise a heads-up notification is tapped.
   Both use the same core, `WakeListener` (steps 2-7).
2. `MicCapture`: AudioRecord, VOICE_RECOGNITION source, 16 kHz mono, 512-sample chunks. Nothing is written anywhere.
3. `WakeEngine`: Silero VAD (sherpa-onnx, asset `wake/silero_vad.onnx`) cuts speech segments.
4. `Mfcc` (13 cepstra, 25 ms / 10 ms, mean-normalised) → `Dtw.prefixDistance` against every template; the end of the
   segment is free, so "Hey Cahangir saat 4-də…" in one breath still matches.
5. Accept when the best distance < `phraseBase × sensitivity` (Low 1.0, Normal 1.15, High 1.35).
6. Voice check (if the CAM++ model was downloaded): cosine with the voiceprint ≥ `voiceBase × factor`.
7. Wake: the microphone is released, the voice panel opens (`WakeBus` → `LauncherViewModel.openVoiceFromWake`). On the
   home screen the panel takes home out of front, so listening simply stops until you are back. Background mode only,
   outside the launcher: the service tries to bring it forward and posts a full-screen notification; on the lock screen the
   launcher asks Android to unlock first, then opens the panel. Listening resumes when the panel closes (or after 30 s).
8. While the chat/voice panel or the setup page is open, nothing listens (home: not the bare home screen; background:
   the service leaves the microphone alone).

## Enrolment ("teach your voice")

3 phrases × 3 takes. A take must be 0.35–2.5 s. `WakeCalibration` asks to repeat a take whose nearest same-phrase take
is > max(1.8 × typical, 0.2) away. Threshold = 90th percentile of same-phrase distances, clamped to 0.12–0.30.
Voiceprint = mean of the unit embeddings; its threshold = 0.8 × the lowest leave-one-out similarity, clamped 0.25–0.7.
Stored: `files/wake/profile.json` (features and voiceprint only, never audio). **Forget my voice** deletes it.

## Third-party files (pinned)

| File | Where | SHA-256 |
|---|---|---|
| sherpa-onnx-2.0.4.aar (Apache-2.0) | build time, `.deps/` | 1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc |
| silero_vad.onnx (MIT) | build time, bundled asset | 9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6 |
| 3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx (Apache-2.0) | phone, during setup | 98daf9bcf1c8abf3db374fec4c27a5eda7c58705bb3f180d057b085a72a88bb5 |

Only arm64-v8a native code is packaged (the S25); an x86 emulator cannot run voice wake.

## Speaking Azerbaijani

Google's TTS has no Azerbaijani voice. `SpeechOutput` uses az-AZ if the phone has it, otherwise **tr-TR** reading the
text through `AzSpeech.forTurkishVoice` (ə→e, x→h, q→g). A real Azerbaijani voice (MMS azj VITS via sherpa-onnx,
CC-BY-NC) is a possible later step.

## Limits to tell the user

- Loud background noise (TV, street) lowers recognition; raise sensitivity or teach again in that place.
- Everywhere mode: a "Listening" notification the whole time, paused with the screen off; open Cahangir once after a
  reboot. Home mode: only on Cahangir's bare home screen, no notification. Both show Android's green microphone dot.
- `adb logcat -s CahangirWake` prints each speech segment's numbers (phrase distance vs limit, voice vs limit), never audio.
- The command after the wake phrase is still recognised by the phone's own recogniser (Google, needs internet).

## Later: listening in the background without draining the battery

The user wants this later, when Cahangir runs at home and "Hey Cahangir" in the room should wake it. Notes for that work:

- Android makes every app except the system assistant show a notification while it uses the microphone in the
  background (foreground service type microphone). Gemini avoids it because it is the system assistant and uses the
  phone's low-power hotword chip (`AlwaysOnHotwordDetector` / sound trigger), which only privileged system apps may
  load models into. So for a third-party launcher the notification stays; the aim is low battery use.
- What is already there: `WakeMode.BACKGROUND`, `WakeService` (pauses with the screen off and while a panel uses the
  mic), `WakeListener` shared with the home screen. Turning it on needs a switch on the setup page that sets
  `WakeStore.mode`, plus asking for notifications and full-screen intents (code kept on the setup page).
- Cheapest next steps for battery, in order: (1) an energy gate before Silero VAD (skip chunks whose RMS stays under
  the room's noise floor; most of a quiet room's audio never reaches the model); (2) run MFCC/DTW only on VAD segments
  of 0.35-2.5 s (already so); (3) optional schedule (listen only at home: Wi-Fi SSID or hours); (4) measure with
  `adb shell dumpsys batterystats` before and after.
- Better still for "in the room": let a home device listen (an I2S microphone on the ESP32-S3 of Cahangir AIR, or the
  home PC) and send only the wake event to the phone or server, so the phone does not listen at all.
