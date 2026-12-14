#!/bin/bash
# Build Asianco CAD APK (no Gradle). Needs: aapt2, dalvik-exchange (dx), apksigner, zipalign, JDK.
set -e
cd "$(dirname "$0")"
SDK=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -f ../DWG-ASIANCO.apk; rm -rf build && mkdir -p build/res build/classes build/dex build/apk/assets/www
cp -r ../index.html ../lib ../wasm build/apk/assets/www/
aapt2 compile --dir res -o build/res/res.zip
aapt2 link -I "$SDK" --manifest AndroidManifest.xml -o build/base.apk build/res/res.zip --auto-add-overlay --java build/gen -A build/apk/assets -0 wasm
javac -source 8 -target 8 -bootclasspath "$SDK" -classpath "$SDK" -d build/classes build/gen/vn/asianco/cad/R.java src/vn/asianco/cad/*.java -Xlint:-options
dalvik-exchange --dex --output=build/dex/classes.dex build/classes
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
zipalign -f -p 4 build/unsigned.apk build/aligned.apk
[ -f asianco.keystore ] || keytool -genkeypair -keystore asianco.keystore -storepass asianco123 -keypass asianco123 -alias asianco -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Asianco CAD, O=CONG TY TNHH ASIANCO, L=Da Nang, C=VN" 2>/dev/null
apksigner sign --ks asianco.keystore --ks-pass pass:asianco123 --key-pass pass:asianco123 --ks-key-alias asianco --out ../DWG-ASIANCO.apk build/aligned.apk
apksigner verify -v ../DWG-ASIANCO.apk | head -4
ls -la ../DWG-ASIANCO.apk
