echo "=== links"
adb(){ timeout 90 "$(type -P adb)" "$@"; }
KS=~/.android/debug.keystore; SG=$(ls -d $ANDROID_HOME/build-tools/*/ | tail -1)apksigner
for x in notes clock; do curl -sfL -o /tmp/$x.apk https://github.com/YairDaniel11/ozer-$x-android/releases/latest/download/ozer-$x.apk || echo "NO $x"; $SG sign --ks $KS --ks-pass pass:android --ks-key-alias androiddebugkey --min-sdk-version 19 /tmp/$x.apk; adb install $G -r /tmp/$x.apk | tail -1; done
adb install $G -r app/build/outputs/apk/debug/ozer-ishi_lite.apk | tail -1
for x in notes clock; do adb shell monkey -p il.ozerishi.$x -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 7; done; shot clock 0; home
adb shell "content call --uri content://il.ozerishi.notes.link --method add --extra text:s:'x'" 2>&1 | tail -1
sq note "רשום פתק דוגמה אלף - 100 בית - 250 גימל - 30" "סכם לי את הסכום הכולל בפתק דוגמה בפנקס" "מה יוצא בסך הכל בפתק האחרון" "סכם את הפתק שאין"; shot note 0
sq alarm "תעיר אותי בשש" "תעיר אותי בשבע וחצי" "תכבה את כל השעונים" "כן" "מה השעונים המעוררים"; shot off 0
sq on "תפעיל לי את כל השעונים המעוררים"; shot onask 0
sq on2 "תפעיל לי את כל השעונים המעוררים שמכובים" "כן" "מה השעונים המעוררים"; shot on 0
