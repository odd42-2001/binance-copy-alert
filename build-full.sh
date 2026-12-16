#!/usr/bin/env bash
# 完整本地构建：编译真实 AndroidManifest.xml 与 res，再编译 Java 源码、生成 DEX、签名。
# 项目唯一的构建入口；版本号取自 AndroidManifest.xml，输出到 ../02-产物/binance-copy-alert-<versionName>-<后缀>.apk。
set -euo pipefail
PROJECT_ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/android-sdk}}"
PLATFORM="$SDK/platforms/android-34/android.jar"
TOOLS="$SDK/build-tools/34.0.0"
OUT="$PROJECT_ROOT/../09-临时/full-build"
SUFFIX="${1:-full}"

for bin in aapt zipalign; do
  command -v "$bin" >/dev/null || { echo "Missing $bin (apt-get install -y aapt zipalign)" >&2; exit 2; }
done
[[ -f "$PLATFORM" ]] || { echo "Missing Android platform: $PLATFORM" >&2; exit 2; }
[[ -f "$TOOLS/lib/apksigner.jar" ]] || { echo "Missing apksigner.jar under $TOOLS" >&2; exit 2; }
[[ -f "$PROJECT_ROOT/tools/debug.keystore" ]] || { echo "Missing signing key" >&2; exit 2; }

bash "$PROJECT_ROOT/test.sh"
rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen"

# 1) resources + manifest
aapt package -f \
  -M "$PROJECT_ROOT/app/src/main/AndroidManifest.xml" \
  -S "$PROJECT_ROOT/app/src/main/res" \
  -I "$PLATFORM" \
  --min-sdk-version 23 --target-sdk-version 28 \
  -J "$OUT/gen" \
  -F "$OUT/resources.ap_"

# 2) java -> dex
javac -encoding UTF-8 -source 8 -target 8 -classpath "$PLATFORM" -d "$OUT/classes" \
  $(find "$PROJECT_ROOT/app/src/main/java" "$OUT/gen" -name "*.java")
jar cf "$OUT/classes.jar" -C "$OUT/classes" .
java -cp "$PROJECT_ROOT/tools/r8.jar" com.android.tools.r8.D8 --min-api 23 --lib "$PLATFORM" \
  --output "$OUT/dex" "$OUT/classes.jar"

# 3) package
cp "$OUT/resources.ap_" "$OUT/app-unsigned.apk"
(cd "$OUT/dex" && aapt add "$OUT/app-unsigned.apk" classes.dex)
zipalign -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

mkdir -p "$PROJECT_ROOT/../02-产物"
VER_NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$PROJECT_ROOT/app/src/main/AndroidManifest.xml" | head -1)"
APK="$PROJECT_ROOT/../02-产物/binance-copy-alert-${VER_NAME:-unknown}-$SUFFIX.apk"
java -jar "$TOOLS/lib/apksigner.jar" sign \
  --ks "$PROJECT_ROOT/tools/debug.keystore" --ks-pass pass:android --key-pass pass:android \
  --v4-signing-enabled false --out "$APK" "$OUT/app-aligned.apk"
java -jar "$TOOLS/lib/apksigner.jar" verify --verbose "$APK" >/dev/null
printf 'APK: %s\n' "$APK"
sha256sum "$APK"
