#!/usr/bin/env bash
# Offline APK assembly when a Gradle dependency cache is unavailable.
# Requires Android SDK Platform 36, Android Build Tools 36.0.0, Kotlin 2.1.21, a JDK and zip.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to your SDK root}"
: "${KOTLIN_HOME:?Set KOTLIN_HOME to the unpacked Kotlin compiler}"
export PATH="$ANDROID_HOME/build-tools/36.0.0:$KOTLIN_HOME/bin:$PATH"
platform="$ANDROID_HOME/platforms/android-36/android.jar"
mkdir -p build
artifacts="$PWD/build"
out=$(mktemp -d "$artifacts/edge.XXXXXXXX")
trap 'rm -rf "$out"' EXIT
mkdir -p "$out"/{generated,classes,dex}
aapt2 compile --dir app/src/main/res -o "$out/res.zip"
extra=()
name=JISR_Edge_Arc
case "${1:-}" in
  --github|--preview)
    # Keep --preview as a local build alias for existing scripts.
    extra=(--rename-manifest-package com.jisrstudio.edgearc.preview082)
    name=JISR_Edge_Arc_1.0.0
    if [[ $1 == --preview ]]; then name=${name}_local; fi
    ;;
  "") ;;
  *) echo "Usage: $0 [--github|--preview]" >&2; exit 2 ;;
esac
sed 's/<manifest /<manifest package="com.jisrstudio.edgearc" android:versionCode="16" android:versionName="1.0.0" /' \
  app/src/main/AndroidManifest.xml > "$out/AndroidManifest.xml"
aapt2 link -I "$platform" --manifest "$out/AndroidManifest.xml" --min-sdk-version 31 \
  --target-sdk-version 36 --java "$out/generated" -o "$out/unsigned.apk" "$out/res.zip" "${extra[@]}"
java com.sun.tools.javac.Main -source 17 -target 17 -d "$out/classes" \
  "$out/generated/com/jisrstudio/edgearc/R.java"
kotlinc -jvm-target 17 -classpath "$platform:$out/classes" \
  app/src/main/java/com/jisrstudio/edgearc/*.kt -d "$out/kclasses"
(cd "$out/classes" && zip -qr "$out/code.jar" .)
(cd "$out/kclasses" && zip -qr "$out/code.jar" .)
d8 --lib "$platform" --classpath "$KOTLIN_HOME/lib/annotations-13.0.jar" --min-api 31 \
  --output "$out/dex" "$out/code.jar" "$KOTLIN_HOME/lib/kotlin-stdlib.jar"
(cd "$out/dex" && zip -0q ../unsigned.apk classes*.dex)
zipalign -f -p 4 "$out/unsigned.apk" "$out/aligned.apk"
apk="$artifacts/$name.apk"
if [[ ${1:-} == --github ]]; then
  # Never generate a replacement signing key for in-place updates.
  : "${EDGE_ARC_KEYSTORE:?Set EDGE_ARC_KEYSTORE to the existing GitHub signing key}"
  : "${EDGE_ARC_STORE_PASS:?Supply the keystore password in the environment}"
  apksigner sign --ks "$EDGE_ARC_KEYSTORE" --ks-pass env:EDGE_ARC_STORE_PASS \
    --out "$apk" "$out/aligned.apk"
else
  # Local builds have their own test certificate. Keep it outside the project.
  key="${ANDROID_USER_HOME:-$HOME/.android}/edge-arc-local.keystore"
  if [[ ! -f "$key" ]]; then
    mkdir -p "$(dirname "$key")"
    (umask 077
     keytool -genkeypair -keystore "$key" -storepass android -alias androiddebugkey -keypass android \
      -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Android Debug,O=Android,C=US')
  fi
  apksigner sign --ks "$key" --ks-pass pass:android --out "$apk" "$out/aligned.apk"
fi
apksigner verify --verbose "$apk"
zipalign -c 4 "$apk"
printf 'Created %s\n' "$apk"
