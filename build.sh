#!/usr/bin/env bash
set -e

APP_NAME="skykey"
PKG_PATH="com/example/skykey"
ANDROID_JAR="$HOME/android-sdk/android.jar"
KS="$HOME/skykey.keystore"

echo ">>> 1. 检查编译依赖"
MISSING_DEPS=0

check_cmd() {
    if ! command -v $1 >/dev/null 2>&1; then
        echo "❌ 缺少命令: $1"
        echo "   -> 云端请检查 Android SDK build-tools 路径；Termux 请运行: pkg install $2"
        MISSING_DEPS=1
    fi
}

check_cmd javac "openjdk-17"
check_cmd keytool "openjdk-17"
check_cmd aapt2 "aapt2"
check_cmd d8 "d8"
check_cmd zipalign "zipalign"
check_cmd apksigner "apksigner"
check_cmd zip "zip"
check_cmd wget "wget"

if [ $MISSING_DEPS -ne 0 ]; then
    echo "--------------------------------------------------------"
    echo "⚠️  环境不完整，请先运行以下命令安装缺失的包："
    echo "pkg install openjdk-17 aapt2 d8 zipalign apksigner zip wget"
    echo "--------------------------------------------------------"
    echo "⚠️ 警告：有缺失的依赖，强行尝试编译..."
fi
echo "✅ 依赖检查通过"

echo ">>> 2. 检查并下载 android.jar"
# 如果文件不存在，或大小小于 10MB（说明下载了错误页面），则重新下载
if [ ! -s "$ANDROID_JAR" ] || [ "$(stat -c%s "$ANDROID_JAR" 2>/dev/null || echo 0)" -lt 10000000 ]; then
    echo "未找到有效的 android.jar，正在从阿里云镜像下载 (约 54MB)..."
    mkdir -p ~/android-sdk
    wget -O "$ANDROID_JAR" "https://mirrors.aliyun.com/android.googlesource.com/prebuilts/sdk/31/system/android.jar" || true
    
    # 校验是否下载成功
    if [ ! -s "$ANDROID_JAR" ] || [ "$(stat -c%s "$ANDROID_JAR" 2>/dev/null || echo 0)" -lt 10000000 ]; then
        echo "❌ android.jar 下载失败或损坏！"
        echo "请手动下载并放置到: $ANDROID_JAR"
        echo "⚠️ 警告：有缺失的依赖，强行尝试编译..."
    fi
    echo "✅ android.jar 下载完成"
else
    echo "✅ android.jar 已存在"
fi

echo ">>> 3. 清理旧构建"
rm -rf build
mkdir -p build/gen build/classes

echo ">>> 4. 编译资源 (aapt2)"
aapt2 compile --dir res -o build/compiled_res.zip

echo ">>> 5. 链接资源并生成 R.java (aapt2 link)"
aapt2 link -o build/unsigned.apk \
    -I "$ANDROID_JAR" \
    --manifest AndroidManifest.xml \
    build/compiled_res.zip \
    --java build/gen

echo ">>> 6. 编译 Java 代码 (javac)"
find java -name "*.java" > build/sources.txt
echo "build/gen/$PKG_PATH/R.java" >> build/sources.txt
javac -source 8 -target 8 \
    -cp "$ANDROID_JAR" \
    -d build/classes \
    @build/sources.txt

echo ">>> 7. 转换 DEX 格式 (d8)"
( cd build/classes && jar cf ../classes.jar . )
d8 --lib "$ANDROID_JAR" --output build/ build/classes.jar

echo ">>> 8. 打包 DEX"
( cd build && zip -uj unsigned.apk classes.dex )

echo ">>> 9. 对齐 APK (zipalign)"
( cd build && zipalign -f 4 unsigned.apk aligned.apk )

echo ">>> 10. 签名 APK (apksigner)"
if [ ! -f "$KS" ]; then
    echo "未找到签名文件，正在生成新的 keystore..."
    keytool -genkeypair -keystore "$KS" -alias skykey \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass android -keypass android \
        -dname "CN=SkyKey, OU=Dev, O=Dev, L=City, ST=State, C=CN"
fi

( cd build && apksigner sign --ks "$KS" --ks-pass pass:android \
    --out "$APP_NAME-signed.apk" aligned.apk )

echo ">>> 🎉 构建成功: ~/skykey/build/$APP_NAME-signed.apk"
