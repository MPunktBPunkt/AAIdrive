#!/usr/bin/env bash
# Copy the latest Lab debug APK to the SFTP drop used by AAIdrive Lab and iDriveLab.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="${1:-$ROOT/app/build/outputs/apk/nomapNonalyticsFull/debug/androidautoidrive-*-nomap-nonalytics-full-debug.apk}"
DST="${HOME}/idrive-lab/dist/AAIdrive-labdbg-debug.apk"
shopt -s nullglob
files=($SRC)
if ((${#files[@]} == 0)); then
  echo "No APK found. Build first: ./gradlew :app:assembleNomapNonalyticsFullDebug" >&2
  exit 1
fi
if ((${#files[@]} > 1)); then
  echo "Multiple APKs match; using newest: ${files[0]}" >&2
  ls -t "${files[@]}" | head -1
fi
latest=$(ls -t "${files[@]}" | head -1)
mkdir -p "$(dirname "$DST")"
cp -f "$latest" "$DST"
ls -lh "$DST"
echo "Phone path: idrive-lab/dist/AAIdrive-labdbg-debug.apk"