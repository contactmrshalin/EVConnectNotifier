#!/usr/bin/env bash

set -euo pipefail

project_dir="$(cd "$(dirname "$0")" && pwd)"
sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
build_tools="$sdk_root/build-tools/35.0.0"
platform_jar="$sdk_root/platforms/android-35/android.jar"
java_home="${JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
build_dir="$project_dir/app/build/direct"
keystore="${DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}"

for tool in aapt2 d8 zipalign apksigner; do
    if [[ ! -x "$build_tools/$tool" ]]; then
        printf 'Missing %s. Install with: sdkmanager "build-tools;35.0.0"\n' "$tool" >&2
        exit 1
    fi
done
if [[ ! -f "$platform_jar" ]]; then
    printf 'Missing Android 35 platform. Install with: sdkmanager "platforms;android-35"\n' >&2
    exit 1
fi

mkdir -p "$build_dir/classes" "$build_dir/dex" "$build_dir/generated"
"$build_tools/aapt2" compile --dir "$project_dir/app/src/main/res" -o "$build_dir/resources.zip"
"$build_tools/aapt2" link --manifest "$project_dir/app/src/main/AndroidManifest.xml" \
    -I "$platform_jar" --min-sdk-version 26 --target-sdk-version 34 \
    --version-code 1 --version-name 1.0 --java "$build_dir/generated" \
    -o "$build_dir/unsigned.apk" "$build_dir/resources.zip"
"$java_home/bin/javac" --release 17 -cp "$platform_jar" -d "$build_dir/classes" \
    "$project_dir"/app/src/main/java/com/local/evconnect/notifier/*.java \
    "$build_dir/generated/com/local/evconnect/notifier/R.java"
"$java_home/bin/jar" cf "$build_dir/classes.jar" -C "$build_dir/classes" .
JAVA_HOME="$java_home" "$build_tools/d8" --min-api 26 --lib "$platform_jar" \
    --output "$build_dir/dex" "$build_dir/classes.jar"

cp "$build_dir/unsigned.apk" "$build_dir/unaligned.apk"
zip -q -0 -j "$build_dir/unaligned.apk" "$build_dir/dex/classes.dex"
"$build_tools/zipalign" -f 4 "$build_dir/unaligned.apk" "$build_dir/aligned.apk"

if [[ ! -f "$keystore" ]]; then
    mkdir -p "$(dirname "$keystore")"
    "$java_home/bin/keytool" -genkeypair -keystore "$keystore" -alias androiddebugkey \
        -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US"
fi
"$build_tools/apksigner" sign --ks "$keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android \
    --out "$build_dir/evconnect-debug.apk" "$build_dir/aligned.apk"
"$build_tools/apksigner" verify --verbose "$build_dir/evconnect-debug.apk"
printf 'Debug APK: %s\n' "$build_dir/evconnect-debug.apk"