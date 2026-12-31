echo "=== keys151"
. <(sed -n '/^wl()/,/^pref shortcut/p' ci/log31.sh)
start; clr >/dev/null; home; adb shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact >/dev/null; sleep 6; tap "Keep local"; tap "KEEP LOCAL"; sleep 5; shot contact 0
adb shell settings put secure accessibility_enabled 0; sleep 1
adb shell "settings put secure enabled_accessibility_services il.ozerishi/il.ozerishi.Keys && settings put secure accessibility_enabled 1"; sleep 5
home; adb shell am force-stop com.android.contacts; adb shell am start -W -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact >/dev/null; sleep 5
[ $API -ge 24 ] && adb shell input tap 240 498; sleep 1; adb shell input text abc; sleep 1; hold 0.1; sleep 1; shot typed 0; wl typed
hold 1.6; sleep 3; top long; shot long 0; sleep 8; wl long
adb shell input keyevent 4; sleep 3; top back; shot after 0; k 67; shot del 0; adb shell input text z; shot typeAgain 0; txt contact
logs | grep @NODE | tail -40
echo "SECOND"; adb shell settings put secure accessibility_enabled 0; sleep 1; adb shell "settings put secure enabled_accessibility_services il.ozerishi/il.ozerishi.Keys && settings put secure accessibility_enabled 1"; sleep 5; home
adb shell am start -W -a android.intent.action.DIAL >/dev/null; sleep 4; hold 0.1; hold 1.6; sleep 3; logs | grep @NODE | tail -12; shot dial 0
