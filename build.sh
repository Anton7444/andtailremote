#!/bin/bash
set -e
cd "$(dirname "$0")"
SDK=/opt/asdk
BT=$SDK/build-tools/34.0.0
AJ=$SDK/platforms/android-34/android.jar
OUT=build
rm -rf $OUT && mkdir -p $OUT/{gen,cls,dex}

$BT/aapt2 compile --dir res -o $OUT/res.zip
$BT/aapt2 link -I $AJ --manifest AndroidManifest.xml --java $OUT/gen \
  --min-sdk-version 26 --target-sdk-version 34 \
  --proguard $OUT/aapt.pro -o $OUT/base.apk $OUT/res.zip

javac --release 11 -Xlint:-options -cp $AJ:libs/zxing-core.jar -d $OUT/cls \
  $(find src $OUT/gen -name '*.java') 2>&1 | grep -v '^Picked up' || true
(cd $OUT/cls && jar cf ../app.jar .)

java -cp $BT/lib/d8.jar com.android.tools.r8.R8 --release --min-api 26 --lib $AJ \
  --pg-conf rules.pro --pg-conf $OUT/aapt.pro --output $OUT/dex \
  $OUT/app.jar libs/zxing-core.jar 2>&1 | grep -v '^Picked up' || true

(cd $OUT/dex && zip -q -j ../base.apk classes.dex)
$BT/zipalign -p -f 4 $OUT/base.apk $OUT/aligned.apk

[ -f tinydesk.keystore ] || keytool -genkeypair -keystore tinydesk.keystore -storepass tinydesk \
  -alias k -keypass tinydesk -keyalg RSA -keysize 2048 -validity 36500 -dname "CN=TinyDesk" 2>&1 | grep -v '^Picked up'
$BT/apksigner sign --ks tinydesk.keystore --ks-pass pass:tinydesk --key-pass pass:tinydesk \
  --out TinyDesk.apk $OUT/aligned.apk 2>&1 | grep -v '^Picked up' || true
$BT/apksigner verify -v TinyDesk.apk 2>&1 | grep -v '^Picked up' | head -5
ls -la TinyDesk.apk
