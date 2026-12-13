#!/bin/sh
# 交叉编译 headless 二进制（aarch64-linux-android），供 GitHub Actions 与本地复用。
# 需要环境变量 NDK 指向 Android NDK r27 根目录，并在 upstream/src-tauri 下执行。
set -euo pipefail

: "${NDK:?NDK 未设置}"

BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$BIN/aarch64-linux-android26-clang"

printf '#!/bin/sh\nexec "%s/aarch64-linux-android26-clang" "$@"\n' "$BIN" > /tmp/cc.sh
printf '#!/bin/sh\nexec "%s/aarch64-linux-android26-clang++" "$@"\n' "$BIN" > /tmp/cxx.sh
chmod +x /tmp/cc.sh /tmp/cxx.sh

mkdir -p .cargo
printf '[target.aarch64-linux-android]\nlinker = "/tmp/cc.sh"\n' > .cargo/config.toml

env \
  ANDROID_NDK_HOME="$NDK" \
  ANDROID_NDK_ROOT="$NDK" \
  ANDROID_NDK="$NDK" \
  CC_aarch64_linux_android=/tmp/cc.sh \
  CXX_aarch64_linux_android=/tmp/cxx.sh \
  CC_aarch64-linux-android=/tmp/cc.sh \
  CXX_aarch64-linux-android=/tmp/cxx.sh \
  AR_aarch64_linux_android="$BIN/llvm-ar" \
  RANLIB_aarch64_linux_android="$BIN/llvm-ranlib" \
  CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=/tmp/cc.sh \
  cargo build --release --no-default-features --features headless --bin mijia-headless --target aarch64-linux-android

ls -lh target/aarch64-linux-android/release/mijia-headless