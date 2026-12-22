LOGN=260
adb shell "date -s $(date -u +%Y%m%d.%H%M%S)"
adb install -r app/build/outputs/apk/debug/ozer-ishi_lite.apk
adb shell input keyevent 82
S(){ adb shell "am start -W -n $A/.SettingsActivity --es il.ozerishi.OPEN macros" >/dev/null; sleep 2; }
S; shot empty
k $OK; shot when; k $OK; shot what; k $DOWN $DOWN $DOWN $DOWN $DOWN; shot what_d; k $OK; shot editor
k $DOWN $DOWN $DOWN; shot editor_add; k $OK; k $DOWN $OK; shot wait; k $OK; shot editor2
k $DOWN $OK; shot cond; k $OK; shot days; k $OK; shot days2; k $BACK; shot cond2; k $BACK; shot editor3
k $BACK; shot unsaved; k $OK; shot name; adb shell input text test; k $DOWN; shot name2; k $OK; shot saved; k $OK; shot settings
adb shell am force-stop $A
P=/data/data/$A/shared_prefs; F=$(adb shell ls $P | tr -d '\r' | grep xml | head -1); echo "prefs $F"; adb shell cat $P/$F | grep macros | head -c 600; echo
python3 ci/seed.py $(adb shell date +%H:%M | tr -d '\r') > s.xml; adb push s.xml $P/$F; U=$(adb shell ls -ld /data/data/$A | awk '{print $2}'); adb shell chown $U:$U $P/$F 2>/dev/null || adb shell chown $U.$U $P/$F; adb shell chmod 660 $P/$F
S; shot list; k $DOWN $DOWN $OK; shot edit_time; k $BACK
adb shell "am start -W -n $A/.MainActivity" > /dev/null; sleep 5
adb shell dumpsys alarm | grep -A3 "$A" | head -30
adb shell input keyevent 3; sleep 1; adb shell am kill $A; sleep 1; adb shell ps | grep $A || echo "process dead"
echo "== טעינה"; adb shell am broadcast -a android.intent.action.ACTION_POWER_CONNECTED | tail -1; sleep 9; adb shell dumpsys notification | grep -iE "pkg=$A|tickerText" | head -6; shot home_charge
adb shell service call statusbar 1 >/dev/null; shot notif 2; adb shell service call statusbar 2 > /dev/null
echo "== סוללה"; adb shell am broadcast -a android.intent.action.BATTERY_LOW | tail -1; sleep 5
echo "== בלוטות"; adb shell am broadcast -a android.bluetooth.device.action.ACL_CONNECTED | tail -1; sleep 5; shot bt_opens
echo "== שיחה"; adb emu gsm call 0541112233; sleep 6; adb emu gsm cancel 0541112233; sleep 2
echo "== בשם"; printf '%s\n' 'לילה' 'הפעל מאקרו לולאה' 'המאקרו שלי' > /tmp/a.txt; adb push /tmp/a.txt /sdcard/Ozer/autotest.txt; adb shell "am start -W -n $A/.MainActivity" >/dev/null; sleep 16; adb shell rm /sdcard/Ozer/autotest.txt; shot chat
adb shell input keyevent 3
for i in $(seq 50); do adb shell cat /sdcard/Ozer/log.txt | grep -q "מאקרו 2 פעל" && break; sleep 4; done; sleep 6; adb shell dumpsys audio | grep -i "ringer mode" | head -3
adb shell cat $P/$F | grep -o 'macros_[a-z]*">[^<]*'; adb shell am kill $A; adb shell am broadcast -a android.intent.action.BOOT_COMPLETED | tail -1
for i in $(seq 25); do adb shell cat /sdcard/Ozer/log.txt | grep -q "מאקרו 2 הסתיים" && break; sleep 4; done; adb shell dumpsys audio | grep -i "ringer mode" | head -3
