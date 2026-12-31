#!/usr/bin/env bash
# Signs one APK with the key in the environment and refuses any certificate but the pinned one. See SIGNING.md.
# Usage: ci-sign.sh <input.apk> <output.apk>
# Environment:
#   EXPECTED_CERTIFICATE        pinned certificate SHA-256, 64 hex digits
#   DIALFLOW_KEYSTORE_BASE64    the keystore file (PKCS12 or JKS) as base64
#   DIALFLOW_KEYSTORE_PASSWORD  its password
#   DIALFLOW_KEY_ALIAS          optional, needed only when the keystore holds more than one private key
#   DIALFLOW_KEY_PASSWORD       optional, needed only when it differs from the keystore password
# Never add `set -x` here and never put a secret on a command line: the repository and its logs are public.
set -euo pipefail
export LC_ALL=C
fail() { echo "::error title=Signing stopped::$1"; exit 1; }
[[ $# == 2 ]] || fail "Usage: ci-sign.sh <input.apk> <output.apk>"
input=$1 output=$2
mkdir -p "$(dirname "$output")"
rm -f "$output"
[[ -s "$input" ]] || fail "There is no APK to sign at $input."

expected=$(tr -d ': \n' <<< "${EXPECTED_CERTIFICATE:-}" | tr 'A-F' 'a-f')
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || fail "EXPECTED_CERTIFICATE is not a SHA-256 fingerprint. Pin the certificate before signing."
for name in DIALFLOW_KEYSTORE_BASE64 DIALFLOW_KEYSTORE_PASSWORD; do
    [[ -n "${!name:-}" ]] || fail "The secret $name is missing. Add it to the signing environment, see SIGNING.md."
done
export DIALFLOW_KEYSTORE_PASSWORD
export DIALFLOW_KEY_PASSWORD="${DIALFLOW_KEY_PASSWORD:-$DIALFLOW_KEYSTORE_PASSWORD}"
tools=$(ls -d "${ANDROID_HOME:?Set ANDROID_HOME}"/build-tools/* | sort -V | tail -1)

# The key is on disk only while this script runs, in a folder that only this user can read.
umask 077
private=$(mktemp -d "${RUNNER_TEMP:-/tmp}/dialflow-sign.XXXXXX")
finished=
trap 'rm -rf "$private"; [[ -n "$finished" ]] || rm -f "$output"' EXIT
key="$private/key"
tr -d ' \r\n\t' <<< "$DIALFLOW_KEYSTORE_BASE64" | base64 -d > "$key" 2> /dev/null || fail "DIALFLOW_KEYSTORE_BASE64 is not valid base64."
unset DIALFLOW_KEYSTORE_BASE64

# keytool's own messages stay hidden, they can name the owner of the key.
listing=$(keytool -list -v -keystore "$key" -storepass:env DIALFLOW_KEYSTORE_PASSWORD 2> /dev/null) || fail "The keystore does not open. The file or DIALFLOW_KEYSTORE_PASSWORD is wrong."
alias=${DIALFLOW_KEY_ALIAS:-}
if [[ -z "$alias" ]]; then
    aliases=$(awk '/^Alias name: /{sub(/^Alias name: /,""); a=$0} /^Entry type: PrivateKeyEntry/{print a}' <<< "$listing")
    [[ -n "$aliases" ]] || fail "The keystore holds no private key."
    [[ $(wc -l <<< "$aliases") == 1 ]] || fail "The keystore holds more than one key. Add the secret DIALFLOW_KEY_ALIAS."
    alias=$aliases
fi
keytool -exportcert -keystore "$key" -alias "$alias" -storepass:env DIALFLOW_KEYSTORE_PASSWORD > "$private/certificate" 2> /dev/null || fail "DIALFLOW_KEY_ALIAS does not exist in the keystore."
actual=$(sha256sum < "$private/certificate")
actual=${actual%% *}
[[ "$actual" == "$expected" ]] || fail "Wrong signing key, nothing was signed. Pinned certificate $expected, key in the secrets $actual."
echo "Before signing: the key matches the pinned certificate."

"$tools/apksigner" sign --ks "$key" --ks-key-alias "$alias" --ks-pass env:DIALFLOW_KEYSTORE_PASSWORD --key-pass env:DIALFLOW_KEY_PASSWORD \
    --v4-signing-enabled false --in "$input" --out "$output" > /dev/null 2>&1 || fail "apksigner could not sign. Check DIALFLOW_KEY_PASSWORD and that the file is an APK."
rm -rf "$private"

report=$("$tools/apksigner" verify --print-certs "$output") || fail "The signed APK does not verify."
signers=$(grep -oiE 'certificate SHA-256 digest: [0-9a-f]{64}' <<< "$report" | awk '{print tolower($NF)}' | sort -u)
[[ "$signers" == "$expected" ]] || fail "The signed APK carries another certificate than the pinned one. Do not distribute it."
"$tools/zipalign" -c -P 16 4 "$output" > /dev/null || fail "The signed APK is not aligned."
chmod 644 "$output"
finished=1
echo "After signing: the APK carries the pinned certificate and no other."
echo "Certificate SHA-256 $expected"
echo "APK SHA-256 $(sha256sum < "$output" | cut -d' ' -f1)"
