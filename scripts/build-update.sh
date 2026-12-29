#!/usr/bin/env bash
# Build a debug update for the original DialFlow test installation.
set -euo pipefail
cd "$(dirname "$0")/.."
expected=a5ae7cb849b7422fffc07985036afd6bcda756ab440c4935098df098aa9f67a1
key=${DIALFLOW_DEBUG_KEYSTORE:-/workspace/.dialflow-signing/debug.keystore}
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
tools="$sdk/build-tools/36.0.0"
fail() { echo "$1" >&2; exit 1; }
[[ "$key" = /* && -r "$key" ]] || fail "Restore the original debug keystore at an absolute path. Never regenerate it for an update."
[[ -x "$tools/apksigner" && -x "$tools/aapt" ]] || fail "Set ANDROID_HOME and install Android Build Tools 36.0.0."
# Android's standard debug password is public. The file itself is sensitive.
cert=$("${JAVA_HOME:?Set JAVA_HOME}/bin/keytool" -exportcert -keystore "$key" -alias androiddebugkey -storepass android | sha256sum)
[[ "${cert%% *}" == "$expected" ]] || fail "Wrong signing certificate. Stop and restore the original keystore."
[[ -z "$(git status --porcelain)" ]] || fail "Commit or resolve outstanding changes before making a traceable update."
revision=$(git rev-parse HEAD)
DIALFLOW_DEBUG_KEYSTORE="$key" ./gradlew :app:assembleDebug
apk=app/build/outputs/apk/debug/app-debug.apk
signers=$("$tools/apksigner" verify --print-certs "$apk" | sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p')
[[ "$signers" == "$expected" ]] || fail "APK signature mismatch. Do not distribute."
info=$("$tools/aapt" dump badging "$apk" | sed -n '1p')
[[ "$info" == "package: name='app.dialflow.android' "* ]] || fail "Unexpected application ID."
[[ "$(git rev-parse HEAD)" == "$revision" && -z "$(git status --porcelain)" ]] || fail "Checkout changed during build."
out="build/verified/$revision"
mkdir -p "$out"
cp "$apk" "$out/DialFlow-debug.apk"
{
    echo "Commit $revision"
    echo "$info"
    echo "Certificate SHA-256 $expected"
    (cd "$out" && sha256sum DialFlow-debug.apk)
} | tee "$out/provenance.txt"
echo "Verified $out/DialFlow-debug.apk"
