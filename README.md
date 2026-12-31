# DialFlow
**Install:** https://github.com/gilmilberg1/dialflow/raw/downloads/DialFlow.apk always holds the latest delivered build. See [SIGNING.md](SIGNING.md) for how it is made and what replacing an older Codex build means. The local build below is for development only.

Native Android favorites companion. Your existing phone app stays in charge of calls.

Open in Android Studio with JDK 21, SDK platform 37 and build tools 36.0.0. Set ANDROID_HOME or sdk.dir in local.properties. From the repository root run
```
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Windows users can substitute gradlew.bat. Alternatively transfer the debug APK to your device, open it from Files, allow installation from that source temporarily and revoke that access afterwards. API 26+ required. Debug builds are for testing only.

Grant Contacts to load Android starred contacts with phone numbers automatically. No manual import is needed. System changes refresh while open and on resume. DialFlow-only favorites stay pinned. Removing a system favorite here hides it locally. Samsung-specific lists or ordering outside the public Contacts Provider may be unavailable. Samsung Phone and Contacts have not yet been verified on hardware. Use + to select multiple favorites, or add one from its details in Contacts. Open details to choose a number or assign local groups. Changes to favorites never edit Android contacts.

**Calling safety**. Initial tap and right swipe request a direct call. Turn on confirmation in Settings before exploring gestures. Left opens a message, up opens the WhatsApp chat, down opens more actions. A hold shows all four around the picture. Directions stay physical in Hebrew. Swipe on photos, scroll from names or gaps. Disable vertical gestures to scroll anywhere. Denied call permission leads to an offer to open the system dialer. SIM choice and in-call controls belong to Android.

Hold a picture for three seconds without moving, then drag the person to a new place. Edit beside the title opens an arrange screen with arrows, adding and the group filter. In Settings choose the grid, sizes, theme, region and local groups. Keypad supports long-press 0 for +, clipboard paste, and T9 in both languages. Contact edits open the system editor. Recent calls asks for the call log only when you allow it on that page, and only reads it. The app does not replace the default dialer.

## Validation and privacy
See [TEST_PLAN.md](TEST_PLAN.md) and [HANDOFF.md](HANDOFF.md) for current results and the device checklist. Open FavoritesPreview in People.kt for a populated English and Hebrew layout or Shell in MainActivity.kt for navigation. Synthetic contacts only exist in tests. Removing a favorite clears its local membership and preference. Deleted provider entries can leave hidden lookup keys and selected numbers in Room until app storage is cleared. Clearing storage removes all local settings and favorites. Links and outgoing intents disclose the selected number to the external handler.

## Preview a gesture
Hold a picture: the ring shows what each direction does. Drag towards one: its button grows and pulls the picture in, and a label says what letting go will do. Return at any time, nothing happens until you lift the finger. Scroll from the names or spaces. For safe exploration enable confirmation in Settings first. Directions are physical and do not change with the language.

### Side-by-side test build
Run `./gradlew -PsidePreview=true assembleDebug` and copy app/build/outputs/apk/debug/app-debug.apk as DialFlow-Preview.apk before running a normal debug build. Verify the package is app.dialflow.android.preview before installing. Only this opt-in debug build uses the Preview label and separate package. Normal builds retain the production ID and label. Never distribute Preview as an update.

Preview has its own permissions and preferences. Grant contacts access to display Android starred contacts. Custom groups, order and preferred numbers are private to each installation. Android allows one default phone app. To test incoming UI, enable Full dialer in Preview and confirm the system prompt. Restore the previous default in Android settings after testing, before removing Preview. OEM recording and other features may be unavailable during the switch.

### Bottom navigation
In Settings, choose Liquid Glass (default) or Living Wave under Bottom navigation. The active bar previews the choice immediately. Both follow page swipes and work in light and dark themes. The selection is stored locally in the current installation and does not change the in-call controls.
