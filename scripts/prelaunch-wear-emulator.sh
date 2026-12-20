#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p dist
LOG_FILE="$ROOT/dist/wear-emulator-prelaunch.log"
{
  echo "Wear OS emulator pre-launch diagnostics"
  printf 'workspace=%s\nANDROID_HOME=%s\n' "$PWD" "${ANDROID_HOME:-unset}"
  ls -l /dev/kvm
  "$ANDROID_HOME/platform-tools/adb" start-server
  test -s "$HOME/.android/adbkey.pub"
  echo "ADB host key present."
} > "$LOG_FILE" 2>&1

# Capture the emulator process output to a workspace file so a boot loop can be diagnosed
# even when the action times out before its app-level script runs.
emulator_bin="$ANDROID_HOME/emulator/emulator"
real_bin="$ANDROID_HOME/emulator/emulator.genjarvis-real"
launch_log="$ROOT/dist/wear-emulator-launch.log"
mv "$emulator_bin" "$real_bin"
cat > "$emulator_bin" <<WRAPPER
#!/usr/bin/env bash
exec "$real_bin" "\$@" >> "$launch_log" 2>&1
WRAPPER
chmod +x "$emulator_bin"
printf 'Wrapped emulator binary; launch log: %s\n' "$launch_log" >> "$LOG_FILE"
