# שירים ואנשי קשר מומצאים
sudo apt-get install -y -q lame >/dev/null 2>&1; which lame
python3 -c "import struct,math,sys;sys.stdout.buffer.write(b''.join(struct.pack('<h',int(6000*math.sin(i*.1))) for i in range(22050*90)))" | lame -r -s 22.05 -m m --signed --little-endian -b 32 - /tmp/tone.mp3 --quiet; ls -l /tmp/tone.mp3
python3 - <<'P'
import os,struct
os.makedirs('/tmp/mus',exist_ok=True)
S=[('דודי פרנקל',['אשרי האיש','ירושלים שלי','רק ניגון','מודה אני','קול ששון','עוד יבוא','לב טהור','שיר המעלות','אור חדש','תפילה לעני','מנוחה ושמחה','בצאת ישראל']),('איציק מלכיאל',['דרך ארוכה','הלב שלי']),('נחמן שטרנברג',['ניגון הגעגועים','לחיים לחיים'])]
def fr(i,t):
    b=b'\x01'+t.encode('utf-16'); return i.encode()+struct.pack('>I',len(b))+b'\0\0'+b
n=0
for a,ts in S:
    for t in ts:
        n+=1; b=fr('TIT2',t)+fr('TPE1',a); L=len(b)
        h=b'ID3\x03\0\0'+bytes([(L>>21)&127,(L>>14)&127,(L>>7)&127,L&127])
        open('/tmp/mus/s%d.mp3'%n,'wb').write(h+b+open('/tmp/tone.mp3','rb').read())
P
adb shell mkdir -p /sdcard/Music; for f in /tmp/mus/*.mp3; do adb push $f /sdcard/Music/ >/dev/null; adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/$(basename $f) >/dev/null; done
con(){ adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:local --bind account_name:s:local"; local id=$(adb shell "content query --uri content://com.android.contacts/raw_contacts --projection _id" | tr -d '\r' | sed -n 's/.*_id=//p' | sort -n | tail -1)
 adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$1'"
 adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$2 --bind data2:i:2"; }
con "יוסי לוי" 0521111111; con "אמא" 0522222222; con "רוני" 0523333333
con "אבא" 0524444444; con "משה כהן" 0525555555
for x in notes clock recorder luach; do curl -sfL -o /tmp/$x.apk https://github.com/YairDaniel11/ozer-$x-android/releases/latest/download/ozer-$x.apk || { echo "NO $x"; continue; }; adb install $G -r /tmp/$x.apk | tail -1; done
adb install $G -r app/build/outputs/apk/debug/ozer-ishi_lite.apk | tail -1
for x in notes clock; do adb shell monkey -p il.ozerishi.$x -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 6; done; home
start; sleep 10
# כל קבוצה: הבקשות רצות באפליקציה עצמה, והתשובות מהיומן
g(){ local n=$1; shift; echo "=== G $n"; local L0=$(logs | wc -l); ask "$@"; sleep $(( 3 + $# * 2 )); logs | tail -n +$((L0+1)) | grep -vE "זיכרון|מצב בדיקה" | cut -c1-330; clr >/dev/null 2>&1; home; }
. ci/groups.sh
echo "=== END G"; adb shell ls -R /sdcard/Download /sdcard/Documents | tr -d '\r' | tr '\n' '~'; echo
adb shell dumpsys meminfo $A | tr -d '\r' | grep -E "TOTAL|Dalvik Heap" | head -3
