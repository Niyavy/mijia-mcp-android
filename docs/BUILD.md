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

原生源码和 `include_str!` 用到的 JSON/技能资源都已提交在 `native/`，构建过程不联网。从当前仓库根目录执行：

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

构建机为 arm64 时，NDK 自带的 x86_64 clang 可能无法执行；请在 x86_64 Linux/CI 上构建原生程序。

## 2. 用 Gradle 构建 APK

```bash
./gradlew :app:assembleDebug
# 单测
./gradlew :app:testDebugUnitTest
# 或发布构建（需要发布证书）
./gradlew :app:assembleRelease
```

Release 签名通过环境变量提供，缺少证书时 `assembleRelease` 会直接失败，不会静默退回调试签名；仅在非发布用途下可显式传 `-PallowDebugReleaseSigning=true`：

- `MIJIA_RELEASE_KEYSTORE`
- `MIJIA_RELEASE_STORE_PASSWORD`
- `MIJIA_RELEASE_KEY_ALIAS`
- `MIJIA_RELEASE_KEY_PASSWORD`

JVM 单测在 `app/tests/kotlin/`（`test` sourceSet 指向 `tests/java`、`tests/kotlin`），依赖 `junit:junit:4.13.2`。原生单测：

```bash
cd native/src-tauri
cargo test --locked --no-default-features --features headless --lib
```

启动图标、字符串资源都在仓库里（`app/res/mipmap-*/app_icon.png`），不需从旧 Release 提取。

构建产物：`app/build/outputs/apk/debug/app-debug.apk` 或 `app/build/outputs/apk/release/app-release.apk`。`app/build.sh` 是 `:app:assembleRelease` 的简易包装。

## 3. GitHub Actions

`.github/workflows/android.yml` 有两种 job：

- `native-tests`：安装 `native/rust-toolchain.toml` 指定的 Rust 工具链，运行 `cargo test --locked --no-default-features --features headless --lib`。
- `build`（推送到 `master` 时）：

1. 直接编译已经提交在 `app/src/` 的 Android 源码；
2. 检查并编译已经提交在 `native/src-tauri/` 的原生源码；
3. 用 NDK/Rust 编译 `libmijiaexec.so` 并放入 `app/lib/arm64-v8a/`；
4. 安装 API 37 与 Build Tools 36，运行 `:app:testDebugUnitTest` 并校验 JUnit XML 里的用例数大于 0；
5. 通过 Gradle 构建调试 APK（带 `-PallowDebugReleaseSigning=true`）；
6. 上传 Actions artifact。只有推送 `v<versionName>` 标签时才用固定证书构建正式包，且拒绝覆盖已存在的 Release。

仓库只有这一条发布路径：此前监听 `release-trigger` 文件的工作流已被删除，它会把 master 的调试包直接上传并覆盖成 Release。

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

当前状态：以上 4 个 Secret 已配置在仓库设置里（值只能在 GitHub 设置页覆盖，无法读回）。对应的固定发布证书为 `CN=Mijia MCP Release, O=Niyavy, C=CN`，SHA-256 指纹 `b6293455997008e640a2965c63048595e01dc8e4280dd45358f9f46ff83dd289`；密钥库与密码的本地备份不在仓库中，改动它们前请先确认备份仍在。

工作流不再每次生成临时证书，也不会覆盖已发布版本的 APK。若无法取得旧 APK 对应的证书，首次切换到固定发布证书时必须卸载旧版后重新安装并扫码登录。
