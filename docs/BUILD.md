# 构建指南

本项目不使用 Gradle。构建分两段：先用 Rust/NDK 编出 headless 可执行文件，再用 `aapt2 + javac + d8 + zipalign + apksigner` 打成 APK。

## 前置条件

- Rust 1.98+，并安装 `aarch64-linux-android` target：`rustup target add aarch64-linux-android`
- Android NDK（本文用 r27c）
- `aapt2`、`javac`、`zipalign`、`apksigner`、`java`
- `android.jar`（API 34 用于编译；运行时 minSdk 26）
- `r8.jar`（提供 `com.android.tools.r8.D8`）

在 Linux x86_64 主机上，NDK 自带的 `aarch64-linux-android26-clang` 可直接使用。在 **arm64 主机**（例如在手机上通过 Termux/chroot 构建）上，NDK 的 x86_64 工具链无法执行，需要按下面的「arm64 主机适配」配置原生 clang。

## 1. 生成 headless 二进制

```bash
git clone --branch v0.1.4 https://github.com/ALittlePandaMan/mijia-desktop.git
# headless 补丁基线：4034ec900869f95c6f9fadfef95468c57418fb93
cd mijia-desktop
git apply /path/to/mijia-mcp-android/patches/0001-android-headless.patch
git apply /path/to/mijia-mcp-android/patches/0002-room-directory-tools.patch
cd src-tauri

export NDK=/path/to/android-ndk-r27c
export CC_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang
export CXX_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang++
export AR_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-ar
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$CC_aarch64_linux_android
export CARGO_TARGET_AARCH64_LINUX_ANDROID_AR=$AR_aarch64_linux_android

cargo build --release --no-default-features --features headless \
  --target aarch64-linux-android
```

产物：`target/aarch64-linux-android/release/mijia-headless`

补丁会写入 `src-tauri/.cargo/config.toml`，把链接器固定为 `/workspace/apkbuild/cc-android.sh`。**如果按上面的环境变量构建，请确认该文件存在且指向可用的 clang 包装脚本**，或临时编辑/删除该 config.toml。补丁同时声明了 `headless` feature 和 `mijia-headless` bin。

### arm64 主机适配

NDK 的 prebuilt 工具链是 x86_64 的，在 arm64 主机会报 `cannot execute binary file: Exec format error`。用系统原生 clang + NDK sysroot 替代：

```bash
NDK=/workspace/android-ndk-r27c
SYSROOT=$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot
CLANG_RT=$NDK/toolchains/llvm/prebuilt/linux-x86_64/lib/clang/18/lib/linux
RUST_LLD=$(find /root/.rustup -name rust-lld | head -1)

# rust-lld 作为 GNU ld.lld 使用
ln -sf "$RUST_LLD" /workspace/apkbuild/ld.lld

# clang 19 找不到 Android 内置函数库：把 NDK 的库链接到它期望的位置
mkdir -p /usr/lib/llvm-19/lib/clang/19/lib/aarch64-unknown-linux-android26
ln -sf "$CLANG_RT/libclang_rt.builtins-aarch64-android.a" \
  /usr/lib/llvm-19/lib/clang/19/lib/aarch64-unknown-linux-android26/libclang_rt.builtins.a

# Rust 链接时会用 -lunwind
ln -sf "$CLANG_RT/aarch64/libunwind.a" \
  "$SYSROOT/usr/lib/aarch64-linux-android/26/libunwind.a"

cat > /workspace/apkbuild/cc-android.sh <<EOF
#!/bin/sh
exec /usr/bin/clang --target=aarch64-linux-android26 --sysroot=$SYSROOT \
  -fuse-ld=/workspace/apkbuild/ld.lld --rtlib=compiler-rt \
  -L$CLANG_RT -L$CLANG_RT/aarch64 "\$@"
EOF
chmod +x /workspace/apkbuild/cc-android.sh

# 构建时再用：
export CC_aarch64_linux_android=/workspace/apkbuild/cc-android.sh
export CXX_aarch64_linux_android=/workspace/apkbuild/cc-android.sh
export AR_aarch64_linux_android=/usr/bin/ar
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=/workspace/apkbuild/cc-android.sh
```

构建完成后可用 `strings` 或 `grep -ao` 确认新特性已编入：

```bash
grep -ao "MIJIA_NO_AUTH" target/aarch64-linux-android/release/mijia-headless
```

## 2. 打 APK

把二进制放到 `app/lib/arm64-v8a/libmijiaexec.so`，然后运行 `app/build.sh`。

`build.sh` 使用以下固定路径（按你的环境修改）：

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `ROOT` | `/workspace/mijia-apk` | Android 工程目录 |
| `TOOLS` | `/workspace/apkbuild/tools` | 含 `r8g.jar` 与 `debug.jks` |
| `AJAR` | `/workspace/sdk/android-34/android.jar` | 编译用 android.jar |
| `KS` | `$TOOLS/debug.jks` | 签名 keystore，密码 `android`，别名 `mijia` |

`r8g.jar` 可以是 `r8-*.jar` 的软链接；没有 keystore 时生成：

```bash
keytool -genkeypair -keystore debug.jks -alias mijia -keyalg RSA \
  -keysize 2048 -validity 10000 -storepass android -keypass android \
  -dname "CN=Android Debug,O=Android,C=US"
```

完整流程：

```bash
cp target/aarch64-linux-android/release/mijia-headless \
   /workspace/mijia-apk/lib/arm64-v8a/libmijiaexec.so
cd /workspace/mijia-apk && sh build.sh
# 产物：mijia-mcp-android.apk
```

## 3. 验证

```bash
apksigner verify --print-certs mijia-mcp-android.apk
unzip -l mijia-mcp-android.apk | grep -E 'classes.dex|libmijiaexec'
unzip -p mijia-mcp-android.apk lib/arm64-v8a/libmijiaexec.so | grep -ao MIJIA_NO_AUTH
```

运行时验证（可选）：设 `MIJIA_NO_AUTH=1` 启动原生库，向 `/mcp` 发送不带 `Authorization` 的 `initialize` 请求应返回 200；不设该变量时应返回 401。

## 4. 签名与升级

release 目录中的 APK 使用调试签名。若设备上已安装其他签名的版本（例如 1.0.3 的 `CN=MijiaLauncher`），不能直接覆盖安装，需先卸载。若要无缝升级，用原签名 keystore 重新执行 `apksigner sign`。
