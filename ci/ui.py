import os, subprocess, sys, re, html, time
def sh(*a): return subprocess.run(['adb', 'shell'] + list(a), capture_output=True, text=True, errors='replace').stdout
def dump():
    for i in range(3):
        sh('uiautomator', 'dump', '/sdcard/u.xml'); x = sh('cat', '/sdcard/u.xml')
        if '<node' in x: return x
        time.sleep(1)
    return ''
want = sys.argv[1]; down = int(sys.argv[2]) if len(sys.argv) > 2 else 0
w, h = map(int, re.findall(r'(\d+)x(\d+)', sh('wm', 'size'))[-1])
for i in range(down + 1):
    for m in (lambda l: l[::-1] if os.environ.get('LAST') else l)(list(re.finditer(r'<node .*?(?:/>|">)', dump()))):
        n = re.sub(r"='([^']*)'", lambda q: '="' + q.group(1).replace('"', '&quot;') + '"', m.group(0)); t = html.unescape((re.search(r' text="([^"]*)"', n) or [0, ''])[1]); d = html.unescape((re.search(r'content-desc="([^"]*)"', n) or [0, ''])[1])
        if (t.strip().endswith(want[1:]) if want[0] == "=" else want in t or want in d):
            a, b, c, e = map(int, re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', n).groups())
            print('tap', want, (a + c) // 2, (b + e) // 2); sh('input', 'tap', str((a + c) // 2), str((b + e) // 2)); sys.exit(0)
    if i < down: sh('input', 'swipe', str(w // 2), str(h * 3 // 4), str(w // 2), str(h // 4), '300'); time.sleep(1)
print('NOT FOUND', want); sys.exit(1)
