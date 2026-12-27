#!/usr/bin/env python3
"""What the launcher costs while nobody touches it, and what coming back to it looks like: power.py <out> <name>=<apk> ...

The emulator knows nothing of a battery. What it can show: how often the launcher draws, how much processor time it takes
on every page, behind another app and while turning pages, whether Android had to make it anew, and what is on the screen
in the first moments after Home was asked for (short stay, long stay, memory asked back, process ended, settings changed).
"""
import collections, pathlib, re, subprocess, sys, time
from PIL import Image, ImageChops

OUT = pathlib.Path(sys.argv[1]); OUT.mkdir(parents=True, exist_ok=True)
APKS = [a.split("=", 1) for a in sys.argv[2:]]
PKG = "com.cahangir.launcher"
lines = []


def adb(*a, timeout=180, raw=False):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired: return b"" if raw else "timeout"
    return r.stdout if raw else (r.stdout + r.stderr).decode(errors="replace").strip()


def sh(c, **k): return adb("shell", c, **k)
def note(s): print(s, flush=True); lines.append(s); (OUT / "power.txt").write_text("\n".join(lines))


adb("root"); time.sleep(3); adb("wait-for-device")
W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
swipe = lambda x0, y0, x1, y1, ms=160: sh(f"input swipe {x0 * W:.0f} {y0 * H:.0f} {x1 * W:.0f} {y1 * H:.0f} {ms}")
up = lambda: (swipe(.5, .84, .5, .42), time.sleep(2.6))
down = lambda: (swipe(.5, .35, .5, .77), time.sleep(2.6))
left = lambda: (swipe(.8, .72, .2, .72), time.sleep(2.6))
right = lambda: (swipe(.2, .72, .8, .72), time.sleep(2.6))
pid = lambda: (sh(f"pidof {PKG}").split() or ["0"])[0]
HZ = int(sh("getconf CLK_TCK") or 100)


def threads():
    out = collections.Counter()
    for l in sh(f"cat /proc/{pid()}/task/*/stat").splitlines():
        m = re.match(r"\d+ \((.*)\) \S (.*)", l)
        if m: f = m[2].split(); out[m[1]] += (int(f[10]) + int(f[11])) * 1000 // HZ
    return out


def switches():
    return sum(int(x) for x in re.findall(r"^voluntary_ctxt_switches:\s+(\d+)", sh(f"cat /proc/{pid()}/task/*/status"), re.M))


def rest(name, what, seconds=30):
    sh(f"dumpsys gfxinfo {PKG} reset"); a, s0, t0 = threads(), switches(), time.time()
    time.sleep(seconds)
    b, s1, dt = threads(), switches(), time.time() - t0
    frames = re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {PKG}"))
    d = b - a
    note(f"{name:4} {what:28} frames {frames[1] if frames else '?':>4}  cpu {sum(d.values()) / dt:6.2f} ms/s  wakeups {(s1 - s0) / dt:6.1f}/s   " +
         ", ".join(f"{k} {v / dt:.1f}" for k, v in d.most_common(6)))


def coming(name, what, before, after=lambda: None, go="input keyevent HOME", shots=16):
    """Pictures of the moments after Home was asked for, compared with how it looks once at rest."""
    before(); p0 = pid()
    adb("logcat", "-c")
    sh("rm -f /data/local/tmp/b*.raw")
    sh(f"cd /data/local/tmp; {go} & i=10; while [ $i -lt {10 + shots} ]; do date +%s%N > b$i.t; screencap b$i.raw; i=$((i+1)); done; wait")
    time.sleep(6); sh("cd /data/local/tmp; date +%s%N > b99.t; screencap b99.raw")
    pics = []
    for f in sorted(sh("cd /data/local/tmp; ls b*.raw").split()):
        if not f.endswith(".raw"): continue
        t = int((sh(f"cat /data/local/tmp/{f[:-4]}.t") or "0").strip() or 0)
        adb("pull", f"/data/local/tmp/{f}", "/tmp/b.raw"); b = pathlib.Path("/tmp/b.raw").read_bytes()
        w, h = int.from_bytes(b[0:4], "little"), int.from_bytes(b[4:8], "little")
        if len(b) < w * h * 4: continue
        pics.append((t, Image.frombuffer("RGBA", (w, h), b[len(b) - w * h * 4:], "raw", "RGBA", 0, 1).convert("RGB").resize((w // 4, h // 4))))
    if len(pics) < 3: note(f"{name:4} {what}: no pictures"); return
    end = pics[-1][1]; top = end.height // 22  # without the status bar
    box = (0, top, end.width, end.height)
    def off(p): return sum(1 for v in ImageChops.difference(p.crop(box), end.crop(box)).convert("L").getdata() if v > 26) / (end.width * (end.height - top)) * 100
    t0 = pics[0][0]
    made = "made anew" if "launcher created" in sh("logcat -d -s CahangirLaunch") else "still there"
    note(f"{name:4} back after {what:22} process {'the same' if pid() == p0 else 'new'}, screen {made}; differs from rest (ms: %): " +
         "  ".join(f"{(t - t0) // 1_000_000}: {off(p):.1f}" for t, p in pics[:-1]))
    show = pics[:-1][:12] + pics[-1:]
    sheet = Image.new("RGB", (sum(p.width // 2 + 6 for _, p in show), end.height // 2), (255, 0, 255)); x = 0
    for _, p in show: sheet.paste(p.resize((p.width // 2, p.height // 2)), (x, 0)); x += p.width // 2 + 6
    sheet.save(OUT / f"{name}-back-{re.sub('[^a-z0-9]+', '-', what.lower())}.png")
    after()


def other(seconds): sh("am start -a android.settings.SETTINGS"); time.sleep(seconds)


for name, apk in APKS:
    adb("uninstall", PKG)
    sh("settings put global auto_time 0")
    for s in ("window_animation_scale", "transition_animation_scale"): sh(f"settings put global {s} 0")
    note(f"{name}: " + adb("install", "-r", "-g", apk, timeout=300).splitlines()[-1])
    sh(f"cmd package set-home-activity {PKG}/.MainActivity"); sh("input keyevent HOME"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(15)
    sh(f"cmd notification allow_listener {PKG}/{PKG}.core.system.NotificationsService")
    sh(f"settings put secure enabled_accessibility_services {PKG}/{PKG}.core.system.FocusGuardService:{PKG}/{PKG}.core.system.HomeActionsService; settings put secure accessibility_enabled 1")
    time.sleep(3); up(); down(); time.sleep(8)
    rest(name, "Home, at rest", 60)
    right(); time.sleep(5); rest(name, "Home left"); left()
    for page in ("Apps", "Focus", "Flight", "Cahangir"): up(); time.sleep(6); rest(name, page + ", at rest")
    sh("input keyevent HOME"); time.sleep(3)
    sh(f"dumpsys gfxinfo {PKG} reset"); a, t = threads(), time.time()
    for _ in range(4): up()
    for _ in range(4): down()
    d = threads() - a
    f = re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {PKG}"))
    note(f"{name:4} eight page turns: {sum(d.values())} ms of processor, {f[1] if f else '?'} frames   " + ", ".join(f"{k} {v}" for k, v in d.most_common(6)))
    other(20); rest(name, "behind another app", 60)
    a, t = threads(), time.time()
    for i in range(6):
        sh(f"am start -a android.settings.{('WIFI_SETTINGS', 'SETTINGS', 'DISPLAY_SETTINGS')[i % 3]}"); time.sleep(1.5); swipe(.5, .8, .5, .3); time.sleep(1)
        sh(f"cmd notification post -S bigtext -t T{i} tag{i} text")
    d = threads() - a
    note(f"{name:4} another app in use, 6 windows and 6 notifications: {sum(d.values())} ms   " + ", ".join(f"{k} {v}" for k, v in d.most_common(6)))
    sh("input keyevent HOME"); time.sleep(3)

    # A day is made of these: an app for a minute or more, then home for a few seconds.
    a, t = threads(), time.time()
    for _ in range(3): other(65); sh("input keyevent HOME"); time.sleep(6)
    d = threads() - a
    note(f"{name:4} three short visits, a minute apart: {sum(d.values()) // 3} ms each   " + ", ".join(f"{k} {v // 3}" for k, v in d.most_common(6)))
    other(5); a = threads()
    for i in range(30): sh(f"cmd notification post -t Music{i} player text{i}"); time.sleep(.3)
    d = threads() - a
    note(f"{name:4} one notification changing 30 times behind another app: {sum(d.values())} ms   " + ", ".join(f"{k} {v}" for k, v in d.most_common(6)))
    sh("input keyevent HOME"); time.sleep(4)

    coming(name, "a short stay", lambda: other(6))
    coming(name, "an app opened from Apps", lambda: (up(), other(6)))
    def long_stay():
        other(3); sh(f"date @{int(sh('date +%s')) + 47 * 60}"); time.sleep(20)
    coming(name, "47 minutes away", long_stay)
    coming(name, "memory asked back", lambda: (other(4), sh(f"am send-trim-memory {PKG} COMPLETE"), time.sleep(18)))
    coming(name, "the process ended", lambda: (other(4), sh(f"kill -9 {pid()}"), time.sleep(5)), shots=24)
    coming(name, "dark mode changed", lambda: (other(3), sh("cmd uimode night yes"), time.sleep(4)))
    coming(name, "text size changed", lambda: (other(3), sh("settings put system font_scale 1.15"), time.sleep(4)), lambda: sh("settings put system font_scale 1.0"))
    coming(name, "screen size changed", lambda: (other(3), sh("wm density 480"), time.sleep(4)), lambda: sh("wm density 420"))
    coming(name, "wallpaper colours", lambda: (other(3), sh("""settings put secure theme_customization_overlay_packages '{"android.theme.customization.system_palette":"FF5722","android.theme.customization.theme_style":"VIBRANT"}'"""), time.sleep(6)))
    note(f"{name}: " + (sh(f"dumpsys activity exit-info {PKG} | grep -m6 'reason='") or "no exits"))
