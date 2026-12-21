#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT

javac -encoding UTF-8 --release 8 -d "$classes" \
    src/de/privat/fotopdf/{AppLanguage,PagePlan,Pages,DraftBook,DocumentEdges,Filters,JpegPdf}.java tests/*.java

for test in tests/*Test.java; do
    name=$(basename "$test" .java)
    java -ea -cp "$classes" "de.privat.fotopdf.$name"
    printf 'OK  %s\n' "$name"
done
