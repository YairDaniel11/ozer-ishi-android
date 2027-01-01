# הכנת מכשיר מלא: אנשי קשר, יומן שיחות, הודעות, שירים, קבצים, כרטיס, ספרים ואפליקציות נלוות. הכול מומצא.
svc(){ adb shell svc power stayon true; }; svc; adb shell settings put system screen_off_timeout 1800000
sed -n '/^con(){/,/^con "יוסי/p' ci/joint.sh | sed '$d' > /tmp/con.sh; . /tmp/con.sh
while read n p; do con "${n//_/ }" $p </dev/null; done <<'C'
אמא 0501111111
אבא 0522222222
סבתא 026543210
משה_כהן 0501234567
רחל_לוי 0541112222
יוסי_לוי 0533333333
דני 0584444444
שרה 0505555555
דוד 0526666666
נועה 0547777777
מיכל 0508888888
יעל 0529999999
אורי 0541212121
רוני 0503434343
תמר 0525656565
הבית 025555555
C
rel(){ curl -sfL -H "Authorization: Bearer $GH_TOKEN" https://api.github.com/repos/YairDaniel11/$1/releases/latest | jq -r '[.assets[]|select(.name|endswith(".apk"))]|sort_by(.size)[0].browser_download_url'; }
for r in ozer-notes-android ozer-clock-android ozer-recorder-android ozer-luach-android shmirat-sedarim-android minyanim-krovim ner-leragli; do
 u=$(rel $r); [ -n "$u" ] && [ "$u" != null ] && curl -sfL -o /tmp/x.apk "$u" && echo "APP $r $(adb install $G -r /tmp/x.apk | tail -1)" || echo "NO $r"; done
bash ci/stub/build.sh && adb install -r /tmp/stub/files.apk | tail -1
sed -i 's/il\.ozerishi\.files\.action\.OPEN/il.ozerishi.action.OPEN_ITEM/; s/package="il.ozerishi.files"/package="il.hegyonlibi"/; /<permission /d; /<provider/d; s/android:name="\.A"/android:name="il.ozerishi.files.A"/' ci/stub/AndroidManifest.xml
sed -i 's/android.widget.TextView t = /android.util.Log.i("STUB", "id=" + i.getStringExtra("id")); &/' ci/stub/java/il/ozerishi/files/A.java
bash ci/stub/build.sh >/dev/null && adb install -r /tmp/stub/files.apk | tail -1
for x in notes clock sedarim seforim luach; do adb shell monkey -p il.ozerishi.$x -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 5; done; adb shell input keyevent 3
case $BAD in
all1)
 adb shell pm enable com.android.mms >/dev/null
 now=$(date +%s)000; cl(){ adb shell "content insert --uri content://call_log/calls --bind number:s:$1 --bind date:l:$((now-$3*60000)) --bind type:i:$2 --bind duration:i:40 --bind new:i:1 --bind name:s:'$4'"; }
 cl 0501111111 1 1500 אמא; cl 0584444444 1 1480 דני; cl 0501234567 2 300 "משה כהן"; cl 0508888888 3 120 מיכל; cl 0503434343 1 60 רוני; cl 0501111111 1 30 אמא
 sm(){ adb shell "content insert --uri content://sms/inbox --bind address:s:$1 --bind body:s:'$2' --bind date:l:$((now-$3*60000)) --bind read:i:$4"; }
 sm 0501234567 'השיעור מתחיל בשמונה' 200 1; sm 0503434343 'תודה על העזרה' 50 0; sm 0522222222 'אני חוזר בשבע' 20 0
 [ "$(adb shell content query --uri content://sms | grep -c Row)" = 0 ] && for s in "0501234567,$((now-12000000)),1,1,'השיעור מתחיל בשמונה'" "0503434343,$((now-3000000)),1,0,'תודה על העזרה'" "0522222222,$((now-1200000)),1,0,'אני חוזר בשבע'"; do echo "insert into sms(address,date,type,read,body,thread_id) values('${s%%,*}',${s#*,},1);" > /tmp/s.sql; adb push /tmp/s.sql /data/local/tmp/s.sql >/dev/null 2>&1; adb shell "sqlite3 /data/data/com.android.providers.telephony/databases/mmssms.db < /data/local/tmp/s.sql"; done
 printf '%s\n' "content insert --uri content://sms/inbox --bind address:s:0503434343 --bind body:s:'נתראה מחר' --bind date:l:\$(date +%s)000 --bind read:i:0 --bind seen:i:0" > /tmp/sms.sh; adb push /tmp/sms.sh /data/local/tmp/sms.sh >/dev/null 2>&1
 echo "CON $(adb shell content query --uri content://com.android.contacts/raw_contacts --projection _id | grep -c Row) SMS $(adb shell content query --uri content://sms | grep -c Row) CALLS $(adb shell content query --uri content://call_log/calls | grep -c Row)";;
all2)
 adb shell "content insert --uri 'content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=t&account_type=LOCAL' --bind account_name:s:t --bind account_type:s:LOCAL --bind name:s:t --bind calendar_displayName:s:t --bind calendar_access_level:i:700 --bind ownerAccount:s:t --bind visible:i:1 --bind sync_events:i:1"
 ev(){ adb shell "content insert --uri content://com.android.calendar/events --bind calendar_id:i:1 --bind title:s:'$1' --bind dtstart:l:$2 --bind dtend:l:$(( $2+3600000 )) --bind eventTimezone:s:Asia/Jerusalem"; }
 d=$(date -d 'today 20:00' +%s)000; ev "שיעור ערב" $d; ev "ברית אצל השכנים" $((d-43200000+86400000)); ev "אסיפת הורים" $((d+518400000))
 echo "CAL $(adb shell content query --uri content://com.android.calendar/events --projection title | grep -c Row)"
 B=https://github.com/YairDaniel11/otzaria-zim-plugin/releases/download/v0.5.0; for n in milon-klei-kodesh otzaria-wiki wikisugya; do curl -sL $B/$n.zim -o /tmp/$n.zim; adb push /tmp/$n.zim /sdcard/Ozer/ 2>&1 | tail -1; done; adb emu geo fix 34.8338 32.0840;;
all4)
 python3 - <<'P'
import os,struct,subprocess,time
os.makedirs('/tmp/mus',exist_ok=True)
S=[('דודי פרנקל',['ואהבת','ירושלים שלי','רק ניגון']),('נחמן שטרנברג',['אורות בלילה','שבת אצל סבא','ניגון הגעגועים','הלב שלי']),('אליקים ברזילי',['תפילה לעני','ילד של אבא','אור חדש']),('איציק מלכיאל',['דרך ארוכה','לחיים לחיים','קול ששון']),('שמוליק אדלשטיין',['עוד יבוא','לב טהור','מודה אני']),('מקהלת ענבלי זהב',['שיר המעלות','מנוחה ושמחה']),('תזמורת החתונה',['חתונה שמחה','ריקוד חתונה'])]
import math
raw=b''.join(struct.pack('<h',int(6000*math.sin(i*.1))) for i in range(22050*60)); open('/tmp/t.raw','wb').write(raw)
subprocess.run('sudo apt-get install -y -q lame >/dev/null 2>&1; lame -r -s 22.05 -m m --signed --little-endian -b 32 /tmp/t.raw /tmp/tone.mp3 --quiet',shell=True)
def fr(i,t):
    b=b'\x01'+t.encode('utf-16'); return i.encode()+struct.pack('>I',len(b))+b'\0\0'+b
n=0
for a,ts in S:
    for t in ts:
        n+=1; b=fr('TIT2',t)+fr('TPE1',a); L=len(b); h=b'ID3\x03\0\0'+bytes([(L>>21)&127,(L>>14)&127,(L>>7)&127,L&127]); open('/tmp/mus/s%d.mp3'%n,'wb').write(h+b+open('/tmp/tone.mp3','rb').read())
R='/tmp/fx'; D=86400; now=time.time()
def w(p,age,src=None,txt=b'x'):
    p=R+'/'+p; os.makedirs(os.path.dirname(p),exist_ok=True); open(p,'wb').write(open(src,'rb').read() if src else txt); os.utime(p,(now-age,now-age))
J='ci/fx/plain.jpg'
w('Download/חוזה שכירות.pdf',3*D,'ci/fx/contract.pdf'); w('Download/רשימה ישנה.txt',9*D,txt='חלב ולחם'.encode()); w('Documents/מכתב לוועד.docx',5*D,'ci/fx/letter.docx'); w('Documents/קורות חיים.docx',6*D,'ci/fx/letter.docx')
w('Documents/הזמנה לברית.txt',4*D,txt='הזמנה לסעודת ברית אצל השכנים'.encode()); w('Download/סיכום אתמול.txt',D,txt=b'abc')
w('DCIM/Camera/IMG_20270101_1.jpg',600,J); w('DCIM/Camera/IMG_20270101_2.jpg',900,J); w('DCIM/Camera/IMG_20261231_1.jpg',D,J); w('DCIM/Camera/IMG_20261231_2.jpg',D+60,J); w('DCIM/Camera/IMG_20261208_1.jpg',24*D,J)
w('DCIM/Camera/VID_20261231_1.mp4',D,txt=os.urandom(3000000)); w('Pictures/Screenshots/Screenshot_2027-01-01-10-00-00.png',1200,J); w('Pictures/Screenshots/Screenshot_2026-12-30-10-00-00.png',2*D,J)
w('מים/א.txt',2*D); w('מים/ב.txt',2*D); w('שלום/ג.txt',2*D); w('ישן/ד.txt',50*D); w('ספרים/ה.txt',50*D); w('שמחות/ו.txt',50*D)
P
 adb push /tmp/fx/. /sdcard/ 2>&1 | tail -1; adb shell ls -l /sdcard/DCIM/Camera | tail -3
 adb shell "mount -o remount,rw /; mkdir /storage/sdcard1; mount -t tmpfs -o size=90m,mode=0777 tmpfs /storage/sdcard1; echo hello > /storage/sdcard1/note.txt"
 adb shell mkdir -p /sdcard/Music; for f in /tmp/mus/*.mp3; do adb push $f /sdcard/Music/ >/dev/null 2>&1; adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/$(basename $f) >/dev/null; done
 curl -sL https://github.com/YairDaniel11/ozer-seforim-index/releases/latest/download/index.json > /tmp/i.json; jq -r '.files[]|[.name,.title,.size]|@tsv' /tmp/i.json | head -60
 jq -r '[.files[]|select((.title//"")|test("^(תנ|תלמוד בבלי|מדרש|הלכה|מוסר)"))|select(.size<90000000)]|.[0:8][]|.url' /tmp/i.json | while read u; do f=/tmp/$(basename "$u" .zst); curl -sL "$u" | zstd -dq --long=31 > $f; ls -l $f | cut -c20-; adb push $f /sdcard/Ozer/ 2>&1 | tail -1; rm -f $f; done; u=https://github.com/YairDaniel11/ozer-seforim-index/releases/download/idx-v44-20261218123905-z/seforim-pack-1.db.zst; curl -sL $u | zstd -dq --long=31 > /tmp/p1.db; ls -l /tmp/p1.db; adb push /tmp/p1.db /sdcard/Ozer/seforim-pack-1.db 2>&1 | tail -1; adb shell df /sdcard | tail -1;;
esac
adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 8; clr
python3 -u ci/all.py $BAD
