# 构建指南

项目使用两段式构建：Rust/NDK 编译 Android arm64 headless 可执行文件，然后 Gradle 编译 Kotlin/Java、Compose UI、Miuix 组件并打 APK。

## 依赖版本

- JDK 17
- Android Gradle Plugin 9.2.0 / Gradle 9.4.1
- Android SDK Platform 37.0，Build Tools 36.0.0
- Kotlin 2.4.20（由 Compose compiler plugin 对齐）
- Miuix `top.yukonga.miuix.kmp:miuix-ui:0.9.4`
- Android NDK r27c（`27.2.12479018`）和 Rust 工具链（跟随上游 `rust-toolchain.toml`）

Miuix 0.9.4 的 AAR 要求 `minCompileSdk=37`；因此 `compileSdk` 不能降到 36。应用运行最低版本仍为 API 26。

## 1. 编译 headless 原生程序

从当前仓库根目录执行：

```bash
git clone --branch v0.1.4 --depth 1 https://github.com/ALittlePandaMan/mijia-desktop.git upstream
cd upstream
git apply ../patches/0001-android-headless.patch
git apply ../patches/0002-room-directory-tools.patch
git apply ../patches/0003-readable-device-directory.patch
git apply ../patches/0004-mcp-tool-toggles.patch
git apply ../patches/0005-login-client-identity.patch
git apply ../patches/0006-client-identity-module.patch
cd src-tauri

export NDK=/path/to/android-ndk-r27c
export CC_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang
export CXX_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang++
export AR_aarch64_linux_android=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-ar
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$CC_aarch64_linux_android
sh ../../ci/build-native.sh
```

结果在 `target/aarch64-linux-android/release/mijia-headless`。把它放入工程：

```bash
mkdir -p ../../app/lib/arm64-v8a
cp target/aarch64-linux-android/release/mijia-headless ../../app/lib/arm64-v8a/libmijiaexec.so
```

构建机为 arm64 时，NDK 自带的 x86_64 clang 可能无法执行；请使用仓库原有 `docs/BUILD.md` 历史 arm64 主机适配流程，或在 x86_64 Linux/CI 上构建原生程序。

## 2. 用 Gradle 构建 APK

```bash
./gradlew :app:assembleDebug
# 或发布构建
./gradlew :app:assembleRelease
```

Release 签名可通过环境变量提供：

- `MIJIA_RELEASE_KEYSTORE`
- `MIJIA_RELEASE_STORE_PASSWORD`
- `MIJIA_RELEASE_KEY_ALIAS`
- `MIJIA_RELEASE_KEY_PASSWORD`

构建产物：`app/build/outputs/apk/debug/app-debug.apk` 或 `app/build/outputs/apk/release/app-release.apk`。`app/build.sh` 是 `:app:assembleRelease` 的简易包装。

## 3. GitHub Actions

推送到 `master` 且改动包含 `app/**`、`patches/**`、`ui-patches/**`、`ci/**` 或 Gradle 配置时，`.github/workflows/android.yml` 会：

1. 应用 `ui-patches/` 下的 Android UI 补丁（设备清单页入口）；
2. 拉取固定的上游 v0.1.4 并应用六个 Android native 补丁；
3. 用 NDK/Rust 编译 `libmijiaexec.so` 并放入 `app/lib/arm64-v8a/`；
4. 安装 API 37 与 Build Tools 36，通过 Gradle 构建 APK；
5. 上传 Actions artifact，并发布 `v<versionName>` GitHub Release。

## 4. 验证

```bash
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
unzip -l app/build/outputs/apk/release/app-release.apk | grep -E 'classes.dex|lib/arm64-v8a/libmijiaexec.so'
```

## 签名与升级

CI 生成 `CN=Mijia CI` 调试证书。仓库旧版 APK 的签名可能不同；Android 拒绝跨证书覆盖安装时，需卸载旧版后安装并重新扫码登录。若有旧版签名 keystore，可用环境变量传入 Gradle 做无缝升级。
