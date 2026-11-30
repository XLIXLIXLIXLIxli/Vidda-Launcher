#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
sdk="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
jdk="${VIDA_JDK:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
build_tools="$sdk/build-tools/36.0.0"
platform="${VIDA_ANDROID_JAR:-$sdk/platforms/android-35/android.jar}"
work="anime/build/manual"
output="anime/build/outputs/apk/debug/vida-anime-0.8.apk"
mkdir -p "$work/generated" "$work/classes" "$work/dex" "$(dirname "$output")"
python3 - <<'PY'
from pathlib import Path
source = Path('anime/src/main/AndroidManifest.xml').read_text()
source = source.replace('<manifest ', '<manifest package="ru.vida.anime" android:versionCode="8" android:versionName="0.8" ', 1)
source = source.replace('<application ', '<uses-sdk android:minSdkVersion="23" android:targetSdkVersion="35"/><application android:debuggable="true" ', 1)
Path('anime/build/manual/AndroidManifest.xml').write_text(source)
PY
"$build_tools/aapt2" compile --dir anime/src/main/res -o "$work/resources.zip"
"$build_tools/aapt2" link -o "$work/base.apk" --java "$work/generated" --manifest "$work/AndroidManifest.xml" -I "$platform" "$work/resources.zip"
"$jdk/bin/javac" --release 8 -classpath "$platform:anime/libs/*" -d "$work/classes" anime/src/main/java/ru/vida/anime/*.java "$work/generated/ru/vida/anime/R.java"
"$jdk/bin/jar" cf "$work/classes.jar" -C "$work/classes" .
"$jdk/bin/java" -cp "$build_tools/lib/d8.jar" com.android.tools.r8.D8 --lib "$platform" --min-api 23 --output "$work/dex" "$work/classes.jar" anime/libs/*.jar
python3 - <<'PY'
from zipfile import ZipFile
from pathlib import Path
with ZipFile('anime/build/manual/base.apk', 'a') as apk:
    for dex in Path('anime/build/manual/dex').glob('*.dex'):
        apk.write(dex, dex.name)
PY
"$build_tools/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
if [ ! -f "$work/debug.keystore" ]; then
    "$jdk/bin/keytool" -genkeypair -keystore "$work/debug.keystore" -storepass android -keypass android -alias androiddebugkey -dname 'CN=Android Debug,O=Android,C=US' -keyalg RSA -validity 10000
fi
"$jdk/bin/java" -jar "$build_tools/lib/apksigner.jar" sign --ks "$work/debug.keystore" --ks-pass pass:android --out "$output" "$work/aligned.apk"
"$jdk/bin/java" -jar "$build_tools/lib/apksigner.jar" verify "$output"
echo "$output"
