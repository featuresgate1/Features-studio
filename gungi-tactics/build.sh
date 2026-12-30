#!/usr/bin/env bash
# Build a signed APK without requiring Gradle or network access.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to platform android.jar}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to your Android build-tools directory}"
: "${ECJ_JAR:?Set ECJ_JAR to the Eclipse compiler jar}"
mkdir -p build/classes build/dex
"$BUILD_TOOLS/aapt2" compile --dir app/src/main/res -o build/res.zip
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest app/src/main/AndroidManifest.xml -A app/src/main/assets -o build/base.apk build/res.zip
java -jar "$ECJ_JAR" -source 1.8 -target 1.8 -encoding UTF-8 -classpath "$ANDROID_JAR" -d build/classes app/src/main/java/com/features/towertactics/MainActivity.java
"$BUILD_TOOLS/d8" --min-api 23 --lib "$ANDROID_JAR" --output build/dex $(find build/classes -name '*.class' -type f)
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q -X ../unsigned.apk classes.dex)
"$BUILD_TOOLS/zipalign" -f 4 build/unsigned.apk build/aligned.apk
if [ ! -f build/debug.keystore ]; then
 keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android -alias game -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Gungi Tactics Test" -noprompt
fi
"$BUILD_TOOLS/apksigner" sign --ks build/debug.keystore --ks-pass pass:android --key-pass pass:android --out build/Gungi-Tactics-v0.2.0.apk build/aligned.apk
"$BUILD_TOOLS/apksigner" verify --verbose build/Gungi-Tactics-v0.2.0.apk
"$BUILD_TOOLS/aapt2" dump badging build/Gungi-Tactics-v0.2.0.apk
