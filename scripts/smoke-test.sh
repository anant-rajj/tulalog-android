#!/usr/bin/env bash
set -euo pipefail

adb logcat -c
adb install -r app/build/outputs/apk/debug/app-debug.apk
echo "Launching Hisaab Kitaab..."
adb shell am start -W -n com.hisaabkitaab.ledger/.MainActivity
sleep 5

PID="$(adb shell pidof com.hisaabkitaab.ledger || true)"
if [ -z "$PID" ]; then
  echo "ERROR: Hisaab Kitaab process is not running!"
  adb logcat -d | tail -n 120
  exit 1
fi

if adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime.*com\.hisaabkitaab\.ledger"; then
  echo "ERROR: Crash detected in logcat!"
  exit 1
fi

echo "PASS: Hisaab Kitaab installed and running cleanly (PID=$PID)"
