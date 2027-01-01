#!/bin/sh
set -eu
: "${NDK:?NDK 未设置}"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$BIN/aarch64-linux-android26-clang" || { echo "NDK clang missing: $BIN"; exit 1; }

# mijia-desktop loads these assets with include_str!(); sync them from the pinned
# upstream commit before building the headless target.
UPSTREAM="https://raw.githubusercontent.com/ALittlePandaMan/mijia-desktop/4034ec900869f95c6f9fadfef95468c57418fb93"
REPO_ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
for asset in \
  src/bathroom-interlocks.json \
  src/camera-profiles.json \
  src/device-capability-rules.json \
  src/cooking-policy.json \
  src/fryer-profile.json \
  src/curtain-opening.json \
  docs/mcp-guide.json \
  docs/skills/device-collaboration/SKILL.md
do
  target="$REPO_ROOT/native/$asset"
  if [ ! -s "$target" ]; then
    mkdir -p "$(dirname -- "$target")"
    curl -fsSL "$UPSTREAM/$asset" -o "$target"
  fi
done

# Checkout does not preserve the executable bit on gradlew in this repository.
chmod +x "$REPO_ROOT/gradlew"

cd "$REPO_ROOT/native/src-tauri"
printf '#!/bin/sh\nexec "%s/aarch64-linux-android26-clang" "$@"\n' "$BIN" > /tmp/cc.sh
printf '#!/bin/sh\nexec "%s/aarch64-linux-android26-clang++" "$@"\n' "$BIN" > /tmp/cxx.sh
chmod +x /tmp/cc.sh /tmp/cxx.sh
mkdir -p .cargo
printf '[target.aarch64-linux-android]\nlinker = "/tmp/cc.sh"\n' > .cargo/config.toml
env ANDROID_NDK_HOME="$NDK" ANDROID_NDK_ROOT="$NDK" CC_aarch64-linux-android=/tmp/cc.sh CXX_aarch64-linux-android=/tmp/cxx.sh AR_aarch64_linux_android="$BIN/llvm-ar" CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=/tmp/cc.sh cargo build --release --no-default-features --features headless --bin mijia-headless --target aarch64-linux-android
