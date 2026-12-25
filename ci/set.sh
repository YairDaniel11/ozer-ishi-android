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
[ $API -ge 23 ] && adb shell appops set $A SYSTEM_ALERT_WINDOW allow

adb shell pm disable com.android.mms >/dev/null 2>&1

k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.6; done; sleep 0.8; }
foc(){ echo "## $1"; python3 ci/foc.py; }
open(){ adb shell am force-stop $A; adb shell am start -W -n $A/.SettingsActivity "$@" >/dev/null; sleep 4; }

# שירים ואנשי קשר מומצאים
sudo apt-get install -y -q lame >/dev/null 2>&1; which lame
python3 -c "import struct,math,sys;sys.stdout.buffer.write(b''.join(struct.pack('<h',int(6000*math.sin(i*.1))) for i in range(22050*90)))" | lame -r -s 22.05 -m m --signed --little-endian -b 32 - /tmp/tone.mp3 --quiet; ls -l /tmp/tone.mp3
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
        open('/tmp/mus/s%d.mp3'%n,'wb').write(h+b+open('/tmp/tone.mp3','rb').read())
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
s=re.sub(r'\s*<(string|int|boolean) name="%s"[^>]*?(/>|>.*?</string>)'%k,'',s,flags=re.S)
n='<%s name="%s" value="%s" />'%(t,k,v) if t in('int','boolean') else '<string name="%s">%s</string>'%(k,v)
open('/tmp/p.xml','w',encoding='utf-8').write(s.replace('</map>',n+'</map>'))
Y
adb push /tmp/p.xml /sdcard/p.xml >/dev/null; adb shell "cat /sdcard/p.xml > $P"; adb shell "grep -c '$1' $P"; }
snd(){ sleep 1; [ $API -lt 24 ] && adb shell dumpsys media.player | tr -d "\r" | grep -iE "AudioOutput|state|loop|frames" | head -4; echo "SOUND $1: $(adb shell dumpsys media.audio_flinger | tr -d '\r' | grep -i 'standby:' | tr -s ' ' | tr '\n' ';') | $(adb shell dumpsys audio | tr -d '\r' | grep -E 'state:started|-- pack' | head -4 | tr -s ' ' | tr '\n' ';')"; }
start(){ adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 3; }
notif(){ [ $API -ge 24 ] && adb shell cmd statusbar expand-notifications || adb shell service call statusbar 1 >/dev/null; sleep 2; }
adb shell mkdir -p /sdcard/Ozer; clr
ask "מתי השקיעה"; clr; sleep 1; ask "מתי השקיעה"; clr; shot first 0
bar(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; echo "BAR $1: $(adb shell cat /sdcard/u.xml | grep -o 'text="♪[^"]*"')"; }
cat > /tmp/q.sh <<'Q'
one(){ ask "$2" "${@:3}"; sleep ${W8:-4}; clr >/dev/null; top $1; txt $1; }
Q
. /tmp/q.sh
pound(){ [ $W = 240 ] || return; k 18; txt "$1#"; shot "$1#" 0; }
one line "@voice קו השבעה ישראל"; shot line 0; pound line
one comp "@voice קו 7"; shot comp 0; pound comp
one sun "@voice מתי השקיעה"; shot sun 0; pound sun
one nu "@voice קשקוש בלבוש כלשהו"; shot nu 0; pound nu
one typed "מתי השקיעה"; pound typed; home
one again "@voice מתי השקיעה"; pound again; [ $W = 240 ] && { k 66; sleep 3; txt again2; shot again2 0; }
[ $W = 240 ] || { one tap1 "@voice קו 7"; tap "תיקון ההכתבה"; sleep 2; txt tap1b; shot tap1b 0; }
one stop "@voice מתי אוטובוס בתחנה 100"; shot stop 0
one alarm "שעון מעורר 946"
for i in $(seq 40); do echo "BEGIN:VCARD"; done >/dev/null
one bak "תגבה את הטלפונים שלי"
mkdir -p /tmp/bk; curl -sL https://github.com/YairDaniel11/ozer-seforim-index/releases/latest/download/index.json > /tmp/bk/i.json; for n in 1-b 1; do u=$(jq -r --arg n "seforim-pack-$n.db" '.files[]|select(.name==$n)|.url' /tmp/bk/i.json); curl -sL "$u" | zstd -dq --long=31 > /tmp/bk/seforim-pack-$n.db; done
adb push /tmp/bk/seforim-pack-1.db /sdcard/Ozer/ 2>&1 | tail -1
W8=12 one man "פרשת המן"; shot man 0
for q in 'פתח את רש"י על חומש בראשית' 'רשי אל בראשית' 'קח את רש"י בראשית' 'פתח רש"י על שמות יג'; do W8=8 one rashi "$q"; done; shot rashi 0
adb push /tmp/bk/seforim-pack-1-b.db /sdcard/Ozer/ 2>&1 | tail -1
W8=12 one man2 "פרשת המן"; W8=8 one ner "בנר לרגלי תפתח בראשית יב"
pref homeAddress string "הזית 3 עיר הדקל"; one cmd "תלמד פקודה תא קולי: תתקשר לתא הקולי ואז תקיש 7391 סולמית" "@wait 3" "כשאני אומר בנק, תתקשר ל 03-1234567 ואחרי שעונים תקיש 8 4 2 6"  "@wait 3" "איפה זה הזית 3 עיר הדקל"
open; tap "עזרה" 3; sleep 2; txt bk; tap "שליחת יומן תקלות" 3; sleep 8; txt send; shot send 0; for f in $(adb shell find /data/data/$A /sdcard/Ozer /sdcard/Android/data/$A -name "'*log*'" -type f 2>/dev/null | tr -d '\r'); do echo "F $f code=$(adb shell cat "$f" | grep -cE '7391|8 4 2 6|8426') home=$(adb shell cat "$f" | grep -c 'הזית 3') tel=$(adb shell cat "$f" | grep -cE '1234567')"; done
echo "@@LOG"; for f in /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt; do adb shell cat $f 2>/dev/null; done | grep -v "@wait" | tail -170
echo "@@LOGCAT"; adb logcat -d | grep -E "FATAL EXCEPTION" -A8 | head -30; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|WindowLeaked|BadToken" | head -20; echo "@@END"
