# DialFlow
For an in-place update of an existing test installation read [SIGNING.md](SIGNING.md) first and run `./scripts/build-update.sh`. The default local build below is for development only.
Native Android favorites companion. Your existing phone app stays in charge of calls.

Open in Android Studio with JDK 21, SDK platform 37 and build tools 36.0.0. Set ANDROID_HOME or sdk.dir in local.properties. From the repository root run
```
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Windows users can substitute gradlew.bat. Alternatively transfer the debug APK to your device, open it from Files, allow installation from that source temporarily and revoke that access afterwards. API 26+ required. Debug builds are for testing only.

Grant Contacts to load Android starred contacts with phone numbers automatically. No manual import is needed. System changes refresh while open and on resume. DialFlow-only favorites stay pinned. Removing a system favorite here hides it locally. Samsung-specific lists or ordering outside the public Contacts Provider may be unavailable. Samsung Phone and Contacts have not yet been verified on hardware. Use + to select multiple favorites or tap a star in Contacts. Open details to choose a number or assign local groups. Changes to favorites never edit Android contacts.

**Calling safety**. Initial tap and right swipe request a direct call. Turn on confirmation in Settings before exploring gestures. Left opens SMS, up opens WhatsApp, down opens actions and a hold opens details. Directions stay physical in Hebrew. Swipe on photos, scroll from names or gaps. Disable vertical gestures to scroll anywhere. Denied call permission leads to an offer to open the system dialer. SIM choice and in-call controls belong to Android.

Use Edit to drag one avatar onto another visible position. In Settings choose the grid, sizes, theme, region and local groups. Keypad supports long-press 0 for +, clipboard paste, and T9 in both languages. Contact edits open the system editor. The app does not request call history or replace the default dialer.

## Validation and privacy
See [TEST_PLAN.md](TEST_PLAN.md) and [HANDOFF.md](HANDOFF.md) for current results and the device checklist. Open FavoritesPreview in People.kt for a populated English and Hebrew layout or Shell in MainActivity.kt for navigation. Synthetic contacts only exist in tests. Removing a favorite clears its local membership and preference. Deleted provider entries can leave hidden lookup keys and selected numbers in Room until app storage is cleared. Clearing storage removes all local settings and favorites. Links and outgoing intents disclose the selected number to the external handler.

## Preview a gesture
Drag slowly from the portrait. The picture shifts and the mapped action emerges from the opposite edge. A closing ring and optional haptic signal when releasing will execute it. Move back below the threshold before lifting to cancel. Scroll from the names or spaces. For safe exploration enable confirmation first. No direction changes when switching languages.
