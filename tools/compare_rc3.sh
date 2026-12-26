#!/usr/bin/env bash
# Only invoked on the fresh API 35 emulator of the RC4 PR. Debug APKs only.
# Preserve the same app identity, emulator and debug certificate throughout.
set -euo pipefail
app=com.nexvary.mc
[[ "${GITHUB_ACTIONS:-}" == true ]]
[[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 35 ]]
[[ "$(adb shell getprop ro.boot.qemu | tr -d '\r')" == 1 || "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
[[ -z "$(adb shell pm list packages "$app" | tr -d '\r')" ]]
adb shell cmd connectivity airplane-mode enable
adb shell settings get global airplane_mode_on | grep -q 1
mkdir -p evidence
csv=evidence/paired-startup.csv
echo 'round,build,total_ms' > "$csv"
install_debug(){
    adb install -r -d -t "$1" | grep -q Success
    adb shell dumpsys package "$app" > "$work/dump"
    grep -q "versionCode=$2 " "$work/dump"
    grep -q DEBUGGABLE "$work/dump"
}
measure(){
    adb shell am force-stop "$app"
    sleep 1
    adb shell am start -W -n "$app/.MainActivity" | tr -d '\r' > "$work/launch"
    grep -q '^Status: ok' "$work/launch"
    grep -q '^LaunchState: COLD' "$work/launch"
    local ms
    ms=$(awk '/^TotalTime:/ {print $2}' "$work/launch")
    [[ "$ms" =~ ^[0-9]+$ ]]
    echo "$1,$2,$ms" | tee -a "$csv"
}
work=$(mktemp -d)
trap 'rm -f "$work/dump" "$work/launch"; rmdir "$work"' EXIT
base=app/build/outputs/apk/debug/rc3-baseline.apk
new=app/build/outputs/apk/debug/app-debug.apk
install_debug "$base" 11
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# The two RC4 regression cases must expose the original defects. No arbitrary
# instrumentation abort, missing test or unrelated exception counts as a failure.
suite="$app.MixedBatchTest"
tests="$suite#retryRechecksActualFormatAndPreservesExplicitPdfChoice,$suite#actionableDiagnosticsDoNotLeakProviderMessages"
runner="$app.test/androidx.test.runner.AndroidJUnitRunner"
adb shell am instrument -w -e class "$tests" "$runner" | tr -d '\r' | tee evidence/rc3-regression.txt
grep -q 'Tests run: 2, *Failures: 2' evidence/rc3-regression.txt
grep -q 'retryRechecksActualFormatAndPreservesExplicitPdfChoice(' evidence/rc3-regression.txt
grep -q 'actionableDiagnosticsDoNotLeakProviderMessages(' evidence/rc3-regression.txt
test "$(grep -Ec '^(java.lang.AssertionError|org.junit.ComparisonFailure)' evidence/rc3-regression.txt)" -eq 2
echo 'RC3: both regression assertions reproduced'
install_debug "$new" 12
adb shell am instrument -w -e class "$tests" "$runner" | tr -d '\r' > evidence/rc4-regression.txt
grep -q '^OK (2 tests)' evidence/rc4-regression.txt
echo 'RC4: both regressions passed'
# Discard warmups. Pair fresh processes, keeping the OS and filesystem warm.
for i in {0..10}; do
    install_debug "$base" 11
    measure "$i" RC3
    install_debug "$new" 12
    measure "$i" RC4
done
python3 - "$csv" <<'PY'
import csv, statistics, sys
with open(sys.argv[1]) as source:
    rows=list(csv.DictReader(source))
for build in ["RC3","RC4"]:
    values=[int(row["total_ms"]) for row in rows if row["build"]==build and int(row["round"])>0]
    assert len(values)==10
    print(build,"process-cold median_ms",statistics.median(values),"nearest_rank_p95_ms",max(values))
PY
