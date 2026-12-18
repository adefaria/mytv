#!/usr/bin/env bash
set -euo pipefail

TV_TARGET="${1:-192.168.86.199:5555}"

echo "Connecting to $TV_TARGET..."
adb connect "$TV_TARGET" >/dev/null

echo "Disabling MyTV AccessibilityService..."
adb -s "$TV_TARGET" shell settings put secure enabled_accessibility_services ""
adb -s "$TV_TARGET" shell settings put secure accessibility_enabled 0

echo "Re-enabling stock Google TV Launcher (launcherx & setupwraith)..."
adb -s "$TV_TARGET" shell pm enable com.google.android.tungsten.setupwraith
adb -s "$TV_TARGET" shell pm enable com.google.android.apps.tv.launcherx

echo "Restoring stock Home activity..."
adb -s "$TV_TARGET" shell cmd package set-home-activity com.google.android.apps.tv.launcherx/.home.HomeActivity

echo "Current Home activity:"
adb -s "$TV_TARGET" shell cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN
