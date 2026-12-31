echo "=== on151"
adb(){ timeout 90 "$(type -P adb)" "$@"; }
printf '{"notes":[{"text":"הסכם סודי ערב קבלן"}]}' > /tmp/nb.json; adb push /tmp/nb.json /sdcard/Ozer/notes-backup.json >/dev/null; echo x > /tmp/sl; adb push /tmp/sl /sdcard/Ozer/sedarim-log.txt >/dev/null
sq rows "הצג את תיקיית ההורדות" "העלו קבצים חדשים הגיעו היום"; shot rows 0
sq many "העבר את הקבצים חוזה שכירות, רשימה, ומכתב ישן לתיקיית שמחות"; shot many 0
