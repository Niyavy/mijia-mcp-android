#!/bin/sh
set -eu
: "${NDK:?NDK 未设置}"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$BIN/aarch64-linux-android26-clang" || { echo "NDK clang missing: $BIN"; exit 1; }
printf '#!/bin/sh\nexec "%s/aarch64-linux-android26-clang" "$@"\n' "$BIN" > /tmp/cc.sh
printf '#!/bin/sh\nexec "%s/aarch64-linux-android26-clang++" "$@"\n' "$BIN" > /tmp/cxx.sh
chmod +x /tmp/cc.sh /tmp/cxx.sh
mkdir -p .cargo
printf '[target.aarch64-linux-android]\nlinker = "/tmp/cc.sh"\n' > .cargo/config.toml
env ANDROID_NDK_HOME="$NDK" ANDROID_NDK_ROOT="$NDK" CC_aarch64-linux-android=/tmp/cc.sh CXX_aarch64-linux-android=/tmp/cxx.sh AR_aarch64_linux_android="$BIN/llvm-ar" CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=/tmp/cc.sh cargo build --release --no-default-features --features headless --bin mijia-headless --target aarch64-linux-android