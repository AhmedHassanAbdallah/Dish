#!/usr/bin/env bash
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:-$HOME/sdk}"
BT="${BUILD_TOOLS_DIR:-$ANDROID_HOME/build-tools/36.1.0}"
AJ="${ANDROID_JAR:-$ANDROID_HOME/platforms/android-36/android.jar}"
OUT_VERSION="${1:-$(cat "$(dirname "$0")/VERSION")}"
KEYSTORE="${KEYSTORE:-$HOME/release-key.jks}"
KEY_ALIAS="${KEY_ALIAS:-k}"
KEYSTORE_PASSWORD="${KEYSTORE_PASSWORD:?Set KEYSTORE_PASSWORD to your private keystore password}"
KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"

cd "$(dirname "$0")"
if ! grep -q "android:versionCode=\"$OUT_VERSION\"" AndroidManifest.xml; then
  echo "AndroidManifest.xml versionCode does not match $OUT_VERSION (VERSION file). Align them first." >&2
  exit 1
fi
rm -rf build
mkdir -p build/cls build/dex
javac --release 8 -encoding UTF-8 -Xlint:-options -cp "$AJ" -d build/cls src/com/ezaza/sunedit/*.java
"$BT/d8" --release --min-api 23 --lib "$AJ" --output build/dex $(find build/cls -name '*.class')
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml -A assets build/res.zip --min-sdk-version 23 --target-sdk-version 36
cd build
cp base.apk app.apk
cp dex/classes.dex .
zip -q app.apk classes.dex
"$BT/zipalign" -f 4 app.apk aligned.apk
if [ ! -f "$KEYSTORE" ]; then
  echo "Keystore not found: $KEYSTORE" >&2
  exit 1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass "pass:$KEYSTORE_PASSWORD" --key-pass "pass:$KEY_PASSWORD" --out "SunplusEditor-v$OUT_VERSION.apk" aligned.apk
"$BT/apksigner" verify "SunplusEditor-v$OUT_VERSION.apk"
ls -la "SunplusEditor-v$OUT_VERSION.apk"
