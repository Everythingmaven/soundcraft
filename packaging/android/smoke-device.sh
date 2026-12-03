#!/usr/bin/env bash
set -euo pipefail

if (( $# != 2 )); then
    echo "Usage: $0 <adb-device-serial> <editor-arm64.apk>" >&2
    exit 2
fi
serial=$1
apk=$2
app=$(basename "$apk" -arm64.apk)
case "$app" in
    soundcraft|effectcraft|lightcraft|photocraft|filmcraft|vectorcraft) ;;
    *) echo "Expected an APK produced by build-android.sh" >&2; exit 2 ;;
esac

package="com.everythingmaven.$app"
adb -s "$serial" shell getprop ro.build.version.release
adb -s "$serial" shell getprop ro.product.model
adb -s "$serial" install -r "$apk"
start=$(adb -s "$serial" shell am start -W -n "$package/android.app.NativeActivity")
printf '%s\n' "$start"
grep -Eq '^Status: ok[[:space:]]*$' <<< "$start"
adb -s "$serial" shell pidof "$package"
