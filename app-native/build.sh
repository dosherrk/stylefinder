#!/bin/bash
# Сборка нативного StyleSense без Gradle.
set -e
cd "$(dirname "$0")"

SDK=${ANDROID_SDK_ROOT:-/home/user/.cache/sdk}
BT=$SDK/build-tools/34.0.0
PLATFORM=$SDK/platforms/android-34/android.jar

VC=${1:-35}
VN=${2:-2.7.6}

BUILD=build
rm -rf $BUILD
mkdir -p $BUILD/classes $BUILD/gen $BUILD/dex

echo ">> версия $VN ($VC)"

sed -e "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$VC\"/" \
    -e "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VN\"/" \
    AndroidManifest.xml > $BUILD/AndroidManifest.xml

echo ">> aapt2"
$BT/aapt2 compile --dir res -o $BUILD/res.zip
$BT/aapt2 link \
  -o $BUILD/base.apk \
  -I $PLATFORM \
  --manifest $BUILD/AndroidManifest.xml \
  --min-sdk-version 23 --target-sdk-version 34 \
  -A assets \
  --java $BUILD/gen \
  $BUILD/res.zip

echo ">> javac"
find src $BUILD/gen -name '*.java' > $BUILD/sources.txt
javac -source 8 -target 8 -nowarn -encoding UTF-8 -Xlint:-options \
  -classpath $PLATFORM \
  -d $BUILD/classes \
  @$BUILD/sources.txt

echo ">> d8"
find $BUILD/classes -name '*.class' > $BUILD/classes.txt
$BT/d8 --release --min-api 23 --lib $PLATFORM \
  --output $BUILD/dex \
  @$BUILD/classes.txt

echo ">> pack"
(cd $BUILD/dex && zip -q -j ../base.apk classes.dex)

echo ">> zipalign + sign"
$BT/zipalign -f -p 4 $BUILD/base.apk $BUILD/aligned.apk
KS=${KS_PATH:-keystore/stylesense-release-v2.jks}
KS_ALIAS=${KS_ALIAS:-stylesense-release-v2}
if [ ! -f "$KS" ]; then
  echo "!! signing keystore not found: $KS" >&2
  exit 1
fi
if [ -z "${KS_PASS:-}" ]; then
  echo "!! set KS_PASS in the environment (do not store it in source)" >&2
  exit 1
fi
KS_KEY_PASS=${KS_KEY_PASS:-$KS_PASS}
if [ -z "$KS_KEY_PASS" ]; then
  echo "!! set KS_KEY_PASS in the environment or use the same value as KS_PASS" >&2
  exit 1
fi
$BT/apksigner -JXmx256M -JXX:+UseSerialGC sign \
  --ks "$KS" --ks-key-alias "$KS_ALIAS" --ks-pass env:KS_PASS --key-pass env:KS_KEY_PASS \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out $BUILD/stylesense.apk $BUILD/aligned.apk

$BT/apksigner verify --print-certs $BUILD/stylesense.apk | head -3
$BT/aapt2 dump badging $BUILD/stylesense.apk | head -2
ls -la $BUILD/stylesense.apk
