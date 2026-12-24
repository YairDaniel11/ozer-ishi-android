#!/bin/bash
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\n" >> $C
[ $W = 240 ] && echo "hw.screen=no-touch" >> $C
mksdcard 1200M /tmp/sd.img
emulator -avd qin -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -sdcard /tmp/sd.img > /tmp/emu.log 2>&1 &
boot(){ for i in $(seq 90); do [ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 8; }
timeout 150 adb wait-for-device; boot
adb root; sleep 3; timeout 30 adb wait-for-device; adb shell getprop ro.build.version.release; adb shell wm size
[ $W = 240 ] && { adb shell "stop; setprop dalvik.vm.heapgrowthlimit 48m; setprop dalvik.vm.heapsize 128m; start"; sleep 25; adb shell getprop dalvik.vm.heapgrowthlimit; }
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
S=[('דודי פרנקל',['אשרי האיש','ירושלים שלי','רק ניגון','מודה אני','קול ששון','עוד יבוא','לב טהור','שיר המעלות','אור חדש','תפילה לעני','מנוחה ושמחה','בצאת ישראל']),('איציק מלכיאל',['דרך ארוכה','הלב שלי']),('נחמן שטרנברג',['ניגון הגעגועים','לחיים לחיים'])]
def fr(i,t):
    b=b'\x01'+t.encode('utf-16'); return i.encode()+struct.pack('>I',len(b))+b'\0\0'+b
n=0
for a,ts in S:
    for t in ts:
        n+=1; b=fr('TIT2',t)+fr('TPE1',a); L=len(b)
        h=b'ID3\x03\0\0'+bytes([(L>>21)&127,(L>>14)&127,(L>>7)&127,L&127])
        open('/tmp/mus/s%d.mp3'%n,'wb').write(h+b+(b'\xff\xfb\x90\x64'+b'\0'*413)*4000)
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

P=/data/data/$A/shared_prefs/ozer.xml
pref(){ adb shell am force-stop $A; sleep 1; adb shell cat $P | tr -d '\r' > /tmp/p.xml; python3 - "$@" <<'Y'
import sys,re
s=open('/tmp/p.xml',encoding='utf-8').read(); k,t,v=sys.argv[1:4]
s=re.sub(r'\s*<(string|int) name="%s"[^>]*?(/>|>.*?</string>)'%k,'',s,flags=re.S)
n='<int name="%s" value="%s" />'%(k,v) if t=='int' else '<string name="%s">%s</string>'%(k,v)
open('/tmp/p.xml','w',encoding='utf-8').write(s.replace('</map>',n+'</map>'))
Y
adb push /tmp/p.xml /sdcard/p.xml >/dev/null; adb shell "cat /sdcard/p.xml > $P"; adb shell "grep -c '$1' $P"; }
snd(){ sleep 1; echo "SOUND $1: $(adb shell dumpsys media.audio_flinger | tr -d '\r' | grep -i 'standby:' | tr -s ' ' | tr '\n' ';') | $(adb shell dumpsys audio | tr -d '\r' | grep -E 'state:started|-- pack' | head -4 | tr -s ' ' | tr '\n' ';')"; }
start(){ adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 3; }
notif(){ [ $API -ge 24 ] && adb shell cmd statusbar expand-notifications || adb shell service call statusbar 1 >/dev/null; sleep 2; }
adb shell mkdir -p /sdcard/Ozer; clr
snd before
ask "נגן את כל השירים של דודי פרנקל"; shot all 0; txt all; snd playing
home; snd home; notif; shot notif 0; txt notif; tap "עצור"; snd stopped-by-notif; home
ask "נגן את כל השירים של דודי פרנקל" "השיר הבא"; txt next; snd next; home; start; shot back 0; foc back; snd back; k 23; snd stopped-by-key; shot bar-after 0
ask "תראה לי את השירים של דודי פרנקל"; txt list; snd list-silent; shot listcard 0; tap "רשימת שירים"; sleep 2; shot window 0; txt window; foc window; k 20 20; foc window2; k 23; sleep 2; snd picked; shot picked 0; txt picked
ask "נגן את כל השירים של דודי פרנקל" "תפסיק את המוזיקה"; txt stopword; snd stop-word
echo "PLAYERS: $(adb shell pm list packages | grep -iE 'music|player')"
M=com.android.music; if adb shell pm path $M | grep -q package; then
pref musicApp string $M; ask "תפעיל את השיר קול ששון"; top ext; shot ext 0; snd ext; home; snd ext-home; start; shot ext-back 0; txt ext-back; foc ext-back; tap "עצור"; sleep 3; snd ext-stopped; txt ext-stopped
ask "נגן את כל השירים של דודי פרנקל"; top extall; shot extall 0; snd extall; home; start; txt extall; ask "עצור"; snd extall-stop; txt extall-stop; adb shell am force-stop $M; fi
ask "גבה לי את אנשי הקשר שלי"; txt contacts; adb shell ls -l /sdcard/Ozer/contacts; adb shell "cat /sdcard/Ozer/contacts/*" | head -12
ask "לרוני טלפון תעשה"; txt ring
adb shell touch "/sdcard/Ozer/חוזה\ שכירות.txt"; ask "תחפש לי מסמך בשם חוזה שכירות"; txt file
pref learned string "עוד שירים שלו	נגן שירים של נחמן שטרנברג&#10;הדבר הקטן שמאיר	הדלק פנס"; pref learned_check int 1; start; sleep 25; txt learned; shot learned 0
pref reminder_show int 1; ask "תזכיר לי בעוד דקה לקנות חלב"; home
for i in 1 2; do wait_popup; shot pop$i 0; if [ $W = 240 ]; then k 21; foc pop; adb shell input keyevent 23; else tap "עוד 10"; fi; sleep 2; T=$(adb shell date +%s | tr -d '\r'); T=$((T+595)); [ $API -lt 24 ] && adb shell date -s $(adb shell date -d @$T +%Y%m%d.%H%M%S 2>/dev/null | tr -d '\r' | grep . || TZ=$(adb shell getprop persist.sys.timezone | tr -d '\r') date -d @$T +%Y%m%d.%H%M%S) || adb shell date $(date -u -d @$T +%m%d%H%M%Y.%S); sleep 3; done
wait_popup; tap "סגירה"; [ $W = 240 ] && k 4; start; sleep 2; txt reminders; shot reminders 0
open; tap "=הטלפון" 3; sleep 2; shot set1 0; txt set1
for i in 1 2; do [ $W = 240 ] && k 20 20 20 20 20 20 20 || adb shell input swipe 240 600 240 200 300; done; txt set2; shot set2 0
echo "@@LOG"; for f in /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt; do adb shell cat $f 2>/dev/null; done | grep -v @ | tail -170
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|WindowLeaked|BadToken" | head -20; echo "@@END"
