#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p dist
LOG_FILE="$ROOT/dist/wear-smoke.log"
: > "$LOG_FILE"
exec > >(tee -a "$LOG_FILE") 2>&1

cleanup() {
  local status=$?
  trap - EXIT
  if [[ "$status" -ne 0 ]]; then
    echo "Wear OS app smoke failed with exit code $status; collecting diagnostics." >&2
    adb devices -l >&2 || true
    adb logcat -d -t 1200 -v time 2>/dev/null | grep -E 'genjarvis|AndroidRuntime|FATAL EXCEPTION|ActivityManager' | tail -n 160 >&2 || true
    adb shell dumpsys activity services com.genjarvis.watch 2>/dev/null | tail -n 100 >&2 || true
  fi
  exit "$status"
}
trap cleanup EXIT

adb wait-for-device
adb install -r dist/gen-jarvis-watch-debug.apk
adb shell am start -W -n com.genjarvis.watch/.WatchActivity
adb shell pidof com.genjarvis.watch
echo "Wear OS emulator smoke passed: watch APK installed and WatchActivity launched."
