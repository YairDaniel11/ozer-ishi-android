echo "=== users round"
adb(){ timeout 60 "$(type -P adb)" "$@"; }
adb shell "echo test > /sys/power/wake_lock"; adb shell cat /sys/power/wake_lock
bash ci/player/build.sh; adb install -r /tmp/player/player.apk | tail -1
[ $API -ge 23 ] && adb shell pm grant $A android.permission.RECORD_AUDIO
wl(){ sleep 1; echo "--- $1"; logs > /tmp/l.txt; tail -n +$((LN+1)) /tmp/l.txt | grep -E "@|מילת הפעלה|קריסה|שגיאה|מיקרופון|שירים|תשובה:" | head -40; LN=$(($(wc -l < /tmp/l.txt)-1)); }
wl before >/dev/null
sv(){ echo "SVC $1: $(adb shell dumpsys activity services il.ozerishi | tr -d '\r' | grep ServiceRecord | tr -s ' ' | tr '\n' ';') pref=$(adb shell grep -c wake_word $P | tr -d '\r') ps=$(adb shell ps | tr -d '\r' | grep -c 'il.ozerishi')"; }
sv a; pref wake_word boolean true; sv b; start; sv c; clr; sleep 2; home; sleep 5; sv d; logs | tail -40; wl service; notif; shot notif 0; txt notif; adb shell input keyevent 4; home; sleep 2
adb shell touch /sdcard/Ozer/say; sleep 9; top wake1; shot wake1 0; txt wake1; wl wake1; sleep 10; home; sleep 18; wl back
if [ $API -ge 23 ]; then
adb shell input keyevent 26; sleep 4; adb shell dumpsys power | tr -d '\r' | grep -E "Display Power|mScreenOn=" | head -2
adb shell touch /sdcard/Ozer/say; sleep 9; adb shell dumpsys power | tr -d '\r' | grep -E "Display Power|mScreenOn=" | head -2; top wake2; shot wake2 0; wl wake2
fi
adb shell input keyevent 82; pref wake_word boolean false; start; home
if [ -z "$WAKEONLY" ]; then
echo "=== songs"
python3 - <<'P'
import wave,math,struct
for n in 'abc':
    w=wave.open('/tmp/%s.wav'%n,'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
    w.writeframes(b''.join(struct.pack('<h',int(6000*math.sin(i/9.0))) for i in range(16000*40))); w.close()
P
adb shell "mkdir -p /sdcard/Music/אלבום /sdcard/שירים; touch /sdcard/Music/אלבום/.nomedia"
adb push /tmp/a.wav "/sdcard/Music/אלבום/אור חדש.wav" >/dev/null; adb push /tmp/b.wav "/sdcard/שירים/שמחת הלב.wav" >/dev/null
start; sleep 25; wl scan; home
sq song1 "תפעיל את השיר אור חדש"; snd song1; sq stop "עצור"; sq song2 "תפעיל את השיר שמחת הלב"; shot song2 0; sq song3 "תפעיל את השיר גשם בחורף"; sq folder "תפעיל את כל השירים מתיקיית אלבום"
pref musicApp string test.player; sq song4 "תפעיל את השיר אור חדש"; shot song4 0; sq all "תפעיל את כל השירים"; wl songs
open --es q "נגן" ; shot settings 0; txt settings
fi
