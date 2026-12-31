echo "=== keys151"
. <(sed -n '/^wl()/,/^pref shortcut/p' ci/log31.sh | sed 's/pref shortcut_key int 5/pref shortcut_key int 5/')
adb shell settings put secure accessibility_enabled 0; sleep 1
adb shell "settings put secure enabled_accessibility_services il.ozerishi/il.ozerishi.Keys && settings put secure accessibility_enabled 1"
start; sleep 3; home; adb shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact >/dev/null; sleep 6; shot contact 0
k 22 22; adb shell input text abc; sleep 1; shot typed 0; wl typed
hold 1.6; sleep 3; top long; shot long 0; sleep 6; wl long
adb shell input keyevent 4; sleep 2; shot after 0; k 67; sleep 1; shot del 0; adb shell input text z; shot typeAgain 0
start; clr >/dev/null; adb shell input text hello; k 67 67; sleep 1; shot ours 0; wl ours; txt ours
