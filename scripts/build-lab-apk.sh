#!/usr/bin/env bash
# Build AAIdrive labdbg and stage ~/idrive-lab/dist/AAIdrive-labdbg-debug.apk
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
FLAVOR="${FLAVOR:-nomapNonalyticsFull}"
SECRETS="${AAIDRIVE_LAB_GRADLE_PROPERTIES:-$HOME/idrive-lab/secrets/aaidrive-gradle.properties}"

if [[ -f "$SECRETS" ]]; then
  echo "Merging Gradle properties from $SECRETS"
  # shellcheck disable=SC1090
  set -a
  source <(grep -E '^AndroidAutoIdrive_' "$SECRETS" || true)
  set +a
  export AndroidAutoIdrive_SpotifyApiKey="${AndroidAutoIdrive_SpotifyApiKey:-}"
fi

if [[ "${AndroidAutoIdrive_SpotifyApiKey:-unset}" == "unset" ]]; then
  echo "WARN: AndroidAutoIdrive_SpotifyApiKey=unset — Spotify OAuth/probe disabled." >&2
  echo "      Copy docs/lab-music-build.example.properties to $SECRETS" >&2
fi

cd "$ROOT"
case "$FLAVOR" in
  gmapNonalyticsFull) TASK=":app:assembleGmapNonalyticsFullDebug" ;;
  nomapNonalyticsFull) TASK=":app:assembleNomapNonalyticsFullDebug" ;;
  *) echo "Unknown FLAVOR=$FLAVOR" >&2; exit 1 ;;
esac

./gradlew "$TASK"
FLAVOR="$FLAVOR" "$ROOT/scripts/publish-lab-apk.sh"