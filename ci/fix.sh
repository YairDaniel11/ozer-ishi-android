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

pop(){ local l=$(fr ReminderPopup); echo "FRAME $1: ${l:-none}"; }
adb shell appops set $A SYSTEM_ALERT_WINDOW allow 2>/dev/null
P=/data/data/$A/shared_prefs/ozer.xml; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 4; adb shell am force-stop $A
for z in true false; do adb shell am start -W -n $A/.DownloadsActivity --ez zim $z >/dev/null; sleep 6; shot dl_$z; adb shell uiautomator dump /sdcard/u.xml >/dev/null; echo "ZIM=$z: $(adb shell cat /sdcard/u.xml | grep -o 'text="[^"]*"' | cut -d'"' -f2 | grep . | head -14 | tr '\n' '|')"; adb shell input keyevent 4; [ $W = 240 ] && adb shell input keyevent 4; sleep 1; done
echo "== הדגמה"; adb shell am force-stop $A; demo(){ adb shell am start -W -n $A/.SettingsActivity >/dev/null; sleep 3; tap "כשמגיעה תזכורת" 30 >/dev/null; sleep 1; tap "=חלונית קטנה עם פעמון" >/dev/null; sleep 1.5; }
demo; shot demo 0; tap "=סגירה"; sleep 1; shot demo_closed 0; tap "=סגירה" || echo "DEMO CLOSED BY BUTTON"
demo; tap "כך תיראה" >/dev/null && echo demo-up; sleep 9; tap "=סגירה" || echo "DEMO CLOSED ALONE"
echo "== תזכורת"; ask 'תזכיר לי בעוד דקה לשלם חשבון'; home; wait_popup; shot real 1; pop open; if [ $W = 240 ]; then adb shell input keyevent 23; else btn 0; fi; sleep 2; pop closed; shot real_closed 0; if [ $W != 240 ]; then adb shell input tap $((W/2)) $((60*D/160)); sleep 2; top "touch where it was"; fi
echo "== דחייה"; ask 'תזכיר לי בעוד דקה לקחת מטרייה'; home; wait_popup; if [ $W = 240 ]; then adb shell input keyevent 22; adb shell input keyevent 23; else btn 1; fi; sleep 2; pop snoozed; adb shell dumpsys alarm | grep -c "Alarm{.*$A"
if [ $W != 240 ]; then echo "== אייקון"; adb shell am force-stop $A; adb shell am start -W -n $A/.SettingsActivity >/dev/null; sleep 3; tap "אייקון צף בקצה" 12 >/dev/null; sleep 1; tap "=פותח את העוזר" >/dev/null; sleep 1; home; shot icon 1; echo "ICON $(fr FloatIcon)"; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 3; shot icon_inside 0; echo "ICON inside: $(fr FloatIcon || echo none)"; home; shot icon_back 1; fi
echo "@@LOG"; adb shell cat /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt 2>/dev/null | tail -40
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|WindowLeaked|BadToken" | head -20; echo "@@END"
