echo "=== on151"
adb(){ timeout 90 "$(type -P adb)" "$@"; }
printf '{"notes":[{"text":"הסכם סודי ערב קבלן"}]}' > /tmp/nb.json; adb push /tmp/nb.json /sdcard/Ozer/notes-backup.json >/dev/null; echo x > /tmp/sl; adb push /tmp/sl /sdcard/Ozer/sedarim-log.txt >/dev/null
sq rows "הצג את תיקיית ההורדות" "העלו קבצים חדשים הגיעו היום"; shot rows 0
sq big "מה הקבצים הכי גדולים"; shot big 0
adb shell touch /sdcard/Ozer/space; sq space "מה תופס לי מקום"; shot space 0; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 5; clr >/dev/null; shot spaceAgain 0
sq many "העבר את הקבצים חוזה שכירות, רשימה, ומכתב ישן לתיקיית שמחות"; shot many 0
sq many2 "העבר את הקבצים חוזה שכירות רשימה ומכתב לוועד לתיקיית שמחות" "כן"; tree many2; sq unmany "בטל את ההעברה"; tree unmany
sq ren "שנה את שם הקובץ רשימה" "רשימת קניות" "כן"; tree ren
sq del "מחק את הקבצים חוזה שכירות ורשימת קניות" "כן"; tree del; sq undel "בטל את המחיקה"; tree undel
W8=40 sq inside "באיזה מסמך כתום ערב קבלן"; shot inside 0; echo "PRIVATE: $(logs | grep -c סודי)"
adb shell "cat /data/data/$A/files/*.json* 2>/dev/null | grep -c סודי"
sq near "ניצגת את תיקיית ההורדות" "העברת קובץ חוזה שכירות לתיקי התורדות"
sq debts "תסכם את רשימת החובות משה 120 יוסי 50 דוד 300"; shot debts 0
