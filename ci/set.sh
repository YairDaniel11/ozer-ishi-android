#!/bin/bash
export LC_ALL=C.UTF-8
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\n" >> $C
[ $W = 240 ] && echo "hw.screen=no-touch" >> $C
mksdcard 1200M /tmp/sd.img
emulator -avd qin -writable-system -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -sdcard /tmp/sd.img > /tmp/emu.log 2>&1 &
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

[ $API -ge 30 ] && adb shell appops set $A MANAGE_EXTERNAL_STORAGE allow
adb shell mkdir -p /sdcard/Ozer
sleep 5

adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 12
clr(){ [ $API -lt 24 ] && tap "OK"; tap "סגור"; sleep 1; }
txt(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; echo "TEXT $1: $(adb shell cat /sdcard/u.xml | python3 ci/txt.py)"; }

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


logs(){ for f in /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt; do adb shell cat $f 2>/dev/null; done | tr -d '\r'; }
wf(){ echo "WIFI $1: $(adb shell dumpsys wifi | tr -d '\r' | grep -iE '^ *Wi-Fi is' | head -1) setting=$(adb shell settings get global wifi_on | tr -d '\r')"; }
q(){ one "$1" "$2"; logs | grep "בדיקת WiFi" | tail -1; wf "$1"; home; }
[ $API -ge 23 ] && [ $API -lt 30 ] && for x in READ WRITE; do adb shell pm grant $A android.permission.${x}_EXTERNAL_STORAGE; done
[ $API -ge 29 ] && adb shell pm grant $A android.permission.ACCESS_MEDIA_LOCATION
R=/sdcard; adb shell "mkdir -p $R/Download $R/Documents $R/DCIM/Camera $R/Pictures/שמחות"
adb push ci/fx/contract.pdf "$R/Download/חוזה שכירות.pdf" >/dev/null; adb push ci/fx/letter.docx "$R/Documents/מכתב לוועד.docx" >/dev/null; adb push ci/fx/list.txt "$R/Download/רשימה.txt" >/dev/null
adb push ci/fx/jer.jpg $R/DCIM/Camera/IMG_1.jpg >/dev/null; adb push ci/fx/plain.jpg $R/DCIM/Camera/IMG_2.jpg >/dev/null; dd if=/dev/urandom of=/tmp/big.bin bs=1M count=60 2>/dev/null; adb push /tmp/big.bin "$R/Download/big video.mp4" >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_MOUNTED -d file:///sdcard >/dev/null 2>&1; for f in DCIM/Camera/IMG_1.jpg DCIM/Camera/IMG_2.jpg; do adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/$f >/dev/null; done; sleep 5
tree(){ echo "TREE $1:"; adb shell "ls -R ${2:-/sdcard/Download /sdcard/Documents /sdcard/Pictures /sdcard/DCIM}" | tr -d '\r' | grep -v '^$' | tr '\n' '~'; echo; }
LN=0
sq(){ local n=$1; shift; echo "=== $n"; ask "$@"; sleep ${W8:-6}; clr >/dev/null; txt $n; logs > /tmp/l.txt; tail -n +$((LN+1)) /tmp/l.txt | grep -E "קבצים|תשובה:|שגיאה|מסמכים|כרטיס|קריסה" ; LN=$(wc -l < /tmp/l.txt); }
sq pics "תמונות מ-8 בדצמבר" "תמונות מירושלים" "הצג את תיקיית ההורדות"
sq none "מה תופס לי מקום" "כמה מקום תופסים הסרטונים"; shot none 0
(bash ci/stub/build.sh) 2>&1 | tail -4; adb install -r /tmp/stub/files.apk | tail -1
sq wait "מה תופס לי מקום"; sq space "מה תופס לי מקום"; shot space 0
adb shell am force-stop il.ozerishi.files; echo "space again (wait expected)"; tap "לשאול שוב"; sleep 3
sq space2 "מה תופס לי מקום" "מה תופס לי מקום"; tap "סרטונים"; sleep 3; txt open_video; home
sq kind "כמה מקום תופסות התמונות"; tap "הצג ב"; sleep 3; txt open_kind; home
sq folder "כמה תופסת התיקייה הורדות"; tap "הצג ב"; sleep 3; txt open_folder; home
sq folders "אילו תיקיות תופסות הכי הרבה מקום"; tap "Download"; sleep 3; txt open_dir; home
sq twins "חפש קבצים כפולים"; txt open_twins; home
sq other "כמה מקום פנוי" "הצג את התמונות מהיום" "מה הקבצים הכי גדולים"
adb uninstall il.ozerishi.files | tail -1; sq gone "מה תופס לי מקום"
if [ "$ROUND" = files ]; then
sq list "הצג את תיקיית ההורדות"; shot list 0
sq kinds "אילו קבצים הגיעו היום" "מה הקבצים הכי גדולים" "תמונות מירושלים" "תמונות מ-8 בדצמבר" "תמונות מהיום" "תמונות מחיפה"
sq copy "העתק את הקובץ חוזה שכירות למסמכים"; tree copy
sq move "העבר את הקובץ רשימה לתיקיית שמחות" "כן"; tree move
sq undo "בטל את ההעברה"; tree undo
sq del "הצג את תיקיית ההורדות" "מחק את השני"; shot del 0
sq del2 "הצג את תיקיית ההורדות" "מחק את הקובץ רשימה" "כן"; tree del2; adb shell ls -a /sdcard/.ozer-trash
sq trash "הצג את סל המחזור"; sq undel "בטל את המחיקה"; tree undel
sq ren "שנה את השם של הקובץ רשימה לרשימת חתונה" "כן"; tree ren
sq mk "צור תיקייה חדשה בשם ניסיון" "העתק את הקובץ big video לתיקיית ניסיון"; adb shell ls -l /sdcard/ניסיון
W8=40 sq inside "באיזה מסמך כתוב ערב קבלן"; shot inside 0
sq inside2 "באיזה מסמך כתוב ארנונה" "חפש במסמכים את המילה תזמורת" "חפש בקבצי pdf את המילים הסכם שכירות" "באיזה מסמך כתוב מטוס סילון"; shot inside2 0
adb shell ps | tr -d '\r' | grep ozerishi
fi
if [ "$ROUND" = time ]; then
echo "=== start time"; curl -sfL -o /tmp/16.apk https://github.com/YairDaniel11/ozer-ishi-android/releases/download/v1.6/ozer-ishi_lite.apk; ls -l /tmp/16.apk app/build/outputs/apk/debug/ozer-ishi_lite.apk
tm(){ for i in 1 2 3 4 5 6 7; do adb shell am force-stop $A; sleep 3; adb shell am start -W -n $A/.MainActivity | tr -d '\r' | grep TotalTime | cut -d: -f2; sleep 4; done | tr '\n' ' '; echo; }
echo "new:$(tm)"; adb shell pm uninstall $A >/dev/null; adb install $G /tmp/16.apk | tail -1; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 12; clr; echo "1.6:$(tm)"; adb shell pm uninstall $A >/dev/null; adb install $G app/build/outputs/apk/debug/ozer-ishi_lite.apk | tail -1; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 12; clr; echo "new:$(tm)"
fi
if [ "$ROUND" = card ]; then
echo "=== card"
adb remount; adb shell mount -o remount,rw /system; adb shell setenforce 0; adb shell getenforce
$ANDROID_HOME/ndk/$NDK_VERSION/toolchains/llvm/prebuilt/linux-x86_64/bin/i686-linux-android19-clang -static -o /tmp/su ci/su.c && adb push /tmp/su /system/xbin/su && adb shell chmod 755 /system/xbin/su
adb pull /system/framework/framework-res.apk /tmp/f.apk >/dev/null; python3 ci/fixed.py /tmp/f.apk /tmp/f2.apk; unzip -p /tmp/f.apk res/xml/storage_list.xml | tr -d "\\0" | strings | head -20; adb push /tmp/f2.apk /system/framework/framework-res.apk >/dev/null; adb shell chmod 644 /system/framework/framework-res.apk
adb shell "mount -o remount,rw /; mkdir /storage/sdcard1; mount -t tmpfs -o size=90m,mode=0755 tmpfs /storage/sdcard1; echo hello > /storage/sdcard1/note.txt; chmod 644 /storage/sdcard1/note.txt"
adb shell "stop; sleep 2; start"; sleep 45; boot; adb shell input keyevent 82; adb shell mount | grep sdcard; timeout 10 adb shell su -d; echo "d $?"; sleep 1; adb shell ps | grep " su"; timeout 10 adb shell "echo id | su; echo rc $?"
adb shell ls -l /storage; sq cread "מה יש בכרטיס הזיכרון"
sq cno "העתק את הקובץ חוזה שכירות לכרטיס הזיכרון"; tree cno /storage/sdcard1
pref root_card boolean true
sq cyes "העתק את הקובץ חוזה שכירות לכרטיס הזיכרון" "העבר את הקובץ big video לכרטיס הזיכרון" "כן"; tree cyes /storage/sdcard1; adb shell "ls -l /storage/sdcard1 /sdcard/Download"
sq cren "מה יש בכרטיס הזיכרון" "שנה את השם של הקובץ note לפתק'ים" "כן" ; tree cren /storage/sdcard1
sq cdel "מחק את הקובץ big video" "כן"; tree cdel /storage/sdcard1; sq cundo "בטל את המחיקה"; tree cundo /storage/sdcard1
fi
echo "@@LOG"; for f in /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt; do adb shell cat $f 2>/dev/null; done | grep -v "@wait" | tail -60
echo "@@LOGCAT"; adb logcat -d | grep -E "FATAL EXCEPTION" -A8 | head -30; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|WindowLeaked|BadToken" | head -20; echo "@@END"
