#!/bin/bash
# MABA App Store — manual release build (Gradle daemon ke bagair).
#
# Ye script APK ko seedha Android build-tools se banati hai:
#   aapt2 compile/link  ->  javac  ->  d8 (dex)  ->  zipalign  ->  apksigner
# Gradle project (build.gradle) bhi maujood hai — normal machine par
# `./gradlew assembleRelease` bhi chal sakta hai (wahi sources use hoti hain).
#
# Zaroori env vars:
#   ANDROID_HOME            (default: ~/workspace/android-sdk)
#   JAVA_HOME               (JDK 17)
#   MABA_KEYSTORE_PASSWORD  (keystore ka password)
#   MABA_KEY_PASSWORD       (key ka password)
# Output: app/build/outputs/apk/release/app-release.apk
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_HOME="${ANDROID_HOME:-$HOME/workspace/android-sdk}"
BT="$ANDROID_HOME/build-tools/34.0.0"
PLATFORM="$ANDROID_HOME/platforms/android-34/android.jar"
OUT="build/manual"
GEN="$OUT/gen"
CLASSES="$OUT/classes"
DEX="$OUT/dex"

for tool in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner"; do
  [ -x "$tool" ] || { echo "NAHI MILA: $tool"; exit 1; }
done
[ -f "$PLATFORM" ] || { echo "NAHI MILA: $PLATFORM"; exit 1; }
[ -f "keystore/maba-app-store-release.keystore" ] || { echo "Keystore nahi mili: keystore/maba-app-store-release.keystore"; exit 1; }
: "${MABA_KEYSTORE_PASSWORD:?MABA_KEYSTORE_PASSWORD env var set karo}"
: "${MABA_KEY_PASSWORD:?MABA_KEY_PASSWORD env var set karo}"

rm -rf "$OUT"
mkdir -p "$GEN" "$CLASSES" "$DEX" app/build/outputs/apk/release

echo "== 1. aapt2 compile (resources) =="
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/compiled.zip"

echo "== 2. aapt2 link (APK, unsigned) =="
# aapt2 ko manifest mein package attribute chahiye hota hai (Gradle ye
# namespace se khud inject karta hai) — temp copy mein daalo.
sed 's|<manifest xmlns:android="http://schemas.android.com/apk/res/android">|<manifest xmlns:android="http://schemas.android.com/apk/res/android"\n    package="com.maba.appstore">|' \
  app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/app-unsigned.apk" \
  --manifest "$OUT/AndroidManifest.xml" \
  -I "$PLATFORM" \
  --auto-add-overlay \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0.0 \
  --java "$GEN" \
  -R "$OUT/compiled.zip"

echo "== 3. javac (R.java + MainActivity) =="
javac -encoding UTF-8 -source 8 -target 8 -nowarn \
  -cp "$PLATFORM" -d "$CLASSES" \
  "$GEN/com/maba/appstore/R.java" \
  app/src/main/java/com/maba/appstore/MainActivity.java

echo "== 4. d8 (dex) =="
(cd "$CLASSES" && jar --create --file ../classes.jar .)
"$BT/d8" --release --min-api 24 --lib "$PLATFORM" \
  --output "$DEX" "$OUT/classes.jar"

echo "== 5. classes.dex APK mein daalo =="
python3 - "$OUT/app-unsigned.apk" "$DEX/classes.dex" <<'EOF'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_STORED) as z:
    z.write(dex, 'classes.dex')
print("classes.dex added")
EOF

echo "== 6. zipalign =="
"$BT/zipalign" -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "== 7. apksigner sign (release keystore) =="
"$BT/apksigner" sign \
  --ks keystore/maba-app-store-release.keystore \
  --ks-key-alias maba \
  --ks-pass "env:MABA_KEYSTORE_PASSWORD" \
  --key-pass "env:MABA_KEY_PASSWORD" \
  --out app/build/outputs/apk/release/app-release.apk \
  "$OUT/app-aligned.apk"

echo "== 8. verify =="
"$BT/apksigner" verify --print-certs app/build/outputs/apk/release/app-release.apk
"$BT/aapt2" dump badging app/build/outputs/apk/release/app-release.apk || true
ls -la app/build/outputs/apk/release/app-release.apk
echo "BUILD OK: app/build/outputs/apk/release/app-release.apk"
