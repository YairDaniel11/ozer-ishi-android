#!/bin/bash
export LC_ALL=C.UTF-8
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\nhw.audioInput=yes\nhw.audioOutput=yes\n" >> $C
[ $W = 240 ] && echo "hw.screen=no-touch" >> $C
mksdcard 1200M /tmp/sd.img
pulseaudio --start --exit-idle-time=-1; sleep 2
pactl load-module module-null-sink sink_name=voice; pactl set-default-source voice.monitor; pactl set-default-sink voice; pactl info | grep Default
export QEMU_AUDIO_DRV=pa
emulator -avd qin -no-window -allow-host-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -sdcard /tmp/sd.img > /tmp/emu.log 2>&1 &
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
adb install $G -r app/build/outputs/apk/debug/ozer-ishi.apk | tail -1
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
adb shell pm grant $A android.permission.RECORD_AUDIO
clr; shot first 0
logs(){ for f in /sdcard/Ozer/log.txt /sdcard/Android/data/$A/files/log.txt; do adb shell cat $f 2>/dev/null; done | tr -d '\r'; }
svc(){ echo "SVC $1: $(adb shell dumpsys activity services $A | grep -E 'ServiceRecord.*WakeWord|isForeground' | tr -s ' ' | tr '\n' ';') NOTE: $(adb shell dumpsys notification --noredact | grep -E 'pkg=il.ozerishi' | cut -c1-160 | head -3 | tr '\n' ';')"; }
quick(){ adb shell am force-stop $A; adb shell am start -W -n $A/.SettingsActivity >/dev/null; sleep 3; tap "פתיחה מהירה" 3; sleep 3; }
# דיבור
i=0; for p in "oz'er" "?oz'er" "oz'e@"; do i=$((i+1)); espeak-ng -v es -s 120 -a 180 -w /tmp/e$i.wav "[[$p]]"; done
espeak-ng -v he -s 120 -a 180 -w /tmp/e4.wav "עוזר" || espeak-ng --voices | grep -i heb
espeak-ng -v es -s 130 -a 180 -w /tmp/e5.wav "shalom oser"
for w in /tmp/e?.wav; do ffmpeg -loglevel error -y -i $w -ar 48000 -ac 2 -af "adelay=300|300,apad=pad_dur=1.2" ${w%.wav}x.wav; done
say(){ [ -f /tmp/e$1x.wav ] || return; if logs | grep -qE "@RMS [0-9]{4}" && [ ! -f /tmp/usefake ]; then paplay --device=voice /tmp/e$1x.wav; sleep 1.5; else touch /tmp/usefake; ffmpeg -loglevel error -y -i /tmp/e$1x.wav -ar 16000 -ac 1 -f s16le /tmp/fake.raw; adb push /tmp/fake.raw /sdcard/Ozer/fake0 >/dev/null 2>&1; adb shell mv /sdcard/Ozer/fake0 /sdcard/Ozer/fake.raw; sleep 6; fi; }
# הגדרות: חלון האזהרה, ביטול ואישור
quick; tap "מילת הפעלה" 5; sleep 2; txt ask; shot ask 0; tap "ביטול"; sleep 1; svc cancelled; txt cancelled
[ $API -lt 29 ] && { tap "מילת הפעלה" 5; sleep 2; tap "להפעיל"; }; sleep 3; txt on; shot on 0; svc on
home; sleep 8; logs | grep -E "מילת הפעלה|@MIC" | tail -5; notif; shot note 0; adb shell input keyevent 4; home
adb emu avd hostmicon; paplay --device=voice /tmp/e1x.wav; paplay --device=voice /tmp/e5x.wav; sleep 1; logs | grep "@RMS" | tail -2; for i in 1 2 3 4 5; do say $i; done; ls /tmp/usefake
sleep 2; echo "HEARD:"; logs | grep -E "@HEAR|נשמעה" | tail -20; top afterDefault
logs | grep -q "נשמעה" && HIT=1
# מילה לפי מה שהמודל שומע בקול המלאכותי
if ! logs | grep -q "נשמעה"; then
 W=$(logs | grep -oE "@HEAR [0-9]+ .*" | cut -d' ' -f3- | grep -P "[\x{5d0}-\x{5ea}]{2}" | sort | uniq -c | sort -rn | head -1 | sed 's/^ *[0-9]* *//'); echo "PHRASE $W"
 [ -n "$W" ] && { pref wake_phrase string "$W"; start; home; sleep 10; for i in 1 2 3 4 5; do say $i; sleep 2; logs | grep -q "נשמעה" && { echo "HIT with $i"; HIT=$i; break; }; done; }
fi
sleep 3; top hit; txt hit; shot hit 0; logs | grep -E "מילת הפעלה|@MIC|@HEAR" | tail -8
# שיחה: המיקרופון משתחרר
home; sleep 8; echo "CALL"; adb emu gsm call 5550100; sleep 5; adb shell dumpsys audio | grep -iE "mode *[:=]" | head -3; logs | grep "@MIC" | tail -2; shot call 0; adb emu gsm cancel 5550100; sleep 5; home; sleep 8; logs | grep "@MIC" | tail -2
# מסך כבוי
adb shell input keyevent 223; sleep 10; svc screenoff; top off; logs | grep "@MIC" | tail -1; [ -n "$HIT" ] && { say $HIT; sleep 4; logs | grep -E "נשמעה|@MIC" | tail -3; adb shell dumpsys power | grep -E "mWakefulness=|Display Power: state" | head -2; }
adb shell input keyevent 224; adb shell wm dismiss-keyguard; sleep 1
# כיבוי
quick; tap "מילת הפעלה" 5; sleep 3; svc off; txt off
echo "@@LOG"; logs | grep -v "@wait" | tail -120
echo "@@LOGCAT"; adb logcat -d | grep -E "FATAL EXCEPTION" -A8 | head -30; adb logcat -d | grep -iE "AndroidRuntime.*il.ozerishi|WindowLeaked|BadToken|did not then call" | head -20; echo "@@END"
