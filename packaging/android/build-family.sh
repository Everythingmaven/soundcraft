#!/usr/bin/env bash
set -euo pipefail

if (( $# < 2 )); then
    echo "Usage: $0 <checkouts-directory> <output-directory> [editor ...]" >&2
    exit 2
fi

checkouts=$(cd "$1" && pwd)
out=$(mkdir -p "$2" && cd "$2" && pwd)
scripts=$(cd "$(dirname "$0")" && pwd)
shift 2

if (( $# == 0 )); then
    set -- soundcraft effectcraft lightcraft photocraft filmcraft vectorcraft
fi
for app in "$@"; do
    case "$app" in
        soundcraft|effectcraft|lightcraft|photocraft|filmcraft|vectorcraft) ;;
        *) echo "Unknown editor: $app" >&2; exit 2 ;;
    esac
done

failed=0
for app in "$@"; do
    if (
        target=$(mktemp -d "${TMPDIR:-/tmp}/artcraft-$app.XXXXXXXX") || exit
        trap 'rm -rf "$target"' EXIT
        export CARGO_TARGET_DIR="$target"
        "$scripts/build-android.sh" "$checkouts/$app" "$out" &&
            "$scripts/check-apk.sh" "$out/$app-arm64.apk"
    ) > "$out/$app-build.log" 2>&1; then
        printf '%s APK passed verification\n' "$app"
    else
        printf '%s build or verification failed. See %s/%s-build.log\n' "$app" "$out" "$app" >&2
        failed=1
    fi
done
exit "$failed"
