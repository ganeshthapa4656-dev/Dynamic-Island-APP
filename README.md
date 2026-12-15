# Dynamic Island Pro — expanded S25 Ultra Android source

Native Kotlin + Jetpack Compose project for a Samsung Galaxy S25 Ultra. This is an expanded implementation, not a claim of exact Apple feature parity.

## Features implemented in source
- Black idle overlay positioned from Android `DisplayCutout.boundingRects`, with a fallback size if cutout data is unavailable.
- Animated expansion/collapse for charging and incoming notifications.
- Notification listener that processes visible notification title/body from all apps except this app.
- Basic notification classification for navigation, timer/alarm, calls, and ordinary notifications.
- Media-session lookup through Android `MediaSessionManager`; previous, play/pause, and next tap zones in the expanded media island.
- Incoming-call state detection using `ACTION_PHONE_STATE_CHANGED` when READ_PHONE_STATE is granted.
- Compose settings for notification/media/call toggles, expanded width, collapse delay, and accent-intensity preference.

## Build
Open this folder in Android Studio, allow Gradle sync, then choose **Build > Build APK(s)**. The project uses Android Gradle Plugin 8.7.3, Kotlin 2.0.21, compileSdk 35, and minSdk 29.

## Required setup on phone
1. Install the debug APK.
2. Grant **Display over other apps** and enable the overlay.
3. Open **Grant notification & media access** and enable Dynamic Island Pro under Notification Access.
4. Grant notification permission if Android asks.
5. Grant phone permission for incoming-call state detection.

## Important Android limitations
- Android apps cannot alter the physical camera hardware; the app draws a black overlay over/around the cutout. Exact alignment must be checked on the device.
- Notification access is broad and sensitive. It can read visible notification text from many apps. Some apps redact or omit content, and Android/system notifications may not expose all information.
- Media controls work only when a media app exposes a controllable Android media session and notification access is enabled. Some players restrict transport controls.
- Incoming-call detection displays call state only. It does not provide iOS-style call answering/rejecting controls or caller identity.
- Navigation and timer activity is detected from notifications; Android does not provide a universal live-activity API for every third-party app.
- Battery optimization, One UI background restrictions, overlay permission, and Android version can affect reliability.
- This source has not been compiled or tested on a physical S25 Ultra in this environment. Build it in Android Studio and test each permission/feature before daily use.
