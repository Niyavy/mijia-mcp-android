#!/bin/sh
# 构建米家 MCP Android APK（aapt2 + javac + d8 + apksigner，无需 Gradle）
# 所有路径可用环境变量覆盖，便于 GitHub Actions 复用。
set -e

ROOT="${ROOT:-/workspace/mijia-apk}"
TOOLS="${TOOLS:-/workspace/apkbuild/tools}"
AJAR="${AJAR:-/workspace/sdk/android-34/android.jar}"
OUT="$ROOT/build"
KS="${KS:-$TOOLS/debug.jks}"
KSPASS="${KSPASS:-android}"
ALIAS="${ALIAS:-mijia}"
# 版本号（发版改这里；AndroidManifest.xml 里的 versionCode/versionName 需同步）
VERSION_CODE=5
VERSION_NAME=1.0.5

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen" "$OUT/stage"

echo "[1/6] 编译 ZipPack 工具"
mkdir -p "$ROOT/toolsclasses"
javac -nowarn -d "$ROOT/toolsclasses" "$ROOT/tools/ZipPack.java"

echo "[2/6] 编译资源"
aapt2 compile --dir "$ROOT/res" -o "$OUT/res.zip"

echo "[3/6] 链接资源与清单"
aapt2 link -o "$OUT/base.apk" \
    --manifest "$ROOT/AndroidManifest.xml" \
    -I "$AJAR" \
    --java "$OUT/gen" \
    --min-sdk-version 26 \
    --target-sdk-version 26 \
    --version-code "$VERSION_CODE" \
    --version-name "$VERSION_NAME" \
    "$OUT/res.zip"

echo "[4/6] 编译 Java 并 dex"
find "$ROOT/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -nowarn -source 8 -target 8 -encoding UTF-8 \
    -bootclasspath "$AJAR" -cp "$AJAR" \
    -d "$OUT/classes" @"$OUT/sources.txt"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
java -cp "$TOOLS/r8g.jar" com.android.tools.r8.D8 \
    --release --min-api 26 --lib "$AJAR" \
    --output "$OUT/dex" @"$OUT/classes.txt"

echo "[5/6] 打包"
cd "$OUT/stage"
unzip -q "$OUT/base.apk"
cp "$OUT/dex/classes.dex" "$OUT/stage/classes.dex"
mkdir -p "$OUT/stage/lib/arm64-v8a"
cp "$ROOT/lib/arm64-v8a/libmijiaexec.so" "$OUT/stage/lib/arm64-v8a/libmijiaexec.so"
cd "$ROOT"
java -cp "$ROOT/toolsclasses" ZipPack "$OUT/unsigned.apk" "$OUT/stage"

echo "[6/6] 对齐与签名"
zipalign -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
apksigner sign --ks "$KS" --ks-pass "pass:$KSPASS" --key-pass "pass:$KSPASS" \
    --ks-key-alias "$ALIAS" --out "$ROOT/mijia-mcp-android.apk" "$OUT/aligned.apk"
apksigner verify --print-certs "$ROOT/mijia-mcp-android.apk" | head -4

ls -la "$ROOT/mijia-mcp-android.apk"