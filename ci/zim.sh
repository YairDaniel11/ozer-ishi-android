#!/bin/bash
curl -sL https://api.github.com/repos/YairDaniel11/otzaria-zim-plugin/releases > r.json
python3 - <<'P'
import json
for r in json.load(open('r.json')):
    print('@@REL',r['tag_name'],r['name'],r['published_at'],'pre' if r['prerelease'] else '')
    print('@@BODY',(r['body'] or '')[:1500].replace('\n',' | '))
    for a in r['assets']: print('@@ASSET',a['name'],a['size'],a['updated_at'],a['browser_download_url'])
P
mkdir z; for u in $(python3 -c "
import json;s={}
for r in json.load(open('r.json')):
    for a in r['assets']:
        if '.zim' in a['name']: s.setdefault(a['name'],a['browser_download_url'])
print(*s.values())"); do timeout 200 curl -sL -r 0-1048575 "$u" -o z/head -D z/h; echo "@@HEAD $u $(grep -ic '^accept-ranges: bytes' z/h) $(xxd -l 80 -p z/head | tr -d '\n')"; done
