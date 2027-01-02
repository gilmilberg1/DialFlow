#!/usr/bin/env bash
# Drives the real app on an EMULATOR with synthetic starred contacts and records what it shows.
# Refuses physical devices. Never releases a call gesture, never sends a message.
# Usage: scripts/device-check.sh <directory with the built APKs> <output directory> [screens|drag|concept]
set -euo pipefail
python3 -c "import PIL" 2> /dev/null || python3 -m pip install -q pillow
apks=$1; out=$2; part=${3:-all}
faces="$(cd "$(dirname "$0")/.." && pwd)/app/src/test/resources/portraits"
pkg=app.dialflow.android
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || { echo "Emulator only. This script edits contacts." >&2; exit 1; }
mkdir -p "$out"
# Every call is bounded, because a dropped adb link can otherwise block forever.
step() { echo "== $(date +%T) $1"; }
sh() { timeout 20 adb wait-for-device; timeout "${LIMIT:-40}" adb shell "$@" < /dev/null; }
shot() { # The emulator's adb link drops now and then, so a capture may be repeated.
  local try
  for try in 1 2 3 4; do
    if timeout 20 adb exec-out screencap -p > "$out/$1.png" && [[ $(stat -c %s "$out/$1.png") -gt 20000 ]]; then echo "captured $1"; return; fi
    sleep 1; timeout 20 adb wait-for-device || true
  done
  echo "capture $1 failed" >&2; rm -f "$out/$1.png"
}

# The link to a freshly booted emulator can close once.
for try in 1 2 3 4 5; do timeout 20 adb root > /dev/null && break; sleep 4; done; timeout 60 adb wait-for-device
# 384 dp wide like a Galaxy S25 FE at its default zoom.
sh wm size 1080x2340; sh wm density 450
sh settings put global window_animation_scale 1
sh settings put system screen_off_timeout 1800000
sh svc power stayon true
sh cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural || true

# Where touches go. Printed when the walk stops, so that a lost gesture can be explained.
sh setprop log.tag.DialFlow DEBUG
trap 'timeout 20 adb logcat -d -v time -s DialFlow:D > "$out/trace.txt" 2>/dev/null || true; tail -45 "$out/trace.txt" | cut -c1-140 || true' EXIT

step "Synthetic contacts"
adb install -r "$apks/app-debug.apk"; adb install -r "$apks/app-debug-androidTest.apk"
LIMIT=120 sh am instrument -w -e class flow.SeedContacts -e seed true -e cast $([[ $part == screens ]] && echo false || echo true) -e chat $([[ $part == drag ]] && echo true || echo false) $pkg.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/seed.txt"
grep -q "^OK (1 test)" "$out/seed.txt"
if [[ $part == drag ]]; then
  step "Contacts written and compared row by row"
  LIMIT=180 sh am instrument -w -e class flow.PenOnDevice -e pen true $pkg.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/pen.txt"
  grep -q "^OK (4 tests)" "$out/pen.txt"
fi
sh pm clear $pkg
if [[ $part != screens ]]; then
  # An empty stand-in under WhatsApp's package name, so that the app sees it as installed. Emulator only.
  tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1); jar=$(ls "$ANDROID_HOME"/platforms/android-*/android.jar | sort -V | tail -1); tmp=$(mktemp -d)
  echo '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.whatsapp"><application android:hasCode="false" android:label="Stand-in"/></manifest>' > "$tmp/AndroidManifest.xml"
  "$tools/aapt2" link -o "$tmp/a.apk" --manifest "$tmp/AndroidManifest.xml" -I "$jar" --min-sdk-version 26 --target-sdk-version 35
  keytool -genkeypair -keystore "$tmp/k" -storepass throwaway -alias k -keyalg RSA -keysize 2048 -dname CN=stand-in > /dev/null 2>&1
  "$tools/apksigner" sign --ks "$tmp/k" --ks-pass pass:throwaway "$tmp/a.apk"; adb install -r "$tmp/a.apk"
fi

step "Synthetic call log"
now=$(($(date +%s) * 1000))
call() { sh content insert --uri content://call_log/calls --bind number:s:"$1" --bind type:i:"$2" --bind date:l:$((now - $3 * 60000)) --bind duration:i:"$4" --bind new:i:${5:-0} --bind is_read:i:$((1 - ${5:-0})) --bind presentation:i:1; }
call 0545550101 3 4 0; call 0545550101 3 6 0; call 0545550102 2 38 65; call +972545550104 1 95 240
call 0545550199 1 200 20; call 0545550106 2 1460 33; call 0545550103 3 1700 0; call 0545550108 1 5900 400

step "Install"
adb install -r -g "$apks/app-release.apk"
sh pm revoke $pkg android.permission.CALL_PHONE || true
sh pm revoke $pkg android.permission.READ_CALL_LOG || true
sh cmd locale set-app-locales $pkg --locales he-IL
start() { sh am start -n $pkg/flow.MainActivity > /dev/null; sleep "${1:-4}"; }
sh logcat -c
start 8
shot 00-first-start
if [[ $part != screens ]]; then
  # The import sorts by name. Put the cast where the concept images have it, the way a user would by reordering.
  db=/data/data/$pkg/databases/book.db
  sh am force-stop $pkg
  sh "su \$(stat -c %u $db) sqlite3 $db 'UPDATE Star SET position=CASE position WHEN 1 THEN 11 WHEN 2 THEN 4 WHEN 3 THEN 9 WHEN 4 THEN 10 WHEN 5 THEN 6 WHEN 6 THEN 1 WHEN 7 THEN 8 WHEN 8 THEN 2 WHEN 9 THEN 5 WHEN 10 THEN 7 WHEN 11 THEN 3 ELSE position END; INSERT INTO Member SELECT key,1+position%3 FROM Star WHERE position BETWEEN 1 AND 9; SELECT count(*) FROM Star;'"
  sh restorecon -R /data/data/$pkg/databases
  start 5
fi
sleep 5; shot 01-favorites

# Screen fractions keep the script independent of the resolution.
at() { echo "$((1080 * $1 / 1000)) $((2340 * $2 / 1000))"; }
look() { # center of the node whose text or description equals $1
  sh rm -f /sdcard/ui.xml > /dev/null 2>&1 || true
  sh uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
  timeout 20 adb exec-out cat /sdcard/ui.xml | python3 -I -c '
import re,sys
want=sys.argv[1]
for n in re.findall(r"<node [^>]*>", re.sub("[\u2066\u2069]", "", sys.stdin.read())):
    if ("text=\"%s\"" % want) in n or ("content-desc=\"%s\"" % want) in n:
        a=list(map(int,re.search(r"bounds=\"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", n).groups()))
        print((a[0]+a[2])//2,(a[1]+a[3])//2); break
else: sys.exit("missing "+want)' "$1"
}
# A dump that comes while something still moves fails, so it is asked for again. An old dump is never read.
find() { local n p; for n in 1 2 3; do p=$(look "$1" 2> /dev/null) && [[ -n $p ]] && { echo "$p"; return 0; }; sleep 1.5; done; look "$1"; }

tap() { local p; p=$(find "$1") || return 1; sh input tap $p; sleep "${2:-1.5}"; }

dp=$((450 * 1000 / 160))  # thousandths of a pixel per dp
drag() { # name prefix, x y, unit vector, list of dp distances
  local name=$1 x=$2 y=$3 ux=$4 uy=$5; shift 5
  local first=1 d px py
  for d in "$@"; do
    px=$((x + ux * d * dp / 1000)); py=$((y + uy * d * dp / 1000))
    # Down and the first move share one shell so the long press timer cannot win.
    if [[ $first == 1 ]]; then sh "input motionevent DOWN $x $y; input motionevent MOVE $((x + ux * 12 * dp / 1000)) $((y + uy * 12 * dp / 1000)); input motionevent MOVE $px $py"; first=0; sleep 1.5
    else sh input motionevent MOVE $px $py; fi
    sleep 1.8  # software rendering needs a moment to finish the color change
    shot "$name-$d"
  done
  last="$px $py"
}
hold() { # name, x y, seconds. Fails when the page does not react at all.
  local try
  for try in 1 2; do
    sleep 1; shot tmp-before
    sh input motionevent DOWN "$2" "$3"; sleep "${4:-2}"; shot "$1"
    if python3 - "$out/tmp-before.png" "$out/$1.png" <<'PY'
import sys
from PIL import Image, ImageChops
a, b = (Image.open(p).convert("L").crop((0, 150, 1080, 1700)) for p in sys.argv[1:])
sys.exit(sum(ImageChops.difference(a, b).histogram()[12:]) < 20000)
PY
    then rm -f "$out/tmp-before.png"; return; fi
    echo "no reaction to the hold in $1, try $try"; sh input motionevent CANCEL "$2" "$3"; sleep 2
  done
  exit 1
}
window() { timeout 20 adb shell dumpsys window | grep -m1 -o 'mCurrentFocus=Window{[0-9a-f]*'; }
back() { # Closes a sheet and waits until its window is gone. Until then a finger still belongs to the sheet.
  local since; since=$(date +%s%N); sh input keyevent BACK
  for _ in $(seq 40); do [[ $(window) == "$1" ]] && { echo "sheet gone after $((($(date +%s%N) - since) / 1000000)) ms"; return; }; sleep .2; done
  echo "the sheet stayed" >&2; exit 1
}
cancel_at() { sh "input motionevent MOVE $1 $2; input motionevent UP $1 $2"; sleep 1.2; }
row() { # name, text of the row: both sides, half way and armed. Never released outside, so nobody is called.
  local x y; read -r x y <<< "$(find "$2")"
  drag "$1-right" 420 "$y" 1 0 24 50 100; cancel_at 420 "$y"
  drag "$1-left" 660 "$y" -1 0 24 50 100; cancel_at 660 "$y"
}

if [[ $part == screens || $part == all ]]; then
step "Other screens"
tap "אנשי קשר" 4; shot 11-contacts
row 18-row אבא
tap "שיחות"; shot 12-calls-explained
# An open page notices a permission given from outside only when it comes back, so the app starts anew, on the favorites.
sh pm grant $pkg android.permission.READ_CALL_LOG; sh am force-stop $pkg; start 6
# A call missed while the app is open: the bar marks it until the calls page was seen.
now=$(($(date +%s) * 1000 + 3000)); call 0545550103 3 0 0 1; sleep 5; shot 20-missed-mark
tap "שיחות" 3; shot 12-calls
row 18-call אבא
tap "פרטי איש קשר אבא" 3; shot 20-card-from-call; sh input keyevent BACK; sleep 2
tap "פרטי איש קשר 0545550199" 3; shot 20-card-of-number; sh input keyevent BACK; sleep 2
tap "לא נענו" 2; shot 20-missed-only; tap "הכול" 2
# The way itself, with the system's animations ten times slower, and the drop under a finger half way.
sh settings put global animator_duration_scale 10; sleep 1; tap "לא נענו" 1.2; shot 24-strait-way; sleep 6; sh settings put global animator_duration_scale 1; sleep 1
read -r x y <<< "$(find "לא נענו")"; sh "input motionevent DOWN $x $y; input motionevent MOVE $((x + 60)) $y; input motionevent MOVE $((x + 170)) $y"; sleep 1.5; shot 24-strait-held; sh "input motionevent MOVE $((x + 340)) $y; input motionevent UP $((x + 340)) $y"; sleep 2; shot 24-strait-back
tap "חייגן"; shot 13-keypad
tap "הגדרות"; shot 14-settings
tap "מועדפים"; tap "עריכה"; shot 15-arrange; tap "סיום"
sh cmd uimode night yes; sleep 2; shot 16-favorites-dark
tap "אנשי קשר"; shot 17-contacts-dark
row 18-dark איתי; read -r x y <<< "$(find אבא)"; drag 18-dark-sms 660 "$y" -1 0 100; cancel_at 660 "$y"
tap "שיחות"; shot 17-calls-dark
sh cmd uimode night no; sleep 1; tap "מועדפים"

spots=()
step "Bar in slow motion"
for n in מועדפים שיחות "אנשי קשר" חייגן הגדרות; do spots+=("$(find "$n")"); done
sh settings put global animator_duration_scale 10; sleep 1
timeout 60 adb shell screenrecord --size 720x1560 --bit-rate 8000000 --time-limit 38 /sdcard/bar.mp4 < /dev/null & rec=$!
sleep 2; for i in 1 2 4 3 0; do sh input tap ${spots[$i]}; sleep 6; done
wait $rec || true; adb pull /sdcard/bar.mp4 "$out/bar.mp4" > /dev/null || true
sh settings put global animator_duration_scale 1; sleep 1

step "Provider changes"
tap "מועדפים"
sh content update --uri content://com.android.contacts/contacts --bind starred:i:1 --where "\"display_name='בועז'\""; sleep 2.5; shot 18-newly-starred
sh content update --uri content://com.android.contacts/contacts --bind starred:i:0 --where "\"display_name='בועז'\""; sleep 2.5; shot 19-unstarred

step "English, large text, landscape"
sh cmd locale set-app-locales $pkg --locales en-US; start 3; shot 20-english
tap "Calls"; shot 21-english-calls
tap "Contacts"; shot 21-english-contacts; tap "Favorites"
sh settings put system font_scale 1.3; sleep 2.5; shot 22-large-text; sh settings put system font_scale 1.0; sleep 2
sh settings put system accelerometer_rotation 0; sh settings put system user_rotation 1; sleep 3; shot 23-landscape
sh settings put system user_rotation 0; sleep 2

sh cmd locale set-app-locales $pkg --locales he-IL; start 3

step "Icon"
sh input keyevent HOME; sleep 2; sh input swipe 540 1900 540 500 250; sleep 3; shot 40-launcher
sh am force-stop $pkg; start 5
fi

if [[ $part == concept || $part == all ]]; then
step "Bar"
sh input swipe 360 1600 360 500 700; sleep 2; shot 34-calls-not-allowed
# A page that is already open notices a permission given from outside only when it comes back.
sh pm grant $pkg android.permission.READ_CALL_LOG; sh am force-stop $pkg; start 6
shot 30-bar-favorites
# Between two columns, so that no picture is touched and nothing is released on an action.
sh input swipe 360 1600 360 500 700; sleep 2; shot 35-calls-under-favorites
for i in 1 2; do sh input swipe 360 1600 360 400 300; sleep 1; done; sleep 1; shot 36-calls-end; for i in 1 2 3; do sh input swipe 360 700 360 1800 300; sleep 1; done
tap "אנשי קשר" 3; shot 30-bar-contacts
tap "שיחות" 3; shot 30-bar-calls
tap "חייגן" 3; shot 30-bar-keypad
tap "הגדרות" 3; shot 30-bar-settings
sh input swipe 540 1700 540 210 1500; sleep 2; shot 31-settings-gestures
for i in 1 2 3 4 5 6; do sh input swipe 540 1700 540 300 300; sleep 1; done; sleep 1; shot 32-settings-end
# The page keeps growing, so a row is looked for on the way up from the end instead of counting swipes.
# It has to stand clear of the title, where it has almost dissolved and takes no touch.
seek() { local n p; for n in $(seq 12); do p=$(look "$1" 2> /dev/null) && [[ ${p#* } -gt 420 ]] && return 0; sh input swipe 540 900 540 1400 700; sleep 1.5; done; }
seek "עריכת הקבוצה משפחה"; tap "עריכת הקבוצה משפחה" 3; shot 33-group; sh input keyevent BACK; sleep 2
# Its first place is the button beside the title, which never scrolls.
tap "איפוס העדפות" 3; shot 33-reset; tap "ביטול" 2
seek "תשובות לשיחה נכנסת"; tap "תשובות לשיחה נכנסת" 3; shot 33-replies; sh input keyevent BACK; sleep 2
seek "קוד מדינה"; tap "קוד מדינה" 4; shot 33-country; sh input keyevent BACK; sleep 2
seek "החלקה למעלה: וואטסאפ"; tap "החלקה למעלה: וואטסאפ" 3; shot 33-action; sh input keyevent BACK; sleep 2
sh cmd uimode night yes; sleep 3; shot 34-settings-dark; sh cmd uimode night no; sleep 3
# The second look of the bar: chosen at once, in every place, half way under a finger, in the dark and after a restart.
seek "גל זורם"; tap "גל זורם" 3; shot 40-wave-settings
tap "אנשי קשר" 3; shot 40-wave-contacts; tap "חייגן" 3; shot 40-wave-keypad; tap "מועדפים" 3; shot 40-wave-favorites
# The free part between the title and the button beside it. The status bar is not equally high in every run, so its place is asked for.
row=$(find "עריכה" | cut -d' ' -f2)
sh "input motionevent DOWN 420 $row; input motionevent MOVE 470 $row; input motionevent MOVE 700 $row"; sleep 1.2; shot 40-wave-half
sh "input motionevent MOVE 470 $row"; sleep .5; sh "input motionevent UP 470 $row"; sleep 2; find "עריכה" > /dev/null
sh cmd uimode night yes; sleep 3; shot 40-wave-dark; sh am force-stop $pkg; start 6; shot 40-wave-restarted; sh cmd uimode night no; sleep 3
tap "הגדרות" 3; sh input swipe 540 1700 540 500 900; sleep 2; seek "זכוכית נוזלית"; tap "זכוכית נוזלית" 3; shot 41-glass-settings; tap "מועדפים" 3; shot 41-glass-favorites
sh cmd uimode night yes; sleep 3; shot 41-glass-dark; sh cmd uimode night no; sleep 3
tap "מועדפים" 2
# Compose follows the system's animation scale, so a slow one shows the way itself.
sh settings put global animator_duration_scale 10; sleep 1
tap "חייגן" 1.6; shot 31-bar-between
sleep 4; sh settings put global animator_duration_scale 1; sleep 1; tap "מועדפים" 2
# The screen itself under the finger, from the title of the favorites to the keypad and back, then on to the calls.
sh "input motionevent DOWN 420 $row; input motionevent MOVE 470 $row; input motionevent MOVE 640 $row"; sleep 1.2; shot 37-strip-start
sh "input motionevent MOVE 900 $row"; sleep 1.2; shot 38-strip-half
sh "input motionevent MOVE 470 $row"; sleep .5; sh "input motionevent UP 470 $row"; sleep 2; find "עריכה" > /dev/null; shot 39-strip-back
timeout 25 adb shell screenrecord --time-limit 9 --size 720x1560 --bit-rate 8000000 /sdcard/strip.mp4 < /dev/null & rec=$!; sleep 1.5
sh input swipe 260 $row 980 $row 900; sleep 1; sh input swipe 980 $row 260 $row 900; sleep 1; sh input swipe 980 $row 260 $row 900; sleep 1; sh input swipe 260 $row 980 $row 900
wait $rec || true; sleep 1; adb pull /sdcard/strip.mp4 "$out/strip.mp4" > /dev/null 2>&1 || true

step "Concept moments"
# Same window shape as the concept images, 384 x 683 dp, for scripts/compare.py.
sh wm size 1080x1920; sleep 4
# Back to the top, between two columns, in case the list was left scrolled.
for i in 1 2 3; do sh input swipe 360 600 360 1500 300; sleep 1; done
tap "מועדפים" 2; read -r x2 y2 <<< "$(find אמא)"
shot 20-concept-idle
hold 20-concept-ring "$x2" "$y2" 2.4; cancel_at "$x2" "$y2"
drag 20-concept-up "$x2" "$y2" 0 -1 30 46 90; cancel_at "$x2" "$y2"
sh wm size 1080x2340; sleep 4
fi

if [[ $part == drag || $part == all ]]; then
step "Rows"
# Here everyone but one has WhatsApp, so the left side is green.
tap "אנשי קשר" 3; row 18-chat יעל
tap יעל 3; shot 19-card; sh input swipe 540 1600 540 700 600; sleep 2; shot 19-card-end; sh input swipe 540 700 540 1700 400; sleep 2; read -r x y <<< "$(find 0545550101)"; drag 19-card-number 640 "$y" -1 0 24 50; cancel_at 640 "$y"
# The message of one person, from the card and back to it.
tap "ההודעה ליעל" 3 || { sh input swipe 540 1500 540 1100 500; sleep 2; tap "ההודעה ליעל" 3; }
shot 19-message; tap "אני בנהיגה, נדבר אחר כך." 2; shot 19-message-chosen
read -r x y <<< "$(find "לבחירה מהירה")"; sh input tap "$x" $((y - 60 * dp / 1000)); sleep 4; shot 19-message-typing
sh input text ok; sleep 1; sh input keyevent BACK; sleep 2; sh input keyevent BACK; sleep 2; shot 19-message-unsaved
find "יציאה בלי לשמור" > /dev/null; find "יש שינויים שלא נשמרו" > /dev/null; tap "שמירה" 0.3; shot 19-message-saving; sleep 3; shot 19-message-saved
find "אישית, במקום ברירת המחדל" > /dev/null; sh input keyevent BACK; sleep 2
# The message was written with the keyboard. It must not come up again over the list once the card is closed.
if sh dumpsys input_method | grep -q "mInputShown=true"; then shot fail-keyboard; bad=1; fi
# Each of these goes on its own, from a fresh start to the first thing that is wrong, and the walk goes on after it.
words() { timeout 20 adb exec-out cat /sdcard/ui.xml | python3 -I -c 'import re,sys; print("on the screen:", " | ".join(t for p in re.findall(r"text=\"([^\"]*)\"|content-desc=\"([^\"]*)\"", sys.stdin.read()) for t in p if t)[:900])' || true; }
part_of() { # name, function
  step "$1"; sh am force-stop $pkg; start 5; set +e
  (set -e; part_name=$2; trap 'c=$?; [[ $c == 0 ]] || { echo "FAIL in $part_name: $BASH_COMMAND"; words; shot "fail-$part_name"; }' EXIT; "$2")
  [[ $? == 0 ]] || bad=1
  set -e
}
rows() { sh "content query --uri content://com.android.contacts/data --projection mimetype:data1 --where \"display_name='$1'\"" | tr -d '\r'; }
stars() { local db=/data/data/$pkg/databases/book.db; sh "su \$(stat -c %u $db) sqlite3 $db 'SELECT count(*) FROM Star WHERE active;'" | tr -d '\r'; }
low() { find "$1" > /dev/null 2>&1 || { sh input swipe 540 1500 540 900 500; sleep 2; }; tap "$1" "${2:-2}"; }
here() { sh dumpsys window | tr -d '\r' | grep "mCurrentFocus" | tee /dev/stderr | grep -q "$pkg"; }
# Her name is part of her key here, because no account keeps her elsewhere. Star, group and message have to come along.
edit_walk() {
  tap "אנשי קשר" 3; local before; before=$(stars); echo "$before favorites"
  tap דנה 3; low "ההודעה לדנה" 3; tap "אני בפגישה, אתקשר אחר כך." 1; tap "שמירה" 3
  low "עריכת איש קשר" 4; shot 21-edit
  tap "שם משפחה" 3; sh input text Levi; sleep 2; shot 21-edit-typing; sh input keyevent BACK; sleep 2
  tap "מספר נוסף" 3; sh input text 035550188; sleep 2; shot 21-edit-number; sh input keyevent BACK; sleep 2
  sh input swipe 540 1500 540 900 500; sleep 2; tap "יום הולדת " 3; shot 21-edit-birthday
  tap "שמירה" 0.4; shot 21-edit-saving; sleep 4; shot 21-edit-saved
  find "דנה Levi" > /dev/null; find "אישית, במקום ברירת המחדל" > /dev/null || { sh input swipe 540 1500 540 900 500; sleep 2; find "אישית, במקום ברירת המחדל" > /dev/null; }
  rows "דנה Levi" | tee "$out/edited.txt"; grep -q "035550188" "$out/edited.txt"; grep -q "profile" "$out/edited.txt"; grep -q "mimetype=vnd.android.cursor.item/photo" "$out/edited.txt"
  sh input keyevent BACK; sleep 2; find "אנשי קשר" > /dev/null
  [[ $(stars) == "$before" ]]
}
new_walk() {
  tap "אנשי קשר" 3; tap "איש קשר חדש" 4; sh input text Nir; sleep 2; shot 22-new-typing; sh input keyevent BACK; sleep 2; shot 22-new
  tap "טלפון" 2; sh input text 0545550177; sleep 1; sh input keyevent BACK; sleep 2; low "להוסיף למועדפים" 2; shot 22-new-ready
  tap "שמירה" 5; shot 22-new-saved; find Nir > /dev/null; rows Nir | grep -q 0545550177
  low "עריכת איש קשר" 4; for i in 1 2; do sh input swipe 540 1500 540 700 400; sleep 1; done; sleep 1; tap "מחיקת איש הקשר" 3; shot 22-delete
  tap "מחיקה" 5; shot 22-deleted; if rows Nir | grep -q 0545550177; then return 1; fi
}
# A number from the keypad stays here as well, also when it joins someone who is known. No other app comes in front.
number_walk() {
  sh am start -n $pkg/flow.MainActivity -a android.intent.action.VIEW -d tel:0545550166; sleep 5; tap "שמירת המספר" 3; here; shot 23-number
  tap "שמירה כאיש קשר חדש" 3; here; find 0545550166 > /dev/null; shot 23-number-new; tap "ביטול" 2
  if find "יציאה בלי לשמור" > /dev/null 2>&1; then tap "יציאה בלי לשמור" 2; fi
  tap "הוספה לאיש קשר קיים" 3; here; shot 23-number-whom; tap "דניאל" 4; here; find 0545550166 > /dev/null; shot 23-number-joined
  tap "שמירה" 5; here; shot 23-number-saved; rows דניאל | tee "$out/joined.txt"; grep -q 0545550166 "$out/joined.txt"; grep -q 0545550 <(grep -v 0545550166 "$out/joined.txt")
}
part_of "A contact is edited in its card" edit_walk
part_of "Someone new, and gone again" new_walk
part_of "A number from the keypad" number_walk
sh am force-stop $pkg; start 5; tap "אנשי קשר" 3
sh cmd uimode night yes; sleep 3; read -r x y <<< "$(find יעל)"; drag 18-chat-dark 660 "$y" -1 0 100; cancel_at 660 "$y"; sh cmd uimode night no; sleep 2
tap "מועדפים" 3
step "Drag"
# The middle of the grid, as in the concept images.
read -r x y <<< "$(find אמא)"
hold 02-ring "$x" "$y"; cancel_at "$x" "$y"
drag 03-up "$x" "$y" 0 -1 16 30 48 64 76 100
sh input motionevent MOVE "$x" $((y - 40 * dp / 1000)); sleep 0.9; shot 04-retreat-40
cancel_at "$x" "$y"; shot 04-cancelled
drag 05-right "$x" "$y" 1 0 40 80; cancel_at "$x" "$y"
drag 05-left "$x" "$y" -1 0 40 80; cancel_at "$x" "$y"
drag 05-down "$x" "$y" 0 1 40 80; cancel_at "$x" "$y"
# Outer columns, top and bottom rows, where buttons and labels meet the screen edge.
for who in אבא נועה מיכל; do
  read -r x2 y2 <<< "$(find $who)"
  hold "06-ring-$who" "$x2" "$y2"; cancel_at "$x2" "$y2"
  drag "06-$who-up" "$x2" "$y2" 0 -1 80; cancel_at "$x2" "$y2"
  if [[ $x2 -gt 540 ]]; then drag "06-$who-out" "$x2" "$y2" 1 0 16 34; else drag "06-$who-out" "$x2" "$y2" -1 0 16 34; fi
  cancel_at "$x2" "$y2"
done
sh dumpsys activity activities | grep -m1 -i resumedactivity | tee "$out/after-cancelled-drags.txt"
grep -q "$pkg" "$out/after-cancelled-drags.txt" || { echo "A cancelled drag left the app" >&2; exit 1; }
sh cmd uimode night yes; sleep 4
hold 07-dark-ring "$x" "$y"; cancel_at "$x" "$y"
drag 07-dark-up "$x" "$y" 0 -1 48 80; cancel_at "$x" "$y"
sh cmd uimode night no; sleep 5

step "Release"
# WhatsApp is absent on the emulator, so an armed release must end in exactly the browser question.
page=$(window)
sh input swipe "$x" "$y" "$x" $((y - 90 * dp / 1000)) 380; sleep 1.5; shot 08-released-up; find ביטול > /dev/null
back "$page"
sh input swipe "$x" "$y" "$x" $((y + 90 * dp / 1000)) 380; sleep 3; shot 09-menu; find "פרטי איש קשר" > /dev/null
back "$page"

step "Reorder"
read -r x5 y5 <<< "$(find יעל)"; read -r x2 y2 <<< "$(find אבא)"; sleep 1
hold 10-hint "$x2" "$y2" 1.8; sleep 2.5; shot 10-lifted
# Ten times slower, so that a capture can catch the other person on the way.
sh settings put global animator_duration_scale 10; sleep .5
sh "input motionevent MOVE $((x2 - 40 * dp / 1000)) $((y2 + 50 * dp / 1000)); input motionevent MOVE $((x - 6)) $((y + 6))"; sleep 1.2; shot 10-swapping; sleep 1; shot 10-swapping-later
sleep 3; sh settings put global animator_duration_scale 1; sleep 1; shot 10-carried
sh input motionevent UP $((x - 6)) $((y + 6)); sleep 2; shot 10-dropped
read -r x3 y3 <<< "$(find אבא)"; echo "moved from $x2,$y2 to $x3,$y3" | tee "$out/reorder.txt"
[[ $x3 -lt $((x2 - 200)) && $y3 -gt $((y2 + 200)) ]] || { echo "Reordering did not hold" >&2; exit 1; }
read -r x6 y6 <<< "$(find יעל)"; [[ $x6 == "$x5" && $y6 == "$y5" ]] || { echo "Someone else moved too" >&2; exit 1; }
sh am force-stop $pkg; start 5
read -r x4 y4 <<< "$(find אבא)"; [[ $x4 == "$x3" && $y4 == "$y3" ]] || { echo "The order was lost after a restart: $x4,$y4" >&2; exit 1; }
echo "kept after restart" | tee -a "$out/reorder.txt"

step "Video"
timeout 30 adb shell screenrecord --size 720x1560 --bit-rate 8000000 --time-limit 14 /sdcard/drag.mp4 < /dev/null & rec=$!
sleep 1.5
# One shell process, many small moves: out, armed, back, sideways, armed, home.
{ echo "input motionevent DOWN $x $y"
  for d in 8 14 20 26 32 38 44 50 56 62 68 74 82 90 90 90 78 66 54 42 30 18 6; do echo "input motionevent MOVE $x $((y - d * dp / 1000))"; done
  for d in 10 20 30 40 50 60 70 80 80 80 66 52 38 24 10 0; do echo "input motionevent MOVE $((x - d * dp / 1000)) $y"; done
  echo "input motionevent UP $x $y"; } > /tmp/moves.sh
adb push /tmp/moves.sh /data/local/tmp/moves.sh > /dev/null; sh "sh /data/local/tmp/moves.sh"
wait $rec || true; adb pull /sdcard/drag.mp4 "$out/drag.mp4" > /dev/null
fi

if [[ $part != concept ]]; then
step "Revoked permission"
sh pm revoke $pkg android.permission.READ_CONTACTS; start 3; shot 24-denied
fi

sh logcat -d -s AndroidRuntime:E > "$out/crashes.txt"
if grep -q "$pkg" "$out/crashes.txt"; then cat "$out/crashes.txt"; exit 1; fi
if [[ $part != concept && -f "$apks/app-debug-androidTest.apk" ]]; then
  step "Instrumentation"
  adb install -r "$apks/app-debug.apk"
  LIMIT=120 sh am instrument -w $pkg.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/instrumentation.txt"
  grep -q "^OK" "$out/instrumentation.txt"
fi
[[ ${bad:-0} == 0 ]] || { echo "a part of the walk went wrong, see FAIL above"; exit 1; }
