#!/usr/bin/env bash
set -euo pipefail
apk=${1:?release APK required}
zipalign -c 4 "$apk"
info=$(aapt2 dump badging "$apk")
grep -Fq "package: name='com.nexvary.mc' versionCode='12' versionName='1.5.1'" <<<"$info"
if grep -q application-debuggable <<<"$info"; then exit 1; fi
if grep '^uses-permission' <<<"$info" | grep -Fv "uses-permission: name='com.nexvary.mc.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'"; then exit 1; fi
python3 tools/integrity.py "$apk"
