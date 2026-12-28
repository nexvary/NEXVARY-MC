#!/usr/bin/env bash
# Compare a public release with a separately authenticated local build and certificate.
set -euo pipefail
: "${TRUSTED_CERT_SHA256:?Set the expected owner certificate digest}"
local_apk=${1:?Supply the local signed APK}
tag=${2:?Supply a release tag}
name=$(basename "$local_apk")
case "$tag:$name" in
    v1.4.0:NEXVARY-MC-1.4.0.apk) code=7 ;;
    v1.5.0:NEXVARY-MC-1.5.0.apk) code=8 ;;
    v1.5.1:NEXVARY-MC-1.5.1.apk) code=13 ;;
    v1.5.2:NEXVARY-MC-1.5.2.apk) code=14 ;;
    v1.6.0:NEXVARY-MC-1.6.0.apk) code=16 ;;
    *) exit 1 ;;
esac
test "$TRUSTED_CERT_SHA256" = 0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0
dir=$(mktemp -d)
trap 'rm -f -- "$dir/badging" "$dir/$name" "$dir/SHA256SUMS"; rmdir "$dir"' EXIT
verify() {
    local info
    info=$(apksigner verify --verbose --print-certs "$1")
    test "$(echo "$info" | grep -c '^Signer #[0-9]* certificate SHA-256 digest:')" = 1
    test "$(echo "$info" | awk '/^Signer #1 certificate SHA-256 digest:/ {print $NF}')" = "$TRUSTED_CERT_SHA256"
    aapt2 dump badging "$1" > "$dir/badging"
    grep -q "^package: name='com.nexvary.mc'" "$dir/badging"
    grep -Fq "versionCode='$code' versionName='${tag#v}'" "$dir/badging"
    zipalign -c 4 "$1"
    if grep -Eq "application-debuggable|android.permission.(INTERNET|READ_MEDIA_|MANAGE_EXTERNAL_STORAGE|READ_EXTERNAL_STORAGE|WRITE_EXTERNAL_STORAGE)" "$dir/badging"; then exit 1; fi
    rm "$dir/badging"
}
verify "$local_apk"
gh release download "$tag" -R nexvary/NEXVARY-MC -p "$name" -p SHA256SUMS -D "$dir"
cmp "$local_apk" "$dir/$name"
verify "$dir/$name"
(cd "$dir"; sha256sum "$name" | grep -Fx -f <(sed 's/\r$//' SHA256SUMS))
