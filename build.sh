#!/usr/bin/env bash
# Build Today Sign VPN APK (no Gradle; aapt2/javac/d8 like previous apps).
set -euo pipefail
cd "$(dirname "$0")"
KS_PASS="${TODAYSIGN_VPN_KS_PASS:?Set TODAYSIGN_VPN_KS_PASS to the release keystore password}"
export JAVA_HOME="$HOME/workspace/tools/android/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$HOME/workspace/tools/android/sdk"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
SRC=app/src/main/java/cv/todaysign/vpn
rm -rf build && mkdir -p build/classes build/dex build/apk/lib/arm64-v8a build/apk/lib/armeabi-v7a build/apk/assets
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
mkdir -p build/gen
"$BT/aapt2" link -o build/base.apk -I "$ANDROID_JAR" --manifest app/src/main/AndroidManifest.xml build/res.zip --min-sdk-version 26 --target-sdk-version 34 --java build/gen
javac -encoding UTF-8 -source 8 -target 8 -classpath "$ANDROID_JAR:libs/aar/classes.jar:libs/jars/zxing-core.jar" -d build/classes "$SRC"/*.java build/gen/cv/todaysign/vpn/R.java
# build-tools 34 d8 crashes on gomobile classes.jar; use newer D8 from cmdline-tools
java -cp "$SDK/cmdline-tools/latest/lib/r8.jar" com.android.tools.r8.D8 --lib "$ANDROID_JAR" --min-api 26 --output build/dex build/classes/cv/todaysign/vpn/*.class libs/aar/classes.jar libs/jars/zxing-core.jar
cp libs/aar/jni/arm64-v8a/libgojni.so build/apk/lib/arm64-v8a/
cp libs/aar/jni/armeabi-v7a/libgojni.so build/apk/lib/armeabi-v7a/
cp libs/dns/arm64-v8a/libdnstunnel.so libs/dns/arm64-v8a/libcotten.so libs/dns/arm64-v8a/libsoar.so build/apk/lib/arm64-v8a/
cp libs/dns/armeabi-v7a/libdnstunnel.so libs/dns/armeabi-v7a/libcotten.so libs/dns/armeabi-v7a/libsoar.so build/apk/lib/armeabi-v7a/
cp libs/aar/assets/geoip.dat libs/aar/assets/geosite.dat build/apk/assets/
cp app/src/main/assets/earth.jpg build/apk/assets/
cp build/base.apk build/unsigned.apk
cd build/dex && zip -q ../unsigned.apk classes*.dex && cd ../..
cd build/apk && zip -q -r ../unsigned.apk lib assets -x 'lib/*/libdnstunnel.so' -x 'lib/*/libcotten.so' -x 'lib/*/libsoar.so' && zip -q -0 ../unsigned.apk lib/arm64-v8a/libdnstunnel.so lib/armeabi-v7a/libdnstunnel.so lib/arm64-v8a/libcotten.so lib/armeabi-v7a/libcotten.so lib/arm64-v8a/libsoar.so lib/armeabi-v7a/libsoar.so && cd ../..
"$BT/zipalign" -p -f 4 build/unsigned.apk build/aligned.apk
if [ ! -f release.keystore ]; then
  keytool -genkeypair -keystore release.keystore -alias todaysignvpn -keyalg RSA -keysize 2048 -validity 10000 -storepass "$KS_PASS" -keypass "$KS_PASS" -dname "CN=Ehsan Asekhi, O=Today Sign, C=IR" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks release.keystore --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out todaysign-vpn.apk build/aligned.apk
"$BT/apksigner" verify --verbose todaysign-vpn.apk | head -n 3
ls -lh todaysign-vpn.apk
