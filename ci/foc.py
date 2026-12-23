import subprocess, xml.etree.ElementTree as T
sh = lambda *a: subprocess.run(['adb', 'shell'] + list(a), capture_output=True, text=True, errors='replace').stdout
sh('uiautomator', 'dump', '/sdcard/u.xml'); x = sh('cat', '/sdcard/u.xml')
try: r = T.fromstring(x[x.index('<?xml'):].strip())
except Exception as e: print('no dump', e); raise SystemExit
tx = lambda n: '|'.join(q.get('text') for q in n.iter() if q.get('text'))
f = [n for n in r.iter() if n.get('focused') == 'true']
print('  FOCUS:', (tx(f[-1]) if f else 'none')[:70].replace('\n', ' ')); print('  TEXTS:', tx(r)[:600].replace('\n', ' '))
