#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the installed Android NDK directory}"
dest=app/src/lockstep/jniLibs/arm64-v8a
set -- "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android24-clang
"$1" -shared -fPIC -O2 -Wall -Werror -Wl,-z,max-page-size=16384,-z,defs \
    app/src/main/cpp/sega_native.c -ldl -landroid -o "$dest/libsegaclub.so"
