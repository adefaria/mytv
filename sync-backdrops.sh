#!/usr/bin/env bash
set -euo pipefail

TV_TARGET="${1:-192.168.86.199:5555}"
SRC_DIR="/nas/Pictures/Login Screens"
DEST_DIR="/sdcard/Pictures/MyTVBackdrops"

if [[ ! -d "$SRC_DIR" ]]; then
    echo "Source directory not found: $SRC_DIR" >&2
    exit 1
fi

echo "Connecting to $TV_TARGET..."
adb connect "$TV_TARGET" >/dev/null

echo "Preparing $DEST_DIR on $TV_TARGET..."
adb -s "$TV_TARGET" shell "mkdir -p '$DEST_DIR'"

echo "Syncing backdrops from $SRC_DIR..."
adb -s "$TV_TARGET" push "$SRC_DIR/." "$DEST_DIR/"

echo "Granting storage permissions to com.defaria.mytv..."
adb -s "$TV_TARGET" shell pm grant com.defaria.mytv android.permission.READ_MEDIA_IMAGES 2>/dev/null || true
adb -s "$TV_TARGET" shell pm grant com.defaria.mytv android.permission.READ_EXTERNAL_STORAGE 2>/dev/null || true

echo "Backdrop sync complete."
