#!/usr/bin/env bash
# Disposable AOSP emulators only. Keep the app installed until evidence is copied.
set -euo pipefail
mkdir -p evidence
test -f app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || ./gradlew assembleDebug assembleDebugAndroidTest
if [[ "${GITHUB_ACTIONS:-}" == true && -f app/build/outputs/apk/debug/rc3-baseline.apk &&
      "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 35 ]]; then
  bash tools/compare_rc3.sh
fi
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell getprop ro.build.version.sdk >evidence/api.txt
adb shell getprop ro.product.cpu.abi >evidence/abi.txt
adb shell grep MemTotal /proc/meminfo >evidence/ram.txt
adb shell dumpsys package com.nexvary.mc | grep -E "versionCode=|versionName=" >evidence/version.txt
grep -q "versionCode=16 " evidence/version.txt
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 30 ]; then
  adb shell cmd connectivity airplane-mode enable
else
  adb shell settings put global airplane_mode_on 1
  adb shell svc wifi disable
  adb shell svc data disable
fi
adb shell settings get global airplane_mode_on | grep -q 1
app=com.nexvary.mc
# Only application-specific counters; do not save device logs or user identifiers.
adb shell cmd uimode night no
adb shell am force-stop "$app"
adb shell am start -W -n "$app/.MainActivity" | tee evidence/startup.txt
grep -q 'Status: ok' evidence/startup.txt
adb shell am force-stop "$app"
adb shell input keyevent KEYCODE_HOME
sleep 2
read -r w h < <(adb shell wm size | tail -1 | tr -d '\r' | awk -F'[: x]+' '{print $(NF-1),$NF}')
adb shell input swipe "$((w/2))" "$((h*9/10))" "$((w/2))" "$((h/10))" 400
sleep 2
adb exec-out screencap -p >evidence/launcher.png
adb shell am instrument -w com.nexvary.mc.test/androidx.test.runner.AndroidJUnitRunner | tee evidence/tests.txt
for f in $(adb shell run-as com.nexvary.mc ls files | tr -d '\r' | grep -E '^((ar|en)-[a-z]+|ui-[a-z]{2}-day-(compare|fields))\.png$'); do
  adb exec-out run-as com.nexvary.mc cat "files/$f" > "evidence/$f"
done
grep -Eq '^OK \([0-9]+ tests?\)' evidence/tests.txt
adb exec-out run-as "$app" cat files/jpeg100.txt | tee evidence/jpeg100.txt
grep -Eq '^elapsed_ms=[0-9]+$' evidence/jpeg100.txt
adb exec-out run-as "$app" cat files/queue100.txt | tee evidence/queue100.txt
grep -q '^distinct_copies=100$' evidence/queue100.txt
for file in avif.txt ui-audit.txt heif-capabilities.txt performance.csv deep.csv quality.csv; do
  adb exec-out run-as "$app" cat "files/$file" | tee "evidence/$file"
done
grep -q '^complete,' evidence/performance.csv
grep -q 'prefix_requires_consent=true' evidence/heif-capabilities.txt
test "$(grep -c ' PASS$' evidence/ui-audit.txt)" -eq 10
bash tools/share-test.sh
bash tools/restart.sh | tee evidence/restart.txt
# Explicit DayNight smoke captures on the disposable emulator.
trap 'adb shell cmd uimode night no >/dev/null' EXIT
for night in yes no; do
  adb shell cmd uimode night "$night"
  adb shell am start -W -n "$app/.MainActivity"
  sleep 2
  adb exec-out screencap -p >"evidence/night-$night.png"
done

bash tools/ui.sh
adb logcat -b events -d -s am_anr am_crash | awk '/com[.]nexvary[.]mc/{n++} END{print "ANR_or_crash_events=" n+0}' | tee evidence/health.txt
grep -qx 'ANR_or_crash_events=0' evidence/health.txt
