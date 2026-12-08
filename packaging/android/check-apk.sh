#!/usr/bin/env bash
set -euo pipefail

if (( $# != 1 )); then
    echo "Usage: $0 <editor-arm64.apk>" >&2
    exit 2
fi
: "${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the Android build tools directory}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the installed NDK}"
apk=$1
app=$(basename "$apk" -arm64.apk)
case "$app" in
    soundcraft|effectcraft|lightcraft|photocraft|filmcraft|vectorcraft) ;;
    *) echo "Expected an ArtCraft editor APK" >&2; exit 2 ;;
esac

stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
llvm="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$ANDROID_BUILD_TOOLS/apksigner" verify --verbose "$apk"
"$ANDROID_BUILD_TOOLS/zipalign" -c -P 16 4 "$apk"
"$ANDROID_BUILD_TOOLS/aapt2" dump badging "$apk" > "$stage/badging"
for field in "package: name='com.everythingmaven.$app'" "native-code: 'arm64-v8a'" \
    "minSdkVersion:'28'" "targetSdkVersion:'36'" "launchable-activity: name='com.everythingmaven.artcraft.FilesActivity'"; do
    grep -F "$field" "$stage/badging"
done
unzip -p "$apk" classes.dex > "$stage/classes.dex"
"$ANDROID_BUILD_TOOLS/dexdump" "$stage/classes.dex" > "$stage/dex"
grep -E "Class descriptor[[:space:]]*:[[:space:]]*'Lcom/everythingmaven/artcraft/FilesActivity;'" "$stage/dex"
library="lib/arm64-v8a/lib${app}_android.so"
# Stream the uncompressed library to LLVM to avoid staging a second copy of large editors.
unzip -p "$apk" "$library" | "$llvm/llvm-readelf" -h -lW - > "$stage/elf"
grep -E 'Machine:[[:space:]]+AArch64' "$stage/elf"
awk '$1 == "LOAD" {
    print
    if ($NF !~ /^0x(4000|8000|[1-9a-f][0-9a-f]{4,})$/) invalid = 1
    count++
} END { exit (!count || invalid) }' "$stage/elf"
unzip -p "$apk" "$library" | "$llvm/llvm-nm" -D --defined-only - > "$stage/exports"
for symbol in android_main ANativeActivity_onCreate; do
    awk -v symbol="$symbol" '$NF == symbol { print; found = 1 } END { exit !found }' "$stage/exports"
done
sha256sum "$apk"
