#!/usr/bin/env bash
# check-registrars.sh <apk>: every component registrar the manifest names must still have its empty constructor in the
# minified APK. ML Kit creates them by name; without the constructor the QR scanner crashes the launcher (Dec 26).
set -euo pipefail
APK="$1"
AAPT2="$ANDROID_HOME/build-tools/36.0.0/aapt2"
ANALYZER="$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer"
[ -x "$ANALYZER" ] || ANALYZER=$(ls -d "$ANDROID_HOME"/cmdline-tools/*/bin/apkanalyzer | tail -1)
NAMES=$("$AAPT2" dump xmltree --file AndroidManifest.xml "$APK" | grep -o 'com\.google\.firebase\.components:[A-Za-z0-9_.$]*' | sed 's/^[^:]*://' | sort -u)
[ -n "$NAMES" ] || { echo "::error::No registrars in the manifest: the check no longer checks anything."; exit 1; }
"$ANALYZER" dex packages --defined-only "$APK" > /tmp/dex.txt
BAD=0
for N in $NAMES; do
  if grep -F "$N <init>()" /tmp/dex.txt > /dev/null; then echo "ok $N"; else echo "::error::$N lost its constructor (app/proguard-rules.pro)"; BAD=1; fi
done
exit $BAD
