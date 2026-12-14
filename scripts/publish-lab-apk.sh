#!/usr/bin/env bash
# Copy the latest Lab debug APK to the SFTP drop used by AAIdrive Lab and iDriveLab.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# gmap = screen mirror / MapAppService frames in screen-mirror-journal; nomap = smaller lab build.
FLAVOR="${FLAVOR:-gmapNonalyticsFull}"
case "$FLAVOR" in
  gmapNonalyticsFull)
    GRADLE_TASK=":app:assembleGmapNonalyticsFullDebug"
    APK_GLOB="androidautoidrive-*-gmap-nonalytics-full-debug.apk"
    ;;
  nomapNonalyticsFull)
    GRADLE_TASK=":app:assembleNomapNonalyticsFullDebug"
    APK_GLOB="androidautoidrive-*-nomap-nonalytics-full-debug.apk"
    ;;
  *)
    echo "Unknown FLAVOR=$FLAVOR (use gmapNonalyticsFull or nomapNonalyticsFull)" >&2
    exit 1
    ;;
esac
SRC="${1:-$ROOT/app/build/outputs/apk/${FLAVOR}/debug/$APK_GLOB}"
DST="${HOME}/idrive-lab/dist/AAIdrive-labdbg-debug.apk"
shopt -s nullglob
files=($SRC)
if ((${#files[@]} == 0)); then
  echo "No APK found. Build first: ./gradlew $GRADLE_TASK" >&2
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
echo "Phone path: idrive-lab/dist/AAIdrive-labdbg-debug.apk (FLAVOR=$FLAVOR)"