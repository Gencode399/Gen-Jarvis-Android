#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "$NDK" || ! -d "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin" ]]; then
  echo "ANDROID_NDK_HOME must point to an installed Linux Android NDK." >&2
  exit 2
fi
if ! command -v cargo >/dev/null 2>&1; then
  echo "Rust cargo is required. Install the Android Rust target before building." >&2
  exit 2
fi
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
if ! rustup target list --installed 2>/dev/null | grep -qx aarch64-linux-android; then
  echo "Rust target aarch64-linux-android is missing; install it with rustup target add aarch64-linux-android." >&2
  exit 2
fi
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$BIN/aarch64-linux-android26-clang"
export CC_aarch64_linux_android="$BIN/aarch64-linux-android26-clang"
export AR_aarch64_linux_android="$BIN/llvm-ar"
export CFLAGS_aarch64_linux_android="--target=aarch64-linux-android26"
cargo build --manifest-path "$ROOT/native/gentv-core/Cargo.toml" --target aarch64-linux-android --release
DEST="$ROOT/tv/src/main/jniLibs/arm64-v8a"
mkdir -p "$DEST"
cp "$ROOT/native/gentv-core/target/aarch64-linux-android/release/libgentv_core.a" "$DEST/libgentv_core.a"
echo "Rust static library ready: $DEST/libgentv_core.a"
