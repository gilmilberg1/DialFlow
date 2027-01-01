#!/usr/bin/env bash
# See workflows/upgrade.yml. A change of this file checks again. Only for the emulator of that job.
set -uo pipefail
pkg=app.dialflow.android; db=/data/data/$pkg/databases/book.db; mkdir -p shots; bad=0
sh() { timeout 60 adb shell "$@" < /dev/null; }
[[ "$(sh getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || exit 1
ok() { echo "PASS $1"; }; fail() { echo "FAIL $1"; bad=1; }
expect() { local n=$1; shift; if "$@"; then ok "$n"; else fail "$n"; fi; }
shot() { timeout 20 adb exec-out screencap -p > "shots/$1.png"; }
find() { sh uiautomator dump /data/local/tmp/ui.xml > /dev/null 2>&1; timeout 20 adb exec-out cat /data/local/tmp/ui.xml | python3 -I -c '
import re,sys
for n in re.findall(r"<node [^>]*>", sys.stdin.read()):
    if ("text=\"%s\"" % sys.argv[1]) in n or ("content-desc=\"%s\"" % sys.argv[1]) in n:
        a=list(map(int,re.search(r"bounds=\"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
else: sys.exit("missing "+sys.argv[1])' "$1"; }
tap() { local p; p=$(find "$1") && sh input tap $p; sleep 2; }
start() { sh am start -W -n $pkg/flow.MainActivity | grep -E "Status|TotalTime"; sleep "${1:-6}"; }
holder() { sh cmd role get-role-holders android.app.role.DIALER | tr -d '\r'; }
granted() { sh dumpsys package $pkg | sed -n '/runtime permissions/,$p' | grep -o "android.permission.[A-Z_]*: granted=true" | sort -u; }
offers() { sh cmd package query-activities --brief -a android.intent.action.DIAL | grep -q $pkg; }
nope() { ! "$@"; }
bound() { sh dumpsys activity services $pkg | grep -q CallService; }
front() { sh dumpsys activity activities | grep -m1 -iE "topResumedActivity|ResumedActivity:"; }
in_front() { for _ in $(seq 20); do front | grep -q "$1" && return 0; sleep .5; done; front; return 1; }
ringing() { for _ in $(seq 20); do sh dumpsys telecom | grep -q "RINGING" && return 0; sleep .5; done; return 1; }
gsm() { timeout 20 adb emu gsm "$@" > /dev/null; }
dump() { sh "sqlite3 $db 'SELECT * FROM Star ORDER BY position; SELECT * FROM Member ORDER BY 1,2;  SELECT * FROM Circle ORDER BY 1;'" | tr -d '\r'; }
saved() { sh "find /data/data/$pkg/files/datastore -type f | sort | xargs sha256sum" | tr -d '\r'; }

adb root > /dev/null; sleep 3; timeout 60 adb wait-for-device
id=0
for who in Alma:0545550101 Ben:0545550102 Carla:0545550103 Dan:0545550104; do
  id=$((id + 1)); u=content://com.android.contacts
  sh content insert --uri $u/raw_contacts --bind account_type:n: --bind account_name:n:
  sh content insert --uri $u/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:${who%:*}
  sh content insert --uri $u/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:${who#*:} --bind data2:i:2
done
sleep 2; sh "content update --uri content://com.android.contacts/contacts --bind starred:i:1 --where 'display_name IS NOT NULL'"

echo "== the version at the link"
adb install -r DialFlow.apk > /dev/null
for p in READ_CONTACTS READ_CALL_LOG CALL_PHONE; do sh pm grant $pkg android.permission.$p; done
own=$(holder); echo "phone app: $own"
start 10; tap Settings; tap 4; tap Favorites; sh am force-stop $pkg
# The way a user leaves it: turned around, one of them in a group, one with a chosen number.
sh "su \$(stat -c %u $db) sqlite3 $db 'UPDATE Star SET position = 100 - position; INSERT OR IGNORE INTO Circle(id, title) VALUES(77, \"Choir\"); INSERT OR IGNORE INTO Member SELECT key, 77 FROM Star LIMIT 2; UPDATE Star SET preferred = \"0545550199\" WHERE position = (SELECT min(position) FROM Star);'"
sh restorecon -R /data/data/$pkg/databases; start 6; shot 1-before; sh am force-stop $pkg; sleep 1
doors() { sh cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | tr -d "\r " | grep "^$pkg/" | sort -u; }
before=$(dump); kept=$(saved); door=$(doors); echo "$door"; rights=$(granted); echo "$before"; echo "$kept"
expect "there is something to keep" test "$(echo "$before" | wc -l)" -ge 4

echo "== the candidate over it"
bt=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
for f in DialFlow.apk incoming/candidate.apk; do echo "$f: $("$bt/aapt2" dump badging "$f" | head -1 | cut -d' ' -f2-4) cert $("$bt/apksigner" verify --print-certs "$f" 2>/dev/null | grep -m1 -oE 'SHA-256 digest: [0-9a-f]+' | cut -d' ' -f3)"; done
id() { "$bt/aapt2" dump badging "$1" | head -1 | grep -o "name='[^']*'" | head -1; "$bt/apksigner" verify --print-certs "$1" 2>/dev/null | grep -m1 -oE 'SHA-256 digest: [0-9a-f]+'; }
expect "same package and same certificate as at the link" test "$(id DialFlow.apk)" == "$(id incoming/candidate.apk)"
expect "installs over it" adb install -r incoming/candidate.apk
sh logcat -c; start 8; shot 2-after; expect "no question on the first start" in_front MainActivity
sh am force-stop $pkg; sleep 1
expect "favorites, order, groups and answers stay" test "$(dump)" == "$before"
expect "settings stay" test "$(saved)" == "$kept"
expect "the icon on the home screen keeps its place: same component" test "$(doors)" == "$door"
expect "no new permission" test "$(granted)" == "$rights"
expect "the phone app stays the phone's own" test "$(holder)" == "$own"
expect "DialFlow offers no phone app" nope offers
start 5; gsm call 0545550101; expect "a call rings" ringing; sleep 2; expect "our call service stays out" nope bound; shot 3-call-off; gsm cancel 0545550101; sleep 3

echo "== with the full dialer on"
sh pm enable $pkg/flow.PhoneDoor > /dev/null; sh cmd role add-role-holder android.app.role.DIALER $pkg; sh pm grant $pkg android.permission.POST_NOTIFICATIONS
expect "DialFlow is the phone app" test "$(holder)" == "$pkg"
# The call before the switch was missed with the phone's own dialer, so its note may still stand.
theirs() { sh dumpsys notification --noredact | tr -d '\r' | grep -oE "NotificationRecord\(0x[0-9a-f]+: pkg=[a-z.A-Z0-9]+ .*id=[0-9-]+" | grep -v "pkg=$pkg" | grep -iE "telecom|dialer" | sed 's/0x[0-9a-f]*//' | sort; }
others=$(theirs)
sh input keyevent HOME; sleep 2; gsm call 0545550102; ringing; sleep 3; shot 4-call-in-use
expect "in use: our service has the call" bound; expect "in use: the call screen opens by itself" in_front CallActivity; expect "in use: the caller is named" bash -c "adb shell dumpsys notification --noredact < /dev/null | grep -A40 'pkg=$pkg' | grep -q Ben"
gsm cancel 0545550102; sleep 2; shot 6-missed-top
notes() { sh dumpsys notification --noredact | tr -d '\r'; }
ours() { notes | grep -A45 "pkg=$pkg" | grep -A45 "channel=missed" | grep -q "$1"; }
for _ in $(seq 10); do ours Ben && break; sleep .5; done
expect "missed: our note names the caller" ours Ben
echo "others before: $others"; echo "others after: $(theirs)"
expect "missed: the phone shows no second note" test "$(theirs)" == "$others"
sleep 6; sh cmd statusbar expand-notifications; sleep 3; shot 7-missed-list; sh cmd statusbar collapse; sleep 2
sh settings put global stay_on_while_plugged_in 0; sh locksettings set-pin 1234 > /dev/null; sh input keyevent SLEEP; sleep 3
gsm call 0545550103; ringing; expect "locked: the call screen opens by itself" in_front CallActivity; sleep 6; shot 5-call-locked; gsm cancel 0545550103; sleep 3
sh logcat -d -s AndroidRuntime:E > shots/crashes.txt; expect "no crash" nope grep -q "$pkg" shots/crashes.txt; tail -5 shots/crashes.txt
# The pictures of the note go into the log as well, small.
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q --break-system-packages pillow
for n in 6-missed-top 7-missed-list; do python3 - "shots/$n.png" <<'P' || true
import sys,io,base64
from PIL import Image
i=Image.open(sys.argv[1]).convert("RGB"); i=i.crop((0,0,i.width,i.height*6//10)); i.thumbnail((620,900)); o=io.BytesIO(); i.save(o,"webp",quality=80)
print("SHEET "+sys.argv[1].split("/")[-1][:-4]+".webp"); b=base64.b64encode(o.getvalue()).decode()
for k in range(0,len(b),4000): print("B64 "+b[k:k+4000])
P
done
exit $bad
