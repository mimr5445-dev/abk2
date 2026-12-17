#!/usr/bin/env bash
# Build a release APK signed with THE unified release keystore.
# Usage: tools/build_release.sh [extra gradle args...]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CREDS="$ROOT/keystore/credentials.properties"

export KEYSTORE_PATH="${KEYSTORE_PATH:-$ROOT/keystore/release.jks}"
export STORE_PASSWORD="${STORE_PASSWORD:-$(grep -E '^storePassword=' "$CREDS" | cut -d= -f2-)}"
export KEY_PASSWORD="${KEY_PASSWORD:-$(grep -E '^keyPassword=' "$CREDS" | cut -d= -f2-)}"

echo "Signing with: $KEYSTORE_PATH (alias: upload)"
cd "$ROOT"
./gradlew :app:assembleRelease "$@"
echo "APK(s):"
ls -la "$ROOT"/app/build/outputs/apk/release/*.apk
