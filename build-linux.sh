#!/bin/sh
# Builds ytm-test.apk on Linux without the Android SDK: compiled against Robolectric's android-all (Maven Central),
# dexed with dalvik-dx, the binary manifest made by pyaxml, signed (v1 + v2) with apksig. TOOLS = the folder with the jars.
set -e
T="${TOOLS:?set TOOLS to the folder with android-all, dalvik-dx, apksig and signer/}"
AJ="$T/android-all-14-robolectric-10818077.jar"
rm -rf build && mkdir -p build/classes
python3 -c "
import pyaxml, xml.etree.ElementTree as ET
ET.register_namespace('android','http://schemas.android.com/apk/res/android')
a = pyaxml.AXML(); a.from_xml(ET.parse('AndroidManifest.xml').getroot())
open('build/AndroidManifest.xml','wb').write(a.pack())"
javac -nowarn -source 8 -target 8 -cp "$AJ" -d build/classes $(find src -name "*.java") 2>&1 | grep -v "^Picked up\|warning: \[options\]\|^[0-9] warning" || true
java -cp "$T/dalvik-dx-16.0.1.jar" com.android.dx.command.Main --dex --min-sdk-version=26 --output=build/classes.dex build/classes 2>&1 | grep -v "^Picked up" || true
# dx turns Java lambdas into invoke-custom + LambdaMetafactory, which Android does not have (crash on start): no lambdas
if grep -q LambdaMetafactory build/classes.dex; then echo "lambdas in the code: use anonymous classes"; exit 1; fi
python3 -c "
import zipfile
z = zipfile.ZipFile('build/unsigned.apk','w',zipfile.ZIP_DEFLATED)
z.write('build/AndroidManifest.xml','AndroidManifest.xml'); z.write('build/classes.dex','classes.dex'); z.close()"
[ -f release.p12 ] || keytool -genkeypair -storetype PKCS12 -keystore release.p12 -storepass android -keypass android -alias test -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=YTM test" 2>&1 | grep -v "^Picked up" || true
java --add-exports java.base/sun.security.x509=ALL-UNNAMED --add-exports java.base/sun.security.pkcs=ALL-UNNAMED --add-exports java.base/sun.security.util=ALL-UNNAMED -cp "$T/apksig-2.3.0.jar:$T/signer" Sign release.p12 build/unsigned.apk ytm-test.apk 2>&1 | grep -v "^Picked up"
