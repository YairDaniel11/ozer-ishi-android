set -e
cd ci/stub; T=$(ls -d $ANDROID_HOME/build-tools/3[4-6]* | sort -V | tail -1); J=$(ls -d $ANDROID_HOME/platforms/android-3* | sort -V | tail -1)/android.jar; O=/tmp/stub; rm -rf $O; mkdir -p $O/c
javac -encoding UTF-8 -source 8 -target 8 -cp $J -d $O/c java/il/ozerishi/files/*.java
$T/d8 --min-api 19 --lib $J --output $O $(find $O/c -name '*.class')
$T/aapt2 link -I $J --manifest AndroidManifest.xml -o $O/u.apk
(cd $O && zip -q u.apk classes.dex); $T/zipalign -f 4 $O/u.apk $O/a.apk
$T/apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android --key-pass pass:android --out $O/files.apk $O/a.apk; ls -l $O/files.apk
