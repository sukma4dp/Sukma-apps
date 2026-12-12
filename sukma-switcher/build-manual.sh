set -e
export JAVA_HOME=~/tools/jdk-17
export PATH=$JAVA_HOME/bin:$PATH
SDK=/home/hatch/android-sdk
BT=$SDK/build-tools/36.0.0
PROJ=~/workspace/sukma-switcher
OUT=/tmp/sukma-build
rm -rf $OUT && mkdir -p $OUT/classes $OUT/dex $OUT/res-compiled
cd /tmp/sukma-deps && unzip -oq webkit-1.12.0.aar classes.jar -d webkit && mv webkit/classes.jar webkit-classes.jar
# resources
$BT/aapt2 compile --dir $PROJ/app/src/main/res -o $OUT/res-compiled/res.zip
$BT/aapt2 link -o $OUT/unsigned.apk -I $SDK/platforms/android-36/android.jar \
  --manifest $PROJ/app/src/main/AndroidManifest.xml \
  -A $PROJ/app/src/main/assets \
  --rename-manifest-package id.sukma4dp.switcher \
  --version-code 100 --version-name 1.0.0 \
  --min-sdk-version 26 --target-sdk-version 34 \
  $OUT/res-compiled/res.zip
# kotlin compile
CP=$SDK/platforms/android-36/android.jar:/tmp/sukma-deps/webkit-classes.jar:/tmp/sukma-deps/kotlinx-coroutines-android-1.8.1.jar:/tmp/sukma-deps/kotlinx-coroutines-core-jvm-1.8.1.jar:/tmp/sukma-deps/kotlin-stdlib-2.0.21.jar:/tmp/sukma-deps/annotation-1.8.2.jar:/tmp/sukma-deps/annotations-13.0.jar
java -Djava.net.preferIPv4Stack=true -cp ~/tools/gradle-8.14.3/lib/kotlin-compiler-embeddable-2.0.21.jar:/tmp/sukma-deps/kotlin-stdlib-2.0.21.jar:/tmp/sukma-deps/annotations-13.0.jar:/tmp/sukma-deps/kotlinx-coroutines-core-jvm-1.8.1.jar:/tmp/sukma-deps/trove4j-1.0.20200330.jar org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -classpath $CP -jvm-target 17 -no-stdlib -no-reflect \
  -d $OUT/classes $PROJ/app/src/main/java/com/fallahibagaskara/museswitcher/*.kt
echo KOTLIN_OK
# dex
$BT/d8 --min-api 26 --lib $SDK/platforms/android-36/android.jar --output $OUT/dex \
  $(find $OUT/classes -name '*.class') \
  /tmp/sukma-deps/webkit-classes.jar \
  /tmp/sukma-deps/kotlinx-coroutines-android-1.8.1.jar \
  /tmp/sukma-deps/kotlinx-coroutines-core-jvm-1.8.1.jar \
  /tmp/sukma-deps/kotlin-stdlib-2.0.21.jar
echo D8_OK
cd $OUT/dex && zip -q $OUT/unsigned.apk classes.dex
$BT/zipalign -f 4 $OUT/unsigned.apk $OUT/aligned.apk
if [ ! -f $OUT/debug.keystore ]; then
  keytool -genkeypair -keystore $OUT/debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Sukma Switcher Debug,O=sukma4dp,C=ID" >/dev/null 2>&1
fi
$BT/apksigner sign --ks $OUT/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out $OUT/SukmaSwitcher-v1.0.0.apk $OUT/aligned.apk
$BT/apksigner verify --print-certs $OUT/SukmaSwitcher-v1.0.0.apk | head -3
ls -l $OUT/SukmaSwitcher-v1.0.0.apk
