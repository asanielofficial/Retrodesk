# Retrodesk

Android home-screen launcher in the style of Windows Classic, with Luna and Aero themes.
Kotlin + Jetpack Compose, minSdk 26, targetSdk 35.

## Build and install
1. Open this folder in Android Studio (Ladybug or newer). It downloads Gradle 8.14.3 and the dependencies.
2. Plug in the phone with USB debugging on, then Run.
3. Press Home, choose **Retrodesk**, then **Always**.
4. Control Panel → Behavior → **Allow notification access** to fill the tray.

To build from a terminal instead, run `gradle wrapper` once to create `gradlew`, then `./gradlew installDebug`.

## Not done yet
- Work-profile apps are not listed.
- Stand By is an overlay. Turning the screen off needs device-admin rights.
- Windows have no resize handles. Double-tap the title bar to maximize.
- Aero glass is translucent but not blurred.

## v1.0 notes
- Web Explorer runs on GeckoView (Firefox's engine). uBlock Origin is downloaded by the workflow and bundled; add-ons install from the Add-ons window or any .xpi link.
- Build needs Gradle 8.14.3, AGP 8.13.0, Kotlin 2.4.21 and compileSdk 36 (GeckoView's requirement). GeckoView is pulled as `161.+` from maven.mozilla.org.
- Deleted files go to a hidden `.RetroDeskBin` folder on the same storage; Recycle Bin restores them.
