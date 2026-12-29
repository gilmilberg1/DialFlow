# DialFlow
Native Android favorites companion. Your existing phone app stays in charge of calls.

Open in Android Studio with JDK 21, SDK platform 37 and build tools 36.0.0. Set ANDROID_HOME or sdk.dir in local.properties. From the repository root run
```
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Windows users can substitute gradlew.bat. Alternatively transfer the debug APK to your device, open it from Files, allow installation from that source temporarily and revoke that access afterwards. API 26+ required. Debug builds are for testing only.

Grant Contacts to list device contacts with numbers. Use + to select multiple favorites or tap a star in Contacts. Open details to choose a number or assign local groups. Changes to favorites never edit Android contacts.
