#!/bin/bash
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\n" >> $C
[ $W = 240 ] && printf "hw.screen=no-touch\nvm.heapSize=48\n" >> $C
mksdcard 900M /tmp/sd.img
emulator -avd qin -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -sdcard /tmp/sd.img > /tmp/emu.log 2>&1 &
timeout 150 adb wait-for-device; for i in $(seq 90); do [ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 8
adb root; sleep 3; timeout 30 adb wait-for-device; adb shell getprop ro.build.version.release; adb shell getprop dalvik.vm.heapgrowthlimit; adb shell getprop dalvik.vm.heapsize
[ $W = 240 ] && { adb shell "stop; setprop dalvik.vm.heapgrowthlimit 48m; setprop dalvik.vm.heapsize 48m; start"; sleep 25; adb shell getprop dalvik.vm.heapgrowthlimit; }
A=il.ozerishi; N=0
shot(){ N=$((N+1)); sleep ${2:-1.5}; if [ $API -lt 24 ]; then adb shell screencap -p /sdcard/s.png; adb pull /sdcard/s.png s.png >/dev/null 2>&1; else adb exec-out screencap -p > s.png; fi; echo "@@SHOT $(printf %02d $N) $1 $(base64 -w0 s.png)"; }
tap(){ python3 ci/ui.py "$@"; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.4; done; }
mem(){ echo "MEM $1: $(adb shell dumpsys meminfo $A | grep -E "Dalvik Heap|TOTAL" | head -2 | tr -s ' ' | tr '\n\r' '| ')"; }
ask(){ printf '%s\n' "$@" > /tmp/a.txt; for d in /sdcard/Ozer /sdcard/Android/data/$A/files; do adb shell mkdir -p $d; adb push /tmp/a.txt $d/autotest.txt >/dev/null 2>&1; done; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; }
unask(){ for d in /sdcard/Ozer /sdcard/Android/data/$A/files; do adb shell rm -f $d/autotest.txt 2>/dev/null; done; }
sw(){ adb shell input swipe $1 $2 $3 $4 ${5:-200}; }
adb install $([ $API -ge 23 ] && echo -g) -r app/build/outputs/apk/debug/ozer-ishi_lite.apk | tail -1
[ $API -ge 30 ] && adb shell appops set $A MANAGE_EXTERNAL_STORAGE allow
adb shell input keyevent 82; adb shell wm dismiss-keyguard >/dev/null 2>&1
echo "== מסך ראשי"; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 5; [ $W = 240 ] && sw 120 240 120 100 300; tap "=סגור" 1; shot main
if [ $W = 240 ]; then adb shell input keyevent --longpress 18; else tap "=הספרים"; fi; shot library_empty 3; tap "הורדת ספרים נוספים" 2; shot dl_loading 0; shot dl_list 6
if [ $W = 240 ]; then k 20 20; shot dl_keys; k 17; adb shell input text "ZIM"; shot dl_search 2; k 20; shot dl_search_keys; else tap "חיפוש: "; adb shell input text "ZIM"; shot dl_search 2; fi
tap "=ויקיסוגיה" 3; for i in 1 2 3; do shot dl_zim 1; done; tap "=ויקישיבה" 3; shot dl_ask; tap "=ביטול"; k 4; sleep 1
[ $W != 240 ] && adb shell input keyevent 111
tap "=תנ״ך" 4; shot dl_run 1; tap "=תלמוד בבלי" 4; tap "=משנה" 6; shot dl_queue 1; for i in $(seq 50); do adb shell cat /sdcard/Ozer/log.txt | grep -c "הורדה הושלמה\|נכשלה" | grep -q 4 && break; sleep 2; done; shot dl_done; adb shell cat /sdcard/Ozer/log.txt | grep "הורדה\|נכשל" | tail -8; adb shell ls -l /sdcard/Ozer
echo "== ספרייה"; mem start; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 4; adb shell am start -W -n $A/.BooksActivity >/dev/null; shot lib 5
tap "תנ״ך" 3; sleep 1; tap "תורה" 3; sleep 1; tap "=בראשית" 6; shot toc 3; tap "לקרוא מההתחלה"; shot help 3; tap "=סגירה" 2; shot read1; mem read
if [ $W = 240 ]; then k 20; shot down1; k 20 20 20 20 20 20; shot down7; k 19 19; shot up2; k 21; shot next; k 7 11; shot key4; k 13; shot key6; k 22; shot prev
 for r in 1 2 3 4 5 6; do for i in $(seq 20); do adb shell input keyevent 20; done; mem "down $((r*20))"; done; shot down120
 k 19 19 19 19 19 19 19 19 19 19; shot back_up; for i in $(seq 40); do adb shell input keyevent 21; done; mem "next 40"; shot next40
else Y=$((H/2)); sw 300 $Y 900 $Y; shot swipe_next; sw 300 $Y 900 $Y; shot swipe_next2; sw 900 $Y 300 $Y; shot swipe_prev; sw 640 600 640 200; shot scroll; for i in $(seq 40); do sw 300 $Y 900 $Y 120; done; mem "next 40"; shot next40; fi
k 4; shot back_toc
echo "== פתיחה שנייה ושלישית"; tap "לקרוא מההתחלה" 1; shot help2 3; tap "=סגירה" 2; k 4; tap "לקרוא מההתחלה" 1; shot third 3
echo "== חיפוש"; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 4; adb shell "am start -n $A/.BooksActivity --es query 'אמר רבי יהודה' " >/dev/null; shot search0 0; shot search1 0; shot search2 4; k 20 23; shot hit 3; k 4; shot back_results; k 4; shot back_root 0.5; k 4; sleep 1; adb shell dumpsys activity activities | grep -E "mResumed|topResumed|mFocusedAct" | head -1
echo "== שיחה"; ask 'חפש בספרים אמר רבי יהודה לא שנו אלא' 'מה זה ברירה'; sleep 2.5; shot chat0 0; shot chat1 0; shot chat2 6; unask
echo "== הכתבה"; adb shell am start -n $A/.DictateActivity >/dev/null; shot dict 3; k 22; shot dict_r; k 21; shot dict_l; k 4
echo "== הגדרות"; adb shell am force-stop $A; adb shell am start -W -n $A/.SettingsActivity >/dev/null; sleep 3; tap "הורדת מאגרים" 30; shot from_settings 6
echo "@@LOG"; adb shell cat /sdcard/Ozer/log.txt | tail -70
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|OutOfMemory|ANR in|BadToken" | head -40; adb logcat -d | grep -A12 "FATAL EXC" | head -40; echo "@@END"
