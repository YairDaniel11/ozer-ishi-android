echo "=== keep"
sed -n '/^con(){/,/^con "יוסי/p' ci/joint.sh | sed '$d' > /tmp/con.sh; . /tmp/con.sh; con "אבא" 0524444444
adb shell dumpsys battery set ac 0 2>/dev/null; adb emu power ac off; adb shell settings put global stay_on_while_plugged_in 0; adb shell settings put system screen_off_timeout 15000
pref keep_screen boolean true
scr(){ echo "SCREEN $1 $(date +%T) $(adb shell dumpsys power | tr -d '\r' | grep -E "mScreenOn=|mWakefulness=|Display Power: state" | head -2 | tr -s ' ' | tr '\n' ' ')"; }
wake(){ adb shell input keyevent 26; sleep 2; adb shell input keyevent 82; sleep 1; }
scr on0; adb shell dumpsys power | grep -q "mWakefulness=Asleep" && wake
start; scr open; sleep 60; scr min1; sleep 150; scr min3_5; adb shell input keyevent 20; scr key; sleep 200; scr min3_after_key; sleep 130; scr min5_5_after_key; sleep 30; scr end1
wake; start; scr reopened; ask "תתקשר לאבא" "כן"; sleep 6; adb shell input keyevent 6; sleep 5; top aftercall; scr aftercall; sleep 100; scr after_1m; sleep 245; scr after_6m; sleep 20; scr end2
logs | grep "המסך יכול"
pref keep_screen boolean false; wake; start; scr off_open; sleep 30; scr off_30s
