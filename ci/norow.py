# מסיר את שורת ה-WiFi מהרשימה הראשית של אפליקציית ההגדרות (קובץ XML בינארי), כמו בגרסה חסומה. norow.py in.apk out.apk
import struct,sys,zipfile
def strings(d,o):
    n,_,fl,ss=struct.unpack_from('<IIII',d,o+8); out=[]
    for i in range(n):
        p=o+ss+struct.unpack_from('<I',d,o+28+4*i)[0]
        if fl&256:
            p+=2 if d[p]&128 else 1
            l=d[p]; p+=1
            if l&128: l=((l&127)<<8)|d[p]; p+=1
            out.append(d[p:p+l].decode('utf-8','replace'))
        else:
            l=struct.unpack_from('<H',d,p)[0]; out.append(d[p+2:p+2+2*l].decode('utf-16le','replace'))
    return out
def cut(d):
    o=8; out=b''; st=[]; skip=0; n=0
    while o<len(d):
        t,h,sz=struct.unpack_from('<HHI',d,o); c=d[o:o+sz]
        if t==1: st=strings(d,o)
        if t==0x102:
            cnt=struct.unpack_from('<H',c,h+12)[0]; vals=[]
            for i in range(cnt):
                r=struct.unpack_from('<i',c,h+20+20*i+8)[0]
                if r>=0: vals.append(st[r])
            if skip: skip+=1
            elif any('wifi.WifiSettings' in v for v in vals): skip=1; n+=1
        if not skip: out+=c
        if t==0x103 and skip: skip-=1
        o+=sz
    print('removed',n); return struct.pack('<HHI',3,8,len(out)+8)+out
a=zipfile.ZipFile(sys.argv[1]); b=zipfile.ZipFile(sys.argv[2],'w')
for i in a.infolist():
    d=a.read(i)
    if i.filename.startswith('res/xml') and 'settings_headers' in i.filename: print(i.filename); d=cut(d)
    b.writestr(i,d,i.compress_type)
b.close()
