#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p dist
LOG_FILE="$ROOT/dist/phone-smoke.log"
: > "$LOG_FILE"
exec > >(tee -a "$LOG_FILE") 2>&1
adb wait-for-device
adb install -r dist/gen-jarvis-debug.apk
adb install -r dist/gen-tvos27-debug.apk
adb install -r dist/gen-jarvis-tablet-debug.apk
adb shell pm grant com.genjarvis.app android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb shell am start -W -n com.genjarvis.app/.MainActivity
adb forward tcp:18787 tcp:8787
cleanup() {
  local status=$?
  trap - EXIT
  if [[ "$status" -ne 0 ]]; then
    echo "Phone emulator smoke failed with exit code $status; collecting diagnostics." >&2
    adb devices -l >&2 || true
    adb logcat -d -t 1200 -v time 2>/dev/null | grep -E 'Jarvis|genjarvis|AndroidRuntime|FATAL EXCEPTION|ActivityManager' | tail -n 160 >&2 || true
    adb shell dumpsys activity services com.genjarvis.app 2>/dev/null | tail -n 100 >&2 || true
  fi
  adb forward --remove tcp:18787 >/dev/null 2>&1 || true
  exit "$status"
}
trap cleanup EXIT
python3 -u scripts/smoke-test-emulator.py

adb shell am start -W -n com.gen.tvos27/.TvHomeActivity
adb shell input keyevent 20
adb shell input keyevent 20
adb shell input keyevent 20
adb shell pidof com.gen.tvos27 >/dev/null
adb shell am force-stop com.gen.tvos27
adb shell am start -W -n com.genjarvis.tablet/.TeacherActivity
adb shell pidof com.genjarvis.tablet >/dev/null
