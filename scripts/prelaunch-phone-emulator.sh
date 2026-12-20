#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p dist
LOG_FILE="$ROOT/dist/phone-emulator-prelaunch.log"
{
  echo "Phone emulator pre-launch diagnostics"
  printf 'workspace=%s\nANDROID_HOME=%s\n' "$PWD" "${ANDROID_HOME:-unset}"
  ls -l /dev/kvm
  "$ANDROID_HOME/platform-tools/adb" start-server
  "$ANDROID_HOME/emulator/emulator" -version | head -n 4
} > "$LOG_FILE" 2>&1
