#!/usr/bin/env bash
# Disposable Android emulator only. Run after the stock-layout instrumentation suite.
set -euo pipefail
app=com.nexvary.mc
read_device(){ adb shell "$@" | tr -d '\r'; }
case "$(read_device getprop ro.build.version.sdk)" in 29|35|36) ;; *) exit 0 ;; esac
[[ "$(read_device getprop ro.kernel.qemu)" == 1 || "$(read_device getprop ro.boot.qemu)" == 1 ]] || {
    echo "Refusing to change display settings on physical hardware" >&2
    exit 1
}
font="$(read_device settings get system font_scale)"
rotation="$(read_device settings get system user_rotation)"
auto="$(read_device settings get system accelerometer_rotation)"
density="$(read_device wm density | awk '/Override density/{print $NF}')"
night="$(read_device cmd uimode night | awk '/Night mode:/{print $NF}')"
restore_setting(){
    if [[ "$2" == null ]]; then adb shell settings delete system "$1"
    else adb shell settings put system "$1" "$2"
    fi
}
restore(){
    adb shell wm density "${density:-reset}"
    restore_setting user_rotation "$rotation"
    restore_setting accelerometer_rotation "$auto"
    restore_setting font_scale "$font"
    adb shell cmd uimode night "${night:-no}"
}
trap restore EXIT
side="$(read_device wm size | tail -1 | awk -F'[: x]+' '{print $(NF-1)<$NF?$(NF-1):$NF}')"
[[ "$side" =~ ^[0-9]+$ ]]
adb shell settings put system accelerometer_rotation 0
for profile in compact wide; do
    if [[ "$profile" == compact ]]; then
        mode=yes; angle=0; scale=1.35; width=340; pattern='night'; count=10
    else
        mode=no; angle=1; scale=1.0; width=650; pattern='day-wide'; count=2
    fi
    adb shell am force-stop "$app"
    adb shell cmd uimode night "$mode"
    adb shell settings put system user_rotation "$angle"
    adb shell settings put system font_scale "$scale"
    adb shell wm density "$((side*160/width))"
    sleep 3
    adb shell am instrument -w -e appearance "$profile" -e class com.nexvary.mc.AppearanceTest \
        com.nexvary.mc.test/androidx.test.runner.AndroidJUnitRunner | tee "evidence/ui-$profile.txt"
    grep -Eq '^OK \(1 test[s]?\)' "evidence/ui-$profile.txt"
    adb exec-out run-as "$app" cat files/ui-audit.txt >"evidence/ui-$profile-audit.txt"
    [[ "$(grep -c ' PASS$' "evidence/ui-$profile-audit.txt")" -eq "$count" ]]
    for f in $(read_device run-as "$app" ls files | grep -E "^ui-[a-z]{2}-$pattern-(compare|fields)\\.png$"); do
        adb exec-out run-as "$app" cat "files/$f" >"evidence/$f"
    done
done
