#!/usr/bin/env bash
# Emulator smoke test for the release pipeline.
#
# Reproduces the REAL user update flow:
#   1) install the previous release (what users already have)
#   2) install the new APK ON TOP of it  <- requires the unified signature
#   3) launch the app and fail on any fatal crash
#
# Runs inside reactivecircus/android-emulator-runner (script step).
# Every adb call is bounded with `timeout` so a stuck emulator can never
# hang the pipeline.
set -uo pipefail

PKG="com.aistudio.enginepreview.k7m2rx.kcbvld"
NEW_APK=$(ls app/build/outputs/apk/release/*.apk | head -n 1)

if ! timeout 300 adb wait-for-device; then
  echo "::error::smoke: emulator never came online (adb wait-for-device timed out)"
  exit 1
fi
timeout 60 adb shell input keyevent 82 > /dev/null 2>&1 || true

if ls prev/*.apk > /dev/null 2>&1; then
  BASE_APK=$(ls prev/*.apk | head -n 1)
  echo "== 1) install previous release: $BASE_APK =="
  if ! timeout 300 adb install -r "$BASE_APK"; then
    echo "::error::smoke: failed to install the base (previous) APK"
    exit 1
  fi
fi

echo "== 2) install the new APK ON TOP (the update path) =="
if ! timeout 300 adb install -r "$NEW_APK"; then
  echo "::error::smoke: update-over-install FAILED — signature mismatch or broken package"
  exit 1
fi

echo "== 3) launch and watch for crashes =="
timeout 60 adb logcat -c > /dev/null 2>&1 || true
timeout 60 adb logcat -b crash -c > /dev/null 2>&1 || true
if ! timeout 60 adb shell am start -n "$PKG/com.example.MainActivity"; then
  echo "::error::smoke: launch intent failed"
  exit 1
fi

sleep 8
timeout 60 adb logcat -b crash -d > /tmp/smoke-crash.txt 2>/dev/null || true
timeout 60 adb logcat -d > /tmp/smoke-logcat.txt || true
sleep 7
timeout 60 adb logcat -b crash -d >> /tmp/smoke-crash.txt 2>/dev/null || true

if grep -q "FATAL EXCEPTION" /tmp/smoke-logcat.txt /tmp/smoke-crash.txt 2>/dev/null; then
  echo "::error::smoke: FATAL crash on launch"
  grep -h -B 3 -A 30 "FATAL EXCEPTION" /tmp/smoke-logcat.txt /tmp/smoke-crash.txt 2>/dev/null | head -n 60 | sed 's/^/::error::smoke-log: /'
  exit 1
fi

if ! timeout 60 adb shell pidof "$PKG" > /dev/null 2>&1; then
  echo "::error::smoke: app process is not alive after launch"
  grep -h -E "Fatal signal|SIGSEGV|SIGABRT|backtrace:|#0[0-9]|>>> .* <<<|AndroidRuntime|Process .* has died|am_kill|lowmemorykiller" /tmp/smoke-crash.txt /tmp/smoke-logcat.txt 2>/dev/null | head -n 35 | sed 's/^/::error::smoke-log: /'
  exit 1
fi

echo "SMOKE TEST OK — update-over install + launch are healthy"
