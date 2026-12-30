#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the NDK folder}"
export CARGO_TARGET_DIR="$PWD/rust/target"
cargo build --offline --manifest-path rust/Cargo.toml --release
inc="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include"
mkdir -p "$CARGO_TARGET_DIR/headers"
for h in vulkan vk_video;do ln -sfn "$inc/$h" "$CARGO_TARGET_DIR/headers/$h";done
cc -std=c11 -O2 -Wall -Wextra tools/vulkan_smoke.c -I"$CARGO_TARGET_DIR/headers" \
   "$CARGO_TARGET_DIR/release/libishplanes.a" -l:libvulkan.so.1 -lm -ldl -lpthread -o "$CARGO_TARGET_DIR/offscreen"
"$CARGO_TARGET_DIR/offscreen"
