#!/bin/bash
# בדיקת מקשים במכשיר מדומה; צילומים מודפסים ליומן כ-base64
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard\|sdcard/d' $C
[ -n "$BIG" ] && RAM=2048 || RAM=1024
printf 'hw.lcd.width=240\nhw.lcd.height=320\nhw.lcd.density=120\nvm.heapSize=48\nhw.ramSize=1024\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\nsdcard.size=900M\n' >> $C
mksdcard 900M /tmp/sd.img
emulator -avd qin -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -sdcard /tmp/sd.img -memory $RAM -partition-size 2000 > /tmp/emu.log 2>&1 &
for i in $(seq 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
adb shell getprop ro.build.version.release; adb shell getprop dalvik.vm.heapgrowthlimit; adb shell getprop dalvik.vm.heapsize; adb shell wm size; adb shell wm density
tail -3 /tmp/emu.log; sleep 5
A=il.ozerishi
adb root; sleep 2; adb wait-for-device
adb shell mkdir -p /sdcard/Download /sdcard/Ozer
adb shell input keyevent 82
N=0
shot(){ N=$((N+1)); sleep ${2:-1.5}; adb shell screencap -p /sdcard/s.png; adb pull /sdcard/s.png s.png >/dev/null 2>&1; echo "@@SHOT $(printf %02d $N) $1 $(base64 -w0 s.png)"; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.35; done; }
UP=19 DOWN=20 LEFT=21 RIGHT=22 OK=23 BACK=4 STAR=17
adb logcat -c
source $STEPS
echo "@@LOG"; adb shell ls -la /sdcard/Ozer; adb shell cat /sdcard/Ozer/log.txt | tail -${LOGN:-150}
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime|VerifyError|VFY.*il/ozerishi|OutOfMemory|ANR in" | head -80
echo "@@MEM"; adb shell dumpsys meminfo $A | head -30
echo "@@END"
