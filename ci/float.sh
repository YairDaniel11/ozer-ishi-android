#!/bin/bash
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\n" >> $C
emulator -avd qin -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 > /tmp/emu.log 2>&1 &
boot(){ for i in $(seq 90); do [ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 8; }
timeout 150 adb wait-for-device; boot
adb root; sleep 3; timeout 30 adb wait-for-device; adb shell getprop ro.build.version.release; adb shell wm size
A=il.ozerishi; N=0
shot(){ N=$((N+1)); sleep ${2:-1.5}; adb exec-out screencap -p > s.png 2>/dev/null; [ $API -lt 24 ] && { adb shell screencap -p /sdcard/s.png; adb pull /sdcard/s.png s.png >/dev/null 2>&1; }; echo "@@SHOT $(printf %02d $N) $1 $(base64 -w0 s.png)"; }
tap(){ python3 ci/ui.py "$@"; }
top(){ echo "TOP $1: $(adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity|mFocusedActivity" | head -1)"; }
home(){ adb shell input keyevent 3; sleep 2; }
ask(){ printf '%s\n' "$@" > /tmp/a.txt; for d in /sdcard/Ozer /sdcard/Android/data/$A/files; do adb shell mkdir -p $d; adb push /tmp/a.txt $d/autotest.txt >/dev/null 2>&1; done; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 9; for d in /sdcard/Ozer /sdcard/Android/data/$A/files; do adb shell rm -f $d/autotest.txt 2>/dev/null; done; }
wait_popup(){ for i in $(seq 40); do adb shell dumpsys window windows | grep -q "ReminderPopup" && { echo "POPUP after $i"; return; }; sleep 2; done; echo "NO POPUP"; }
G=""; [ $API -ge 23 ] && G="-g"
adb install $G -r app/build/outputs/apk/debug/ozer-ishi_lite.apk | tail -1
adb shell input keyevent 82; adb shell wm dismiss-keyguard 2>/dev/null
[ $API -ge 23 ] && adb shell appops set $A SYSTEM_ALERT_WINDOW deny
echo "== הגדרות"; adb shell am start -W -n $A/.SettingsActivity >/dev/null; sleep 4
tap "אייקון צף בקצה" 12; shot icon_choice; tap "פותח את העוזר"; shot icon_chosen 2
if [ $API -ge 23 ]; then tap "אחר כך"; shot need_perm; adb shell appops set $A SYSTEM_ALERT_WINDOW allow; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 4; else adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 4; fi
shot inside; home; shot icon_home
P=$(python3 - <<PY
w,h,d=$W,$H,$D
print(int((4+28)*d/160), int(h-(4+28)*d/160))
PY
); echo "icon near $P"
echo "== גרירה"; set -- $P; Y=$2; [ $API -ge 29 ] && Y=$(( $2 - 48 * D / 160 ))
adb shell input swipe $1 $Y $((W*3/4)) $((H/3)) 700; shot dragged
adb shell run-as $A cat shared_prefs/ozer.xml | tr -d '\r' | grep -o 'float_icon[^/]*'
echo "== לחיצה"; F=$(adb shell run-as $A cat shared_prefs/ozer.xml | grep float_icon_pos | grep -oE '>[LR][0-9.]+' | tr -d '>'); X=$((W - 32*D/160)); YY=$(python3 -c "f=float('${F:1}' or 0);s=$D/160;h=$H-(48*s if $API>=29 else 0);print(int(4*s+(h-64*s)*f+28*s))"); echo "$F $X $YY"
adb shell input tap $X $YY; sleep 3; top "after icon tap"; shot after_tap
echo "== תזכורת"; ask 'תזכיר לי בעוד דקה לקחת מטרייה'; adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 2; wait_popup; shot popup 1; top popup
adb shell input tap $((W/2)) $((H*4/5)); sleep 2; shot tap_below; top "after tap below"
tap "דקות"; sleep 1; shot snoozed 0; adb shell dumpsys alarm | grep -A2 -i "$A" | grep -iE "when|origWhen" | head -4
echo "== שתיים יחד, מקשים"; ask 'תזכיר לי בעוד דקה לשלם חשבון' 'תזכיר לי בעוד דקה להוציא את הכביסה מהמכונה ולתלות אותה על החבל בחצר לפני הגשם'; home; wait_popup; shot two 3
adb shell input keyevent 22; shot key_right; adb shell input keyevent 21; shot key_left; adb shell input keyevent 23; sleep 2; top closed; shot closed
adb shell dumpsys notification | grep -c "NotificationRecord.*$A.*id=[2-9]"
if [ $API -ge 29 ]; then echo "== בלי אישור"; adb shell appops set $A SYSTEM_ALERT_WINDOW deny; ask 'תזכיר לי בעוד דקה לבדוק'; home; sleep 58; shot noperm 1; shot noperm2 6; top noperm; adb shell appops set $A SYSTEM_ALERT_WINDOW allow; fi
echo "== הדלקה מחדש"; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 3; timeout 20 adb reboot; sleep 20; timeout 150 adb wait-for-device; boot; sleep 12; adb shell input keyevent 82; adb shell wm dismiss-keyguard 2>/dev/null; home; shot after_boot 2
echo "@@LOG"; adb shell cat /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt 2>/dev/null | tail -60
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|WindowManager.*$A|BadToken|Background activity" | head -40; echo "@@END"
