#!/usr/bin/env bash
# Run an independently reviewed copy from the isolated owner workstation, never from CI.
set -euo pipefail
umask 077
ulimit -c 0
[[ -z ${CI:-} && -z ${GITHUB_ACTIONS:-} && ( ${1:-} == check || ${1:-} == sign ) ]]
unset JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS CLASSPATH
tools="${ANDROID_HOME:?}/build-tools/35.0.0"
source_dir=$(cd "$(dirname "$0")"; pwd -P)
owner=$(pwd -P)
[[ "$(stat -c %a .)" = 700 && -O . ]]
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then exit 1; fi
work=$(mktemp -d "$owner/.mc.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
for file in store.zip A.zip B.zip expected-store.sha256; do
    [[ -f "$file" && ! -L "$file" && -O "$file" ]]
    cp -- "$file" "$work/"
done
if [[ "$1" == sign ]]; then
    [[ -f approval && ! -L approval && -O approval && $(stat -c %a approval) == 600 ]]
    cp approval unsigned.apk "$work/"
fi
cd "$work"
if [[ "$1" == sign ]]; then
    mapfile -t approved < approval
    [[ ${#approved[@]} == 2 && ${approved[0]} =~ ^[a-f0-9]{40}$ && ${approved[1]} =~ ^[a-f0-9]{64}$ ]]
    echo "${approved[1]}  unsigned.apk" | sha256sum -c -
    unzip -p unsigned.apk META-INF/version-control-info.textproto | grep -Fx "  revision: \"${approved[0]}\""
    "$tools/zipalign" -c 4 unsigned.apk
    "$tools/aapt2" dump badging unsigned.apk > info
    grep -q "^package: name='com.nexvary.mc' versionCode='12' versionName='1.5.1'" info
    if grep -Eq 'application-debuggable|^uses-permission.*android.permission' info; then exit 1; fi
    if "$tools/apksigner" verify unsigned.apk >/dev/null 2>&1; then exit 1; fi
fi
lib="$tools/lib/apksigner.jar"
javac -proc:none -cp "$lib" -d . "$source_dir/OwnerSigner.java"
java -XX:-UsePerfData -cp "$lib:." OwnerSigner "$1"
if [[ "$1" == sign ]]; then
    "$tools/apksigner" verify --verbose --print-certs signed.apk > verify
    # Verify against the real minSdk first, then check both v2 and v3 ranges.
    "$tools/apksigner" verify --min-sdk-version 24 --verbose --print-certs signed.apk > verify
    grep -q '^Verified using v2 .*: true' verify
    grep -q '^Verified using v3 .*: true' verify
    [[ $(grep -c '^Signer #[0-9]* certificate SHA-256 digest:' verify) == 1 ]]
    grep -Fx 'Signer #1 certificate SHA-256 digest: 0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0' verify
    "$tools/zipalign" -c 4 signed.apk
    name=NEXVARY-MC-1.5.1.apk
    ln signed.apk "$owner/$name"
    cd "$owner"
    sha256sum "$name"
fi
