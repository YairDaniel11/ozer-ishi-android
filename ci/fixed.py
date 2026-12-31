# storage_list.xml של framework-res: האחסון הראשי לא נשלף, כמו זיכרון של טלפון. fixed.py in.apk out.apk
import struct,sys,zipfile
sys.argv,av=[sys.argv[0]],sys.argv
exec(open('ci/norow.py',encoding='utf-8').read().split("a=zipfile")[0])
def fix(d):
    d=bytearray(d); o=8; st=[]; n=0
    while o<len(d):
        t,h,sz=struct.unpack_from('<HHI',d,o)
        if t==1: st=strings(bytes(d),o)
        if t==0x102:
            for i in range(struct.unpack_from('<H',d,o+h+12)[0]):
                q=o+h+20+20*i; name=st[struct.unpack_from('<I',d,q+4)[0]]
                if name=='removable' and d[q+15]==0x12: struct.pack_into('<I',d,q+16,0); n+=1
        o+=sz
    print('fixed',n); return bytes(d)
a=zipfile.ZipFile(av[1]); b=zipfile.ZipFile(av[2],'w')
for i in a.infolist():
    d=a.read(i)
    if i.filename=='res/xml/storage_list.xml': d=fix(d)
    b.writestr(i,d,i.compress_type)
b.close()
