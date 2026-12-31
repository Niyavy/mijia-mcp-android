# 构建指南

项目使用两段式构建：Rust/NDK 编译 Android arm64 headless 可执行文件，然后 Gradle 编译 Kotlin/Java、Compose UI、Miuix 组件并打 APK。

## 依赖版本

- JDK 17
- Android Gradle Plugin 9.2.0 / Gradle 9.4.1
- Android SDK Platform 37.0，Build Tools 36.0.0
- Kotlin 2.4.20（由 Compose compiler plugin 对齐）
- Miuix `top.yukonga.miuix.kmp:miuix-ui:0.9.4`
- Android NDK r27c（`27.2.12479018`）和 Rust 工具链（跟随 `native/rust-toolchain.toml`）

Miuix 0.9.4 的 AAR 要求 `minCompileSdk=37`；因此 `compileSdk` 不能降到 36。应用运行最低版本仍为 API 26。

## 1. 编译 headless 原生程序

原生源码已经直接提交在 `native/src-tauri`，不需要再下载上游或应用补丁。从当前仓库根目录执行：

```bash
cd native/src-tauri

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

Release 签名通过环境变量提供，缺少证书时不能生成正式发布包：

- `MIJIA_RELEASE_KEYSTORE`
- `MIJIA_RELEASE_STORE_PASSWORD`
- `MIJIA_RELEASE_KEY_ALIAS`
- `MIJIA_RELEASE_KEY_PASSWORD`

构建产物：`app/build/outputs/apk/debug/app-debug.apk` 或 `app/build/outputs/apk/release/app-release.apk`。`app/build.sh` 是 `:app:assembleRelease` 的简易包装。

## 3. GitHub Actions

推送到 `master` 时，`.github/workflows/android.yml` 会：

1. 直接编译已经提交在 `app/src/` 的 Android 源码；
2. 检查并编译已经提交在 `native/src-tauri/` 的原生源码；
3. 用 NDK/Rust 编译 `libmijiaexec.so` 并放入 `app/lib/arm64-v8a/`；
4. 安装 API 37 与 Build Tools 36，通过 Gradle 构建调试 APK；
5. 上传 Actions artifact。只有推送 `v<versionName>` 标签时才构建正式发布包并创建 GitHub Release。

## 4. 验证

```bash
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
unzip -l app/build/outputs/apk/release/app-release.apk | grep -E 'classes.dex|lib/arm64-v8a/libmijiaexec.so'
```

## 签名与升级

正式发布要求配置以下 GitHub Actions Secrets：

- `MIJIA_KEYSTORE_BASE64`
- `MIJIA_RELEASE_STORE_PASSWORD`
- `MIJIA_RELEASE_KEY_ALIAS`
- `MIJIA_RELEASE_KEY_PASSWORD`

工作流不再每次生成临时证书，也不会覆盖已发布版本的 APK。若无法取得旧 APK 对应的证书，首次切换到固定发布证书时必须卸载旧版后重新安装并扫码登录。
