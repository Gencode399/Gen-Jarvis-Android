#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p dist
LOG_FILE="$ROOT/dist/wear-smoke.log"
LAUNCH_LOG="$ROOT/dist/wear-emulator-launch.log"
GUEST_LOG="/tmp/genjarvis-wear-guest-logcat.txt"
: > "$LOG_FILE"
: > "$LAUNCH_LOG"
rm -f "$GUEST_LOG" "$ROOT/dist/wear-guest-logcat.txt"
exec > >(tee -a "$LOG_FILE") 2>&1

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Android SDK path is not set}}"
export ANDROID_HOME="$SDK_ROOT"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
export PATH="$SDK_ROOT/platform-tools:$SDK_ROOT/emulator:$PATH"

API_LEVEL=36
TARGET=android-wear-signed
ARCH=x86_64
PROFILE=wearos_large_round
AVD_NAME=genjarvis-wear-api36
PORT=5556
SERIAL="emulator-$PORT"
BOOT_TIMEOUT_SECONDS="${WEAR_EMULATOR_BOOT_TIMEOUT_SECONDS:-900}"
EMULATOR_PID=""

cleanup() {
  local status=$?
  trap - EXIT

  if [[ -s "$GUEST_LOG" ]]; then
    cp "$GUEST_LOG" "$ROOT/dist/wear-guest-logcat.txt" || true
  fi

  if [[ "$status" -ne 0 ]]; then
    echo "Wear OS emulator smoke failed with exit code $status; collecting diagnostics." >&2
    adb devices -l >&2 || true
    adb -s "$SERIAL" logcat -d -t 1200 -v time 2>/dev/null \
      | grep -E 'genjarvis|AndroidRuntime|FATAL EXCEPTION|ActivityManager' \
      | tail -n 160 >&2 || true
    if [[ -s "$LAUNCH_LOG" ]]; then
      echo "--- Wear emulator launch log (last 160 lines) ---" >&2
      tail -n 160 "$LAUNCH_LOG" >&2 || true
    fi
  fi

  if [[ -n "$EMULATOR_PID" ]] && kill -0 "$EMULATOR_PID" 2>/dev/null; then
    adb -s "$SERIAL" emu kill >/dev/null 2>&1 || true
    for _ in $(seq 1 30); do
      if ! kill -0 "$EMULATOR_PID" 2>/dev/null; then
        break
      fi
      sleep 1
    done
    if kill -0 "$EMULATOR_PID" 2>/dev/null; then
      kill "$EMULATOR_PID" 2>/dev/null || true
    fi
    wait "$EMULATOR_PID" 2>/dev/null || true
  fi

  exit "$status"
}
trap cleanup EXIT

printf 'Wear OS emulator smoke setup\nworkspace=%s\nANDROID_HOME=%s\nANDROID_AVD_HOME=%s\n' \
  "$ROOT" "$ANDROID_HOME" "$ANDROID_AVD_HOME"
printf 'api=%s target=%s arch=%s profile=%s avd=%s serial=%s\n' \
  "$API_LEVEL" "$TARGET" "$ARCH" "$PROFILE" "$AVD_NAME" "$SERIAL"

EMU_BIN="$SDK_ROOT/emulator/emulator"
if [[ ! -x "$EMU_BIN" ]]; then
  echo "Android emulator binary not found or not executable: $EMU_BIN" >&2
  exit 2
fi
command -v sdkmanager >/dev/null || { echo "sdkmanager is not on PATH" >&2; exit 2; }
command -v avdmanager >/dev/null || { echo "avdmanager is not on PATH" >&2; exit 2; }

mkdir -p "$ANDROID_AVD_HOME" "$HOME/.android"
# Wear OS signed system images authorize only the ADB host key present at first boot.
adb start-server
if [[ ! -s "$HOME/.android/adbkey.pub" ]]; then
  adb keygen "$HOME/.android/adbkey"
  adb start-server
fi
test -s "$HOME/.android/adbkey.pub"
echo "ADB host key is ready before the signed Wear OS image starts."

IMAGE="system-images;android-${API_LEVEL};${TARGET};${ARCH}"
echo "Accepting Android SDK licenses and installing Wear OS system image: $IMAGE"
yes | sdkmanager --licenses >/dev/null 2>&1 || true
sdkmanager --install "$IMAGE"

AVD_DIR="$ANDROID_AVD_HOME/$AVD_NAME.avd"
rm -rf "$AVD_DIR" "$ANDROID_AVD_HOME/$AVD_NAME.ini"
printf 'no\n' | avdmanager create avd \
  --force \
  --name "$AVD_NAME" \
  --package "$IMAGE" \
  --device "$PROFILE"
cat >> "$AVD_DIR/config.ini" <<'AVD_CONFIG'
hw.cpu.ncore=2
hw.ramSize=2048M
hw.heapSize=512M
disk.dataPartition.size=2G
AVD_CONFIG

echo "Created Wear OS AVD configuration:"
sed -n '1,100p' "$AVD_DIR/config.ini"

"$EMU_BIN" -accel-check
"$EMU_BIN" \
  -avd "$AVD_NAME" \
  -port "$PORT" \
  -no-window \
  -gpu swiftshader_indirect \
  -noaudio \
  -no-boot-anim \
  -no-snapshot \
  -camera-back none \
  -camera-front none \
  -memory 2048 \
  -show-kernel \
  -verbose \
  -logcat-output "$GUEST_LOG" \
  >> "$LAUNCH_LOG" 2>&1 &
EMULATOR_PID=$!
echo "Started Wear OS emulator pid=$EMULATOR_PID; launch diagnostics: $LAUNCH_LOG"

booted=0
deadline=$((SECONDS + BOOT_TIMEOUT_SECONDS))
next_report=$((SECONDS + 30))
while (( SECONDS < deadline )); do
  process_state="$(ps -o stat= -p "$EMULATOR_PID" 2>/dev/null || true)"
  if [[ -z "$process_state" || "$process_state" == Z* ]]; then
    set +e
    wait "$EMULATOR_PID"
    emulator_status=$?
    set -e
    EMULATOR_PID=""
    echo "Wear OS emulator exited before boot (exit=$emulator_status)." >&2
    tail -n 160 "$LAUNCH_LOG" >&2 || true
    exit 1
  fi

  boot_status="$(timeout 10s adb -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
  if [[ "$boot_status" == "1" ]]; then
    booted=1
    break
  fi

  if (( SECONDS >= next_report )); then
    printf 'Waiting for Wear OS boot: elapsed=%ss adb-state=' "$((SECONDS))"
    adb -s "$SERIAL" get-state 2>/dev/null || echo unavailable
    next_report=$((SECONDS + 30))
  fi
  sleep 5
done

if [[ "$booted" -ne 1 ]]; then
  echo "Wear OS emulator did not report sys.boot_completed=1 within ${BOOT_TIMEOUT_SECONDS}s." >&2
  adb devices -l >&2 || true
  tail -n 200 "$LAUNCH_LOG" >&2 || true
  exit 1
fi

export ANDROID_SERIAL="$SERIAL"
timeout 60s adb -s "$SERIAL" wait-for-device
adb -s "$SERIAL" shell input keyevent 82
adb -s "$SERIAL" shell settings put global window_animation_scale 0.0
adb -s "$SERIAL" shell settings put global transition_animation_scale 0.0
adb -s "$SERIAL" shell settings put global animator_duration_scale 0.0

bash scripts/smoke-test-wear.sh
