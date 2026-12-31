#!/usr/bin/env bash
# Tests ci-sign.sh with keys made here and thrown away. Never give it a real key.
# Usage: ci-sign-test.sh <any unsigned or signed DialFlow.apk>
set -euo pipefail
script="$(cd "$(dirname "$0")" && pwd)/ci-sign.sh"
apk=$(realpath "$1")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export RUNNER_TEMP="$work/runner"
mkdir "$RUNNER_TEMP"
cd "$work"
make_key() { # file, alias, password, type
    PASS="$3" keytool -genkeypair -keystore "$1" -storetype "${4:-PKCS12}" -alias "$2" -storepass:env PASS -keypass:env PASS -dname "CN=Throwaway" \
        -keyalg RSA -keysize 2048 -validity 2 > /dev/null 2>&1
}
print() { PASS="$3" keytool -exportcert -keystore "$1" -alias "$2" -storepass:env PASS 2> /dev/null | sha256sum | cut -d' ' -f1; }
first="first-$RANDOM$RANDOM" second="second-$RANDOM$RANDOM"
make_key right.p12 right "$first"
make_key other.p12 other "$second"
make_key old.jks old "$first" JKS
cp right.p12 two.p12 && make_key two.p12 extra "$first"
right=$(base64 -w0 right.p12) other=$(base64 -w0 other.p12) old=$(base64 old.jks) two=$(base64 -w0 two.p12)
pin=$(print right.p12 right "$first") pin_old=$(print old.jks old "$first")
passed=0 failed=0
# name, "signs" or a part of the expected error, then the environment of the run
check() {
    local name=$1 want=$2 status=0; shift 2
    rm -f signed.apk
    env -u DIALFLOW_KEYSTORE_BASE64 -u DIALFLOW_KEYSTORE_PASSWORD -u DIALFLOW_KEY_ALIAS -u DIALFLOW_KEY_PASSWORD "$@" \
        "$script" "$apk" signed.apk > log 2>&1 || status=$?
    local problem=
    if [[ "$want" == signs ]]; then
        [[ $status == 0 && -s signed.apk ]] || problem="it did not sign"
    else
        [[ $status != 0 ]] || problem="it did not fail"
        grep -qF -- "$want" log || problem="the message is another one"
        [[ ! -e signed.apk ]] || problem="it left an APK"
    fi
    [[ -z "$(ls -A "$RUNNER_TEMP")" ]] || problem="it left files behind"
    ! grep -qF -e "$first" -e "$second" -e "${right:0:60}" -e "${other:0:60}" log || problem="a secret is in the log"
    if [[ -z "$problem" ]]; then passed=$((passed + 1)); echo "ok    $name"
    else failed=$((failed + 1)); echo "FAIL  $name: $problem"; sed 's/^::/  /' log; fi
}
K=DIALFLOW_KEYSTORE_BASE64 P=DIALFLOW_KEYSTORE_PASSWORD C=EXPECTED_CERTIFICATE
check "matching key signs" signs "$K=$right" "$P=$first" "$C=$pin"
check "fingerprint with colons and capitals" signs "$K=$right" "$P=$first" "$C=$(sed 's/../&:/g; s/:$//' <<< "${pin^^}")"
check "JKS keystore, base64 in lines" signs "$K=$old" "$P=$first" "$C=$pin_old"
check "two keys with the alias given" signs "$K=$two" "$P=$first" "$C=$pin" DIALFLOW_KEY_ALIAS=right
check "another key is refused" "Wrong signing key" "$K=$other" "$P=$second" "$C=$pin"
check "wrong key of two is refused" "Wrong signing key" "$K=$two" "$P=$first" "$C=$pin" DIALFLOW_KEY_ALIAS=extra
check "missing keystore" "DIALFLOW_KEYSTORE_BASE64 is missing" "$K=" "$P=$first" "$C=$pin"
check "missing password" "DIALFLOW_KEYSTORE_PASSWORD is missing" "$K=$right" "$P=" "$C=$pin"
check "missing fingerprint" "not a SHA-256 fingerprint" "$K=$right" "$P=$first" "$C="
check "wrong password" "does not open" "$K=$right" "$P=$second" "$C=$pin"
check "broken base64" "not valid base64" "$K=%%%" "$P=$first" "$C=$pin"
check "two keys without an alias" "more than one key" "$K=$two" "$P=$first" "$C=$pin"
check "unknown alias" "does not exist" "$K=$right" "$P=$first" "$C=$pin" DIALFLOW_KEY_ALIAS=nobody
echo "Passed $passed, failed $failed"
[[ $failed == 0 ]]
