# MyTV Installation & Configuration Manual

This manual covers building **MyTV**, installing it on **Amazon Fire TV** or **Google TV / Android TV**, configuring auto-launch and privacy hardening, and reverting to the stock launcher if needed.

---

## 1. Prerequisites

- **Build machine:** Linux/macOS/Windows with JDK 11+ (Gradle Wrapper `./gradlew` is included) and Android SDK Platform 34 (`compileSdk = 34`, `minSdk = 26`).
- **ADB (`adb`):** Android Platform Tools installed on your build machine.
- **TV Developer Options:**
  - **Fire TV:** Go to **Settings → My Fire TV → About**, click the device name **7 times** to unlock Developer Options, then enable **ADB Debugging** and **Apps from Unknown Sources** under **Developer Options**.
  - **Google TV / Android TV:** Go to **Settings → System → About**, click **Android TV OS build** **7 times**, then enable **USB / Network debugging** under **Developer Options**.

---

## 2. Build and Install

```bash
./gradlew assembleDebug
adb connect <TV_IP>:5555
adb -s <TV_IP>:5555 install -r app/build/outputs/apk/debug/app-debug.apk
```

Accept the RSA debugging fingerprint prompt on your TV screen if this is your first ADB connection.

---

## 3. Amazon Fire TV Setup (Auto-Launch & Privacy Hardening)

Modern Fire OS builds (such as Fire OS 7.7+) lock down `com.amazon.tv.launcher` and `com.amazon.firehomestarter` so standard `pm disable-user` commands fail with `SecurityException`. MyTV works around this without root using `BootReceiver` (auto-launch on power-on) and `RemoteButtonService` (Home key + Amazon launcher redirection).

Run the included setup script:

```bash
./setup-firetv.sh <FIRE_TV_IP>:5555
```

### What `setup-firetv.sh` does
1. Grants `SYSTEM_ALERT_WINDOW` to `com.defaria.mytv` via `appops` so background activity launches from `BootReceiver` and `RemoteButtonService` are not blocked.
2. Enables `com.defaria.mytv/.RemoteButtonService` in `enabled_accessibility_services` and sets `accessibility_enabled` to `1`.
3. Disables FireOS on-device telemetry, ad-tracking, and featured-content autoplay flags (`USAGE_METRICS_UPLOAD_ENABLED`, `pact_usage_collection_enabled`, `usage_metrics_marketing_enabled`, `amz_limit_ad_tracking`, `limit_ad_tracking`, `non_amz_limit_ad_tracking`, `advertisingIdApp:interestBasedAds:value`, `settingsApp:appUsageData:value`, `settingsApp:deviceUsageData:value`, `featured_item_video_enabled`).
4. Launches `com.defaria.mytv/.MainActivity`.

> **Note:** Because Fire OS protects `com.amazon.tv.launcher` from being disabled, you may occasionally see a brief (~0.5–1s) flash of the stock Fire TV home screen on cold boot or Home press before `RemoteButtonService` redirects back to MyTV. Fire TV Settings and other apps remain unaffected.

### Blocking Fire TV "Phoning Home" with Pi-hole (Recommended)
To stop background Amazon telemetry and prevent forced OTA updates from breaking your setup, block Amazon's tracker and update domains at your network/DNS level (e.g., Pi-hole):

1. **Add HaGeZi's Amazon Native Tracker Adlist** (Pi-hole **Lists / Adlists** → **Update Gravity**):
   ```text
   https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/native.amazon-onlydomains.txt
   ```
   *(On Pi-hole v6, `https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/native.amazon.txt` also works.)*
2. **Add these domains to your Pi-hole Denylist / Blacklist:**
   ```text
   softwareupdates.amazon.com
   ssp.amazon.com
   fireos-fireos-update.s3.amazonaws.com
   metrics.amazon.com
   device-metrics-us.amazon.com
   amazon-adsystem.com
   fireoscaptiveportal.com
   ```
3. Ensure your router or TV DNS points to your Pi-hole IP.

---

## 4. Google TV / Android TV Setup & Restoring Stock

On standard Google TV / Android TV devices, `MainActivity` declares `android.intent.category.HOME`. After installing the APK and enabling `RemoteButtonService` (optional, for hardware button remapping), you can set MyTV as the default Home activity via ADB:

```bash
adb -s <TV_IP>:5555 shell cmd package set-home-activity com.defaria.mytv/.MainActivity
```

To revert a Google TV device back to its stock launcher (`launcherx` & `setupwraith`) and disable `RemoteButtonService`, run:

```bash
./restore-stock.sh <TV_IP>:5555
```

---

## 5. Optional Configuration

### Custom Backdrops
[sync-backdrops.sh](sync-backdrops.sh) pushes local images to `/sdcard/Pictures/MyTVBackdrops` on the TV and grants storage permissions. Edit `SRC_DIR` and the default `TV_TARGET` in `sync-backdrops.sh` to match your environment, then run:

```bash
./sync-backdrops.sh <TV_IP>:5555
```

### Home Assistant Agenda & Weather
In MyTV's **Customize → Home Assistant Settings** menu, enter your Home Assistant base URL and a **Long-Lived Access Token** (stored locally in `SharedPreferences` on the TV—never committed to the repository).

### MQTT Notifications & Ring Doorbell PiP
See [HOME_ASSISTANT_MYTV_NOTIFICATIONS.md](HOME_ASSISTANT_MYTV_NOTIFICATIONS.md) for configuring Mosquitto MQTT alerts (`mytv/notify`) and Ring doorbell picture-in-picture streams.
