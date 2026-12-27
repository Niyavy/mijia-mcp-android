# 构建指南

项目使用两段式构建：Rust/NDK 编译 Android arm64 headless 可执行文件，然后 Gradle 编译 Kotlin/Java、Compose UI、Miuix 组件并打 APK。

## 依赖版本

- JDK 17
- Android Gradle Plugin 9.2.0 / Gradle 9.4.1
- Android SDK Platform 37.0，Build Tools 36.0.0
- Kotlin 2.4.20（由 Compose compiler plugin 对齐）
- Miuix `top.yukonga.miuix.kmp:miuix-ui:0.9.4`
- Android NDK r27c（`27.2.12479018`）和 Rust 工具链（跟随上游 `rust-toolchain.toml`）

Miuix 0.9.4 的 AAR 要求 `minCompileSdk=37`；应用运行最低版本仍为 API 26。

## 1. 编译 headless 原生程序

```bash
git clone --branch v0.1.4 --depth 1 https://github.com/ALittlePandaMan/mijia-desktop.git upstream
cd upstream
git apply ../patches/0001-android-headless.patch
git apply ../patches/0002-room-directory-tools.patch
git apply ../patches/0003-readable-device-directory.patch
git apply ../patches/0004-mcp-tool-toggles.patch
cd src-tauri

export NDK=/path/to/android-ndk-r27c
export CC_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang
export CXX_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang++
export AR_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-ar
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$CC_aarch64_linux_android
sh ../../ci/build-native.sh
```

将 `target/aarch64-linux-android/release/mijia-headless` 复制到 `app/lib/arm64-v8a/libmijiaexec.so`。

## 2. 用 Gradle 构建 APK

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Release 签名可通过 `MIJIA_RELEASE_KEYSTORE`、`MIJIA_RELEASE_STORE_PASSWORD`、`MIJIA_RELEASE_KEY_ALIAS`、`MIJIA_RELEASE_KEY_PASSWORD` 环境变量配置。产物位于 `app/build/outputs/apk/{debug,release}/`。

## 3. GitHub Actions

推送到 master 且改动命中 workflow paths 后，GitHub Actions 会：

1. 拉取固定的上游 v0.1.4 并应用四个 Android 补丁；
2. 用 NDK/Rust 编译 `libmijiaexec.so`；
3. 安装 API 37 和 Build Tools 36，使用 Gradle 构建 Release APK；
4. 上传 artifact 并发布 `v<versionName>` Release。

