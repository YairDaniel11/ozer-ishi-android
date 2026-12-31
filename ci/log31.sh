echo "=== users log31"
adb(){ timeout 60 "$(type -P adb)" "$@"; }
adb shell "echo test > /sys/power/wake_lock"
[ $API -ge 23 ] && adb shell pm grant $A android.permission.RECORD_AUDIO
wl(){ sleep 1; echo "--- $1"; logs > /tmp/l.txt; tail -n +$((LN+1)) /tmp/l.txt | grep -E "@|קיצור|קריסה|שגיאה|מיקרופון|תשובה:" | head -30; LN=$(($(wc -l < /tmp/l.txt)-1)); }
adb shell getevent -pl > /tmp/ev.txt
DEV=$(python3 - <<'P'
d=None; best=None
for l in open('/tmp/ev.txt',errors='replace'):
    if 'add device' in l: d=l.split(':')[1].strip()
    if ' KEY_0 ' in l.replace('*',' ')+' ' and best is None: best=d
print(best or '')
P
)
echo "DEV $DEV"; grep -E "add device|name" /tmp/ev.txt | head -20
hold(){ adb shell "sendevent $DEV 1 11 1; sendevent $DEV 0 0 0; sleep $1; sendevent $DEV 1 11 0; sendevent $DEV 0 0 0"; }
rep(){ adb shell "sendevent $DEV 1 11 1; sendevent $DEV 0 0 0; for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do sendevent $DEV 1 11 2; sendevent $DEV 0 0 0; sleep 0.1; done; sendevent $DEV 1 11 0; sendevent $DEV 0 0 0"; }
pref shortcut_key int 5; pref hide_keys boolean true
adb shell settings put secure enabled_accessibility_services il.ozerishi/il.ozerishi.Keys; adb shell settings put secure accessibility_enabled 1
start; sleep 3; home; sleep 2; wl before
acc(){ echo "ACC $1: $(adb shell settings get secure enabled_accessibility_services | tr -d '\r') en=$(adb shell settings get secure accessibility_enabled | tr -d '\r')"; adb shell dumpsys accessibility | tr -d '\r' | grep -v "^$" | cut -c1-300 | head -14; adb logcat -d | grep -iE "accessib|il.ozerishi.*(Keys|dex|verif)|VFY.*Keys" | tail -15 | cut -c1-220; }
if [ $API -lt 21 ]; then
adb shell settings put secure accessibility_enabled 0; adb shell settings put secure enabled_accessibility_services "''"; sleep 2
adb shell "settings put secure enabled_accessibility_services il.ozerishi/il.ozerishi.Keys && settings put secure accessibility_enabled 1"; sleep 4; adb shell dumpsys accessibility | tr -d "\r" | grep services:
fi
W0(){ adb shell am start -W -n com.android.settings/.Settings >/dev/null; sleep 2; }
W0; hold 0.1; sleep 2; top short; wl short
hold 1.6; sleep 2; top long; shot long 0; sleep 14; wl long
W0; rep; sleep 1; top repeats; shot repeats 0; sleep 12; wl repeats
adb shell am start -W -a android.intent.action.DIAL >/dev/null; sleep 3; hold 0.1; hold 0.1; sleep 1; hold 1.6; sleep 2; top dial; shot dial2 0; sleep 12; wl dial; txt last
if [ -n "$FULL" ]; then
echo "=== not active"; adb shell settings put secure enabled_accessibility_services '""'; adb shell settings put secure accessibility_enabled 0
open --ei t 2; txt notactive; shot notactive 0
echo "=== candles"; pref shabbat boolean true; pref shabbat_remind boolean true
open --ei t 5; tap "תזכורת לפני" 8; sleep 1; txt candles2; shot candles2 0; tap "=שעה לפני"; sleep 2; txt candles3; adb shell grep shabbat_remind $P
echo "=== version"; open --ei t 8; tap "=אודות" 8; sleep 2; txt about; shot about 0; adb shell input keyevent 4
sq ver "מה הגרסה"
echo "=== list"; printf 'אלף - 100\nבית - 200\n' > /dev/null; sq gem "אמר רבי פלוני אמר רבי אלמוני הלכה כדברי האומר תזכורת בשעה שבע" "חפש לי תיקייה ספרים פלוס אינדקס"
echo "=== offline"; adb shell svc wifi disable; adb shell svc data disable; [ $API -lt 21 ] && adb shell "setprop net.dns1 ''; ifconfig eth0 down"; sleep 6
for z in true false; do adb shell am force-stop $A; adb shell am start -W -n $A/.DownloadsActivity --ez zim $z >/dev/null; sleep 1; txt off1-$z; sleep 3; txt off4-$z; shot off-$z 0; sleep 6; txt off10-$z; done
open --es il.ozerishi.OPEN update; sleep 1; txt upd; shot upd 0
fi
wl end
