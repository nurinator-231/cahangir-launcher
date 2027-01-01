# Cahangir Asistan (`:assistant`)

A small app of its own (`com.cahangir.asistan`). It does not use, need or open the launcher.

- **Opens** by a call to 22426447 (CAHANGIR on the keypad; `CallOpener`, call redirection role, the call never leaves the phone) or as a normal app (RegiStar back tap).
- **Look:** approved 2027-01-01, page "Cahangir girişi". `core/Motion.kt` = every moment as numbers, `StageView.kt` = the AGSL shader. Draws only when something moves.
- **Understands** Azerbaijani with plain rules: `core/Commands.kt` (the first verb decides), `core/Apps.kt`, `core/People.kt` (names remembered in every case form). Pure Kotlin, tests in `CoreTest`.
- **Listening:** `core/Ending.kt` decides when the sentence is over; `Ear` never waits for the recognizer to say so, and after nothing or an error it listens once more by itself. No touch after speaking (asked 2027-01-01). `assistant-ear/` is a pretend recognizer for the walk (`setprop debug.ear hang|unstable|deaf|broken|readings|wrong|none`).
- **Before a call or a WhatsApp chat** the ring closes and the name is shown; Dayandır stops it, "Bu deyil" teaches another person.
- **Rules:** no libraries without need, no Accessibility (Birbank refuses it), nothing runs while it is closed, never say that something was done when it was only opened.
- **CI:** `.github/workflows/assistant.yml` builds, signs with the launcher's fixed key and walks the APK on an emulator; results on `look/assistant-*`.

Not built yet: notifications and YouTube, the PC side and files, the on-device model.
