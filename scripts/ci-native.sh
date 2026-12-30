#!/usr/bin/env bash
# Build the JNI bridge on hosted Actions only. Use the runner's installed NDK.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true ]]
export ANDROID_NDK_HOME="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-}}"
if [[ ! -d "$ANDROID_NDK_HOME/toolchains/llvm" ]]; then
  ANDROID_NDK_HOME=$(find "$ANDROID_HOME/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
fi
test -d "$ANDROID_NDK_HOME/toolchains/llvm"
sh tools/sega/build_native_frontend.sh
compiler=("$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android24-clang)
"${compiler[0]}" --analyze -Xanalyzer -analyzer-output=text app/src/main/cpp/sega_native.c
