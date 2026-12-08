#!/usr/bin/env bash
set -euo pipefail

if (( $# != 1 )); then
    echo "Usage: $0 <directory-containing-six-checkouts>" >&2
    exit 2
fi
: "${ANDROID_PLATFORM_JAR:?Set ANDROID_PLATFORM_JAR to the API 36 android.jar}"
: "${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the Android build tools directory}"

stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
mkdir -p "$stage/res/drawable"
for app in soundcraft effectcraft lightcraft photocraft filmcraft vectorcraft; do
    repo="$1/$app"
    cp "$repo/assets/app-icon/hicolor/128x128/apps/ai.storyteller.$app.png" "$stage/res/drawable/workstation_icon.png"
    "$ANDROID_BUILD_TOOLS/aapt2" compile --dir "$stage/res" -o "$stage/resources.zip"
    "$ANDROID_BUILD_TOOLS/aapt2" link -I "$ANDROID_PLATFORM_JAR" \
        --manifest "$repo/apps/$app-android/AndroidManifest.xml" --version-code 1 \
        --version-name 0.1.0 -o "$stage/resources.apk" "$stage/resources.zip"
    "$ANDROID_BUILD_TOOLS/aapt2" dump badging "$stage/resources.apk" > "$stage/badging"
    grep -Fq "package: name='com.everythingmaven.$app'" "$stage/badging"
    grep -Fq "minSdkVersion:'28'" "$stage/badging"
    grep -Fq "targetSdkVersion:'36'" "$stage/badging"
    grep -Fq "launchable-activity: name='com.everythingmaven.artcraft.FilesActivity'" "$stage/badging"
    printf '%s manifest and launcher resources passed\n' "$app"
done
