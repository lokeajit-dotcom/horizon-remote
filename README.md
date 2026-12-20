# Horizon Remote

A native Android remote for the **XGIMI Horizon Pro**. It is a phone-side companion to
[andotsy/xgimi-bridge](https://github.com/andotsy/xgimi-bridge): the bridge runs on the projector and
exposes an HTTP API; this app is the remote that talks to it.

Independent project, not affiliated with XGIMI or the bridge's author.

## Features

- D-pad / OK / Back / Menu / Home, volume and mute, projector settings key, auto-focus, assistant key
- Hold a button to repeat (like the physical remote); vibration on press
- Phone volume buttons control the projector while the app is open and connected (can be turned off)
- Power and source switching (Apps / HDMI 1 / HDMI 2)
- White balance and picture sliders, named presets (apply, save, update, delete)
- One-time "Authorize" flow for the bridge's ADB access
- Finds the projector via mDNS ("Find projector on Wi-Fi"), or enter an IP address

## Before you use it

1. Install **xgimi-bridge** on the projector (see its README / Releases) and confirm
   `http://xgimi.local:8080/` opens in your phone's browser.
2. Phone and projector must be on the same Wi-Fi network.

## Get the APK

**Easiest: let GitHub build it.**

1. Create a new GitHub repository and upload everything in this folder (keep the `.github` folder).
2. Open the repo's **Actions** tab. The *Build APK* workflow runs automatically (or press **Run workflow**).
3. When it finishes, open the run and download the `horizon-remote-apk` artifact. Unzip it to get `app-debug.apk`.
4. Copy the APK to your phone, open it, and allow "Install unknown apps" for your file manager or browser when asked.

**Or build locally.** Open this folder in Android Studio (Koala or newer) and press Run, or from a
terminal with JDK 17, the Android SDK (platform 34) and Gradle 8.7+ installed: `gradle assembleDebug`.
The APK lands in `app/build/outputs/apk/debug/`.

## First run

1. Open the app. If it can't reach the projector, tap the gear icon and use **Find projector on Wi-Fi**
   or type the projector's IP address.
2. If you see **Remote needs access**, tap **Authorize**, then accept the "Allow USB debugging" prompt on
   the projector with its physical remote (choose *Always allow*). This is needed only once.

## How it works

The app calls the bridge's HTTP API on port 8080: `POST /api/adb/keyevent/<code>` for buttons,
`POST /api/picture/<knob>` for sliders, `/api/presets` for presets, `POST /api/input` for sources.
Key codes match the ones in the bridge's own web remote (Xgimi-specific: 2099 focus, 2100 power, 2101 settings).

## Notes

- The bridge speaks plain HTTP on your LAN, so the app allows cleartext traffic. Anyone on the same
  network can already reach the bridge; don't expose port 8080 to the internet.
- The bridge was tested by its author only on the Horizon Pro with Android 10; other models or firmware
  may behave differently.
- This is a debug-signed build for personal use.
