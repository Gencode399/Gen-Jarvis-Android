#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if ! command -v java >/dev/null 2>&1 || ! command -v gradle >/dev/null 2>&1; then
  echo "Build unavailable: JDK 17 and system Gradle 8.9+ are required." >&2
  exit 2
fi
JAVA_MAJOR="$(java -version 2>&1 | sed -n '1s/.*version "\([0-9]*\).*/\1/p')"
if [[ "${JAVA_MAJOR:-0}" -lt 17 ]]; then echo "JDK 17 or newer is required (found ${JAVA_MAJOR:-unknown})." >&2; exit 2; fi
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$SDK" || ! -d "$SDK/platforms/android-35" ]]; then
  echo "Android SDK Platform 35 is missing; set ANDROID_SDK_ROOT and install it." >&2
  exit 2
fi
if [[ ! -d "$SDK/ndk" ]]; then echo "Android NDK is missing; install an NDK supported by AGP 8.7.3." >&2; exit 2; fi

NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -n "$NDK_DIR" ]] && command -v cargo >/dev/null 2>&1 && rustup target list --installed 2>/dev/null | grep -qx aarch64-linux-android; then
  "$ROOT/scripts/build-rust-android.sh"
else
  echo "Rust Android archive not produced; the TV JNI C++ fallback will be used."
fi

gradle --no-daemon :app:assembleDebug :watch:assembleDebug :tv:assembleDebug :tablet:assembleDebug
mkdir -p dist
cp app/build/outputs/apk/debug/app-debug.apk dist/gen-jarvis-debug.apk
cp watch/build/outputs/apk/debug/watch-debug.apk dist/gen-jarvis-watch-debug.apk
cp tv/build/outputs/apk/debug/tv-debug.apk dist/gen-tvos27-debug.apk
cp tablet/build/outputs/apk/debug/tablet-debug.apk dist/gen-jarvis-tablet-debug.apk

# Keep the Surge site's direct download URLs in sync with the generated APKs.
cp dist/gen-jarvis-debug.apk site/gen-jarvis.apk
cp dist/gen-jarvis-watch-debug.apk site/gen-jarvis-watch.apk
cp dist/gen-tvos27-debug.apk site/gen-tvos27.apk
cp dist/gen-jarvis-tablet-debug.apk site/gen-jarvis-tablet.apk

: > dist/SHA256SUMS.txt
for apk in dist/gen-jarvis-debug.apk dist/gen-jarvis-watch-debug.apk dist/gen-tvos27-debug.apk dist/gen-jarvis-tablet-debug.apk; do
  [[ -s "$apk" ]] || { echo "Missing or empty APK: $apk" >&2; exit 1; }
  printf '%s  %s  %s bytes\n' "$(sha256sum "$apk" | cut -d' ' -f1)" "$apk" "$(stat -c '%s' "$apk")" | tee -a dist/SHA256SUMS.txt
done
