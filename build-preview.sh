#!/usr/bin/env bash
# Separate app ID and provider for testing alongside an older, differently signed APK.
set -euo pipefail
cd "$(dirname "$0")"
output="$PWD/SnapScan-1.0-Midnight.apk"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp -r res src licenses build.sh ocr-dependencies.sh AndroidManifest.xml "$work/"
cd "$work"
sed -i 's/de\.privat\.fotopdf/de.privat.snapscanmidnight/g; s/android:label="SnapScan"/android:label="SnapScan 1.0"/' AndroidManifest.xml
sed -i 's/de\.privat\.fotopdf/de.privat.snapscanmidnight/g' src/de/privat/fotopdf/*.java
mv src/de/privat/{fotopdf,snapscanmidnight}
sed -i 's|de/privat/fotopdf|de/privat/snapscanmidnight|g' build.sh
bash build.sh
cp SnapScan.apk "$output"
