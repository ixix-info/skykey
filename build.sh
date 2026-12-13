#!/data/data/com.termux/files/usr/bin/bash
set -e

APP_NAME="skykey"
PKG_PATH="com/example/skykey"
ANDROID_JAR="$HOME/android-sdk/android.jar"
KS="$HOME/skykey.keystore"

echo ">>> 1. 检查依赖"
for cmd in aapt2 javac d8 zipalign apksigner keytool zip; do
    command -v $cmd >/dev/null || { echo "缺少 $cmd，请先 pkg install android-tools openjdk-17"; exit 1; }
done

echo ">>> 2. 检查 android.jar"
if [ ! -f "$ANDROID_JAR" ]; then
    mkdir -p ~/android-sdk
    echo "下载 android.jar ..."
    wget -q -O "$ANDROID_JAR" \
      https://github.com/Sable/android-platforms/raw/master/android-30/android.jar
fi

echo ">>> 3. 清理旧构建"
rm -rf build
mkdir -p build/gen build/classes

echo ">>> 4. 编译资源"
aapt2 compile --dir res -o build/compiled_res.zip

echo ">>> 5. 链接资源 + 生成 R.java"
aapt2 link -o build/unsigned.apk \
    -I "$ANDROID_JAR" \
    --manifest AndroidManifest.xml \
    build/compiled_res.zip \
    --java build/gen

echo ">>> 6. 编译 Java"
javac -source 8 -target 8 \
    -cp "$ANDROID_JAR" \
    -d build/classes \
    java/$PKG_PATH/MainActivity.java \
    build/gen/$PKG_PATH/R.java

echo ">>> 7. 转 DEX"
( cd build/classes && jar cf ../classes.jar . )
d8 --lib "$ANDROID_JAR" --output build/ build/classes.jar

echo ">>> 8. 打包 DEX"
( cd build && zip -uj unsigned.apk classes.dex )

echo ">>> 9. 对齐"
( cd build && zipalign -f 4 unsigned.apk aligned.apk )

echo ">>> 10. 签名"
if [ ! -f "$KS" ]; then
    keytool -genkeypair -keystore "$KS" -alias skykey \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass android -keypass android \
        -dname "CN=SkyKey, OU=Dev, O=Dev, L=City, ST=State, C=CN"
fi
( cd build && apksigner sign --ks "$KS" --ks-pass pass:android \
    --out "$APP_NAME-signed.apk" aligned.apk )

echo ">>> 完成: ~/skykey/build/$APP_NAME-signed.apk"
