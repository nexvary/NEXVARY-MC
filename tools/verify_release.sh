#!/usr/bin/env bash
# Compare a public release with a separately authenticated local build and certificate.
set -euo pipefail
: "${TRUSTED_CERT_SHA256:?Set the expected owner certificate digest}"
local_apk=${1:?Supply the local signed APK}
tag=${2:?Supply a release tag}
name=$(basename "$local_apk")
dir=$(mktemp -d)
trap 'rm -f -- "$dir/$name" "$dir/SHA256SUMS"; rmdir "$dir"' EXIT
verify() {
    local info
    info=$(apksigner verify --verbose --print-certs "$1")
    test "$(echo "$info" | grep -c '^Signer #[0-9]* certificate SHA-256 digest:')" = 1
    test "$(echo "$info" | awk '/^Signer #1 certificate SHA-256 digest:/ {print $NF}')" = "$TRUSTED_CERT_SHA256"
    aapt2 dump badging "$1" > "$dir/badging"
    grep -q "^package: name='com.nexvary.mc'" "$dir/badging"
    if grep -Eq "application-debuggable|android.permission.(INTERNET|READ_MEDIA_IMAGES)" "$dir/badging"; then exit 1; fi
    rm "$dir/badging"
}
verify "$local_apk"
gh release download "$tag" -R nexvary/NEXVARY-MC -p "$name" -p SHA256SUMS -D "$dir"
cmp "$local_apk" "$dir/$name"
verify "$dir/$name"
(cd "$dir"; sha256sum "$name" | grep -Fxf SHA256SUMS)
