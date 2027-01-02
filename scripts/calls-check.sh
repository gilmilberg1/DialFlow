#!/usr/bin/env bash
# Drives the full dialer on an EMULATOR with simulated calls and records what it shows. Refuses physical devices.
# The calls come from the emulator's own modem. Nobody is ever called.
# Usage: scripts/calls-check.sh <directory with the built APKs> <output directory> [calls|float|locked]
set -euo pipefail
apks=$1; out=$2; part=${3:-calls}
pkg=app.dialflow.android
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || { echo "Emulator only. This script edits contacts and simulates calls." >&2; exit 1; }
python3 -c "import PIL" 2> /dev/null || python3 -m pip install -q pillow
mkdir -p "$out"
bad=0
step() { echo "== $(date +%T) $1"; }
sh() { timeout 20 adb wait-for-device; timeout "${LIMIT:-40}" adb shell "$@" < /dev/null; }
shot() { local try; for try in 1 2 3; do timeout 20 adb exec-out screencap -p > "$out/$1.png" && [[ $(stat -c %s "$out/$1.png") -gt 15000 ]] && { echo "captured $1"; return; }; sleep 1; done; echo "capture $1 failed"; }
ok() { echo "PASS $1" | tee -a "$out/results.txt"; }
fail() { echo "FAIL $1" | tee -a "$out/results.txt"; bad=1; shot "fail-$(echo "$1" | tr -c 'a-z0-9\n' '-' | cut -c1-40)"; sh dumpsys telecom 2>/dev/null | grep -m6 -iE "state=|mInCallServices|Bound" | cut -c1-200 || true; }
gsm() { timeout 20 adb emu gsm "$@" > /dev/null; }
# What Telecom itself says, not what the app believes.
phone() { sh dumpsys telecom | awk '/^ *mCalls:/{on=1} /mCallAudioManager|mPendingCall|mInCallController/{on=0} on' | grep -oE "(RINGING|ACTIVE|ON_HOLD|DIALING|DISCONNECTED|SELECT_PHONE_ACCOUNT|CONNECTING)" | sort | tr '\n' ' ' | sed 's/ $//'; }
until_phone() { local want=$1 now; for _ in $(seq 20); do now=$(phone || true); [[ "$now" == "$want" ]] && return 0; sleep .5; done; echo "telecom says '$now', wanted '$want'"; return 1; }
front() { sh dumpsys activity activities | grep -m1 -iE "topResumedActivity|ResumedActivity:" || true; }
in_front() { front | grep -q "$1"; }
not_in_front() { ! in_front "$1"; }
until_front() { for _ in $(seq 24); do in_front "$1" && return 0; sleep .5; done; echo "in front: $(front)"; return 1; }
bound() { sh dumpsys activity services $pkg | grep -q CallService; }
not_bound() { ! bound; }
offers() { sh cmd package query-activities --brief -a android.intent.action.DIAL | grep -q $pkg; }
not_offered() { ! offers; }
noticed() { sh dumpsys notification --noredact | grep -A40 "pkg=$pkg" | grep "$1" >/dev/null; }
some_call() { [[ "$(phone)" =~ ON_HOLD|ACTIVE ]]; }
awake() { sh dumpsys power | grep -q 'mWakefulness=Awake'; }
holder() { sh cmd role get-role-holders android.app.role.DIALER | tr -d '\r'; }
scene() { sh logcat -d -s DialFlowCall:D | grep -o "scene=.*" | tail -1 | tr -d '\r'; }
until_scene() { for _ in $(seq 20); do scene | grep -q "$1" && return 0; sleep .5; done; echo "app says $(scene)"; return 1; }
drawn() { local n; for n in $(seq 30); do sh logcat -d -s DialFlowCall:D | grep -o "drawn=[A-Za-z]*" | tail -1 | grep -q "=$1$" && { sleep 1; return 0; }; sleep .5; done; echo "drawn: $(sh logcat -d -s DialFlowCall:D | grep "drawn=" | tail -2)"; return 1; }
# The emulator's modem lets a second caller through only when the first call went out. It answers such a call by itself, nobody is called.
out() { sh am start -a android.intent.action.CALL -d "tel:$1" > /dev/null; until_phone ACTIVE; }
second() { sleep 3; for _ in 1 2; do timeout 20 adb emu gsm call "$1" | tr -d '\r'; until_phone "ACTIVE RINGING" && return 0; done; timeout 20 adb emu gsm list || true; return 1; }
# The caller as a bubble at the top. Its notification then has the loud channel, on the call screen the quiet one.
bubble() { for _ in $(seq 16); do sh dumpsys notification --noredact | grep "Notification(channel=incoming " >/dev/null && return 0; sleep .5; done; return 1; }
# Looks at the picture itself: beside the top edge of our screen there is nothing but its own ground.
top_free() { python3 "$(dirname "$0")/check-call-overlay.py" "$out/$1.png"; }
dark_glass() { ! awake; }
# Nobody stays on the line for the next step. The modem does not end a call that went out and is on hold, so the red button does.
all_gone() {
  finish $dan; finish $mum; local n; for n in 1 2 3; do sleep 2; [[ -z "$(phone || true)" ]] && return 0
    sh am start -n $pkg/flow.CallActivity > /dev/null 2>&1 || true; sleep 2.5; sh input tap $red; done
  until_phone "" || { fail "a call stayed on the line"; return 0; }
}
expect() { local name=$1; shift; if "$@"; then ok "$name"; else fail "$name"; fi; }
find() {
  # Not on the shared storage, which does not exist before the first unlock.
  # The old dump goes first, because one that is asked for while something moves fails and would leave it there.
  sh rm -f /data/local/tmp/ui.xml > /dev/null 2>&1 || true
  sh uiautomator dump /data/local/tmp/ui.xml > /dev/null 2>&1 || true
  timeout 20 adb exec-out cat /data/local/tmp/ui.xml | python3 -I -c '
import re,sys
t=re.sub("[\u2066\u2069]", "", sys.stdin.read())
for want in sys.argv[1:]:
    for n in re.findall(r"<node [^>]*>", t):
        if ("text=\"%s\"" % want) in n or ("content-desc=\"%s\"" % want) in n:
            a=list(map(int,re.search(r"bounds=\"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", n).groups()))
            print((a[0]+a[2])//2,(a[1]+a[3])//2); sys.exit()
sys.exit("missing "+" / ".join(sys.argv[1:]))' "$@"
}
tap() { local p; p=$(find "$@") || return 1; sh input tap $p; sleep 1; }
# Points of the drawing, 756 units wide, on this 1080 x 2340 screen. See Plan in CallScreen.kt.
px() { echo $(($1 * 1080 / 756)); }
answer="$(px 563) $(px 1474)"; red="$(px 378) $(px 1474)"; hide="$(px 546) $(px 1545)"
keys="$(px 124) $(px 855)"; speaker="$(px 251) $(px 1075)"; mute="$(px 505) $(px 1075)"; hold="$(px 505) $(px 635)"; swap="$(px 378) $(px 1114)"
fx=$(px 378); fy=$(px 525); fy2=$(px 578)
# The notification at the top is a window of its own that the page dump does not show.
# The bubble does not always stand at the same height. These two points are on the button and on the text in both places seen.
pick() { sh input tap 767 422; }; body() { sh input tap 620 230; }
still() { sh settings put global animator_duration_scale 0; }; moving() { sh settings put global animator_duration_scale 1; }
swipe() { sh input swipe "$1" "$2" "$3" "$4" "${5:-350}"; }
finish() { gsm cancel "$1" || true; }
ring() { sh input keyevent HOME; sleep 1; gsm call $mum; until_phone RINGING || true; until_front CallActivity || true; drawn Incoming || true; sleep 2; }
# Frames the app draws in so many seconds, by itself.
frames() { sh dumpsys gfxinfo $pkg reset > /dev/null; sleep "$1"; sh dumpsys gfxinfo $pkg | tr -d '\r' > /tmp/gfx.txt; grep -m1 "Total frames rendered" /tmp/gfx.txt | grep -oE '[0-9]+'; }
costs() { echo "$1: $2 frames in $3 s, $(grep -m3 -E '^(50|90)th percentile' /tmp/gfx.txt | tr '\n' ' ') memory $(sh dumpsys meminfo $pkg | grep -m1 -oE 'TOTAL PSS: +[0-9]+' | grep -oE '[0-9]+') KB" | tee -a "$out/liquid.txt"; }

for try in 1 2 3 4 5; do timeout 20 adb root > /dev/null && break; sleep 4; done; timeout 60 adb wait-for-device
sh wm size 1080x2340; sh wm density 450
sh settings put system screen_off_timeout 1800000
sh cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural || true
sh setprop log.tag.DialFlowCall DEBUG
sh setprop persist.log.tag.DialFlowCall DEBUG
trap 'timeout 20 adb logcat -d -v time -s DialFlowCall:D AndroidRuntime:E > "$out/trace.txt" 2>/dev/null || true; tail -30 "$out/trace.txt" | cut -c1-170 || true' EXIT

step "Synthetic contacts"
adb install -r "$apks/app-debug.apk" > /dev/null; adb install -r "$apks/app-debug-androidTest.apk" > /dev/null
LIMIT=120 sh am instrument -w -e class flow.SeedContacts -e seed true -e cast true -e chat true $pkg.test/androidx.test.runner.AndroidJUnitRunner > "$out/seed.txt"
grep -q "^OK (1 test)" "$out/seed.txt"
sh pm clear $pkg > /dev/null
adb install -r "$apks/app-release.apk" > /dev/null
# An empty stand-in under WhatsApp's package name, so that the app sees it as installed. Emulator only.
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1); jar=$(ls "$ANDROID_HOME"/platforms/android-*/android.jar | sort -V | tail -1); tmp=$(mktemp -d)
echo '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.whatsapp"><application android:hasCode="false" android:label="Stand-in"/></manifest>' > "$tmp/AndroidManifest.xml"
"$tools/aapt2" link -o "$tmp/a.apk" --manifest "$tmp/AndroidManifest.xml" -I "$jar" --min-sdk-version 26 --target-sdk-version 35
keytool -genkeypair -keystore "$tmp/k" -storepass throwaway -alias k -keyalg RSA -keysize 2048 -dname CN=stand-in > /dev/null 2>&1
"$tools/apksigner" sign --ks "$tmp/k" --ks-pass pass:throwaway "$tmp/a.apk"; adb install -r "$tmp/a.apk" > /dev/null
sh pm grant $pkg android.permission.READ_CONTACTS
sh cmd locale set-app-locales $pkg --locales he-IL
own=$(holder); echo "phone app before: $own"
mum=0545550104; dan=0545550106
to_switch() { # Opens the settings page at the switch.
  sh am start -n $pkg/flow.MainActivity > /dev/null; sleep 6
  local n; for n in 1 2 3; do find "חייגן מלא" > /dev/null 2>&1 && break; tap "הגדרות" 2> /dev/null && break; sleep 2; done
  for n in 1 2 3 4 5 6 7 8 9 10 11 12; do find "חייגן מלא" > /dev/null 2>&1 && break; sh input swipe 540 1700 540 900 500; sleep 1.5; done
  find "חייגן מלא" > /dev/null 2>&1 || shot fail-no-switch
  sh input swipe 540 1500 540 1200 500; sleep 1.5
}

if [[ $part == calls ]]; then
step "Switch off"
expect "off: DialFlow offers no phone app" not_offered
gsm call $mum; expect "off: a call reaches Telecom" until_phone RINGING
expect "off: our service stays out" not_bound
finish $mum; until_phone "" || true

step "Turning it on"
to_switch; shot 01-switch-off
tap "חייגן מלא"; sleep 2; shot 02-explained
# As on a phone where the app came from a file: Android says no by itself, and the owner allows it on the page of the app.
restricted() { sh cmd appops set $pkg ACCESS_RESTRICTED_SETTINGS "$1" 2>&1 || true; }
restricted ignore; tap "הפעלה"; sleep 4; shot 03a-blocked
tap "Close" "OK" "Cancel" "סגירה" "ביטול" || sh input keyevent BACK; sleep 3; shot 03b-steps
expect "blocked: DialFlow is not the phone app" test "$(holder)" != "$pkg"
expect "blocked: the steps are shown" find "דף האפליקציה"
tap "דף האפליקציה" || true; sleep 4; shot 03c-app-page
tap "More options" "אפשרויות נוספות" "עוד אפשרויות" || true; sleep 1.5; shot 03d-menu
if tap "Allow restricted settings" "אישור הגדרות מוגבלות"; then sleep 2; echo "allowed from the menu"; else echo "no such entry in the menu"; sh input keyevent BACK; sleep 1; fi
sh cmd appops get $pkg ACCESS_RESTRICTED_SETTINGS || true
for _ in 1 2 3; do find "הפעלה שוב" > /dev/null 2>&1 && break; sh input keyevent BACK; sleep 2.5; done; shot 03e-back
restricted allow
expect "blocked: the steps are still there on the way back" find "הפעלה שוב"
tap "הפעלה שוב" || true; sleep 3; shot 03-android-asks
tap "DialFlow" || true; tap "Set as default" "הגדרה כברירת מחדל" || true; sleep 3
shot 04-notifications; tap "Allow" "אישור" || true; sleep 1.5
if [[ "$(holder)" == "$pkg" ]]; then ok "on: Android made DialFlow the phone app through its own question"
else fail "on: role through the question"; sh pm enable $pkg/flow.PhoneDoor; sh cmd role add-role-holder android.app.role.DIALER $pkg; sh pm grant $pkg android.permission.POST_NOTIFICATIONS; fi
shot 05-switch-on

# The bubble has a walk of its own (float). Without the leave it stays away, as it must.
echo "over other apps, as the phone app: $(sh appops get $pkg SYSTEM_ALERT_WINDOW)"; sh appops set $pkg SYSTEM_ALERT_WINDOW deny
still; sh am start -n $pkg/flow.MainActivity > /dev/null; sleep 3; tap "מועדפים" || true; sleep 4; tap "לא עכשיו" || true; sh input keyevent HOME; sleep 1
step "Incoming on a phone in use"
# This renderer draws a few pictures a second. The states are checked standing still, the movement on its own below.
still
sh input keyevent HOME; sleep 1.5; sh logcat -c
gsm call $mum; until_phone RINGING || true
expect "home: the call screen opens by itself" until_front CallActivity; expect "home: it is drawn" drawn Incoming; sleep 1; shot 10-home-incoming
expect "home: nothing covers the screen" top_free 10-home-incoming; expect "home: the notification names the caller" noticed "אמא"
sh input keyevent HOME; expect "left while it rings: the caller stands at the top" bubble; sleep 2; shot 10b-left
expect "left while it rings: nobody is pulled back" not_in_front CallActivity
body; expect "the bubble leads back" until_front CallActivity; sleep 3; shot 10c-back; expect "back: nothing covers the screen" top_free 10c-back
sh input keyevent HOME; bubble || true; sleep 2; pick
expect "left while it rings: answered from the top" until_phone ACTIVE
expect "in use: the call screen opens" until_front CallActivity
expect "in use: the running call is drawn" drawn Talking; sleep 3; shot 11-active; expect "running: nothing covers the screen" top_free 11-active

step "Buttons of a running call"
sh input tap $mute; sleep 1.5; expect "mute" until_scene "muted=true"
sh input tap $speaker; sleep 1.5; expect "speaker" until_scene "route=Speaker"; shot 12-muted-speaker
sh input tap $mute; sh input tap $speaker; sleep 1
sh input tap $keys; sleep 2; for d in "378 725" "378 1090" "215 847"; do sh input tap $(px ${d% *}) $(px ${d#* }); sleep .4; done; sleep .6; shot 13-keys
sh input tap $hide; sleep 1.5
sh input tap $hold; expect "hold" until_phone ON_HOLD; sleep 2.5; shot 14-hold
sh input tap $hold; expect "resume" until_phone ACTIVE

sh "input tap $red; input tap $red"; expect "hung up" until_phone ""; shot 24-ended
sleep 1.5; expect "a second tap on hang up calls nobody" until_phone ""
sleep 4; expect "the end leaves by itself" not_in_front CallActivity

step "Second call"
expect "a call out" out $mum; until_front CallActivity || true
expect "second call rings" second $dan; sleep 4; shot 20-second; expect "second call: nothing covers the screen" top_free 20-second
swipe $fx $fy2 $((fx + 300)) $((fy2 + 10)); expect "second call answered by pulling right" until_phone "ACTIVE ON_HOLD"; sleep 3; shot 21-two
sh input tap $swap; sleep 3; expect "swap keeps both" until_phone "ACTIVE ON_HOLD"; expect "swap: the first one talks" noticed "אמא"; shot 22-swapped
sh input tap $red; sleep 3; expect "hanging up leaves the other" some_call; shot 23-one-left
sh input tap $red; expect "both ended" until_phone ""; sleep 6
# In another app during a call: the second caller brings the screen as well.
out $mum || true; sh input keyevent HOME; sleep 2; expect "away from the call: the second one rings" second $dan
expect "away from the call: the screen comes" until_front CallActivity; sleep 3; shot 25-second-away; expect "away from the call: nothing covers it" top_free 25-second-away
sh input keyevent HOME; bubble || true; sleep 2; pick; expect "away from the call: answered at the top" until_phone "ACTIVE ON_HOLD"
all_gone; sleep 5

step "Over other apps"
sh am start -a android.settings.SETTINGS > /dev/null; sleep 4; gsm call $mum; until_phone RINGING || true
expect "another app: the call screen opens" until_front CallActivity; drawn Incoming || true; sleep 2; shot 15-over-an-app; expect "another app: nothing covers the screen" top_free 15-over-an-app
sh input tap $answer; expect "another app: answered" until_phone ACTIVE; finish $mum; until_phone "" || true; sleep 6
expect "another app: it is there again after the call" in_front settings
sh am start -n $pkg/flow.MainActivity > /dev/null; sleep 5; gsm call $mum; until_phone RINGING || true
expect "inside DialFlow: the call screen opens" until_front CallActivity; drawn Incoming || true; sleep 2; shot 16-inside; expect "inside DialFlow: nothing covers the screen" top_free 16-inside
finish $mum; until_phone "" || true; sleep 3; expect "inside DialFlow: back after the caller gave up" in_front MainActivity
# A phone that refuses the screen. The caller must be seen all the same.
sh input keyevent HOME; sh pm disable $pkg/flow.CallActivity > /dev/null; sleep 2; gsm call $mum; until_phone RINGING || true
expect "screen refused: the caller stands at the top" bubble; sleep 2; shot 17-refused; sh input tap 310 450; expect "screen refused: declined at the top" until_phone ""
finish $mum; sh pm enable $pkg/flow.CallActivity > /dev/null; sleep 3

step "End and answer"
out $mum || true; expect "end and answer: the second one rings" second $dan; sleep 3.5
sh input tap $(px 378) $(px 1324); expect "end and answer" until_phone ACTIVE
sleep 2; expect "end and answer: the second one talks" noticed "דניאל"
all_gone; sleep 5

step "Dark"
sh cmd uimode night yes; sleep 1; gsm call $mum; until_phone RINGING || true; until_front CallActivity || true
drawn Incoming || true; sleep 2; shot 30-dark-incoming; expect "dark: nothing covers the screen" top_free 30-dark-incoming
swipe $fx $fy $((fx + 300)) $((fy + 10)); expect "dark: answered by pulling" until_phone ACTIVE; sleep 3.5; shot 31-dark-active
finish $mum; sh cmd uimode night no; sleep 5

step "Moving"
moving; sh input keyevent HOME; sleep 1; gsm call $mum; until_phone RINGING || true; until_front CallActivity || true; drawn Incoming || true; sleep 2
timeout 40 adb shell screenrecord --size 720x1560 --bit-rate 8000000 --time-limit 16 /sdcard/call.mp4 < /dev/null & rec=$!
sleep 3; swipe $fx $fy $((fx + 300)) $((fy + 10)) 1500; expect "moving: answered by pulling" until_phone ACTIVE; sleep 7; finish $mum
wait $rec || true; adb pull /sdcard/call.mp4 "$out/call.mp4" > /dev/null || true; sleep 3; still

step "Pulling the round buttons"
# Green goes right or up, red goes left or up, whatever the language. The other ways and short pulls do nothing.
gx=$(px 563); rx=$(px 193); cx=$(px 378); by=$(px 1474)
sh logcat -c; ring
swipe $gx $by $((gx - 250)) $by; sleep 1; expect "green pulled inward does nothing" until_phone RINGING
swipe $gx $by $((gx + 60)) $by; sleep 1; expect "a short pull of green does nothing" until_phone RINGING
sh "input motionevent DOWN $gx $by; input motionevent MOVE $((gx + 40)) $by; input motionevent MOVE $((gx + 120)) $((by - 20))"; sleep 1.5; shot 32-green-pulled
sh "input motionevent MOVE $((gx + 200)) $((by - 20)); input motionevent UP $((gx + 200)) $((by - 20))"; expect "green pulled right answers" until_phone ACTIVE; sleep 3
sh "input motionevent DOWN $cx $by; input motionevent MOVE $cx $((by - 60)); input motionevent MOVE $cx $((by - 140))"; sleep 1.5; shot 33-hang-up-pulled
sh "input motionevent MOVE $cx $((by - 280)); input motionevent UP $cx $((by - 280))"; expect "red pulled up hangs up" until_phone ""; finish $mum; sleep 6
sh logcat -c; ring; swipe $rx $by $((rx + 250)) $by; sleep 1; expect "red pulled inward does nothing" until_phone RINGING
swipe $rx $by $((rx - 200)) $by; expect "red pulled left declines" until_phone ""; finish $mum; sleep 5

step "Left ringing for a while"
sh logcat -c; ring; sh input keyevent HOME; bubble || true; sleep 12; shot 34-left-later
expect "left for a while: it still rings" until_phone RINGING; expect "left for a while: the notification can still answer" bubble
expect "left for a while: nobody is pulled back" not_in_front CallActivity; finish $mum; until_phone "" || true; sleep 4

step "Liquid in the buttons that are on"
# Frames drawn in some seconds, read from Android itself. This renderer is slow, so only the comparison means something.
differs() { python3 "$(dirname "$0")/check-liquid.py" "$out/$1.png" "$out/$2.png" $3; }
more() { python3 -c "import sys; sys.exit(not float(sys.argv[1]) > float(sys.argv[2]))" "$1" "$2"; }
moving; sh logcat -c; ring
shot 32-bridge-1; sleep .7; shot 32-bridge-2; flow=$(python3 "$(dirname "$0")/check-liquid.py" "$out/32-bridge-1.png" "$out/32-bridge-2.png" $cx $((by + 20)))
echo "bridge: $flow percent changed in the middle"; expect "the bridge flows while it rings" python3 -c "import sys; sys.exit(not float(sys.argv[1]) > 2)" "$flow"
sh input tap $answer; until_phone ACTIVE || true; sleep 4
n=$(frames 10); costs "nothing muted" "$n" 10
sh input tap $mute; until_scene "muted=true" || true; sleep 3; shot 35-liquid-1; sleep .7; shot 35-liquid-2; sleep .7; shot 35-liquid-3
m1=$(differs 35-liquid-1 35-liquid-2 "$mute"); m2=$(differs 35-liquid-2 35-liquid-3 "$mute"); s1=$(differs 35-liquid-1 35-liquid-2 "$speaker"); k1=$(differs 35-liquid-1 35-liquid-2 "$keys")
echo "changed inside: mute $m1 and $m2, speaker $s1, keypad (off) $k1 percent" | tee -a "$out/liquid.txt"
expect "liquid: the muted button moves" more "$m1" 2; expect "liquid: it goes on moving" more "$m2" 2; expect "liquid: the speaker moves" more "$s1" 2; expect "liquid: a button that is off is still" more 1 "$k1"
n=$(frames 10); costs "muted" "$n" 10
timeout 30 adb shell screenrecord --size 720x1560 --bit-rate 12000000 --time-limit 9 /sdcard/liquid.mp4 < /dev/null || true; adb pull /sdcard/liquid.mp4 "$out/liquid.mp4" > /dev/null || true
sleep 120; n=$(frames 10); costs "muted, two minutes later" "$n" 10
expect "liquid: the long call is still on" until_phone ACTIVE
sh input tap $mute; until_scene "muted=false" || true; sh input tap $hold; until_phone ON_HOLD || true; sleep 3; shot 36-liquid-hold-1; sleep .7; shot 36-liquid-hold-2
h=$(differs 36-liquid-hold-1 36-liquid-hold-2 "$hold"); echo "changed inside: hold $h percent" | tee -a "$out/liquid.txt"; expect "liquid: hold moves" more "$h" 2
sh input tap $hold; until_phone ACTIVE || true; sleep 1; sh input tap $mute; sleep 2
sh input keyevent SLEEP; sleep 4; n=$(frames 10); costs "screen off" "$n" 10; expect "liquid: nothing is drawn with the screen off" test "$n" -le 3
sh input keyevent WAKEUP; until_front CallActivity || true; sleep 2; sh input keyevent HOME; sleep 4; n=$(frames 10); costs "another app in front" "$n" 10
expect "liquid: nothing is drawn behind another app" test "$n" -le 3
finish $mum; until_phone "" || true; sleep 6
still; sh logcat -c; ring; sh input tap $answer; expect "animations turned off since the last caller: answered" until_phone ACTIVE; sleep 3; sh input tap $mute; until_scene "muted=true" || true; sleep 3; shot 37-liquid-still-1; sleep 1.5; shot 37-liquid-still-2
q=$(differs 37-liquid-still-1 37-liquid-still-2 "$mute"); w=$(differs 37-liquid-still-1 37-liquid-still-2 "$speaker"); n=$(frames 10); costs "animations off, muted" "$n" 10
echo "changed inside with animations off: mute $q, speaker $w percent" | tee -a "$out/liquid.txt"; expect "liquid: still when Android's animations are off" test "$q $w" == "0.00 0.00"
finish $mum; until_phone "" || true; sleep 5

step "Turning it off"
to_switch; tap "חייגן מלא"; sleep 5; shot 40-off-again
echo "phone app after: $(holder)"
if [[ "$(holder)" == "$own" ]]; then ok "off: the phone's own dialer is back with one tap"; else fail "off: the own dialer is back"; fi
gsm call $mum; until_phone RINGING || true; sleep 2; expect "off again: our service stays out" not_bound; finish $mum
fi

if [[ $part == float ]]; then
sh pm enable $pkg/flow.PhoneDoor > /dev/null
echo "over other apps before: $(sh appops get $pkg SYSTEM_ALERT_WINDOW)"
sh cmd role add-role-holder android.app.role.DIALER $pkg; sh pm grant $pkg android.permission.POST_NOTIFICATIONS
[[ "$(holder)" == "$pkg" ]] || { echo "no role" >&2; exit 1; }
echo "over other apps as the phone app: $(sh appops get $pkg SYSTEM_ALERT_WINDOW)"
# Android may give the leave with the role. The walk takes it away, to see how the app asks for it.
sh appops set $pkg SYSTEM_ALERT_WINDOW deny

step "The bubble is explained once"
still; sh am start -n $pkg/flow.MainActivity > /dev/null; for _ in 1 2 3 4; do sleep 3; find "לאישור" > /dev/null 2>&1 && break; done; shot 06-bubble-explained
expect "bubble: the app explains it by itself" find "לאישור"; tap "לא עכשיו" || true; sleep 2; sh input keyevent HOME; sleep 1
sh am start -n $pkg/flow.MainActivity > /dev/null; sleep 5; if find "לאישור" > /dev/null 2>&1; then fail "bubble: asked only once"; else ok "bubble: asked only once"; fi; sh input keyevent HOME

step "The bubble over other apps"
still; to_switch; for n in 1 2 3; do find "בועה בזמן שיחה" > /dev/null 2>&1 && break; sh input swipe 540 1500 540 1100 500; sleep 1.5; done; tap "בועה בזמן שיחה" || true; sleep 2; shot 41-bubble-ask; tap "לאישור" || true; sleep 4; shot 41-bubble-android
floats() { sh appops get $pkg SYSTEM_ALERT_WINDOW | grep "SYSTEM_ALERT_WINDOW: allow" > /dev/null; }
window() { sh dumpsys window windows | tr -d '\r' | grep "Window{.*DialFlow bubble" > /dev/null; }
no_window() { local n; for n in $(seq 10); do window || return 0; sleep .5; done; return 1; }
tap "DialFlow" || true; sleep 2; tap "Allow display over other apps" "Allow permission" || true; sleep 1.5; shot 41-bubble-allowed
if floats; then ok "bubble: allowed on Android's own page"; else fail "bubble: allowed on Android's own page"; sh appops set $pkg SYSTEM_ALERT_WINDOW allow; fi
for _ in 1 2; do in_front "$pkg" && break; sh input keyevent BACK; sleep 2; done; sleep 2; shot 41-bubble-on; sh input keyevent HOME; sleep 1
said() { sh logcat -d -s DialFlowCall:D | tr -d '\r' | { grep -o "float=$1 at .*" || true; } | tail -1 | cut -d' ' -f3-4; }
until_said() { local n; for n in $(seq 20); do [[ -n "$(said "$1")" ]] && return 0; sleep .5; done; return 1; }
orb() { local at; at=$(said open); sh input tap $((${at% *} + $1)) $((${at#* } + $2)); }
open_it() { sh logcat -c; sh input tap $1; until_said open; sleep .7; }
sh logcat -c; ring; sh input tap $answer; until_phone ACTIVE || true; drawn Talking || true; expect "bubble: not over the call screen" no_window
sh input keyevent HOME; expect "bubble: it comes when the call screen is left" until_said rest; expect "bubble: it is a window" window; rest=$(said rest); sleep 1; shot 42-bubble-rest
# Over an app with text, and as a film: a finger comes down, stays, carries it a little and lets go.
sh monkey -p com.google.android.contacts -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 6; shot 42-bubble-text; moving
timeout 30 adb shell screenrecord --size 720x1560 --bit-rate 16000000 --time-limit 8 /sdcard/bubble.mp4 < /dev/null & film=$!
sleep 1.5; sh "input motionevent DOWN $rest; sleep 1.2; input motionevent MOVE $((${rest% *} + 120)) $((${rest#* } + 160)); sleep .8; input motionevent UP $((${rest% *} + 120)) $((${rest#* } + 160))"
wait $film || true; adb pull /sdcard/bubble.mp4 "$out/bubble.mp4" > /dev/null || true; still; rest=$(said rest); shot 42-bubble-text-after
sh input keyevent HOME; sleep 2
moving; sh logcat -c; sh input tap $rest; shot 42-bubble-opening; until_said open || true; still; sleep 1; shot 42-bubble-open
orb 226 203; expect "bubble: mute" until_scene "muted=true"; sleep 1; shot 42-bubble-muted
orb 226 203; until_scene "muted=false" || true; orb -226 203; expect "bubble: speaker" until_scene "route=Speaker"; sleep 1; shot 42-bubble-speaker; orb -226 203; sleep 1
orb 299 -53; expect "bubble: hold" until_phone ON_HOLD; sleep 1; shot 42-bubble-hold; orb 299 -53; expect "bubble: and back" until_phone ACTIVE
orb 0 620; sleep 1; expect "bubble: a touch beside it closes it" test -n "$(said rest)"; shot 42-bubble-closed
sh logcat -c; sh input swipe $rest 800 1300 500; expect "bubble: carried to the other side" until_said rest; there=$(said rest); echo "was at $rest, is at $there"; expect "bubble: it stays there" test "${there% *}" -gt 700; shot 42-bubble-carried
open_it "$there"; orb -299 -53; expect "bubble: full screen opens the call" until_front CallActivity; expect "bubble: then it leaves" no_window; sleep 2; shot 42-bubble-full
moving; sh logcat -c; sh input keyevent HOME; until_said rest || true; sleep 2; n=$(frames 10); costs "the bubble at rest" "$n" 10; shot 42-bubble-moving; still; sh input keyevent HOME; sleep 1
sh am start -n $pkg/flow.MainActivity > /dev/null; sleep 4; shot 42-bubble-inside; sh input keyevent HOME; sleep 2
sh logcat -c; sh input tap $there; until_said open || true; sleep 1; orb 0 304; expect "bubble: hang up" until_phone ""; expect "bubble: gone with the call" no_window; finish $mum; sleep 4
sh appops set $pkg SYSTEM_ALERT_WINDOW deny; sleep 1; ring; sh input tap $answer; until_phone ACTIVE || true; sh input keyevent HOME; sleep 5
expect "bubble: not allowed, the call goes on without it" until_phone ACTIVE; expect "bubble: not allowed, no window" no_window; finish $mum; until_phone "" || true; sleep 5

step "Missed calls"
# Our own note instead of the phone's, with a number for the icon. See Missed.kt.
note() { sh dumpsys notification --noredact | tr -d '\r' | grep -F "Notification(channel=missed " | head -1; }
note_says() { sh dumpsys notification --noredact | tr -d '\r' | awk '/NotificationRecord\(/{on=/channel=missed /} on' | { grep "android.title=.*$1" || true; }; }
missed() { gsm call "$1"; until_phone RINGING || true; sleep 2; finish "$1"; until_phone "" || true; }
theirs() { sh dumpsys notification --noredact | tr -d '\r' | grep -oE "NotificationRecord\(0x[0-9a-f]+: pkg=[a-z.A-Z0-9]+ .*id=[0-9-]+" | { grep -E "telecom|$own" || true; } | sed 's/0x[0-9a-f]*//' | sort; }
sh am start -a android.intent.action.VIEW -t vnd.android.cursor.dir/calls -n $pkg/flow.MainActivity > /dev/null; sleep 4; sh input keyevent HOME; sleep 2
expect "missed: looking at the calls took the old note away" test -z "$(note)"; before=$(theirs)
missed $mum; sleep 2; shot 38-missed-top; expect "missed: one caller stands in our note" noticed "אמא"; note
expect "missed: the phone leaves it to us" test "$(theirs)" == "$before"
sleep 7; sh cmd statusbar expand-notifications; sleep 3; shot 38-missed-list; sh cmd statusbar collapse; sleep 1
missed $mum; sleep 7; missed $dan; sleep 7; sh cmd statusbar expand-notifications; sleep 3; shot 38-missed-several
sh dumpsys notification --noredact | tr -d '\r' | grep -A45 "pkg=$pkg" | grep -E "number=|mNumber|android.title|android.text=" | head -6 | tee "$out/missed.txt"
sh cmd statusbar collapse; sh input keyevent HOME; sleep 1
sh am start -a android.intent.action.VIEW -t vnd.android.cursor.dir/calls -n $pkg/flow.MainActivity > /dev/null; sleep 4; shot 38-missed-page; sh input keyevent HOME; sleep 2
expect "missed: seen means gone" test -z "$(note)"
missed $dan; sleep 7; expect "missed: what was seen does not come back" test -z "$(note_says "אמא")"; sh cmd statusbar expand-notifications; sleep 3; shot 38-missed-one
if ! find "חזרה" > /dev/null 2>&1; then tap "Expand" "הרחבה" || true; sleep 1.5; fi; shot 38-missed-open
if tap "חזרה"; then expect "missed: calling back from the note" until_phone ACTIVE; else echo "the note is folded"; fi
sh cmd statusbar collapse; sleep 2; shot 38-missed-back; expect "missed: calling back takes the note away" test -z "$(note)"
all_gone; sleep 4

step "Another icon"
doors() { sh cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | tr -d '\r ' | grep "^$pkg/" | sort -u; }
echo "doors: $(doors)"; expect "icon: one door" test "$(doors)" == "$pkg/flow.MainActivity"
sh input keyevent HOME; sleep 1; sh input swipe 540 2000 540 600 300; sleep 3; shot 45-icon-list
# Onto the home screen, as an owner does it.
at=$(find "DialFlow" 2> /dev/null || true); if [[ -n "$at" ]]; then sh input draganddrop $at 540 1100 2500 || true; sleep 2; fi; sh input keyevent HOME; sleep 2; shot 45-icon-home
sh am start -n $pkg/flow.MainActivity > /dev/null; sleep 4; tap "הגדרות" || true
# The settings stand where they were left. The icons are further up or further down.
# The picture of the gestures moves all the time there, and a page is only read out while it stands still.
still; sleep 1
for n in 1 2 3; do sh input swipe 540 900 540 1900 200; sleep 1; done; for n in 1 2 3 4 5 6 7 8 9 10 11 12; do find "טבעת צבעים" > /dev/null 2>&1 && break; sh input swipe 540 1600 540 1330 600; sleep 2; done
sh input swipe 540 1500 540 1250 500; sleep 1.5; shot 45-icon-row; tap "טבעת צבעים"; sleep 1; shot 45-icon-chosen
moving
expect "icon: nothing closes under the finger" until_front "flow\.\(Home\|MainActivity\)"; expect "icon: not before the app is left" test "$(doors)" == "$pkg/flow.MainActivity"
sh input keyevent HOME; sleep 5; echo "doors: $(doors)"; expect "icon: changed once the app was left" test "$(doors)" == "$pkg/flow.IconRing"; shot 45-icon-home-after
sh monkey -p $pkg -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 5; shot 45-icon-opens; expect "icon: the new one opens the app" until_front "$pkg"
sh input keyevent HOME; sleep 1; sh input swipe 540 2000 540 600 300; sleep 3; shot 45-icon-list-after; sh input keyevent HOME
fi

if [[ $part == locked ]]; then
sh pm enable $pkg/flow.PhoneDoor > /dev/null; sh cmd role add-role-holder android.app.role.DIALER $pkg; sh pm grant $pkg android.permission.POST_NOTIFICATIONS
[[ "$(holder)" == "$pkg" ]] || { echo "no role" >&2; exit 1; }
still; sh locksettings set-pin 1234; sh settings put global stay_on_while_plugged_in 0
sleepy() { sh input keyevent SLEEP; sleep 2; }

step "Locked"
sleepy; gsm call $mum; until_phone RINGING || true
expect "locked: the call screen opens by itself" until_front CallActivity; sleep 7; shot 50-locked-incoming; expect "locked: nothing covers the screen" top_free 50-locked-incoming
expect "locked: the screen is lit" awake
swipe $fx $fy $((fx + 150)) $((fy + 5)); sleep 1; expect "a short pull does nothing" until_phone RINGING
swipe $fx $fy $((fx + 220)) $((fy + 230)); sleep 1; expect "a slanted pull does nothing" until_phone RINGING
sh "input motionevent DOWN $fx $fy; input motionevent MOVE $((fx + 60)) $fy; input motionevent MOVE $((fx + 160)) $fy; input motionevent MOVE $((fx + 270)) $fy"; sleep 1.5; shot 51-pulled-right
sh "input motionevent MOVE $((fx + 60)) $fy; input motionevent MOVE $fx $fy; input motionevent UP $fx $fy"; sleep 1; expect "a pull taken back does nothing" until_phone RINGING
swipe $fx $fy $((fx + 10)) $((fy + 360)); expect "locked: declined by pulling down" until_phone ""
sleep 1.5; expect "declined: the screen leaves" not_in_front CallActivity
finish $mum; sleepy
gsm call $mum; until_phone RINGING || true; until_front CallActivity || true; drawn Incoming || true; sleep 5; sh input tap $answer; expect "locked: answered with the button" until_phone ACTIVE; sleep 3; shot 52-locked-active
finish $mum; expect "the other side hangs up" until_phone ""; shot 53-ended; sleep 4.5; sleepy
gsm call $mum; until_phone RINGING || true; sleep 3; finish $mum; expect "a caller who gives up leaves" until_phone ""; sleep 1.5
expect "given up: no screen stays" not_in_front CallActivity

step "Silenced with the power button"
sleepy; gsm call $mum; until_phone RINGING || true; until_front CallActivity || true; sleep 5; sh input keyevent SLEEP; sleep 5
expect "silenced: the phone stays dark" dark_glass; expect "silenced: it still rings" until_phone RINGING
sh input keyevent WAKEUP; sleep 3; expect "silenced: the call screen is there again" until_front CallActivity; shot 54-after-power; finish $mum; until_phone "" || true; sleep 4

step "Nothing to look up"
sleepy; sh pm revoke $pkg android.permission.READ_CONTACTS; sh pm revoke $pkg android.permission.POST_NOTIFICATIONS; sleep 1
echo "still the phone app: $(holder)"
gsm call $dan; until_phone RINGING || true; expect "no contacts, no notifications: the screen still opens" until_front CallActivity; sleep 8; shot 60-number-only
sh input tap $answer; expect "no lookup: answered" until_phone ACTIVE; finish $dan; sleep 6
sh pm grant $pkg android.permission.READ_CONTACTS; sh pm grant $pkg android.permission.POST_NOTIFICATIONS; sleep 1

step "Killed while it rings"
sleepy; gsm call $mum; until_phone RINGING || true; sleep 3; sh "kill -9 \$(pidof $pkg)" || true; sleep 5
expect "killed: it still rings" until_phone RINGING; echo "in front: $(front)"; shot 64-after-kill; finish $mum; sleep 3

step "After a restart, before the first unlock"
adb reboot; sleep 12; timeout 150 adb wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 1; done'
for try in 1 2 3 4 5; do timeout 20 adb root > /dev/null && break; sleep 3; done; timeout 60 adb wait-for-device; sleep 12
echo "user state: $(sh dumpsys user | grep -m1 -oE 'RUNNING_[A-Z]+' || true)"
sleepy; gsm call $mum; until_phone RINGING || true; sleep 6; shot 70-before-unlock
echo "in front: $(front)"
expect "before unlock: the call screen opens" in_front CallActivity
sh input tap $answer; expect "before unlock: answered" until_phone ACTIVE; sleep 1.5; shot 71-before-unlock-active; finish $mum; sleep 6

step "Crash in the middle of a call"
sleepy; gsm call $mum; until_phone RINGING || true; until_front CallActivity || true; sleep 6; sh input tap $answer; until_phone ACTIVE || true
sh am crash $pkg; sleep 6
expect "crash: the call goes on" until_phone ACTIVE; echo "after the crash in front: $(front)"; shot 61-after-crash
sh dumpsys telecom | grep -iE "InCallService|mInCallServices|bound" | cut -c1-200 | head -8 || true
finish $mum; sleep 4; sleepy
gsm call $dan; until_phone RINGING || true; expect "after a crash the plain screen comes" until_front PlainCallActivity; sleep 6; shot 62-plain
tap "מענה" "Answer" || true; expect "plain screen: answered" until_phone ACTIVE; sleep 1.5; shot 63-plain-active
tap "נתק" "Hang up" || true; expect "plain screen: hung up" until_phone ""; finish $dan
fi

sh logcat -d -s AndroidRuntime:E > "$out/crashes.txt"
if [[ $part != locked ]] && grep -q "$pkg" "$out/crashes.txt"; then cat "$out/crashes.txt"; bad=1; fi
sh logcat -d -s DialFlowCall:D | grep -o "screen after.*" | tee "$out/waits.txt" || true
echo; cat "$out/results.txt"
exit $bad
