#!/usr/bin/env bash
# Disposable Android emulator only. Run after the stock-layout instrumentation suite.
set -euo pipefail
app=com.nexvary.mc
read_device(){ adb shell "$@" | tr -d '\r'; }
api="$(read_device getprop ro.build.version.sdk)"
case "$api" in 29|35|36) ;; *) exit 0 ;; esac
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
size="$(read_device wm size | awk '/Override size/{print $NF}')"
set_night(){
    # Android 10 AOSP locks night mode for the shell UID. Only change the
    # display on the disposable emulator. Run instrumentation as normal.
    if [[ "$api" == 29 && "$(read_device id -u)" != 0 ]]; then
        adb root
        adb wait-for-device
        adb shell cmd uimode night "$1"
        adb unroot
        adb wait-for-device
    else
        adb shell cmd uimode night "$1"
    fi
    read_device cmd uimode night | grep -Fx "Night mode: $1"
}
restore(){
    adb shell wm size "${size:-reset}"
    adb shell wm density "${density:-reset}"
    restore_setting user_rotation "$rotation"
    restore_setting accelerometer_rotation "$auto"
    restore_setting font_scale "$font"
    set_night "${night:-no}"
}
trap restore EXIT
side="$(read_device wm size | tail -1 | awk -F'[: x]+' '{print $(NF-1)<$NF?$(NF-1):$NF}')"
[[ "$side" =~ ^[0-9]+$ ]]
adb shell settings put system accelerometer_rotation 0
for profile in compact wide; do
    if [[ "$profile" == compact ]]; then
        mode=yes; scale=1.35; dpi=$((side*160/340)); pattern='night'; count=10
    else
        mode=no; scale=1.0; dpi=240; pattern='day-wide'; count=2
    fi
    adb shell am force-stop "$app"
    set_night "$mode"
    adb shell settings put system user_rotation 0
    # Change the natural dimensions so a portrait-only home screen cannot
    # delay rotation until after the first Activity has been created.
    if [[ "$profile" == wide ]]; then
        # Android 10 clamps each forced dimension to twice the physical
        # value. The default CI image is only 320 pixels wide.
        if [[ "$api" == 29 ]]; then
            dpi=120
            adb shell wm size 640x400
        else
            adb shell wm size 1280x800
        fi
    fi
    adb shell settings put system font_scale "$scale"
    adb shell wm density "$dpi"
    sleep 3
    if [[ "$profile" == wide ]]; then
        adb shell am start -W -n "$app/.MainActivity"
        for i in {1..20}; do
            if read_device am get-config | grep -E '^config: .*-land-'; then break; fi
            sleep 1
        done
        read_device wm size
        read_device wm density
    fi
    adb shell am instrument -w -e appearance "$profile" -e class com.nexvary.mc.AppearanceTest \
        com.nexvary.mc.test/androidx.test.runner.AndroidJUnitRunner | tee "evidence/ui-$profile.txt"
    grep -Eq '^OK \(1 test[s]?\)' "evidence/ui-$profile.txt"
    adb exec-out run-as "$app" cat files/ui-audit.txt >"evidence/ui-$profile-audit.txt"
    [[ "$(grep -c ' PASS$' "evidence/ui-$profile-audit.txt")" -eq "$count" ]]
    for f in $(read_device run-as "$app" ls files | grep -E "^ui-[a-z]{2}-$pattern-(compare|fields)\\.png$"); do
        adb exec-out run-as "$app" cat "files/$f" >"evidence/$f"
    done
done
