#!/bin/bash
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|vm.heapSize\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\n" >> $C
[ $W = 240 ] && printf "hw.screen=no-touch\nvm.heapSize=48\n" >> $C
mksdcard 1500M /tmp/sd.img
emulator -avd qin -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -sdcard /tmp/sd.img > /tmp/emu.log 2>&1 &
timeout 150 adb wait-for-device; for i in $(seq 90); do [ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 8
adb root; sleep 3; timeout 30 adb wait-for-device; adb shell getprop ro.build.version.release; adb shell getprop dalvik.vm.heapgrowthlimit; adb shell getprop dalvik.vm.heapsize
[ $W = 240 ] && { adb shell "stop; setprop dalvik.vm.heapgrowthlimit 48m; setprop dalvik.vm.heapsize 48m; start"; sleep 25; adb shell getprop dalvik.vm.heapgrowthlimit; }
A=il.ozerishi; N=0
shot(){ N=$((N+1)); sleep ${2:-1.5}; if [ $API -lt 24 ]; then adb shell screencap -p /sdcard/s.png; adb pull /sdcard/s.png s.png >/dev/null 2>&1; else adb exec-out screencap -p > s.png; fi; echo "@@SHOT $(printf %02d $N) $1 $(base64 -w0 s.png)"; }
tap(){ python3 ci/ui.py "$@"; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.4; done; }
mem(){ echo "MEM $1: $(adb shell dumpsys meminfo $A | grep -E "Dalvik Heap|TOTAL" | head -2 | tr -s ' ' | tr '\n\r' '| ')"; }
ask(){ printf '%s\n' "$@" > /tmp/a.txt; for d in /sdcard/Ozer /sdcard/Android/data/$A/files; do adb shell mkdir -p $d; adb push /tmp/a.txt $d/autotest.txt >/dev/null 2>&1; done; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity >/dev/null; }
unask(){ for d in /sdcard/Ozer /sdcard/Android/data/$A/files; do adb shell rm -f $d/autotest.txt 2>/dev/null; done; }
sw(){ adb shell input swipe $1 $2 $3 $4 ${5:-200}; }
adb install $([ $API -ge 23 ] && echo -g) -r app/build/outputs/apk/debug/ozer-ishi_lite.apk | tail -1
[ $API -ge 30 ] && adb shell appops set $A MANAGE_EXTERNAL_STORAGE allow
adb shell input keyevent 82; adb shell wm dismiss-keyguard >/dev/null 2>&1
adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 4; adb shell am force-stop $A; P=/data/data/$A/shared_prefs/ozer.xml
adb shell "grep -v tts_help_count $P | sed 's#</map>#<int name=\"tts_help_count\" value=\"5\" /></map>#' > /data/local/tmp/p.xml; cat /data/local/tmp/p.xml > $P"
adb shell am start -W -n $A/.DownloadsActivity >/dev/null; sleep 6; tap "=תנ״ך" 1; tap "=תלמוד בבלי" 1; tap "=מדרש" 4
for i in $(seq 60); do [ "$(adb shell cat /sdcard/Ozer/log.txt | grep -c 'הורדה הושלמה')" -ge 3 ] && break; sleep 2; done
adb shell rm -f /sdcard/Ozer/*.db; curl -sL https://github.com/YairDaniel11/ozer-seforim-index/releases/download/idx-v44-20261218123905-z/seforim-pack-1.db.zst | zstd -dq --long=31 > /tmp/seforim-pack-1.db; ls -l /tmp/seforim-pack-1.db; adb push /tmp/seforim-pack-1.db /sdcard/Ozer/seforim-pack-1.db 2>&1 | tail -1
con(){ adb shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:t --bind account_name:s:t; adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$1 --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:$2; adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$1 --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$3; }
con 1 Alpha 0501111111 | head -5
python3 - > /tmp/c.sql <<'P'
L='אבגדהוזחטיכלמנסעפצקרשת'; print('begin;')
for i in range(100,1700):
    n=''.join(L[(i*k+k*k)%22] for k in (3,5,7,11))+' '+''.join(L[(i*k+k)%22] for k in (13,17,19,2,9))
    print(f"insert into contacts(_id,name_raw_contact_id) values({i},{i}); insert into raw_contacts(_id,account_id,contact_id,display_name,display_name_alt) select {i},account_id,{i},'{n}','{n}' from raw_contacts where _id=1; insert into data(raw_contact_id,mimetype_id,data1,data2) select {i},_id,'05{i:08d}',2 from mimetypes where mimetype='vnd.android.cursor.item/phone_v2';")
print('commit;')
P
adb push /tmp/c.sql /data/local/tmp/c.sql 2>&1 | tail -1; adb shell "sqlite3 /data/data/com.android.providers.contacts/databases/contacts2.db < /data/local/tmp/c.sql" | head -5; adb shell content query --uri content://com.android.contacts/data/phones --projection display_name | wc -l
for run in 1 2; do
ask 'מה המספר של alpha' 'חפש בספרים מים' 'חפש בספרים מים אחרונים' 'מחפש בספרים מים אחרונים חובה' 'חפש בספרים, מה זה תרומה' 'חפש בספרים שבת' 'תודה רבה לא היום הזה' 'רשימת ספרים' 'פתח בספרים רש"י על בראשית פרק יד' 'פתח בספרים רש"י על ויקרא פרק ד' 'רשימת ספרים' 'אמר רבי יהודה לחכמים' 'מה המספר של alpha' 'מה המספר של beta'
sleep 6; [ $run = 1 ] && con 2 Beta 0502222222; for i in $(seq 30); do [ "$(adb shell cat /sdcard/Ozer/log.txt | grep -c 'בקשה: מה המספר של beta')" -ge $run ] && break; sleep 2; done; sleep 3; done; shot end 1; unask
echo "@@TRACE"; adb shell cat /data/data/$A/files/trace.jsonl | python3 -c "
import sys,json
for l in sys.stdin:
    try: d=json.loads(l)
    except Exception: continue
    v=json.dumps(d,ensure_ascii=False)
    print('T',d.get('ms'),(d.get('text') or d.get('q') or v)[:60],'|',str(d.get('reply') or d.get('answer') or v)[:110].replace(chr(10),' '))
"
echo "@@LOG"; adb shell cat /sdcard/Ozer/log.txt | tail -110
echo "@@LOGCAT"; adb logcat -d | grep -iE "FATAL|AndroidRuntime.*il.ozerishi|OutOfMemory|ANR in|BadToken" | head -40; adb logcat -d | grep -A12 "FATAL EXC" | head -40; echo "@@END"
