set -eu
mkdir -p evidence
adb shell settings put global airplane_mode_on 1
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true || adb shell cmd connectivity airplane-mode enable
status=0
./gradlew connectedDebugAndroidTest || status=$?
for f in $(adb shell run-as com.nexvary.mc ls files | tr -d '\r' | grep -E '^(ar|en)-[a-z]+\.png$'); do
  adb exec-out run-as com.nexvary.mc cat "files/$f" > "evidence/$f"
done
exit "$status"
