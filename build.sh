#!/bin/sh
# Builds ytm-test.apk with the Android SDK's build tools (no Gradle). SDK and JDK paths: Windows defaults.
S="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"; BT="$S/build-tools/36.0.0"; AJ="$S/platforms/android-34/android.jar"
JB="${JAVA_BIN:-/c/Program Files/Android/Android Studio/jbr/bin}"
rm -rf build && mkdir -p build/classes build/dex
"$BT/aapt2.exe" link -o build/base.apk --manifest AndroidManifest.xml -I "$AJ"
"$JB/javac.exe" -source 11 -target 11 -nowarn -cp "$AJ" -d build/classes $(find src -name "*.java")
"$BT/d8.bat" --lib "$AJ" --min-api 26 --output build/dex $(find build/classes -name "*.class")
python -c "import shutil,zipfile;shutil.copy('build/base.apk','build/unsigned.apk');z=zipfile.ZipFile('build/unsigned.apk','a',zipfile.ZIP_DEFLATED);z.write('build/dex/classes.dex','classes.dex');z.close()"
"$BT/zipalign.exe" -f 4 build/unsigned.apk build/aligned.apk
[ -f debug.keystore ] || "$JB/keytool.exe" -genkeypair -keystore debug.keystore -storepass android -keypass android -alias test -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=YTM test"
"$BT/apksigner.bat" sign --ks debug.keystore --ks-pass pass:android --ks-key-alias test --out ytm-test.apk build/aligned.apk
