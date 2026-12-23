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
adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 5
open; k 20 19; shot menu; foc menu
for i in 1 2 3 4 5 6 7 8 9; do k $((7+i)); [ $i = 7 ] && sleep 3; shot topic$i 0.5; foc "topic $i"; k 4; done
shot menu_after9 0; foc "back from 9"
k 20; foc "down from last"; k 19; foc "up from first"
k 17; sleep 1; shot search 1; foc search; adb shell input text ZIM; sleep 2; shot search_zim 0; foc "search ZIM"
tap "קבצי ZIM" ; sleep 2; shot found 1; foc "found"
k 18; foc "# from topic"; k 18; top "# from menu"
echo "== פתיחה ישירה"
for o in hearing commands macros; do open --es il.ozerishi.OPEN $o; shot open_$o 0; foc "open $o"; k 4; foc "after closing window"; k 4; top "back from $o"; done
echo "== שינוי מראה"; open; k 9; tap "מצב תצוגה" 3; sleep 1.5; tap "=כהה"; sleep 2; shot dark 1; foc "after dark"; k 4; shot menu_dark 0
echo "== טקסט גדול"; open; k 9; tap "גודל טקסט" 3; sleep 1.5; shot sizes 0; for z in "=ענק" "=גדול מאוד" "=גדול"; do tap "$z" && break; done; sleep 2; shot big 1; k 4; shot menu_big 0; foc menu_big
echo "== מתג"; open; k 11; tap "חיוג מיד" 3; sleep 2; foc "after toggle"
if [ $W != 240 ]; then echo "== מגע"; open; tap "זמנים ותזכורות" 1; sleep 2; shot t_times 0; tap "חזרה לתפריט"; sleep 1.5; foc "arrow"; tap "שיחה וגיבוי" 1; sleep 1.5; adb shell input swipe 60 500 420 500 150; sleep 2; shot t_swiped 0; foc "swipe"; adb shell input swipe 60 500 420 500 150; sleep 2; top "second swipe"; fi
echo "== תזכורת במקשים אחרי נגיעה"; if [ $W = 240 ]; then ask 'תזכיר לי בעוד דקה לשלם חשבון'; home; adb shell input tap 5 200; wait_popup; sleep 2; echo "open: $(fr ReminderPopup)"; k 23; sleep 2; echo "after OK: $(fr ReminderPopup || echo none)"; fi

echo "== סולמית"; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 6; shot main 0; foc main
k 18; top "# once"; shot pound1 0; foc books; k 18; top "# twice"; k 18; top "# in settings"; k 4; sleep 1; top "back from books"; adb shell input keyevent --longpress 18; sleep 2; top "long #"; k 4; sleep 1
echo "== הכתבה עם אוזנייה שלא נפתחת"
adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 6
adb shell input keyevent 17; shot mic_wait 0.3; sleep 3; shot mic_listen 0; k 17; sleep 2
adb shell input keyevent 17; sleep 3; k 17; sleep 2
echo cancel; adb shell input keyevent 17; sleep 0.2; adb shell input keyevent 17; sleep 3; shot mic_after 0
adb shell am start -W -n $A/.DictateActivity >/dev/null; shot dict 0.2; sleep 3; shot dict2 0; k 4
echo "@@MIC"; adb shell cat /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt 2>/dev/null | grep -E "@TEST|@TEXT|@PRESS|@DICT|מיקרופון|שגיא"; echo "@@MICEND"
echo "@@LOG"; adb shell cat /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt 2>/dev/null | tail -30
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|WindowLeaked|BadToken" | head -20; echo "@@END"
