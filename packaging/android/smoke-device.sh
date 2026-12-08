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
component="$package/com.everythingmaven.artcraft.FilesActivity"
device=(adb -s "$serial")
"${device[@]}" shell getprop ro.build.version.release
"${device[@]}" shell getprop ro.product.model
"${device[@]}" install -r "$apk"
start=$("${device[@]}" shell am start -W -n "$component")
printf '%s\n' "$start"
grep -Eq '^Status: ok[[:space:]]*$' <<< "$start"

# am can report OK before NativeActivity creates its surface. Check that the same process
# survives startup and that Android still reports the editor as resumed.
pid=$("${device[@]}" shell pidof -s "$package" || :)
sleep 5
if [[ -z "$pid" || $("${device[@]}" shell pidof -s "$package" || :) != "$pid" ]]; then
    echo "$app exited or restarted during startup" >&2
    "${device[@]}" logcat -b crash -d -t 80 >&2 || :
    exit 1
fi
activities=$("${device[@]}" shell dumpsys activity activities)
if ! awk -v component="$component" '/mResumedActivity|topResumedActivity/ && index($0, component) { found = 1 } END { exit !found }' <<< "$activities"; then
    echo "$app is running but its activity is not resumed" >&2
    exit 1
fi
printf '%s remained resumed after startup (PID %s)\n' "$app" "$pid"
