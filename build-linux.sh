#!/bin/sh
# Builds ytm-test.apk on Linux without the Android SDK: compiled against Robolectric's android-all (Maven Central),
# lambdas turned into classes by Retrolambda (run on Java 8: JAVA8, against android-all 10, whose classes Java 8 reads),
# dexed with dalvik-dx, the binary manifest made by pyaxml, signed (v1 + v2) with apksig. TOOLS = the folder with the jars.
set -e
T="${TOOLS:?set TOOLS to the folder with android-all, dalvik-dx, apksig and signer/}"
AJ="$T/android-all-14-robolectric-10818077.jar"
rm -rf build && mkdir -p build/classes
# 1.9.0: the resources (res/: the accessibility service's config, its description) by aapt (Debian's package), against
# android-all's own framework resources; the manifest's @xml/... references get their ids from it
printf '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="ro.adrian.ytmtest"/>' > build/AndroidManifest.xml
aapt package -f -M build/AndroidManifest.xml -S res -I "$AJ" -F build/res.apk
aapt dump resources build/res.apk | sed -n 's/.*spec resource 0x\([0-9a-f]*\) ro.adrian.ytmtest:\([a-z]*\/[A-Za-z0-9_]*\):.*/@\2 \1/p' > build/res.ids
rm build/AndroidManifest.xml
python3 -c "
import pyaxml, xml.etree.ElementTree as ET
ET.register_namespace('android','http://schemas.android.com/apk/res/android')
# Android reads android: attributes in resource-id order and skips any out of order (0.3.2 lost label and permission)
IDS = {'label': 0x1010001, 'name': 0x1010003, 'permission': 0x1010006, 'exported': 0x1010010, 'minSdkVersion': 0x101020c,
       'versionCode': 0x101021b, 'versionName': 0x101021c, 'targetSdkVersion': 0x1010270, 'allowBackup': 0x1010280,
       'theme': 0x1010000, 'taskAffinity': 0x1010012, 'excludeFromRecents': 0x1010017, 'scheme': 0x1010027, 'host': 0x1010028, 'noHistory': 0x101022d, 'windowSoftInputMode': 0x101022b, 'foregroundServiceType': 0x1010599, 'mimeType': 0x1010026, 'resource': 0x1010025}
A = '{http://schemas.android.com/apk/res/android}'
root = ET.parse('AndroidManifest.xml').getroot()
# values aapt2 would turn into numbers and references (as text Android refuses the package: 1.7.0's first build)
VAL = {'theme': {'@android:style/Theme.Material.NoActionBar': '@android:0103022E', '@android:style/Theme.Translucent.NoTitleBar': '@android:01030010'},
       'windowSoftInputMode': {'adjustResize': '0x10'}}
FGS = {'dataSync': 1, 'mediaPlayback': 2, 'phoneCall': 4, 'location': 8, 'connectedDevice': 0x10, 'mediaProjection': 0x20, 'camera': 0x40, 'microphone': 0x80}
RES = dict(l.split() for l in open('build/res.ids') if l.strip())
for e in root.iter():
    for k, v in list(e.attrib.items()):
        n = k[len(A):] if k.startswith(A) else None
        if n == 'resource':
            if v not in RES: raise SystemExit('no resource ' + v + ' in res/')
            e.set(k, '@' + RES[v].upper()); continue
        if n == 'foregroundServiceType': e.set(k, hex(sum(FGS[x] for x in v.split('|'))))
        elif n in VAL:
            if v not in VAL[n]: raise SystemExit('add android:' + n + '=' + v + ' to build-linux.sh')
            e.set(k, VAL[n][v])
for e in root.iter():
    for k in e.attrib:
        if k.startswith(A) and k[len(A):] not in IDS: raise SystemExit('add the resource id of android:' + k[len(A):] + ' to build-linux.sh')
    items = sorted(e.attrib.items(), key=lambda kv: IDS[kv[0][len(A):]] if kv[0].startswith(A) else 0)
    e.attrib.clear(); e.attrib.update(items)
a = pyaxml.AXML(); a.from_xml(root)
open('build/AndroidManifest.xml','wb').write(a.pack())"
javac -nowarn -source 8 -target 8 -cp "$AJ" -d build/classes $(find src -name "*.java") 2>&1 | grep -v "^Picked up\|warning: \[options\]\|^[0-9] warning" || true
"${JAVA8:-/usr/lib/jvm/java-8-openjdk-amd64}/bin/java" -Dretrolambda.inputDir=build/classes -Dretrolambda.classpath="build/classes:$T/android-all-10-robolectric-5803371.jar" -Dretrolambda.defaultMethods=true -jar "$T/retrolambda.jar" 2>&1 | grep -v "^Picked up" | tail -3
java -cp "$T/dalvik-dx-16.0.1.jar" com.android.dx.command.Main --dex --min-sdk-version=26 --output=build/classes.dex build/classes 2>&1 | grep -v "^Picked up" || true
# dx turns Java lambdas into invoke-custom + LambdaMetafactory, which Android does not have (crash on start): no lambdas
if grep -q LambdaMetafactory build/classes.dex; then echo "lambdas in the code: use anonymous classes"; exit 1; fi
python3 -c "
import zipfile
z = zipfile.ZipFile('build/unsigned.apk','w',zipfile.ZIP_DEFLATED)
z.write('build/AndroidManifest.xml','AndroidManifest.xml'); z.write('build/classes.dex','classes.dex')
r = zipfile.ZipFile('build/res.apk')
for n in r.namelist():
    if n.startswith('res/'): z.writestr(n, r.read(n))
# resources.arsc: stored and 4-byte aligned (Android refuses it otherwise for targetSdk 30+)
data = r.read('resources.arsc')
i = zipfile.ZipInfo('resources.arsc', (1980, 1, 1, 0, 0, 0)); i.compress_type = zipfile.ZIP_STORED
pad = (4 - (z.fp.tell() + 30 + len(i.filename)) % 4) % 4
i.extra = b'\\0' * pad
z.writestr(i, data)
z.close()"
[ -f release.p12 ] || keytool -genkeypair -storetype PKCS12 -keystore release.p12 -storepass android -keypass android -alias test -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=YTM test" 2>&1 | grep -v "^Picked up" || true
java --add-exports java.base/sun.security.x509=ALL-UNNAMED --add-exports java.base/sun.security.pkcs=ALL-UNNAMED --add-exports java.base/sun.security.util=ALL-UNNAMED -cp "$T/apksig-2.3.0.jar:$T/signer" Sign release.p12 build/unsigned.apk ytm-test.apk 2>&1 | grep -v "^Picked up"
