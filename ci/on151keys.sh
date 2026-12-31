echo "=== keys151"
. <(sed -n '/^wl()/,/^pref shortcut/p' ci/log31.sh)
pref shortcut_key int 14
hold(){ adb shell "sendevent $DEV 1 10 1; sendevent $DEV 0 0 0; sleep $1; sendevent $DEV 1 10 0; sendevent $DEV 0 0 0"; }
start; clr >/dev/null; adb shell pm list packages | tr -d '\r' | grep -iE "mms|messag"; for x in mms messaging; do adb shell pm enable com.android.$x >/dev/null 2>&1; done
adb shell settings put secure accessibility_enabled 0; sleep 1
adb shell "settings put secure enabled_accessibility_services il.ozerishi/il.ozerishi.Keys && settings put secure accessibility_enabled 1"; sleep 5; home
adb shell am start -W -a android.intent.action.SENDTO -d sms:5550100 >/dev/null; sleep 8; shot sms 0; [ $API -ge 24 ] && adb shell input tap 200 740; sleep 2
adb shell input text abc; sleep 1; hold 0.1; sleep 1; shot typed 0; wl typed
hold 1.6; sleep 3; top long; shot long 0; sleep 8; wl long; logs | grep @NODE | grep -i edit | tail -5
adb shell input keyevent 4; sleep 3; top back; [ $API -lt 24 ] || adb shell input tap 200 740; shot after 0; k 67; shot del 0; adb shell input text z; shot typeAgain 0; txt sms
