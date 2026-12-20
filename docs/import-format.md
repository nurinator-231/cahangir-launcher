# Paste from Claude: the Cahangir list format

Calendar → Sources → **Paste from Claude** reads a plain-text list on the phone. There is no server, no AI and no network involved.
Every line is shown with what was understood, or with the reason it can't be added. Only the lines you keep are saved. They are saved on the phone and sync later.

The parser is `core/cahangir/ImportFormat.kt` and its tests are in `ImportFormatTest.kt`. **Copy the format** puts ready instructions for Claude on the clipboard.

```
#cahangir v1
tapşırıq | Fizika: 3-cü fəsil məsələləri | 2026-12-14 | 90 dəq | yüksək
tapşırıq | Cahangir-i inkişaf etdirmək | vaxt qalsa | 60 dəq
görüş | Nigarla görüş | 2026-12-15 10:00-11:00 | yer: Gənclik
xatırlat | Kitabı qaytarmaq | 2026-12-16 09:00
dərs | Fizika (mühazirə) | bazar ertəsi 09:00-10:30 | otaq 3-205
dərs | Riyazi analiz S | B.e. 09:00-10:20 | üst həftə | yer: 2-504
dərs | Xətti cəbr M | 2026-12-28 | 09:00-10:20 | alt həftə | yer: 5-k408
hədəf | Kiber təhlükəsizlik | həftədə 300 dəq | kiber
ad günü | Nigar | 12 aprel
bayram | Novruz bayramı | 2027-03-20 - 2027-03-24
bayram | Yeni il | 1 yanvar | hər il
```

- **Header:** the first line is `#cahangir v1`. Other lines that start with `#` are comments. Bullets (`-`, `•`, `1.`) and ```` ``` ```` fences are ignored.
- **Line shape:** `kind | title | fields…`. Fields can come in any order and are recognised by their shape. Case and Azerbaijani letters don't matter: `TAPŞIRIQ` and `tapsiriq` are read the same way.

## Kinds

| Kind | Saved as | Needs |
|---|---|---|
| `tapşırıq` / `task` | task | title (a day is optional; with a day the deadline is that day at 23:59, or at the given time) |
| `görüş` / `hadisə` / `event` | busy event | day and start; the end is a range, a length, or +60 min |
| `xatırlat` / `reminder` | reminder | day and time |
| `dərs` / `lesson` | weekly lesson, added to the timetable (an identical lesson is not added twice; an older lesson at an overlapping time is replaced if you keep the line, see below) | a weekday or a date, a start, and an end or length |
| `hədəf` / `goal` | goal | `həftədə N dəq` |
| `ad günü` / `doğum günü` / `birthday` | birthday (Birthdays) | the day and month (`12 aprel`, `2005-04-12` keeps the birth year) |
| `bayram` / `tətil` / `holiday` | holiday (Holidays) | a date, or a range `2027-03-20 - 2027-03-24`; `hər il` = every year |

## Fields

- **Day:** `2026-12-14`, `bu gün`, `sabah`, `birigün`, or a weekday (`bazar ertəsi` … `bazar`). For anything except a lesson, a weekday means its next occurrence, today included.
- **Lesson day:** a weekday, its short form (`B.e.`, `Ç.a.`, `Ç.`, `C.a.`, `C.`, `Ş.`, `B.`) or a date. A date gives its weekday (`2026-12-21` = Monday).
- **Upper / lower week:** `üst həftə` (or `üst`) and `alt həftə` (or `alt`) for a lesson that is only in that week of the two-week cycle; `hər həftə` or nothing = every week. Such a lesson repeats every 14 days. The phone keeps one Monday of an upper week (out of the box 21 December 2026); a dated line with `üst`/`alt` sets it again.
- **Time:** `10:00` or `10:00-11:30`. A leading `saat` is allowed.
- **Length:** `90 dəq`, `1 saat`, `1.5 saat`, `1 saat 30 dəq`, `45 min`, `2 h`. Must be between 5 min and 12 h.
- **Priority:**
  - `təcili` → urgent
  - `yüksək` / `vacib` → high
  - `orta` / `adi` → medium
  - `aşağı` → low
- **`vaxt qalsa`:** a low-priority task with no deadline. It is done only if time is left.
- **Weekly time:** `həftədə 300 dəq` (goals).
- **Category:**
  - `oxu` → study
  - `kiber` → cyber
  - `idman` → sport
  - `inkişaf` → growth
  - `iş` → work
  - `sağlamlıq` → health
  - `kateqoriya: …` also works.
- **Place and note:** `yer: …`, `otaq …`, `qeyd: …`.

## Merged, never rebuilt

A list is compared with what is already saved before anything is kept:

- **Already saved** (same title, same day and time, or the same person / holiday): marked "Already in Cahangir" and starts skipped, so nothing is doubled. Keeping it anyway adds a copy.
- **Same item, new details** (a task with a new deadline or priority, a meeting at a new time that day, a reminder at a new time, a goal with new weekly minutes, a birthday on another day): the saved item is **updated**; no copy is made.
- **Everything else** is added.
- A meeting whose time already has a fixed event is marked; keeping it replaces that event (a weekly one only loses that day). Two meetings of the same list at one time: the later one starts skipped.
- Study sessions that now sit on fixed time move to the next free time by themselves.

## Birthdays and holidays are recognised

A task, meeting or reminder that is really a birthday ("xatırlat | Anamın ad günü | 2027-01-05 09:00") or a holiday ("Novruz", "Yeni il", "Qələbə günü", any "bayram") is filed under Birthdays / Holidays, and the review says so. Work around one stays what it is ("Anama ad günü hədiyyəsi almaq" is a task; "Novruz konserti 19:00" is a meeting). Calendar items saved before this are found too: Calendar › Reminders › Birthdays shows "Found in your calendar" with a key that moves them.

## A whole new timetable

Normally lessons join the current timetable. A comment line `# yeni cədvəl` (or the switch "Make these lessons the whole timetable" in the review, or Timetable › Paste a new timetable) makes the list's lessons the whole timetable: the old one goes to the history and "Restore previous timetable" brings it back.

## Clashing lessons

Before saving, lessons that overlap a saved lesson on the same day (and in a week where both happen) are marked. Keeping such a line **replaces** the older lesson; skipping it keeps the old one. "Replace all" and "Skip all clashing" set every marked line at once. A line that clashes with an earlier line of the same list starts skipped. Timetable shows a clean-up when saved lessons overlap: it lists the older one of each overlap and removes them together after a confirmation.

## Lesson reminders

A lesson left on "As set" in Alarms gets a short spoken reminder when it starts ("Riyazi analiz S dərsi başlayır, otaq 2-504") and a quiet notification. It never rings like an alarm. With the phone on Vibrate it only buzzes once; on Silent it only shows the notification.

## Limits

- At most 50 lines are read.
- A date in the past is refused, and so is a reminder or meeting earlier today.
- A part with no known shape is shown as "Not understood", and that line is not added.
