#!/usr/bin/env python3
"""Makes an APK with 160 launcher icons, so the emulator has as many apps as a phone in daily use: many.py <out.apk>.

Needs ANDROID_HOME with build-tools and a platform. The entries open nothing; they are only there to be shown.
"""
import glob, os, pathlib, struct, subprocess, sys, tempfile, zlib

out = pathlib.Path(sys.argv[1]).resolve()
home = os.environ["ANDROID_HOME"]
tools = sorted(glob.glob(f"{home}/build-tools/*"))[-1]
platform = sorted(glob.glob(f"{home}/platforms/*/android.jar"))[-1]
N, PX = 160, 192
LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"


def png(seed):
    rows = b""
    for y in range(PX):
        rows += b"\0" + b"".join(bytes(((x * (seed % 7 + 1) + y) & 255, (y * (seed % 5 + 1) + seed * 9) & 255, ((x ^ y) + seed * 31) & 255, 255)) for x in range(PX))
    part = lambda k, d: struct.pack(">I", len(d)) + k + d + struct.pack(">I", zlib.crc32(k + d))
    return b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", PX, PX, 8, 6, 0, 0, 0)) + part(b"IDAT", zlib.compress(rows, 6)) + part(b"IEND", b"")


with tempfile.TemporaryDirectory() as t:
    t = pathlib.Path(t)
    d = t / "res/drawable-xxhdpi"; d.mkdir(parents=True)
    for i in range(N): (d / f"i{i}.png").write_bytes(png(i))
    names = [f"{LETTERS[i % 26]}{'aeiou'[i % 5]}pp {i}" for i in range(N)]
    alias = "".join(f'<activity-alias android:name=".A{i}" android:targetActivity=".Main" android:exported="true" android:label="{names[i]}" android:icon="@drawable/i{i}"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity-alias>' for i in range(N))
    (t / "AndroidManifest.xml").write_text(f'<?xml version="1.0" encoding="utf-8"?><manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.many"><uses-sdk android:minSdkVersion="29" android:targetSdkVersion="35"/><application android:hasCode="false" android:label="Many"><activity android:name=".Main" android:exported="true"/>{alias}</application></manifest>')
    run = lambda *a: subprocess.run([str(x) for x in a], check=True)
    run(f"{tools}/aapt2", "compile", "--dir", t / "res", "-o", t / "res.zip")
    run(f"{tools}/aapt2", "link", "-I", platform, "--manifest", t / "AndroidManifest.xml", "-o", t / "a.apk", t / "res.zip")
    run(f"{tools}/zipalign", "-f", "4", t / "a.apk", t / "b.apk")
    run("keytool", "-genkeypair", "-keystore", t / "k", "-storepass", "android", "-keypass", "android", "-alias", "a", "-dname", "CN=a", "-keyalg", "RSA", "-validity", "9999")
    run(f"{tools}/apksigner", "sign", "--ks", t / "k", "--ks-pass", "pass:android", "--out", out, t / "b.apk")
