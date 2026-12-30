#!/bin/bash
# Builds and signs one app.
#   tools/build-apk.sh <project_dir> <output.apk>
# Version and SDK levels come from the project's AndroidManifest.xml.
#
# Tools: the official Android SDK if ANDROID_SDK (or ANDROID_HOME) is set, otherwise the
# Debian/Ubuntu packages:
#   apt-get install aapt apksigner zipalign dalvik-exchange google-android-platform-23-installer
#   (the platform installer needs dl.google.com; any API 23 android.jar works via ANDROID_JAR=...)
#
# Signing key: FIRECRIC_KEYSTORE, or ~/.firecric/release.jks (made on first use). KEEP IT. Android
# only lets a new version replace an installed one if both were signed with the same key.
set -euo pipefail

ROOT=$(cd "$1" && pwd)
OUT=$(realpath -m "$2")
cd "$ROOT"
attr() { sed -n "s/.*android:$1=\"\([^\"]*\)\".*/\1/p" AndroidManifest.xml | head -1; }
MIN=$(attr minSdkVersion); TGT=$(attr targetSdkVersion); CODE=$(attr versionCode); NAME=$(attr versionName)
echo "== $(basename "$ROOT") $NAME ($CODE), Android API $MIN to $TGT =="

SDK=${ANDROID_SDK:-${ANDROID_HOME:-}}
if [ -n "$SDK" ] && [ -d "$SDK/build-tools" ]; then
    BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
    AAPT2=$BT/aapt2 ZIPALIGN=$BT/zipalign SIGNER=$BT/apksigner
    JAR=${ANDROID_JAR:-$(ls "$SDK"/platforms/android-*/android.jar | sort -V | head -1)}
else
    BT=
    AAPT2=$(command -v aapt2) ZIPALIGN=$(command -v zipalign) SIGNER=$(command -v apksigner)
    JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
fi
[ -f "$JAR" ] || { echo "No android.jar at $JAR; set ANDROID_JAR"; exit 1; }
[ -f assets/fonts/Inter-Bold.ttf ] || bash "$(dirname "$ROOT")/tools/get_fonts.sh"

rm -rf build && mkdir -p build/flat build/gen build/classes build/dex "$(dirname "$OUT")"
"$AAPT2" compile --dir res -o build/flat/
"$AAPT2" link -o build/unsigned.apk -I "$JAR" --manifest AndroidManifest.xml --java build/gen \
    --min-sdk-version "$MIN" --target-sdk-version "$TGT" --version-code "$CODE" --version-name "$NAME" \
    -0 ogg -0 bin -0 mdl -A assets build/flat/*
javac --release 8 -Xlint:-options -cp "$JAR" -d build/classes $(find src build/gen -name '*.java')
if [ -n "$BT" ]; then
    "$BT/d8" --release --min-api "$MIN" --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
else
    dalvik-exchange --dex --output=build/dex/classes.dex build/classes
fi
(cd build/dex && zip -q ../unsigned.apk classes.dex)
"$ZIPALIGN" -f 4 build/unsigned.apk build/aligned.apk

KEY=${FIRECRIC_KEYSTORE:-$HOME/.firecric/release.jks}
if [ ! -f "$KEY" ]; then
    mkdir -p "$(dirname "$KEY")"
    (umask 077; head -c 24 /dev/urandom | base64 | tr -d '/+=\n' > "${KEY%.jks}.pass")
    keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -alias firecric -keyalg RSA -keysize 2048 -validity 20000 \
        -storepass:file "${KEY%.jks}.pass" -dname "CN=FireCric" >/dev/null 2>&1
    echo "** New signing key made at $KEY. Back it up with its .pass file: updates need the same key. **"
fi
"$SIGNER" sign --ks "$KEY" --ks-key-alias firecric --ks-pass "file:${KEY%.jks}.pass" --out "$OUT" build/aligned.apk
rm -f "$OUT.idsig"
"$SIGNER" verify --min-sdk-version "$MIN" "$OUT"
"$ZIPALIGN" -c 4 "$OUT"
rm -rf build
ls -la "$OUT"
