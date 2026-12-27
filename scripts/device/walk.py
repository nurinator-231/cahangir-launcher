#!/usr/bin/env python3
"""Uses the installed launcher like a person would and writes down what happened (see .github/workflows/device.yml).

walk.py <apk> <out dir> [scan]. "scan" opens only the page windows and the scanner. Needs one running emulator with root (google_apis image). Fails when the app crashed, when a
touch did something else than it should, or when the scanner does not open.
"""
import json, math, pathlib, re, subprocess, sys, threading, time

APK, OUT = sys.argv[1], pathlib.Path(sys.argv[2])
ONLY_SCAN = "scan" in sys.argv[3:]
ONLY_RUSH = "rush" in sys.argv[3:]
ONLY_FOLDERS = "folders" in sys.argv[3:]
OUT.mkdir(parents=True, exist_ok=True)
PKG = "com.cahangir.launcher"
notes, wrong = [], []
T0 = time.time()


def adb(*a, raw=False, timeout=60):
    try:
        r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
        return r.stdout if raw else (r.stdout + r.stderr).decode(errors="replace").strip()
    except subprocess.TimeoutExpired:
        note(f"      no answer in {timeout} s: adb {' '.join(a)[:120]} (devices: {subprocess.run(['adb', 'devices'], capture_output=True).stdout.decode().split()[4:]})")
        return b"" if raw else "timeout"


def sh(c, **k): return adb("shell", c, **k)
def note(s): s = f"{time.time() - T0:6.1f} {s}"; print(s, flush=True); notes.append(s)
def expect(ok, what): note(("ok    " if ok else "WRONG ") + what); (None if ok else wrong.append(what))


def shot(name):
    (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True))


W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
U = min(W / 384, H / 832 * 1.12)
X = lambda d: W / 2 + (d - 192) * U
Y = lambda d: d * H / 832


def swipe(x0, y0, x1, y1, ms=180, during=None):
    """A finger from one place (pixels) to another; [during] = name of a picture taken half way."""
    t = threading.Thread(target=sh, args=(f"input swipe {x0:.0f} {y0:.0f} {x1:.0f} {y1:.0f} {ms}",))
    t.start()
    if during: time.sleep(ms / 2000 + 0.15); shot(during)
    t.join()


def texts():
    for _ in range(3):
        sh("rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml")
        x = sh("cat /sdcard/w.xml")
        if "<node" in x: break
        time.sleep(1)
    out = []
    for n in re.findall(r"<node [^>]*>", x):
        b = list(map(int, re.findall(r"\d+", re.search(r'bounds="([^"]*)"', n).group(1))))
        for k in ("text", "content-desc"):
            v = re.search(rf' {k}="([^"]*)"', n).group(1)
            if v: out.append((v, ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)))
    return out


def sees(*words):
    t = [v for v, _ in texts()]
    return all(any(w.lower() in v.lower() for v in t) for w in words)


def tap(word, exact=False):
    for v, (x, y) in texts():
        if v == word if exact else word.lower() in v.lower():
            sh(f"input tap {x} {y}"); time.sleep(1.4); return True
    note(f"      nothing called “{word}” to tap: " + " | ".join(v for v, _ in texts())[:400])
    return False


def pid(): return sh(f"pidof {PKG}")
def up(x=192.0, y=700.0, ms=160): swipe(X(x), Y(y), X(x), Y(y) - H * 0.42, ms); time.sleep(2.2)
def down(x=192.0, y=300.0, ms=160): swipe(X(x), Y(y), X(x), Y(y) + H * 0.42, ms); time.sleep(2.2)
def left(y=600.0): swipe(W * 0.8, Y(y), W * 0.2, Y(y), 160); time.sleep(2.6)
def right(y=600.0): swipe(W * 0.2, Y(y), W * 0.8, Y(y), 160); time.sleep(2.6)


def frames(name):
    """Frame numbers since the last call."""
    g = sh(f"dumpsys gfxinfo {PKG}")
    pick = {k: v for k, v in re.findall(r"(Total frames rendered|Janky frames|50th percentile|90th percentile|99th percentile|Number Missed Vsync): ([^\n]*)", g)}
    note(f"      frames, {name}: " + ", ".join(f"{k} {v.strip()}" for k, v in pick.items()))
    sh(f"dumpsys gfxinfo {PKG} reset")


adb("root"); time.sleep(3); adb("wait-for-device")
note(adb("install", "-r", "-g", APK, timeout=240).splitlines()[-1])
sh(f"cmd package set-home-activity {PKG}/.MainActivity")
for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"): sh(f"settings put global {s} 1")
adb("logcat", "-c")
note(f"screen {W}x{H}, {sh('wm density')}")
sh("input keyevent HOME"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(9)
first = pid()
shot("01-home"); frames("start")

def where(word):
    return next((p for v, p in texts() if v == word), None)


def carry(a, b, name):
    """A finger that holds, carries from [a] to [b], waits there (picture) and lets go."""
    m = lambda what, x, y: sh(f"input motionevent {what} {x:.0f} {y:.0f}")
    m("DOWN", *a); time.sleep(1.2)
    for i in range(1, 9): m("MOVE", a[0] + (b[0] - a[0]) * i / 8, a[1] + (b[1] - a[1]) * i / 8)
    time.sleep(1.5); m("MOVE", b[0] + 1, b[1]); time.sleep(0.8); shot(name)
    m("UP", *b); time.sleep(2.5)


def walk_folders():
    """Folders made by hand and opened by touch; after every carry the pages must still turn."""
    up()
    if sees("Swipe in any direction"): up()
    icon = lambda w: (lambda p: p and (p[0], p[1] - 60))(where(w))
    note(f"      names stand at: Clock {where('Clock')}, Drive {where('Drive')}, Files {where('Files')}")

    def turns(after):
        for i in range(2):
            right(); shot(f"51-side-{after.split()[0]}-{i}")
            if sees("Folders"): break
        expect(sees("Folders"), f"after {after} the page turns to Folders" + (" (second swipe)" if i else ""))
        return where("Folder")

    a, b = icon("Drive"), icon("Files")
    if not a or not b: return expect(False, "Drive and Files are on Apps")
    carry(a, b, "50-over-files"); shot("50-folder-made")
    note("      after the drop: " + " | ".join(v for v, _ in texts())[:300])
    f = turns("making a folder"); expect(bool(f), "the folder stands on the Folders side")
    for i in range(3 if f else 0):
        sh(f"input tap {f[0]} {f[1]}"); shot(f"52-opening-{i}"); time.sleep(1.4); shot(f"53-open-{i}")
        expect(sees("Drive", "Files"), f"a touch opens it, time {i + 1}")
        sh("input keyevent BACK"); time.sleep(1.8); shot(f"53-shut-{i}")
        expect(sees("Folders") and not where("Drive"), "Back closes it, the page stays")
    sh("input keyevent HOME"); time.sleep(2.5); up()
    if not where("Maps"): up()
    f = where("Folder")
    if f:
        sh(f"input tap {f[0]} {f[1]}"); time.sleep(1.6); shot("54-open-on-apps")
        expect(sees("Drive", "Files"), "opens on Apps too")
        c = where("Files")
        if c:
            sh(f"input tap {c[0]} {c[1]}"); time.sleep(3.5); shot("55-app-from-folder")
            expect("documentsui" in sh("dumpsys activity activities | grep -m1 topResumed").lower(), "an app starts from inside")
        sh("input keyevent HOME"); time.sleep(2.5); shot("56-home-after"); up()
        if not where("Maps"): up()
    # The places at the top take an app to the home screen; the pages must turn afterwards as before.
    c = icon("Maps")
    if c: carry(c, (W * 0.25, 385), "57-over-the-top"); shot("57-after-the-top"); turns("a drop at the top")
    expect(pid() == first, "folders without a crash")
    frames("folders")


def walk_home():
    # --- Home: the hand follows the finger along the arc
    R = 212 * U
    CX, CY = X(192), Y(574) + R
    at = lambda deg: (CX + R * math.sin(math.radians(deg)), CY - R * math.cos(math.radians(deg)))
    swipe(*at(-32), *at(32), 2400, during="02-dial-held"); time.sleep(0.2); shot("03-dial-let-go"); time.sleep(3)
    frames("dial")

    # --- Apps: the letters
    up(); shot("04-apps"); 
    if sees("Swipe in any direction"): note("      the first swipe did not leave home"); up()
    expect(not sees("Swipe in any direction") and pid() == first, "Apps opens")
    swipe(X(356), Y(200), X(356), Y(660), 2600, during="05-letters-held"); time.sleep(0.3); shot("06-letters-let-go"); time.sleep(2.2)
    frames("letters")
    right(); shot("07-folders"); left(); left(); shot("08-search"); sh("input keyevent BACK"); time.sleep(1.2); right(300); shot("08-apps-again")

    # --- Focus: a page swipe over the ring must not change the time
    up()
    if not sees("Start"): note("      one page behind"); up()
    shot("09-focus")
    expect(sees("25"), "Focus stands on 25 minutes")
    swipe(X(192 + 139), Y(494) - 100 * U, X(192 + 139), Y(494) - 100 * U - H * 0.3, 200); time.sleep(1.6); shot("10-after-swipe-on-ring")
    gone = not sees("Start")
    expect(gone, "a swipe that starts on the ring turns the page")
    if gone: down()
    expect(sees("25"), "and the time is still 25")
    RY = Y(494) - 140 * U  # the ring's centre
    knob = lambda m, r=140: (X(192) + r * U * math.sin(math.radians(m * 3)), RY - r * U * math.cos(math.radians(m * 3)))
    swipe(*knob(25), *knob(45), 1500, during="11-ring-held"); time.sleep(1.2); shot("12-ring-let-go")
    expect(not sees("25"), "the ring turns when its knob is pulled")
    right(700); shot("13-limits"); left(700); left(700); shot("14-modes"); right(700)
    frames("focus")

    # --- Flight and Cahangir
    up(150, 760); shot("15-flight")
    right(640); shot("16-devices"); left(640); left(640); shot("17-air"); right(640)
    up(192, 760); shot("18-cahangir")
    right(560); shot("19-today"); left(560); left(560); shot("20-everything"); right(560)
    frames("flight and cahangir")
    sh("input keyevent HOME"); time.sleep(2)
    right(420); shot("21-board"); left(420); left(420); shot("22-tasks"); right(420)
    expect(pid() == first, "every page and side without a crash")

    # --- Customise
    sh(f"input swipe {X(60):.0f} {Y(330):.0f} {X(60):.0f} {Y(330):.0f} 900"); time.sleep(2); shot("23-customise")
    expect(sees("Customise"), "holding an empty place opens Customise")
    sh("input keyevent BACK"); time.sleep(1.5); note("      back from Customise"); shot("23-after")


def rush():
    """Quick swipes one into the other, and the phone turned while they go on: it must end on a whole page (see the pictures)."""
    import random
    r = random.Random(5)
    sh("settings put system accelerometer_rotation 0")
    sh("cmd statusbar send-disable-flag statusbar-expansion")  # what is pressed in the shade is not the launcher's doing
    def burst(w, h, n):
        c = []
        for _ in range(n):
            x, y = r.uniform(.25, .75) * w, r.uniform(.35, .65) * h
            dx, dy = r.choice([(0, -.3), (0, .3), (-.4, 0), (.4, 0)])
            c.append(f"input swipe {x:.0f} {y:.0f} {min(max(x + dx * w, 40), w - 40):.0f} {min(max(y + dy * h, 90), h - 90):.0f} {r.randint(40, 110)}")
        return "; ".join(c)
    turned = 0
    for i in range(14 if ONLY_RUSH else 4):
        w, h = (H, W) if turned else (W, H)
        # A swipe down on the first page opens the notification shade, as it should; the next swipes would work in there.
        sh("cmd statusbar collapse"); time.sleep(1)
        if sees("Customise"): sh("input keyevent BACK"); time.sleep(2)
        t = threading.Thread(target=sh, args=(burst(w, h, 12),), kwargs={"timeout": 120}); t.start()
        if i % 2: time.sleep(1.2); turned ^= 1; sh(f"settings put system user_rotation {turned}")
        t.join(); time.sleep(3.5)
        if ONLY_RUSH: shot(f"40-rush-{i:02d}-early")
        # The emulator draws about two frames a second and a movement goes on by a tenth of a second in each: it needs its time.
        time.sleep(9); shot(f"40-rush-{i:02d}")
        front = sh("dumpsys activity activities | grep -m1 topResumedActivity")
        expect(pid() == first and PKG in front, f"quick swipes, round {i}: the launcher is in front ({front.split('/')[0][-40:]})")
        if PKG not in front: sh("input keyevent HOME"); time.sleep(3)
    # On its side, page by page.
    sh("settings put system user_rotation 1"); time.sleep(3); sh("input keyevent HOME"); time.sleep(2); shot("41-side-home")
    flick = lambda: (sh(f"input swipe {H * .4:.0f} {W * .75:.0f} {H * .4:.0f} {W * .25:.0f} 160"), time.sleep(2.5))
    for name in ("42-side-apps", "43-side-focus", "44-side-flight", "45-side-cahangir"): flick(); shot(name)
    sh("settings put system user_rotation 0"); time.sleep(3); shot("46-upright-again")
    sh("input keyevent HOME"); time.sleep(2)
    expect(pid() == first, "turned to its side and back without a crash")
    sh("cmd statusbar send-disable-flag none")
    frames("rush")


if ONLY_FOLDERS: walk_folders()
elif ONLY_RUSH: rush()
elif not ONLY_SCAN: walk_home(); rush()

# --- The scanner, twice, as the user did
def page(name):
    note(f"      opening {name}")
    sh(f"am start -n {PKG}/.ui.CahangirPagesActivity -d cahangir-page:{name}"); time.sleep(3)
page("Devices"); shot("24-devices-page")
before = pid()
for i in () if ONLY_FOLDERS else (1, 2):
    if not sees("Scan invite") and not tap("Join with a QR code"): break
    tap("Scan invite", True); time.sleep(3); shot(f"25-scan-{i}")
    note("      in front: " + sh("dumpsys activity activities | grep -m1 topResumedActivity"))
    expect(pid() == before and before != "", f"Scan, time {i}: the launcher is still running")
    if PKG not in sh("dumpsys activity activities | grep -m1 topResumedActivity"): sh("input keyevent BACK"); time.sleep(1.5)
    page("Devices")
page("Status"); shot("26-status")
sh(f"input swipe {W//2} {H*3//4} {W//2} {H//4} 300"); time.sleep(1.5); shot("27-status-end")

mem = sh(f"dumpsys meminfo {PKG}")
note("      " + " / ".join(l.strip() for l in mem.splitlines() if re.search(r"(Java Heap|Native Heap|Graphics|TOTAL PSS):", l)))
log = adb("logcat", "-d", timeout=120)
(OUT / "log.txt").write_text("\n".join(l for l in log.splitlines() if re.search(r"cahangir|START u0|AndroidRuntime|Component|MLKit|mlkit|FATAL|ANR", l, re.I))[-400_000:])
expect("FATAL EXCEPTION" not in log or PKG not in log[log.find("FATAL EXCEPTION"):][:400], "no crash in the log")
note(f"\n{len(wrong)} wrong" + "".join(f"\n- {w}" for w in wrong))
(OUT / "walk.txt").write_text("\n".join(notes))
sys.exit(1 if wrong else 0)
