# כל בקשה במאגר רצה באפליקציה עצמה: התשובה מהיומן, ומה השתנה במכשיר. נתונים מומצאים בלבד.
import subprocess,sys,time,re,os,json
A='il.ozerishi'; JOB=sys.argv[1]
TOP={'all1':'calls messages xcalls','all2':'xrem alarms reminders notes shopping sums zmanim device self apps questions xday','all4':'files music books xfiles'}[JOB].split()
ONLY={'all2':'042 061 063 070 072 077 237 139 163 425 441 446 451 454 503 505 508 515 107 108 110 114 129 131 133 216 228 229 235 236 238 239 240 241 242 255 298 470 475 483 484 493 494 564 565 576 577 578 579',
 'all4':'082 083 088 090 094 101 458 461 '+' '.join('%03d'%i for i in list(range(169,213))+list(range(290,295))+list(range(531,552)))}.get(JOB)
def sh(c,t=40):
    try: return subprocess.run(['adb','shell',c],capture_output=True,timeout=t).stdout.decode('utf8','replace').replace('\r','')
    except subprocess.TimeoutExpired: return 'TIMEOUT'
LOG='/sdcard/Ozer/log.txt'
def log(): return sh('cat '+LOG)
def send(t,wait=14):
    open('/tmp/a.txt','w',encoding='utf8').write(t+'\n'); sh(': > '+LOG)
    subprocess.run(['adb','push','/tmp/a.txt','/sdcard/Ozer/autotest.txt'],capture_output=True)
    sh(f'am start -n {A}/.MainActivity'); end=time.time()+wait; got=False; L=''
    while time.time()<end:
        time.sleep(.5); L=log()
        if not got and 'בקשה: ' in L: got=True; sh('rm -f /sdcard/Ozer/autotest.txt')
        if 'תשובה:' in L or 'קריסה' in L: break
    time.sleep(.9); sh('rm -f /sdcard/Ozer/autotest.txt'); L=log()
    a=[l[15:].split('תשובה: ',1)[1] for l in L.split('\n') if 'תשובה: ' in l]
    x=[l[15:] for l in L.split('\n') if re.search('שגיאה|קריסה|נכשל|Exception',l) and 'תשובה' not in l]
    return ' // '.join(a) if a else 'NO ANSWER', x
SNAP='''dumpsys activity activities | grep mFocusedActivity; dumpsys telephony.registry | grep mCallState; echo bright=$(settings get system screen_brightness); echo ringer=$(settings get global mode_ringer);
for v in volume_music_speaker volume_ring_speaker; do echo $v=$(settings get system $v); done; echo wifi=$(settings get global wifi_on); echo play=$(dumpsys media.player | grep -ci "AudioTrack\\|state(4)");
for p in il.ozerishi il.ozerishi.clock; do echo alarms_$p=$(dumpsys alarm | grep "Alarm{" | grep -c "$p}"); done
echo "@@sms"; content query --uri content://sms --projection type:address:body | tail -4; echo "@@cal"; content query --uri content://com.android.calendar/events --projection title | tail -3; echo "@@con $(content query --uri content://com.android.contacts/raw_contacts --projection _id | grep -c Row)"
echo "@@files"; ls -R /sdcard/ /storage/sdcard1'''
def snap():
    d={}; cur=''; sec=None
    for l in sh(SNAP).split('\n'):
        l=l.strip()
        if l.startswith('@@'): sec=l[2:].split(' ')[0]; d[sec]=set([l] if ' ' in l else []); continue
        if not l: continue
        if sec is None:
            k,_,v=l.partition('='); m=re.search(r'u0 (\S+)',l)
            if 'mFocusedActivity' in l: k,v='top',m.group(1) if m else l
            d[k]=v
        elif sec=='files':
            if l.endswith(':') and l.startswith('/'): cur=l[:-1].rstrip('/')
            elif not re.match('/sdcard/(Ozer$|Android|LOST|Ozer/index)',cur): d[sec].add(cur+'/'+l)
        else: d[sec].add(re.sub(r'^Row: \d+ ','',l))
    return d
def diff(a,b):
    o=[]
    for k in b:
        x,y=a.get(k),b[k]
        if x==y: continue
        if isinstance(y,set):
            n=sorted(y-(x or set())); g=sorted((x or set())-y)
            o.append(k+': '+' '.join('+'+i for i in n[:6])+' '+' '.join('-'+i for i in g[:6]))
        else: o.append(f'{k}={y}')
    return ' ; '.join(o)
ASK=re.compile(r'^(?:להתקשר|לשלוח|למחוק|להעביר|להעתיק|לשנות|לכבות|להפעיל|לרוקן|לשחזר|לבטל|ליצור|לשמור|להחזיר|לגבות|למזג|וואטסאפ)[^|]*\?|\b(?:למחוק|להעביר|להעתיק|לשנות|לשחזר|לכבות|להפעיל|לבטל|לרוקן|לשלוח) [^|/]*\?')
STOP='@stop'
PRE={'270':['@sms'],'418':['@sms'],'416':['@sms'],'028':['@sms'],'052':['תעיר אותי מחר בשבע בבוקר'],'428':['תעיר אותי מחר בשבע בבוקר'],'053':['תעיר אותי בעוד שתי דקות','@sleep 130'],'430':['תעיר אותי בעוד שתי דקות','@sleep 130'],'048':['תעיר אותי בשש וחצי'],
'434':['תפעיל סטופר'],'435':['טיימר 10 דקות'],'436':['טיימר 10 דקות'],'437':['טיימר 8 דקות'],'072':['תזכיר לי מחר בשמונה להתקשר לבנק'],'451':['תזכיר לי מחר בשמונה להתקשר לבנק'],'454':["יארצייט סבא י' שבט"],
'086':['תשמיע מוזיקה'],'087':['תשמיע מוזיקה'],'088':['השהה'],'279':['תשמיע מוזיקה'],'280':['תשמיע מוזיקה'],'326':['תשמיע מוזיקה'],'458':['תשמיע מוזיקה'],'459':['תשמיע מוזיקה'],'099':['תעצור את ההקלטה'],'465':['תקליט אותי'],
'139':['רשום פתק החשמלאי מגיע ביום שני'],'144':['רשום פתק חובות ראובן - 100 שמעון - 250'],'145':['רשום פתק הוצאות אוכל - 50 דלק - 120'],'503':['רשום פתק מידות הארון 80 על 200'],'505':['רשום פתק חתונה אולם ותזמורת'],'502':['רשום פתק בדיקה'],'506':['הכתבה'],
'152':['קניות חלב'],'155':['קניות חלב לחם וביצים'],'512':['קניות חלב לחם וביצים'],'260':['מה השעה'],'020':['מה השעה'],'266':['מה השעה','העתק תשובה'],'573':['תגבה את ההגדרות'],'237':["יום הולדת יוסי כ\"ה כסלו"],'453':['תזכיר לי מחר בשמונה להתקשר לבנק'],
'545':['תמחק את התמונות מאתמול','כן'],'187':['תמחק את הקובץ הזמנה לברית','כן']}
for i in ('146','147','148','507'): PRE.setdefault(i,[])
CLEAN={'146','147','148','507','506','098','465'}
rows=[l.rstrip('\n').split('\t') for f in ('ci/all.tsv','ci/extra.tsv') for l in open(f,encoding='utf8')]
T0=time.time(); last=None
for i,t,lab,q in rows:
    if t not in TOP or ONLY and t[0]!='x' and i not in ONLY.split(): continue
    if t!=last: print('=== TOPIC',t,int(time.time()-T0)); last=t
    for p in PRE.get(i,[]):
        if p=='@sms': sh('sh /data/local/tmp/sms.sh'); continue
        if p.startswith('@sleep'): time.sleep(int(p.split()[1])); continue
        r,_=send(p); print('   pre',p,'=>',r[:90])
    s0=snap(); r,x=send(q); s1=snap(); d=diff(s0,s1)
    print(f'## {i} {t} {lab} | {q}\n   A {r[:420]}'); 
    if x: print('   ! ',' ~ '.join(x)[:300])
    if d: print('   D',d[:500])
    if ASK.search(r) and not re.search('התכוונת|מה לעשות',r):
        r,x=send('כן'); time.sleep(1.5); s2=snap(); print('   YES',r[:260],'| D',diff(s1,s2)[:500]); 
        if x: print('   ! ',' ~ '.join(x)[:300])
        s1=s2
    if s1.get('mCallState','0')!='0': sh('input keyevent 6'); time.sleep(1)
    if i in CLEAN: sh(f'am force-stop {A}'); time.sleep(.5)
    if t not in ('music',) : sh('input keyevent 3')
    sys.stdout.flush()
print('=== ALLDONE',int(time.time()-T0)); print(sh('logcat -d | grep -A6 "FATAL EXC" | head -60'))
