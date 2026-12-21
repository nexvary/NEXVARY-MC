#!/usr/bin/env bash
# Disposable AOSP emulators only. Keep the app installed until evidence is copied.
set -euo pipefail
mkdir -p evidence
test -f app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || ./gradlew assembleDebug assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 30 ]; then
  adb shell cmd connectivity airplane-mode enable
else
  adb shell settings put global airplane_mode_on 1
  adb shell svc wifi disable
  adb shell svc data disable
fi
adb shell settings get global airplane_mode_on | grep -q 1
adb shell input keyevent KEYCODE_HOME
sleep 2
read -r w h < <(adb shell wm size | tail -1 | tr -d '\r' | awk -F'[: x]+' '{print $(NF-1),$NF}')
adb shell input swipe "$((w/2))" "$((h*9/10))" "$((w/2))" "$((h/10))" 400
sleep 2
adb exec-out screencap -p >evidence/launcher.png
adb shell am instrument -w com.nexvary.mc.test/androidx.test.runner.AndroidJUnitRunner | tee evidence/tests.txt
for f in $(adb shell run-as com.nexvary.mc ls files | tr -d '\r' | grep -E '^(ar|en)-[a-z]+\.png$'); do
  adb exec-out run-as com.nexvary.mc cat "files/$f" > "evidence/$f"
done
grep -Eq '^OK \([0-9]+ tests?\)' evidence/tests.txt
bash tools/restart.sh
