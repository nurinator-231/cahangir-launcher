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

- **Nə qaçırmışam** (`InboxReader`, `core/Inbox`): reads only messages among the notifications that still stand, of any app (an SMS only from a contact), connected only while the screen is open. Replies go through the notification's own reply.
- **Later** (`Plans`, `Bell`, `Notice`, `core/When`): messages and reminders at the exact minute, one alarm each, nothing running in between. `Plans.take` removes a plan as it hands it out, so nothing is sent twice. More than 3 minutes late (phone was off) = it asks first. At the minute a message goes by itself only through a waiting notification of that person, or through Sender with the phone unlocked; otherwise a notification with one touch. The lock is never got round.
- **Sending in WhatsApp by itself** (`Sender`): off until the user grants WRITE_SECURE_SETTINGS over adb and turns it on. The accessibility service exists for the seconds of one message and presses only when the name and the text on the screen are the expected ones. WhatsApp's terms forbid automated messaging; the screen says so.
- **Any messaging app** (`core/Ways`, `Phone.reach/way`): the app that was said, else the one remembered for this person, else where the phone's own contacts know them. What an app leaves to the user is said as it is.
- **Telegram by itself** (`Tele`): the user's own account through TDLib (built from source by `tdlib.yml`, branches `lib/tdlib-*`) with the user's own api_id. Connects for one message, reads no chats, gives nothing to the model. Later messages are kept by Telegram's server.
- **Own pages** (`core/Accounts`, `core/Numbers`, `Pages`): one line recognises any profile link; numbers only from public interfaces, Instagram with the user's own key. Nothing behind a sign-in is scraped.
- **Study and night** (`Quiet`), **waiting for someone**, **facts** (`core/Facts`), **the user's own phrases** (`core/Phrases`), **YouTube** (`Views`, the channel's public feed, no account).
- **Order of understanding** (`Doing.start`): a correction of the last sentence → the user's own phrases → a lesson for exactly these words → the plain rules (`core/Commands`, `core/Skills`) → a lesson of the same shape → small talk (`core/Small`, at once) → a question about the world → the model looks for a command → talk. Nothing ends in "I can't".
- **The model** (`Mind`, `core/Brain`, `core/Chat`): Gemma 4 E2B (2.5 GB) or, by choice, E4B (3.5 GB; clearly better Azerbaijani, 2 to 4 times slower), Apache-2.0, downloaded by a button, checked by SHA-256, loaded only when needed, closed with the screen. As a command finder it only chooses one of our commands and drops names and texts that were not said. As a talker it is given the last turns and what fits of what the user told, and can do nothing. Its own facts were wrong in our tests, so it is never asked for them. Everything given to it goes through `Chat.safe` (letters outside the basic plane abort the native side).
- **Questions about the world** (`core/Lookup`, `core/Exact`): numbers, days and names from Wikidata, "X nədir" as it stands in az.wikipedia, otherwise the model reads the page (Azerbaijani first, then English). Not found = said so. Only the question's words go out.
- **Learning** (`Learned`, `core/Lessons`, `core/Me`, `core/Habits`): "səhv başa düşdün" and the right words make a lesson used from then on, also as an example for the model. What the user says about themselves is kept in their words. Everything is on one page and can be deleted. Sentences for a later fine-tune stay on the phone until the user shares them; passwords, codes and cards never enter (`core/Private`).
- **Everyday** (`Everyday`): weather (Open-Meteo), Central Bank rates, sums, media keys, volume, brightness, lists, calendar (read only), days until an event, the day in one answer, maps, search, translation, repeating reminders.
- **"Cahangirdən soruş"** (`Asked`): marked words or a shared picture from any app.
- **A stronger model** (`Net.Strong`): off. Only with the user's own Gemini key; the sentence and the last turns go to Google, never commands, messages, contacts or facts.
- **Measured** by `lab/brain` (brain-lab.yml) on sentences that are not in the prompts; results on `look/brain-*`.
- **The computer** (`Pc`, `core/Wire`; the other end is `pc/`, tested by `lab/pc`): paired once with a 16-letter code, encrypted, home network or Tailscale. Also takes orders: sound, music, lock, sleep, off (asked first), opening an app. Gives only files that a search offered.

The model's library pulls in WorkManager through androidx.startup; its start-up provider is removed in the manifest, because it ran at every opening and crashed after R8.
