#!/usr/bin/env bash
set -euo pipefail

"$ANDROID_HOME/platform-tools/adb" start-server
test -s "$HOME/.android/adbkey.pub"

# Capture the emulator process output to a workspace file so a boot loop can be diagnosed
# even when the action times out before its app-level script runs.
emulator_bin="$ANDROID_HOME/emulator/emulator"
real_bin="$ANDROID_HOME/emulator/emulator.genjarvis-real"
mv "$emulator_bin" "$real_bin"
cat > "$emulator_bin" <<'WRAPPER'
#!/usr/bin/env bash
exec "$ANDROID_HOME/emulator/emulator.genjarvis-real" "$@" >> "$GITHUB_WORKSPACE/dist/wear-emulator-launch.log" 2>&1
WRAPPER
chmod +x "$emulator_bin"
