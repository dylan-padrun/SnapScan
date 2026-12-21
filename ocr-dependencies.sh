#!/usr/bin/env bash
set -euo pipefail
cache="${SNAPSCAN_BUILD_CACHE:-$HOME/.cache/snapscan}"
mkdir -p "$cache"
fetch() {
    local url="$1" file="$2" checksum="$3"
    if [[ ! -f "$cache/$file" ]]; then
        curl --fail --silent --show-error --location "$url" -o "$cache/$file.tmp"
        printf '%s  %s\n' "$checksum" "$cache/$file.tmp" | sha256sum --check --status
        mv "$cache/$file.tmp" "$cache/$file"
    fi
    printf '%s  %s\n' "$checksum" "$cache/$file" | sha256sum --check --status
}
fetch https://repo.maven.apache.org/maven2/com/rmtheis/tess-two/9.1.0/tess-two-9.1.0.aar tess.aar 99f307367539699e3fddd09e0f27f24af14655c545b7b8ccea29277266c10ad8
models=https://raw.githubusercontent.com/tesseract-ocr/tessdata/3.04.00
fetch "$models/deu.traineddata" deu.traineddata cb7eb42a7e972cec7ef904fe81825d7b547c46df684c814fdb11a930b13bca3a
fetch "$models/eng.traineddata" eng.traineddata c0515c9f1e0c79e1069fcc05c2b2f6a6841fb5e1082d695db160333c1154f06d
unzip -p "$cache/tess.aar" classes.jar > "$1/tess.jar"
unzip -q "$cache/tess.aar" 'jni/*' -d "$1"
mv "$1/jni" "$1/lib"
mkdir -p "$1/assets/tessdata"
cp "$cache/deu.traineddata" "$cache/eng.traineddata" "$1/assets/tessdata/"

fetch https://repo.maven.apache.org/maven2/com/tom-roush/pdfbox-android/2.0.27.0/pdfbox-android-2.0.27.0.aar pdfbox.aar 30277f879cfd571db2a137582c95516a0d4ea6778e945519bc58ca93d57d88c7
unzip -p "$cache/pdfbox.aar" classes.jar > "$1/pdfbox.jar"
unzip -q "$cache/pdfbox.aar" 'assets/*' -d "$1"
