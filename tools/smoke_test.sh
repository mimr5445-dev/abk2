#!/usr/bin/env bash
# Emulator smoke test for the release pipeline.
#
# Reproduces the REAL user update flow:
#   1) install the previous release (what users already have)
#   2) install the new APK ON TOP of it  <- requires the unified signature
#   3) launch the app and fail on any fatal crash
#
# Runs inside reactivecircus/android-emulator-runner (script step).
set -uo pipefail

PKG="com.aistudio.enginepreview.k7m2rx.kcbvld"
NEW_APK=$(ls app/build/outputs/apk/release/*.apk | head -n 1)

adb wait-for-device
adb shell input keyevent 82 > /dev/null 2>&1 || true

if ls prev/*.apk > /dev/null 2>&1; then
  BASE_APK=$(ls prev/*.apk | head -n 1)
  echo "== 1) install previous release: $BASE_APK =="
  if ! adb install -r "$BASE_APK"; then
    echo "::error::smoke: failed to install the base (previous) APK"
    exit 1
  fi
fi

echo "== 2) install the new APK ON TOP (the update path) =="
if ! adb install -r "$NEW_APK"; then
  echo "::error::smoke: update-over-install FAILED — signature mismatch or broken package"
  exit 1
fi

echo "== 3) launch and watch for crashes =="
adb logcat -c > /dev/null 2>&1 || true
if ! adb shell am start -n "$PKG/com.example.MainActivity"; then
  echo "::error::smoke: launch intent failed"
  exit 1
fi

sleep 15

adb logcat -d > /tmp/smoke-logcat.txt || true

if grep -q "FATAL EXCEPTION" /tmp/smoke-logcat.txt; then
  echo "::error::smoke: FATAL crash on launch"
  grep -B 3 -A 30 "FATAL EXCEPTION" /tmp/smoke-logcat.txt | head -n 80
  exit 1
fi

if ! adb shell pidof "$PKG" > /dev/null 2>&1; then
  echo "::error::smoke: app process is not alive after launch"
  tail -n 80 /tmp/smoke-logcat.txt
  exit 1
fi

echo "SMOKE TEST OK — update-over install + launch are healthy"
