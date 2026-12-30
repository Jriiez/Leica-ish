#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
ndk="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
: "${ndk:?Set ANDROID_NDK_HOME to Android NDK r27 or newer}"
tools="$ndk/toolchains/llvm/prebuilt/${NDK_HOST:-linux-x86_64}/bin"
export ANDROID_NDK_HOME="$ndk"
python3 shaders/compile.py
export CARGO_TARGET_DIR="$PWD/target"
for data in "arm64-v8a aarch64-linux-android" "armeabi-v7a armv7-linux-androideabi" "x86_64 x86_64-linux-android" "x86 i686-linux-android"; do
    read -r abi target <<< "$data"
    cargo build --offline --release --target "$target"
    out="../app/src/main/jniLibs/$abi"
    mkdir -p "$out"
    clang="${target/armv7-/armv7a-}"
    "$tools/${clang}30-clang" -O3 -fPIC -shared bridge.c renderer.c -fvisibility=hidden \
        "$CARGO_TARGET_DIR/$target/release/libishplanes.a" -Wl,--exclude-libs,ALL \
        -Wl,-soname,libishplanes.so -Wl,--gc-sections -Wl,-z,max-page-size=16384 \
        -Wl,--no-undefined -Wl,-s -ldl -lm -llog -lvulkan -landroid -lEGL -lGLESv3 -o "$out/libishplanes.so"
    "$tools/llvm-readelf" -Ws "$out/libishplanes.so" | grep Java_id_jristudio
done
