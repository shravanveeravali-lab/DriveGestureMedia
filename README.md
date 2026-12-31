# Drive Gesture Media

Minimal-battery Android app that adds **lock-screen swipe gestures** for media playback while driving (built for AMOLED displays like the Motorola Edge 80 Pro).

## Gestures
- **Swipe Left** → Previous track
- **Swipe Right** → Next track
- **Swipe Up** → Pause / Stop
- **Swipe Down** → Play / Resume

## Activation & Battery Design
- Event-driven (`AudioDeviceCallback` + `MediaSessionManager` + `ACTION_SCREEN_OFF`) — zero polling loops.
- True AMOLED `#000000` gesture pad with adjustable dimness (default `4%`).
- Shows **over** the lock screen without unlocking your device.
- Automatically dismisses itself once music stops and Bluetooth disconnects.
- Includes a **Quick Settings Tile** (`Drive Gestures`) to toggle like a native device setting.

## Lightweight CLI Build & Install (No Android Studio)
1. Install JDK 17 and Platform Tools (`adb`):
   ```powershell
   winget install EclipseAdoptium.Temurin.17.JDK
   winget install Google.PlatformTools
   ```
2. Install Android Command-Line Tools (for SDK 35 / build-tools) and set `ANDROID_HOME` to your SDK folder.
3. Accept licenses & install SDK 35:
   ```powershell
   sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
   ```
4. Build and install on your USB-connected phone (with **USB debugging** enabled):
   ```powershell
   gradle assembleDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   ```

## First-Time Phone Setup
1. Open **Drive Gesture Media**.
2. Tap **Grant Notification Access** (lets it read track info and control Spotify, YouTube Music, etc.).
3. *(Optional)* Tap **Allow Display Over Other Apps** for faster lock-screen launch.
4. *(Recommended on Motorola)* Tap **Disable Battery Restriction** and set the app to **Unrestricted**.
5. Flip **Enable Driving Gesture Mode** (or add the **Drive Gestures** Quick Settings tile).
