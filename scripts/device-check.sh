#!/usr/bin/env bash
# Drives the real app on an EMULATOR with synthetic starred contacts and records what it shows.
# Refuses physical devices. Never releases a call gesture, never sends a message.
# Usage: scripts/device-check.sh <directory with the built APKs> <output directory>
set -euo pipefail
apks=$1; out=$2
faces="$(cd "$(dirname "$0")/.." && pwd)/app/src/test/resources/portraits"
pkg=app.dialflow.android
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || { echo "Emulator only. This script edits contacts." >&2; exit 1; }
mkdir -p "$out"
sh() { adb shell "$@" < /dev/null; }
shot() { adb exec-out screencap -p > "$out/$1.png"; echo "captured $1"; }

adb root > /dev/null; adb wait-for-device
# 384 dp wide like a Galaxy S25 FE at its default zoom.
sh wm size 1080x2340; sh wm density 450
sh settings put global window_animation_scale 1
sh settings put system screen_off_timeout 1800000
sh svc power stayon true
sh cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural || true

echo "== Synthetic contacts"
data=content://com.android.contacts/data
add() { # name number starred face
  local id
  sh content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n: --bind starred:i:"$3"
  id=$(sh content query --uri content://com.android.contacts/raw_contacts --projection _id --sort '"_id DESC"' | sed -n '1s/.*_id=\([0-9]*\).*/\1/p')
  sh content insert --uri $data --bind raw_contact_id:i:"$id" --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:"'$1'"
  sh content insert --uri $data --bind raw_contact_id:i:"$id" --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:"$2" --bind data2:i:2
  if [[ -n "${4:-}" ]]; then
    adb push "$faces/mock$4.jpg" /data/local/tmp/face.jpg > /dev/null
    sh "content write --uri content://com.android.contacts/raw_contacts/$id/display_photo < /data/local/tmp/face.jpg" || echo "photo failed for $id"
  fi
}
add נועה 0545550100 1 0; add אמא 0545550101 1 1; add אבא 0545550102 1 2
add מאיה 0545550103 1 3; add איתי 0545550104 1 4; add עומר 0545550105 1 5
add דניאל 0545550106 1 6; add אורי 0545550107 1 7; add גיא 0545550108 1 8
add אביגיל 0545550109 0; add אבנר 0545550110 0 7; add אלון 0545550111 0 5; add בועז 0545550112 0 8; add Alex 0545550113 0 4
sleep 2

echo "== Install"
adb install -r -g "$apks/app-release.apk"
sh pm revoke $pkg android.permission.CALL_PHONE || true
sh cmd locale set-app-locales $pkg --locales he-IL
start() { sh am start -W -n $pkg/flow.MainActivity > /dev/null; sleep "${1:-4}"; }
sh logcat -c
start 8
shot 01-favorites

# Screen fractions keep the script independent of the resolution.
at() { echo "$((1080 * $1 / 1000)) $((2340 * $2 / 1000))"; }
find() { # center of the node whose text or description equals $1
  sh uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
  adb exec-out cat /sdcard/ui.xml | python3 -I -c '
import re,sys
want=sys.argv[1]
for n in re.findall(r"<node [^>]*>", sys.stdin.read()):
    if ("text=\"%s\"" % want) in n or ("content-desc=\"%s\"" % want) in n:
        a=list(map(int,re.search(r"bounds=\"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", n).groups()))
        print((a[0]+a[2])//2,(a[1]+a[3])//2); break
else: sys.exit("missing "+want)' "$1"
}
tap() { local p; p=$(find "$1"); sh input tap $p; sleep "${2:-1.5}"; }

dp=$((450 * 1000 / 160))  # thousandths of a pixel per dp
drag() { # name prefix, x y, unit vector, list of dp distances
  local name=$1 x=$2 y=$3 ux=$4 uy=$5; shift 5
  local first=1 d px py
  for d in "$@"; do
    px=$((x + ux * d * dp / 1000)); py=$((y + uy * d * dp / 1000))
    # Down and the first move share one shell so the long press timer cannot win.
    if [[ $first == 1 ]]; then sh "input motionevent DOWN $x $y; input motionevent MOVE $((x + ux * 12 * dp / 1000)) $((y + uy * 12 * dp / 1000)); input motionevent MOVE $px $py"; first=0
    else sh input motionevent MOVE $px $py; fi
    sleep 0.9
    shot "$name-$d"
  done
  last="$px $py"
}
cancel_at() { sh "input motionevent MOVE $1 $2; input motionevent UP $1 $2"; sleep 1.2; }

echo "== Drag"
read -r x y <<< "$(find נועה)"
drag 02-up "$x" "$y" 0 -1 16 34 48 62
sh input motionevent MOVE "$x" $((y - 30 * dp / 1000)); sleep 0.7; shot 03-retreat-30
cancel_at "$x" "$y"; shot 03-cancelled
drag 04-right "$x" "$y" 1 0 34 62; cancel_at "$x" "$y"
drag 05-left "$x" "$y" -1 0 34 62; cancel_at "$x" "$y"
drag 06-down "$x" "$y" 0 1 34 62; cancel_at "$x" "$y"
read -r x2 y2 <<< "$(find גיא)"
drag 07-corner-up "$x2" "$y2" 0 -1 62; cancel_at "$x2" "$y2"
sh dumpsys activity activities | grep -m1 -i resumedactivity | tee "$out/after-cancelled-drags.txt"
grep -q "$pkg" "$out/after-cancelled-drags.txt" || { echo "A cancelled drag left the app" >&2; exit 1; }

echo "== Video"
adb shell screenrecord --size 720x1560 --bit-rate 8000000 --time-limit 14 /sdcard/drag.mp4 < /dev/null & rec=$!
sleep 1.5
# One shell process, many small moves: out, armed, back, sideways, armed, home.
{ echo "input motionevent DOWN $x $y"
  for d in 8 14 20 26 32 38 44 50 56 62 62 62 54 46 38 30 22 14 6; do echo "input motionevent MOVE $x $((y - d * dp / 1000))"; done
  for d in 10 20 30 40 50 60 62 62 50 38 26 14 0; do echo "input motionevent MOVE $((x - d * dp / 1000)) $y"; done
  echo "input motionevent UP $x $y"; } > /tmp/moves.sh
adb push /tmp/moves.sh /data/local/tmp/moves.sh > /dev/null; sh "sh /data/local/tmp/moves.sh"
wait $rec || true; adb pull /sdcard/drag.mp4 "$out/drag.mp4" > /dev/null

echo "== Release"
# WhatsApp is absent on the emulator, so an armed release must end in exactly the browser question.
sh input swipe "$x" "$y" "$x" $((y - 70 * dp / 1000)) 450; sleep 1.5; shot 08-released-up
sh input keyevent BACK; sleep 1
sh input swipe "$x" "$y" "$x" $((y + 70 * dp / 1000)) 450; sleep 1.5; shot 09-menu
sh input keyevent BACK; sleep 1
sh input swipe "$x" "$y" "$x" "$y" 700; sleep 1.5; shot 10-details
sh input keyevent BACK; sleep 1

echo "== Other screens"
tap "אנשי קשר"; shot 11-contacts
tap "חייגן"; shot 12-keypad
tap "הגדרות"; shot 13-settings
sh cmd uimode night yes; sleep 2; shot 14-settings-dark
tap "מועדפים"; shot 15-favorites-dark
read -r x y <<< "$(find נועה)"
drag 16-dark-up "$x" "$y" 0 -1 62; cancel_at "$x" "$y"
tap "אנשי קשר"; shot 17-contacts-dark
sh cmd uimode night no; sleep 1

echo "== Provider changes"
tap "מועדפים"
sh content update --uri content://com.android.contacts/contacts --bind starred:i:1 --where "\"display_name='בועז'\""; sleep 2.5; shot 18-newly-starred
sh content update --uri content://com.android.contacts/contacts --bind starred:i:0 --where "\"display_name='בועז'\""; sleep 2.5; shot 19-unstarred

echo "== English, large text, landscape, denied"
sh cmd locale set-app-locales $pkg --locales en-US; start 3; shot 20-english
tap "Contacts"; shot 21-english-contacts; tap "Favorites"
sh settings put system font_scale 1.3; sleep 2.5; shot 22-large-text; sh settings put system font_scale 1.0; sleep 2
sh settings put system accelerometer_rotation 0; sh settings put system user_rotation 1; sleep 3; shot 23-landscape
sh settings put system user_rotation 0; sleep 2
sh pm revoke $pkg android.permission.READ_CONTACTS; start 3; shot 24-denied

sh logcat -d -s AndroidRuntime:E > "$out/crashes.txt"
if grep -q "$pkg" "$out/crashes.txt"; then cat "$out/crashes.txt"; exit 1; fi
if [[ -f "$apks/app-debug-androidTest.apk" ]]; then
  echo "== Instrumentation"
  adb install -r "$apks/app-debug.apk"; adb install -r "$apks/app-debug-androidTest.apk"
  sh am instrument -w $pkg.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/instrumentation.txt"
  grep -q "^OK" "$out/instrumentation.txt"
fi
