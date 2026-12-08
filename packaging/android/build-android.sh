#!/usr/bin/env bash
set -euo pipefail

if (( $# != 2 )); then
    echo "Usage: $0 <editor-checkout> <output-directory>" >&2
    exit 2
fi

scripts=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$1" && pwd)
app=$(basename "$repo")
case "$app" in
    soundcraft|effectcraft|lightcraft|photocraft|filmcraft|vectorcraft) ;;
    *) echo "Expected a checkout named after one of the six editors" >&2; exit 2 ;;
esac

: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the installed NDK}"
: "${ANDROID_PLATFORM_JAR:?Set ANDROID_PLATFORM_JAR to the API 36 android.jar}"
: "${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the Android build tools directory}"
: "${ARTCRAFT_KEYSTORE:?Set ARTCRAFT_KEYSTORE to your debug or release keystore}"
: "${ARTCRAFT_KEY_ALIAS:?Set ARTCRAFT_KEY_ALIAS to the keystore alias}"
: "${ARTCRAFT_KEYSTORE_PASSWORD_FILE:?Set ARTCRAFT_KEYSTORE_PASSWORD_FILE to the keystore password file}"

out=$(mkdir -p "$2" && cd "$2" && pwd)
# Stage on the destination filesystem so publishing uses an atomic rename.
stage=$(mktemp -d "$out/.artcraft-$app.XXXXXXXX")
trap 'rm -rf "$stage"' EXIT
mkdir -p "$stage/res/drawable" "$stage/lib/arm64-v8a" "$stage/assets/licenses"

llvm="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$llvm/aarch64-linux-android28-clang"
export CC_aarch64_linux_android="$CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER"
export CXX_aarch64_linux_android="$llvm/aarch64-linux-android28-clang++"
export AR_aarch64_linux_android="$llvm/llvm-ar"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$repo/target}"
CARGO_TARGET_DIR=$(mkdir -p "$CARGO_TARGET_DIR" && cd "$CARGO_TARGET_DIR" && pwd)
cd "$repo"

cargo build --locked --target aarch64-linux-android --package "$app-android"
library="lib${app}_android.so"
cp "$CARGO_TARGET_DIR/aarch64-linux-android/debug/$library" "$stage/lib/arm64-v8a/"
"$llvm/llvm-strip" --strip-debug "$stage/lib/arm64-v8a/$library"
"$llvm/llvm-nm" -D --defined-only "$stage/lib/arm64-v8a/$library" > "$stage/exports"
for symbol in android_main ANativeActivity_onCreate; do
    if ! awk -v symbol="$symbol" '$NF == symbol { found = 1 } END { exit !found }' "$stage/exports"; then
        echo "$library lacks the required symbol $symbol" >&2
        exit 1
    fi
done

# Include the repository and launcher-icon license notices in the package.
for file in LICENSE-MIT LICENSE-APACHE NOTICE ATTRIBUTION.md; do
    if [[ -f "$file" ]]; then
        cp "$file" "$stage/assets/licenses/"
    fi
done
if [[ -f assets/app-icon/LICENSE.txt ]]; then
    cp assets/app-icon/LICENSE.txt "$stage/assets/licenses/app-icon.txt"
fi

"$llvm/llvm-readelf" -d "$stage/lib/arm64-v8a/$library" > "$stage/dynamic"
if grep -Fq '[libc++.so]' "$stage/dynamic"; then
    echo "The app must link the NDK libc++ runtime or use libc++_shared.so" >&2
    exit 1
fi
if grep -Fq '[libc++_shared.so]' "$stage/dynamic"; then
    cp "$llvm/../sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" "$stage/lib/arm64-v8a/"
fi

cp "assets/app-icon/hicolor/128x128/apps/ai.storyteller.$app.png" "$stage/res/drawable/workstation_icon.png"
"$ANDROID_BUILD_TOOLS/aapt2" compile --dir "$stage/res" -o "$stage/resources.zip"
"$ANDROID_BUILD_TOOLS/aapt2" link -I "$ANDROID_PLATFORM_JAR" \
    -A "$stage/assets" --manifest "apps/$app-android/AndroidManifest.xml" --version-code 1 \
    --version-name 0.1.0 -o "$stage/unsigned.apk" "$stage/resources.zip"
mkdir -p "$stage/classes" "$stage/dex"
if [[ -n "${ARTCRAFT_ECJ_JAR:-}" ]]; then
    java -jar "$ARTCRAFT_ECJ_JAR" -8 -classpath "$ANDROID_PLATFORM_JAR" -d "$stage/classes" "$scripts/java/FilesActivity.java"
else
    javac --release 8 -classpath "$ANDROID_PLATFORM_JAR" -d "$stage/classes" "$scripts/java/FilesActivity.java"
fi
"$ANDROID_BUILD_TOOLS/d8" --min-api 28 --lib "$ANDROID_PLATFORM_JAR" --output "$stage/dex" \
    "$stage"/classes/com/everythingmaven/artcraft/*.class
mv "$stage/dex/classes.dex" "$stage/classes.dex"
(
    cd "$stage"
    zip -q -0 unsigned.apk classes.dex lib/arm64-v8a/*.so
)
rm "$stage"/lib/arm64-v8a/*.so
"$ANDROID_BUILD_TOOLS/zipalign" -P 16 -f 4 "$stage/unsigned.apk" "$stage/aligned.apk"
rm "$stage/unsigned.apk"
"$ANDROID_BUILD_TOOLS/apksigner" sign --ks "$ARTCRAFT_KEYSTORE" --ks-key-alias "$ARTCRAFT_KEY_ALIAS" \
    --ks-pass "file:$ARTCRAFT_KEYSTORE_PASSWORD_FILE" --out "$stage/signed.apk" "$stage/aligned.apk"
"$ANDROID_BUILD_TOOLS/apksigner" verify "$stage/signed.apk"
"$ANDROID_BUILD_TOOLS/zipalign" -c -P 16 4 "$stage/signed.apk"
mv "$stage/signed.apk" "$out/$app-arm64.apk"
