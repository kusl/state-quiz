#!/usr/bin/env bash
set -euo pipefail

apk="${1:?usage: check_apk.sh APK}"
tools="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"

"$tools/apksigner" verify --print-certs "$apk"
"$tools/zipalign" -c -P 16 4 "$apk"

permissions="$("$tools/aapt2" dump permissions "$apk")"
if grep -E 'INTERNET|NETWORK|WIFI|BACKGROUND_LOCATION' <<<"$permissions"; then
    echo "error: the app must stay offline and must not ask for background location" >&2
    exit 1
fi
echo "$apk is signed, aligned and offline"
