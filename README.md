# MyTV

**MyTV** is a clean, ad-free custom launcher for **Android TV**, **Google TV**, and **Amazon Fire TV** built with Kotlin. It replaces cluttered, ad-heavy stock home screens with a fast, distraction-free interface featuring your own apps, local photo backdrops, weather, Home Assistant agenda integration, remote button remapping, and picture-in-picture MQTT/doorbell notifications.

## Features

- **Ad-Free TV Launcher:** Declares `HOME` and `LEANBACK_LAUNCHER` so it acts as your primary TV home screen.
- **Auto-Launch on Boot:** [BootReceiver](app/src/main/java/com/defaria/mytv/BootReceiver.kt) starts MyTV automatically when the TV powers on (`BOOT_COMPLETED` / `QUICKBOOT_POWERON`).
- **Fire TV Launcher Interception & Button Remapping:** [RemoteButtonService](app/src/main/java/com/defaria/mytv/RemoteButtonService.kt) (an Android `AccessibilityService`) intercepts `KEYCODE_HOME` and redirects away from `com.amazon.tv.launcher` / `com.amazon.firehomestarter` back to MyTV, and lets you remap hardware remote buttons to any installed app.
- **Custom Backdrops:** Push local wallpaper/backdrop images to the TV with [sync-backdrops.sh](sync-backdrops.sh).
- **Weather & Home Assistant Agenda:** Built-in weather ([WeatherDetailActivity](app/src/main/java/com/defaria/mytv/WeatherDetailActivity.kt)) and today's calendar/tasks via Home Assistant ([AgendaDetailActivity](app/src/main/java/com/defaria/mytv/AgendaDetailActivity.kt)).
- **Overlay Notifications & Doorbell PiP:** [DoorbellOverlayService](app/src/main/java/com/defaria/mytv/DoorbellOverlayService.kt) listens over MQTT for Home Assistant alerts and Ring doorbell events, showing non-focus-stealing overlays over any active app.

## Quick Start

```bash
# 1. Build the debug APK
./gradlew assembleDebug

# 2. Install onto your TV over ADB
adb connect <TV_IP>:5555
adb -s <TV_IP>:5555 install -r app/build/outputs/apk/debug/app-debug.apk

# 3. For Amazon Fire TV: enable boot/Home redirect and privacy settings
./setup-firetv.sh <TV_IP>:5555
```

## Documentation

- **[Installation & Configuration Manual](INSTALL.md)** — Full build, ADB setup, Fire TV vs. Google TV configuration, Pi-hole DNS blocking to stop Fire TV telemetry/updates, and restoring the stock launcher.
- **[Home Assistant → MyTV MQTT Notifications](HOME_ASSISTANT_MYTV_NOTIFICATIONS.md)** — Configuring Mosquitto MQTT alerts, calendar/medication reminders, and Ring doorbell PiP.
