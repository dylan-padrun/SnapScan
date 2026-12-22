#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
version=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
output="SnapScan-v${version:?Missing versionName}.apk"
sdk=${ANDROID_HOME:?Set ANDROID_HOME}
platform="$sdk/platforms/android-35/android.jar"
export PATH="$sdk/build-tools/35.0.0:$PATH"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/classes"
bash ocr-dependencies.sh "$work"
mkdir "$work/assets/licenses"
cp licenses/*.txt "$work/assets/licenses/"
cp THIRD_PARTY_NOTICES.md PRIVACY.md "$work/assets/"
aapt2 compile --dir res -o "$work/resources.zip"
aapt2 link -A "$work/assets" --java "$work" -I "$platform" --manifest AndroidManifest.xml -o "$work/base.apk" "$work/resources.zip"
javac -encoding UTF-8 --release 8 -classpath "$platform:$work/tess.jar:$work/pdfbox.jar" -d "$work/classes" src/de/privat/fotopdf/*.java "$work/de/privat/fotopdf/R.java"
d8 --lib "$platform" --min-api 28 --output "$work" "$work"/classes/de/privat/fotopdf/*.class "$work/tess.jar" "$work/pdfbox.jar"
jar uf "$work/base.apk" -C "$work" classes.dex
(cd "$work" && zip -q -0 -r base.apk lib)
zipalign -P 16 -f 4 "$work/base.apk" "$work/aligned.apk"
key="$HOME/.android/fotopdf-test.jks"
if [[ ! -f "$key" ]]; then
    mkdir -p "$HOME/.android"
    keytool -genkeypair -keystore "$key" -storepass android -keypass android -alias debug -keyalg RSA -validity 10000 -dname "CN=Foto PDF Test"
fi
apksigner sign --ks "$key" --ks-pass pass:android --v4-signing-enabled false --out "$output" "$work/aligned.apk"
apksigner verify --verbose "$output"
aapt2 dump badging "$output"
