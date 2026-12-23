#!/bin/bash
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\n" >> $C
[ $W = 240 ] && echo "hw.screen=no-touch" >> $C
mksdcard 200M /tmp/sd.img
emulator -avd qin -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -sdcard /tmp/sd.img > /tmp/emu.log 2>&1 &
boot(){ for i in $(seq 90); do [ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 8; }
timeout 150 adb wait-for-device; boot
adb root; sleep 3; timeout 30 adb wait-for-device; adb shell getprop ro.build.version.release; adb shell wm size
A=il.ozerishi; N=0
shot(){ N=$((N+1)); sleep ${2:-1.5}; adb exec-out screencap -p > s.png 2>/dev/null; [ $API -lt 24 ] && { adb shell screencap -p /sdcard/s.png; adb pull /sdcard/s.png s.png >/dev/null 2>&1; }; echo "@@SHOT $(printf %02d $N) $1 $(base64 -w0 s.png)"; }
fr(){ python3 ci/frame.py "$1"; }
btn(){ set -- $1 $(fr ReminderPopup); [ $# = 5 ] || { echo "NO FRAME"; return; }; local x=$(( $1 ? ($2+3*$4)/4 : (3*$2+$4)/4 )); echo "btn $1: $2 $3 $4 $5"; adb shell input tap $x $(( $5 - 28*D/160 )); }
tap(){ python3 ci/ui.py "$@"; }
top(){ echo "TOP $1: $(adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity|mFocusedActivity" | head -1)"; }
home(){ adb shell input keyevent 3; sleep 2; }
ask(){ printf '%s\n' "$@" > /tmp/a.txt; for d in /sdcard/Ozer /sdcard/Android/data/$A/files; do adb shell mkdir -p $d; adb push /tmp/a.txt $d/autotest.txt >/dev/null 2>&1; done; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 9; for d in /sdcard/Ozer /sdcard/Android/data/$A/files; do adb shell rm -f $d/autotest.txt 2>/dev/null; done; }
wait_popup(){ for i in $(seq 40); do adb shell dumpsys window windows | grep -q "Window{.*ReminderPopup" && { echo "POPUP after $i"; return; }; sleep 2; done; echo "NO POPUP"; }
G=""; [ $API -ge 23 ] && G="-g"
adb install $G -r app/build/outputs/apk/debug/ozer-ishi_lite.apk | tail -1
adb shell input keyevent 82; adb shell wm dismiss-keyguard 2>/dev/null
[ $API -ge 23 ] && adb shell appops set $A SYSTEM_ALERT_WINDOW deny

adb shell pm disable com.android.mms >/dev/null 2>&1

k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.6; done; sleep 0.8; }
foc(){ echo "## $1"; python3 ci/foc.py; }
open(){ adb shell am force-stop $A; adb shell am start -W -n $A/.SettingsActivity "$@" >/dev/null; sleep 4; }

# שירים ואנשי קשר מומצאים
python3 - <<'P'
import os,struct
os.makedirs('/tmp/mus',exist_ok=True)
S=[('דודי פרנקל',['אשרי האיש','ירושלים שלי','רק ניגון','מודה אני']),('איציק מלכיאל',['דרך ארוכה','הלב שלי']),('נחמן שטרנברג',['ניגון הגעגועים','לחיים לחיים'])]
def fr(i,t):
    b=b'\x01'+t.encode('utf-16'); return i.encode()+struct.pack('>I',len(b))+b'\0\0'+b
n=0
for a,ts in S:
    for t in ts:
        n+=1; b=fr('TIT2',t)+fr('TPE1',a); L=len(b)
        h=b'ID3\x03\0\0'+bytes([(L>>21)&127,(L>>14)&127,(L>>7)&127,L&127])
        open('/tmp/mus/s%d.mp3'%n,'wb').write(h+b+(b'\xff\xfb\x90\x64'+b'\0'*413)*1200)
P
adb shell mkdir -p /sdcard/Music; for f in /tmp/mus/*.mp3; do adb push $f /sdcard/Music/ >/dev/null; adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/$(basename $f) >/dev/null; done
con(){ adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:local --bind account_name:s:local"; local id=$(adb shell "content query --uri content://com.android.contacts/raw_contacts --projection _id" | tr -d '\r' | sed -n 's/.*_id=//p' | sort -n | tail -1)
 adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$1'"
 adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$2 --bind data2:i:2"; }
con "יוסי לוי" 0521111111; con "אמא" 0522222222; con "רוני" 0523333333
[ $API -ge 30 ] && adb shell appops set $A MANAGE_EXTERNAL_STORAGE allow
adb shell mkdir -p /sdcard/Ozer
sleep 5
echo "SONGS: $(adb shell "content query --uri content://media/external/audio/media --projection artist:title" | tail -8)"
adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 12
clr(){ [ $API -lt 24 ] && tap "OK"; tap "סגור"; sleep 1; }
txt(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; echo "TEXT $1: $(adb shell cat /sdcard/u.xml | grep -o 'text="[^"]*"' | cut -d'"' -f2 | grep . | tr '\n' '~')"; }
ask "מתי השקיעה"; clr; sleep 8
ask "השירים של דודי פרנקל תביא לי" "יש לך עוד שירים שלו"; clr; sleep 2; shot more 0; txt more
ask "איציק מלכיאל"; clr; sleep 2; shot object 0; txt object; foc object
k 23; sleep 2; shot objectok 0; txt objectok
ask "תזכירי לי בצהריים לטפל במסמכים"; sleep 1; shot noon 0; txt noon
ask "תזכיר לי לקנות חלב" "בשש בערב"; sleep 1; shot slot 0; txt slot
ask "ליוסי לוי תעשה טלפון"; sleep 1; shot call 0; txt call
ask "תכתוב לרוני אני כבר באוטובוס"; sleep 1; shot sms 0; txt sms
ask "כשתוכל תגביר קצת את הווליום"; sleep 1; shot vol 0; txt vol
ask "פתח את הנוסח הישן"; sleep 1; shot sug 0; txt sug
ask "שלח חבילה לאמא"; sleep 1; shot none 0; txt none
ask "תנגן משהו של נחמן שטרנברג"; sleep 3; shot play 0; txt play; top play
echo "@@LOG"; for f in /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt; do adb shell cat $f 2>/dev/null; done | grep -v @ | tail -90
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|WindowLeaked|BadToken" | head -20; echo "@@END"
