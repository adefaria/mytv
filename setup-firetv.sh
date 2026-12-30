#!/usr/bin/env bash
set -euo pipefail

TV_TARGET="${1:-192.168.86.112:5555}"

echo "Connecting to $TV_TARGET..."
adb connect "$TV_TARGET" >/dev/null

echo "Granting overlay permission for reliable Home/boot redirects..."
adb -s "$TV_TARGET" shell appops set com.defaria.mytv SYSTEM_ALERT_WINDOW allow

echo "Enabling MyTV AccessibilityService..."
adb -s "$TV_TARGET" shell settings put secure enabled_accessibility_services com.defaria.mytv/com.defaria.mytv.RemoteButtonService
adb -s "$TV_TARGET" shell settings put secure accessibility_enabled 1

echo "Applying FireOS privacy, ad-tracking, and autoplay limits..."
adb -s "$TV_TARGET" shell "
  settings put secure USAGE_METRICS_UPLOAD_ENABLED 0
  settings put secure pact_usage_collection_enabled 0
  settings put secure usage_metrics_marketing_enabled 0
  settings put secure amz_limit_ad_tracking 1
  settings put secure limit_ad_tracking 1
  settings put secure non_amz_limit_ad_tracking 1
  settings put secure advertisingIdApp:interestBasedAds:value 0
  settings put secure settingsApp:appUsageData:value 0
  settings put secure settingsApp:deviceUsageData:value 0
  settings put global com.amazon.tv.settings.featured_item_video_enabled 0
  settings put global com.amazon.tv.settings.featured_item_video_volume 0.0
"

echo "Launching MyTV..."
adb -s "$TV_TARGET" shell am start -n com.defaria.mytv/.MainActivity

echo "Done. Note: On Fire OS 7.7+, Amazon protects system packages from 'pm disable-user',"
echo "so block Amazon telemetry and OTA domains at your router/Pi-hole to prevent phoning home."
