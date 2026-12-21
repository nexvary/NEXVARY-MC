#!/usr/bin/env bash
# Disposable debug emulator: simulate process termination with incomplete snapshots.
set -euo pipefail
app=com.nexvary.mc
adb shell am start -W -n "$app/.MainActivity"
adb shell run-as "$app" touch cache/input-interrupted.tmp cache/encoded-interrupted.tmp cache/keep-probe
adb shell am force-stop "$app"
adb shell settings put system font_scale 1.5
trap 'adb shell settings put system font_scale 1.0' EXIT
adb shell am start -W -n "$app/.MainActivity"
for i in {1..20}; do
  if adb shell "run-as $app sh -c 'test -e cache/keep-probe && test ! -e cache/input-interrupted.tmp && test ! -e cache/encoded-interrupted.tmp'"; then
    adb shell run-as "$app" rm cache/keep-probe
    sleep 2
    mkdir -p evidence
    adb exec-out screencap -p >evidence/restart-large.png
    echo 'PASS restart, removal of transient inputs and preservation of unrelated files'
    exit 0
  fi
  sleep 1
done
exit 1
