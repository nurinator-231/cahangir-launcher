#!/usr/bin/env python3
"""What the launcher keeps in memory and why: mem.py <out dir> <name>=<apk> [<name>=<apk> ...]  (see device.yml, "mem").

Every APK does the same: start, all pages twice, rest, System Status, another app in front, back. After each step the
numbers of Android itself are written down. The last APK is then looked into: which code holds native memory (heapprofd)
and which classes hold java memory. The emulator draws in software, so its "Graphics" is not the phone's; the list
of what the drawing keeps ("GPU" lines, from gfxinfo) is made the same way as there.
"""
import collections, json, pathlib, re, struct, subprocess, sys, time, urllib.request

OUT = pathlib.Path(sys.argv[1]); OUT.mkdir(parents=True, exist_ok=True)
APKS = [a.split("=", 1) for a in sys.argv[2:]]
PKG = "com.cahangir.launcher"
lines = []


def adb(*a, timeout=120, raw=False):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired: return b"" if raw else "timeout"
    return r.stdout if raw else (r.stdout + r.stderr).decode(errors="replace").strip()


def sh(c, **k): return adb("shell", c, **k)
def note(s): print(s, flush=True); lines.append(s); (OUT / "mem.txt").write_text("\n".join(lines))


adb("root"); time.sleep(3); adb("wait-for-device")
W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
sh("wm density 480")
swipe = lambda x0, y0, x1, y1, ms=160: sh(f"input swipe {x0 * W:.0f} {y0 * H:.0f} {x1 * W:.0f} {y1 * H:.0f} {ms}")


def snap(name, step):
    pid = sh(f"pidof {PKG}").split()[0]
    m = sh(f"dumpsys meminfo {PKG}")
    g = sh(f"dumpsys gfxinfo {PKG}")
    (OUT / f"{name}-{step}.txt").write_text(m + "\n\n" + g + "\n\n" + sh(f"showmap {pid} | sort -k3 -n -r | head -70"))
    pick = lambda k: int((re.search(rf"{k}:\s+(\d+)", m) or [0, 0])[1]) // 1024
    heap = re.search(r"Native Heap\s+(\d+).*?(\d+)\s+(\d+)\s+(\d+)\s*$", m, re.M)
    gpu = re.search(r"(Total GPU memory usage|Total memory usage):\s*\n?\s*(.*)", g)
    note(f"{name:8} {step:10} total {pick('TOTAL PSS'):4} java {pick('Java Heap'):3} native {pick('Native Heap'):3} code {pick('Code'):3} graphics {pick('Graphics'):3} other {pick('Private Other'):3} system {pick('System'):3} | native in use {int(heap[3]) // 1024 if heap else '?'} | GPU {gpu[2].strip() if gpu else '?'} | views {(re.search(r'Views:\s+(\d+)', m) or [0, '?'])[1]} windows {(re.search(r'ViewRootImpl:\s+(\d+)', m) or [0, '?'])[1]} activities {(re.search(r'Activities:\s+(\d+)', m) or [0, '?'])[1]}")


def pages():
    up = lambda: (swipe(.5, .8, .5, .38), time.sleep(2.6))
    left = lambda: (swipe(.8, .72, .2, .72), time.sleep(2.6))
    right = lambda: (swipe(.2, .72, .8, .72), time.sleep(2.6))
    for i in range(5):
        if i == 1: swipe(.93, .25, .93, .78, 2500); time.sleep(1.5); swipe(.93, .78, .93, .3, 2500); time.sleep(1.5)
        right(); left(); left(); right()
        if i < 4: up()
    for _ in range(4): swipe(.5, .35, .5, .77); time.sleep(2)
    sh("input keyevent HOME"); time.sleep(1.5)


for name, apk in APKS:
    adb("uninstall", PKG)
    note(f"{name}: " + adb("install", "-r", "-g", apk, timeout=300).splitlines()[-1])
    sh(f"cmd package set-home-activity {PKG}/.MainActivity"); sh("input keyevent HOME"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(14)
    snap(name, "1-start")
    pages(); snap(name, "2-used")
    pages(); snap(name, "3-again"); time.sleep(12); snap(name, "4-rest")
    (OUT / f"{name}-home.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True))
    sh(f"am start -n {PKG}/.ui.CahangirPagesActivity -d cahangir-page:Status"); time.sleep(6); snap(name, "5-status")
    sh("am start -a android.settings.SETTINGS"); time.sleep(6); snap(name, "6-away"); time.sleep(50); snap(name, "7-away-1min")
    sh("input keyevent HOME"); time.sleep(5); snap(name, "8-back")

# --- Who holds it: java
name = APKS[-1][0]
pid = sh(f"pidof {PKG}").split()[0]
sh("rm -f /data/local/tmp/h.hprof"); sh(f"am dumpheap -g {pid} /data/local/tmp/h.hprof"); time.sleep(12)
adb("pull", "/data/local/tmp/h.hprof", "/tmp/h.hprof", timeout=300)


def java(path):
    b = pathlib.Path(path).read_bytes()
    p = b.index(b"\0") + 1
    ids = struct.unpack(">I", b[p:p + 4])[0]; p += 12
    I = (lambda o: struct.unpack_from(">I", b, o)[0]) if ids == 4 else (lambda o: struct.unpack_from(">Q", b, o)[0])
    size = {2: ids, 4: 1, 5: 2, 6: 4, 7: 8, 8: 1, 9: 2, 10: 4, 11: 8}
    nm = {4: "boolean", 5: "char", 6: "float", 7: "double", 8: "byte", 9: "short", 10: "int", 11: "long"}
    strings, cls, n, total = {}, {}, collections.Counter(), collections.Counter()
    heap = "?"
    while p < len(b):
        tag, _, ln = struct.unpack_from(">BII", b, p); p += 9; end = p + ln
        if tag == 1: strings[I(p)] = b[p + ids:end].decode(errors="replace")
        elif tag == 2: cls[I(p + 4)] = I(p + 8 + ids)
        elif tag in (0x0C, 0x1C):
            q = p
            while q < end:
                t = b[q]; q += 1
                if t == 0xFE: heap = strings.get(I(q + 4), "?"); q += 4 + ids
                elif t in (0xFF, 0x05, 0x07, 0x89, 0x8A, 0x8B, 0x8C, 0x8D, 0x90): q += ids
                elif t == 0x01: q += 2 * ids
                elif t in (0x02, 0x03, 0x08): q += ids + 8
                elif t in (0x04, 0x06): q += ids + 4
                elif t == 0x8E: q += ids + 8
                elif t == 0x20:
                    q += 7 * ids + 8
                    k = struct.unpack_from(">H", b, q)[0]; q += 2
                    for _ in range(k): ty = b[q + 2]; q += 3 + size[ty]
                    k = struct.unpack_from(">H", b, q)[0]; q += 2
                    for _ in range(k): q += ids; ty = b[q]; q += 1 + size[ty]
                    k = struct.unpack_from(">H", b, q)[0]; q += 2 + k * (ids + 1)
                elif t == 0x21:
                    c = I(q + ids + 4); s = struct.unpack_from(">I", b, q + 2 * ids + 4)[0]; q += 2 * ids + 8 + s
                    n[heap, c] += 1; total[heap, c] += s + 8
                elif t == 0x22:
                    k = struct.unpack_from(">I", b, q + ids + 4)[0]; c = I(q + ids + 8); q += 2 * ids + 8 + k * ids
                    n[heap, c] += 1; total[heap, c] += k * 4 + 12
                elif t == 0x23:
                    k = struct.unpack_from(">I", b, q + ids + 4)[0]; ty = b[q + ids + 8]; q += ids + 9 + k * size[ty]
                    n[heap, nm[ty]] += 1; total[heap, nm[ty]] += k * size[ty] + 12
                else: raise ValueError(hex(t))
        p = end
    label = lambda c: (c + "[]") if isinstance(c, str) else strings.get(cls.get(c, 0), "?")
    per = collections.Counter()
    for (h, _), v in total.items(): per[h] += v
    note("java heaps: " + ", ".join(f"{h} {v / 1048576:.1f} MB" for h, v in per.items()))
    for (h, c), v in [x for x in total.most_common(200) if x[0][0] == "app"][:60]: note(f"  {v / 1024:9.0f} KB {n[h, c]:7}  {label(c)}")


try: java("/tmp/h.hprof")
except Exception as e: note(f"java heap not read: {e!r}")

# --- Who holds it: native, from the first moment of the app
CONF = f"""buffers {{ size_kb: 131072 }}
data_sources {{ config {{ name: "android.heapprofd" heapprofd_config {{ sampling_interval_bytes: 4096 process_cmdline: "{PKG}" shmem_size_bytes: 67108864 block_client: true }} }} }}
duration_ms: 150000
"""
pathlib.Path("/tmp/c.txt").write_text(CONF); adb("push", "/tmp/c.txt", "/data/local/tmp/c.txt")
sh("rm -f /data/misc/perfetto-traces/m")
sh(f"am force-stop {PKG}"); time.sleep(1)
tr = subprocess.Popen(["adb", "shell", "cat /data/local/tmp/c.txt | perfetto --txt -c - -o /data/misc/perfetto-traces/m"])
time.sleep(4); sh("input keyevent HOME"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(20); pages()
tr.wait(timeout=400)
adb("pull", "/data/misc/perfetto-traces/m", "/tmp/m.trace", timeout=300)
try:
    tp = pathlib.Path("/tmp/tp"); tp.write_bytes(urllib.request.urlopen("https://get.perfetto.dev/trace_processor").read())
    def q(sql):
        pathlib.Path("/tmp/q.sql").write_text(sql)
        r = subprocess.run([sys.executable, str(tp), "-q", "/tmp/q.sql", "/tmp/m.trace"], capture_output=True, text=True)
        if r.returncode: note(r.stderr[-600:])
        import csv, io
        return list(csv.reader(io.StringIO(r.stdout)))[1:]
    site = {int(i): (int(p) if p.isdigit() else None, int(f)) for i, p, f in q("select id, ifnull(parent_id,''), frame_id from stack_profile_callsite;")}
    frame = {int(i): (nm or "?", m.rsplit("/", 1)[-1]) for i, nm, m in q("select f.id, coalesce(f.deobfuscated_name, f.name, ''), m.name from stack_profile_frame f join stack_profile_mapping m on f.mapping=m.id;")}
    by, lib, tot = collections.Counter(), collections.Counter(), 0
    SKIP = ("libc.so", "libc++", "heapprofd_client.so", "libheapprofd_client_api.so", "libutils.so")
    for c, s in q("select callsite_id, sum(size) from heap_profile_allocation group by callsite_id having sum(size) > 0;"):
        s = int(s); tot += s; i = int(c); st = []
        while i is not None: p, f = site[i]; st.append(frame[f]); i = p
        st = [x for x in st if not x[1].startswith(SKIP)]
        if not st: continue
        lib[st[0][1]] += s
        by[" < ".join(f"{a[:60]} [{b}]" for a, b in st[:9])] += s
    note(f"native held after all pages: {tot / 1048576:.1f} MB")
    for k, v in lib.most_common(25): note(f"  {v / 1024:8.0f} KB  {k}")
    for k, v in by.most_common(70): note(f"  {v / 1024:8.0f} KB  {k}")
except Exception as e: note(f"native heap not read: {e!r}")
