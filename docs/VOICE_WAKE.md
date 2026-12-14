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

1. `WakeService` (foreground service, type microphone; notification "Listening for Hey Cahangir" with **Turn off**).
   Android 14+ only lets a microphone service start while the app is in front, so `MainActivity.onResume` starts it.
2. `MicCapture`: AudioRecord, VOICE_RECOGNITION source, 16 kHz mono, 512-sample chunks. Nothing is written anywhere.
3. `WakeEngine`: Silero VAD (sherpa-onnx, asset `wake/silero_vad.onnx`) cuts speech segments.
4. `Mfcc` (13 cepstra, 25 ms / 10 ms, mean-normalised) → `Dtw.prefixDistance` against every template; the end of the
   segment is free, so "Hey Cahangir saat 4-də…" in one breath still matches.
5. Accept when the best distance < `phraseBase × sensitivity` (Low 1.0, Normal 1.15, High 1.35).
6. Voice check (if the CAM++ model was downloaded): cosine with the voiceprint ≥ `voiceBase × factor`.
7. Wake: the microphone is released, the voice panel opens (`WakeBus` → `LauncherViewModel.openVoiceFromWake`). Outside
   the launcher: the service tries to bring it forward and posts a full-screen notification; on the lock screen the
   launcher asks Android to unlock first, then opens the panel. Listening resumes when the panel closes (or after 30 s).
8. While the chat/voice panel or the setup page is open, the service leaves the microphone alone.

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
- Android shows the green microphone dot and a notification the whole time it listens.
- Samsung battery saving can stop the service; it restarts when the home screen is shown again.
- The command after the wake phrase is still recognised by the phone's own recogniser (Google, needs internet).
