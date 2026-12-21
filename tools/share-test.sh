#!/usr/bin/env bash
# Disposable Android emulator, with debug app and instrumentation APKs installed.
set -euo pipefail
cd "$(dirname "$0")/.."
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Android SDK required}}
tools="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
if [[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') != 1 ]]; then
  test "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1
fi
tmp=$(mktemp -d)
installed=()
cleanup() {
  for package in "${installed[@]}"; do
    adb uninstall "$package" >/dev/null || true
  done
  rm -rf -- "$tmp"
}
trap cleanup EXIT
mkdir -p evidence "$tmp/sender-assets" "$tmp/receiver-assets"
assets=app/src/androidTest/assets
cp "$assets"/{1.jpg,6.jpg,other.png,other.webp,metadata.pdf} "$tmp/sender-assets"
base64 -d "$assets/heif.b64" > "$tmp/sender-assets/sample.heic"
printf 'not a supported format' > "$tmp/sender-assets/unknown"
printf '\377\330\377\341\000\050\001' > "$tmp/sender-assets/corrupt"
# Ephemeral certificate for the independent fixtures only. Never sign the target.
python3 -c 'import secrets;print(secrets.token_hex(20))' > "$tmp/password"
keytool -genkeypair -keyalg RSA -keysize 2048 -alias lab -dname CN=DisposableFixture \
  -validity 2 -keystore "$tmp/lab.jks" -storepass:file "$tmp/password" -keypass:file "$tmp/password" >/dev/null
for name in sender receiver; do
  src="tools/share/$name"
  dir="$tmp/$name"
  mkdir -p "$dir"
  javac -source 8 -target 8 -classpath "$platform" -d "$dir" "$src"/*.java
  "$tools/d8" --min-api 29 --lib "$platform" --output "$dir" "$dir"/lab/mc/"$name"/*.class
  "$tools/aapt2" link -I "$platform" --manifest "$src/AndroidManifest.xml" \
    -A "$tmp/$name-assets" -o "$dir/probe.apk"
  (cd "$dir"; zip -q probe.apk classes.dex)
  "$tools/apksigner" sign --ks "$tmp/lab.jks" --ks-pass "file:$tmp/password" "$dir/probe.apk"
  adb install --no-incremental "$dir/probe.apk"
  installed+=("lab.mc.$name")
done
adb shell pm list packages -U | tr -d '\r' | grep -E '^package:(lab.mc.(sender|receiver)|com.nexvary.mc) uid:' > "$tmp/ids"
test "$(awk '{print $2}' "$tmp/ids" | sort -u | wc -l)" -eq 3
adb shell am instrument -w -e lab true -e class com.nexvary.mc.MixedBatchTest#manifestAndRouting \
  com.nexvary.mc.test/androidx.test.runner.AndroidJUnitRunner | tee evidence/cross-uid.txt
grep -Eq '^OK \(1 test\)' evidence/cross-uid.txt
adb exec-out run-as com.nexvary.mc cat files/share-report.txt | tee evidence/share-report.txt
grep -qx 'PASS cross-UID single and mixed delivery, payload digests, expiring URI grants' evidence/share-report.txt
