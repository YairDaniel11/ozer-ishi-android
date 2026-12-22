#!/bin/bash
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\n" >> $C
[ $W = 240 ] && printf "hw.screen=no-touch\nvm.heapSize=48\n" >> $C
mksdcard 1500M /tmp/sd.img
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
adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 4; adb shell am force-stop $A; P=/data/data/$A/shared_prefs/ozer.xml
adb shell "grep -v tts_help_count $P | sed 's#</map>#<int name=\"tts_help_count\" value=\"5\" /></map>#' > /data/local/tmp/p.xml; cat /data/local/tmp/p.xml > $P"
adb shell am start -W -n $A/.DownloadsActivity >/dev/null; sleep 6; tap "=תנ״ך" 1; tap "=תלמוד בבלי" 1; tap "=מדרש" 4
for i in $(seq 60); do [ "$(adb shell cat /sdcard/Ozer/log.txt | grep -c 'הורדה הושלמה')" -ge 3 ] && break; sleep 2; done
adb shell am force-stop $A; adb shell am start -W -n $A/.DownloadsActivity --ez zim true >/dev/null; sleep 6
tap "=ויקימילון כלי קודש" 2; tap "=ויקיסוגיה" 2; sleep 15; tap "=אוצר הספרים היהודי השיתופי" 3; sleep 1; tap "=הורדה"; shot run 4; tap "=אוצר הספרים היהודי השיתופי" 1; shot stop; tap "=לעצור"; shot stopped; adb shell ls -l /sdcard/Ozer
tap "=אוצר הספרים היהודי השיתופי" 1; sleep 1; tap "=הורדה"; shot resume 1; k 3; shot home_note 2; adb shell am start -W -n $A/.DownloadsActivity >/dev/null; sleep 2; tap "=אוצר הספרים היהודי השיתופי" 12; sleep 1; tap "=לעצור"; sleep 4; adb shell ls -l /sdcard/Ozer | grep hasfarim
adb shell dumpsys activity services $A | grep -c "ServiceRecord.*Background"
mem(){ echo "MEM $1: $(adb shell dumpsys meminfo $A | grep -E "Dalvik Heap" | head -1 | tr -s ' ')"; }
echo "== שיחה"; ask 'חפש בספרים ויאמר אל כל בני ישראל אשר היה בארץ' 'מה זה ברירה' 'מה הפירוש של ריספק במילון'; for i in $(seq 14); do sleep 2; mem s$i; done; shot chat1 1; for i in $(seq 12); do adb shell cat /sdcard/Ozer/log.txt | grep -c "תשובה" ; sleep 2; done | tail -1; shot chat2; unask
ask 'חפש בספרים אמר רבי יהודה'; sleep 8; shot chat3; unask
echo "@@LOG"; adb shell cat /sdcard/Ozer/log.txt | tail -40
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|OutOfMemory|ANR in|BadToken" | head -40; adb logcat -d | grep -A12 "FATAL EXC" | head -40; echo "@@END"
