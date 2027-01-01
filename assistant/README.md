# Cahangir Asistan (`:assistant`)

A small app of its own (`com.cahangir.asistan`). It does not use, need or open the launcher.

- **Opens** by a call to 22426447 (CAHANGIR on the keypad; `CallOpener`, call redirection role, the call never leaves the phone; the number can be changed in the settings and the opening's digits follow it) or as a normal app (RegiStar back tap).
- **Look:** approved 2027-01-01, page "Cahangir girişi". `core/Motion.kt` = every moment as numbers, `StageView.kt` = the AGSL shader. Draws only when something moves.
- **Understands** Azerbaijani with plain rules: `core/Commands.kt` (the first verb decides), `core/Apps.kt`, `core/People.kt` (names remembered in every case form). Pure Kotlin, tests in `CoreTest`.
- **Listening:** `core/Ending.kt` decides when the sentence is over; `Ear` never waits for the recognizer to say so, and after nothing or an error it listens once more by itself. No touch after speaking (asked 2027-01-01). `assistant-ear/` is a pretend recognizer for the walk (`setprop debug.ear hang|unstable|deaf|broken|readings|wrong|none`).
- **Before a call or a WhatsApp chat** the ring closes and the name is shown; Dayandır stops it, "Bu deyil" teaches another person.
- **Rules:** no libraries without need, no standing Accessibility (Birbank refuses it; see Sender), nothing runs while it is closed, never say that something was done when it was only opened.
- **CI:** `.github/workflows/assistant.yml` builds, signs with the launcher's fixed key and walks the APK on an emulator; results on `look/assistant-*`.

## What it can do

- **Nə qaçırmışam** (`InboxReader`, `core/Inbox`): reads only notifications that still stand, only WhatsApp and Instagram, connected only while the screen is open. Replies go through the notification's own reply.
- **Later** (`Plans`, `Bell`, `Notice`, `core/When`): messages and reminders at the exact minute, one alarm each, nothing running in between. `Plans.take` removes a plan as it hands it out, so nothing is sent twice. More than 3 minutes late (phone was off) = it asks first. At the minute a message goes by itself only through a waiting notification of that person, or through Sender with the phone unlocked; otherwise a notification with one touch. The lock is never got round.
- **Sending in WhatsApp by itself** (`Sender`): off until the user grants WRITE_SECURE_SETTINGS over adb and turns it on. The accessibility service exists for the seconds of one message and presses only when the name and the text on the screen are the expected ones. WhatsApp's terms forbid automated messaging; the screen says so.
- **Study and night** (`Quiet`), **waiting for someone**, **facts** (`core/Facts`), **the user's own phrases** (`core/Phrases`), **YouTube** (`Views`, the channel's public feed, no account).
- **The model** (`Mind`, `core/Brain`): Gemma 4 E2B (Apache-2.0), 2.5 GB, downloaded by a button, checked by SHA-256, loaded only for a sentence the rules do not know, closed with the screen. It only chooses one of our commands; names and texts that were not said are dropped. Questions about the world go to Gemini, because a model this small states wrong things as facts. Measured by `lab/brain` (workflow "Brain lab"); write new held-out sentences whenever the old ones have been used for tuning.
- **The computer** (`Pc`, `core/Wire`; the other end is `pc/`, tested by `lab/pc`): paired once with a 16-letter code, encrypted, home network or Tailscale. Gives only files that a search offered.

The model's library pulls in WorkManager through androidx.startup; its start-up provider is removed in the manifest, because it ran at every opening and crashed after R8.
