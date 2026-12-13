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
hədəf | Kiber təhlükəsizlik | həftədə 300 dəq | kiber
```

- **Header:** the first line is `#cahangir v1`. Other lines that start with `#` are comments. Bullets (`-`, `•`, `1.`) and ```` ``` ```` fences are ignored.
- **Line shape:** `kind | title | fields…`. Fields can come in any order and are recognised by their shape. Case and Azerbaijani letters don't matter: `TAPŞIRIQ` and `tapsiriq` are read the same way.

## Kinds

| Kind | Saved as | Needs |
|---|---|---|
| `tapşırıq` / `task` | task | title (a day is optional; with a day the deadline is that day at 23:59, or at the given time) |
| `görüş` / `hadisə` / `event` | busy event | day and start; the end is a range, a length, or +60 min |
| `xatırlat` / `reminder` | reminder | day and time |
| `dərs` / `lesson` | weekly lesson, added to the timetable (an identical lesson is not added twice) | weekday, start, and an end or length |
| `hədəf` / `goal` | goal | `həftədə N dəq` |

## Fields

- **Day:** `2026-12-14`, `bu gün`, `sabah`, `birigün`, or a weekday (`bazar ertəsi` … `bazar`). For anything except a lesson, a weekday means its next occurrence, today included.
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

## Limits

- At most 50 lines are read.
- A date in the past is refused, and so is a reminder or meeting earlier today.
- A part with no known shape is shown as "Not understood", and that line is not added.
