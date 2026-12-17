#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
jdk="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin"
sdk="$HOME/Library/Android/sdk"
b="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-35/android.jar"
version=48
work=app/build/posters
mkdir -p "$work/dex"
classes=$(mktemp -d "$work/classes.XXXXXX")
trap 'rm -rf "$classes"' EXIT
tool="${APKTOOL_JAR:-/private/tmp/vida-apktool.jar}"
apktool() {
    "$jdk/java" -Djava.awt.headless=true -jar "$tool" "$@"
}
apktool d -f -p app/build/framework -o "$work/base" app/build/outputs/apk/debug/vida-launcher-0.34.apk
python3 posters/connect.py "$version"
python3 posters/optimize.py
python3 posters/usage.py
python3 posters/disk_hold.py
# Compile against the original USB model. The APK supplies the runtime classes.
"$jdk/javac" --release 8 -cp "$platform" -d "$work/model" app/src/main/java/ru/vida/launcher/UsbVideos.java
"$jdk/javac" --release 8 -cp "$platform:$work/model:$work/okhttp.jar:$work/okio.jar" -d "$classes" posters/*.java
"$jdk/jar" cf "$work/poster.jar" -C "$classes" .
"$jdk/java" -cp "$b/lib/d8.jar" com.android.tools.r8.D8 --lib "$platform" --min-api 23 --output "$work/dex" "$work/poster.jar" "$work/okhttp.jar" "$work/okio.jar"
apktool b -p app/build/framework "$work/base" -o "$work/base.apk"
python3 - <<'PY'
from zipfile import ZipFile
with ZipFile('app/build/posters/base.apk','a') as apk:
    apk.write('app/build/posters/dex/classes.dex','classes2.dex')
PY
"$b/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
out=app/build/outputs/apk/debug/vida-launcher-0.$version.apk
"$jdk/java" -jar "$b/lib/apksigner.jar" sign --ks app/build/manual/debug.keystore --ks-pass pass:android --out "$out" "$work/aligned.apk"
"$jdk/java" -jar "$b/lib/apksigner.jar" verify "$out"
