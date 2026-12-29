import sys, re, html
x = sys.stdin.buffer.read().decode('utf-8', 'replace')
print('~'.join(t for t in (html.unescape(a or b).replace('\n', ' ').strip() for a, b in re.findall(r""" text=(?:"([^"]*)"|'([^']*)')""", x)) if t))
