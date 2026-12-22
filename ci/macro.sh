LOGN=260
adb shell "date -s $(date -u +%Y%m%d.%H%M%S)"
adb install -r app/build/outputs/apk/debug/ozer-ishi_lite.apk
adb shell input keyevent 82
S(){ adb shell "am start -W -n $A/.SettingsActivity --es il.ozerishi.OPEN macros" >/dev/null; sleep 2; }
S
adb shell am force-stop $A
P=/data/data/$A/shared_prefs; F=$(adb shell ls $P | tr -d '\r' | grep xml | head -1); echo "prefs $F"; adb shell cat $P/$F | grep macros | head -c 600; echo
python3 ci/seed.py $(adb shell date +%H:%M | tr -d '\r') > s.xml; adb push s.xml $P/$F; U=$(adb shell ls -ld /data/data/$A | awk '{print $2}'); adb shell chown $U:$U $P/$F 2>/dev/null || adb shell chown $U.$U $P/$F; adb shell chmod 660 $P/$F
adb shell "am start -W -n $A/.MainActivity" > /dev/null; sleep 5
adb shell dumpsys alarm | grep -A3 "$A" | head -30
adb shell input keyevent 3; sleep 1; adb shell am kill $A; sleep 1; adb shell ps | grep $A || echo "process dead"
echo "== בשם"; printf '%s\n' 'לילה' 'הפעל מאקרו לולאה' 'המאקרו שלי' > /tmp/a.txt; adb push /tmp/a.txt /sdcard/Ozer/autotest.txt; adb shell am force-stop $A; adb shell "am start -W -n $A/.MainActivity" >/dev/null; sleep 30; adb shell rm /sdcard/Ozer/autotest.txt; shot chat
printf '%s\n' '// ' > /dev/null
adb shell "am start -W -n $A/.SettingsActivity --es il.ozerishi.OPEN macros" >/dev/null; sleep 2; k $DOWN $DOWN; k $OK; k $DOWN $DOWN $DOWN $DOWN $DOWN $DOWN $DOWN $DOWN $DOWN; shot edit_low; k $OK; sleep 7; shot after_try; k $BACK
adb shell "am start -W -n $A/.SettingsActivity --es win macrohelp" >/dev/null; shot help
