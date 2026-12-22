#!/bin/bash
python3 -c "
import urllib.request,json
for f in json.load(urllib.request.urlopen('https://github.com/YairDaniel11/ozer-seforim-index/releases/latest/download/index.json'))['files']: print('@@PACK',f['name'],f.get('title'),f.get('size'),f.get('db_size'),f.get('type'))"
mkdir -p z l o; B=https://github.com/YairDaniel11/otzaria-zim-plugin/releases/download/v0.5.0
for n in milon-klei-kodesh otzaria-wiki temple_he_all_2026-10 wikishiva wikisugya otzar-hasfarim; do curl -sL $B/$n.zim -o z/$n.zim & done; wait; ls -l z
M=https://repo1.maven.org/maven2; cd l; for u in com/github/luben/zstd-jni/1.5.5-6/zstd-jni-1.5.5-6.jar io/airlift/aircompressor/0.27/aircompressor-0.27.jar org/tukaani/xz/1.9/xz-1.9.jar org/conscrypt/conscrypt-openjdk-uber/2.5.2/conscrypt-openjdk-uber-2.5.2.jar; do curl -sLO $M/$u; done; cd ..
CP=$(ls -d $ANDROID_HOME/platforms/android-3*/android.jar | tail -1):$(ls l/*.jar | tr '\n' ':')
javac -nowarn -encoding UTF-8 -d o -cp $CP $(find app/src/main/java ci/stub ci/ZimCheck.java -name '*.java') 2>&1 | grep -A3 error | head -20
timeout 300 java -Xmx64m -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp o:$CP il.ozerishi.ZimCheck z/*.zim
