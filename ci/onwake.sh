echo "=== wake"
adb(){ timeout 90 "$(type -P adb)" "$@"; }
adb shell pm grant $A android.permission.RECORD_AUDIO
pref wake_word boolean true; start; sleep 25; home; sleep 15; logs | grep -E "מילת הפעלה|@MIC|מודל" | tail -5
for slow in 0 1; do [ $slow = 1 ] && adb shell touch /sdcard/Ozer/slow
for f in ci/ww/*.raw; do echo "--- slow=$slow $(basename $f)"; n=$(logs | wc -l); python3 - $f <<'P'
import sys
d=open(sys.argv[1],'rb').read(); open('/tmp/f.raw','wb').write(b'\0'*32000+d+b'\0'*32000*2)
P
adb push /tmp/f.raw /sdcard/Ozer/fake.tmp >/dev/null; adb shell mv /sdcard/Ozer/fake.tmp /sdcard/Ozer/fake.raw; sleep 11; logs | tail -n +$((n+1)) | grep -E "מילת הפעלה|@HEAR|@FAKE|@MIC|@RMS"; top; start; home; sleep 9; done; done
