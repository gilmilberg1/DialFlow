#!/usr/bin/env bash
# Writes BUILD.txt for a DialFlow APK and refuses any other package. Usage: ci-describe.sh <apk> <commit> <certificate sha-256>
set -euo pipefail
tools=$(ls -d "${ANDROID_HOME:?Set ANDROID_HOME}"/build-tools/* | sort -V | tail -1)
badging=$("$tools/aapt" dump badging "$1")
package=${badging%%$'\n'*}
[[ "$package" == "package: name='app.dialflow.android' "* ]] || { echo "::error::Not the package app.dialflow.android, it would install beside the app." >&2; exit 1; }
[[ "$badging" != *application-debuggable* ]] || { echo "::error::This is a debug build." >&2; exit 1; }
echo "DialFlow $(sed -E "s/.*versionCode='([0-9]+)' versionName='([^']+)'.*/\2 (versionCode \1)/" <<< "$package"), app.dialflow.android"
echo "Source commit $2"
echo "APK SHA-256 $(sha256sum < "$1" | cut -d' ' -f1)"
echo "Certificate SHA-256 $3"
