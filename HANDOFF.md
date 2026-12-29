# DialFlow handoff

## Active gesture checkpoint
Branch work at 2c421af. The user requested progressive feedback during slow drags. Start with Gesture.kt, Tile.kt and People.kt. Expose the mapped action before release, track actual distance, avoid pre-release dispatch and preserve all overrides. Add slow-drag tests and captures to ScreenTest. Existing app retains unapproved legacy styling. The original image is still missing, requested previously. No unrelated changes at start.

## Current correction checkpoint
Branch work. P0 continuity contract 2fb8379, P1 public favorites 7f5e599, baseline renders e46dbba. Latest product commit e4392b2 fixes clipped hints in values and values-iw and captures the regression in docs/screenshots/sync/. No unrelated or outstanding local edits expected after commit. Confirm with git status -sb and git log -1.

Book.kt and exported v2 schema preserve v1 local pins, custom order and groups. Directory.kt reads public starred phone rows first and reconciles on resume and provider notifications. People.kt refreshes thumbnails using revision keys and supports local hides. FavoritesTest covers Room upgrade, observer and restart. ScreenTest draws production components on Robolectric API 35 using an isolated test book and a NASA photo. Screen captures initially timed out with captureToImage, then passed using native Android view drawing. Earlier M4 results below are historical.

### Current evidence
- Run from repository root with JDK 21 and SDK 37. In this instance export JAVA_HOME=/tmp/jdk GRADLE_USER_HOME=/tmp/gh ANDROID_USER_HOME=/tmp/androiduser if those temporary directories still exist. SDK location is in ignored local.properties.
- ./gradlew assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest passed. 26 passed, 0 failed, 0 skipped. Lint 0 errors, 3 dependency warnings. Two connected tests compiled and not run. ADB listed no device. No physical calls or messages.
- app/build/outputs/apk/debug/app-debug.apk verified by apksigner v2. SHA-256 2e330690ce2bf2fc344ffcabe4cd3d1486974f2783ca9d069e7de71612114527. This is a functional test build with legacy visuals.

### Next actions in order
1. Obtain missing original PNG/JPEG from user. Only DialFlow_SPEC.md arrived. Save it under docs/design/ unchanged. Inspect docs/screenshots/baseline/ and docs/screenshots/sync/ alongside it. The compact Hebrew hint now fits. Legacy green accents, stock controls, spacing and abrupt gesture overlay remain unapproved.
2. Follow DESIGN_SYSTEM.md. Extract measured light tokens, derive dark counterparts, centralize components, rebuild favorites, header, navigation, group selectors and animated directional feedback. Preserve physical gesture safety. Rerender and compare until approved. No unrelated features.
3. Follow TEST_PLAN.md for Samsung Contacts and Phone on a real Galaxy S25 FE. Public STARRED exposure, thumbnail refresh, private metadata, actual call handoff, battery and scroll comfort remain unverified. Run connectedDebugAndroidTest only when connected, then repeat regression and package.

The debug app is intended for controlled testing. Tap and swipe right default to direct calling. Start by enabling confirmation in Settings. This companion keeps the existing default phone app. No production signing, upload, real call or outgoing message was performed.

## Milestones

| Milestone | Evidence |
| --- | --- |
| M0 | Bootstrap, shell, bilingual resources. Debug build and 2 tests passed. |
| M1 | Real contacts integration, local favorites, groups and preferred numbers. Debug build and 5 tests passed including Room reopen on Robolectric. |
| M2 | Configurable physical gestures, release checks, chooser and Android intents. Debug build and 11 tests passed including fake dispatch. |
| M3 | Details, actions, T9, edit mode, settings and accessibility. Debug build and 15 tests passed including three Compose tests. |
| M4 | Local validation and packaging. Device acceptance remains open. |

M0–M3 each used `./gradlew assembleDebug testDebugUnitTest`. Tests are cumulative. Early iterations failed on toolchain setup, compilation, invalid fixture assumptions, UI selection and asynchronous result timing. These were corrected. One lint analysis crashed during source changes and succeeded on rerun. The Gradle daemon intermittently logged a KSP AWT disposal exception outside task execution. Generated Room code, database tests and build outputs were checked.

## Remaining checks

- No connected phone or emulator appeared in `adb devices`. Connected instrumentation was not run. Robolectric API 35 is a simulation. The UI tests use injected contacts and action callbacks.
- Follow TEST_PLAN.md on Galaxy S25 FE. Verify actual ContactsContract behavior, real permission prompts, work profiles, stale and merged contact handling, TalkBack, large fonts, Hebrew layout, fast scrolling, and lifecycle interruption. Drag targets must be visible. Repeat moves for distant positions.
- Confirm Samsung calling and dual SIM behavior only with consent. Check SMS and WhatsApp handlers without sending. Battery, UI latency, frame pacing and gesture comfort are unmeasured on hardware.
- No default dialer role, call history, cloud sync, incoming call UI or system favorites edits. Local records for unresolved contacts are hidden and retained. Clearing app storage deletes local state.

## Final local run
- JDK 21, Android SDK 37.0, Build Tools 36.0.0. See README.md for installation. The cloud run used temporary JDK and SDK directories. Use Android Studio or configure your own JAVA_HOME and ANDROID_HOME after a workspace reset.
- `./gradlew clean` passed. `./gradlew assembleDebug testDebugUnitTest lintDebug` passed. 19 tests passed, 0 failures, 0 errors, 0 skipped. Lint reported 0 errors and 3 newer-version notices for the Compose plugin, libphonenumber and Robolectric.
- ScaleTest ran 20 samples of three scans over 5,000 synthetic contacts. Median 6.97 ms, maximum 32.35 ms on this cloud JVM. Excludes debounce, rendering and provider access.
- `apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk` passed with APK Signature Scheme v2. `aapt dump badging` confirmed API 26 minimum, target 37 and launcher flow.MainActivity. SHA-256 `0941ddaf25c31de8fd12def64d5e7b5281b3bd625631b011f41914b302f42b79`.
- `./gradlew assembleDebugAndroidTest` passed. Two device tests compiled, neither executed. No device was available for connectedDebugAndroidTest.

### Implementation after 28e1f88
GestureReducer now publishes tentative and locked Reveal values, Tile handles pointer feedback and rebound, GesturePortrait.kt draws a moving portrait and mapped badge, and People.kt keeps the caption below the touch area. Under test. Next run slow input captures and check early release, remapping and right swipe in Hebrew. Working tree contains this pending change.

### Interaction checkpoint
The vector API names were corrected after an initial compiler failure. ./gradlew testDebugUnitTest --tests flow.GestureTest --tests flow.UiTest passed 11 tests. Committing the interaction and reducer coverage separately. ScreenTest.kt remains in progress for real pointer screenshots. No new SMS or call paths.

### Visual iteration on 51c6b70
The first native RTL slowDrag run passed but captures showed the photo sliding too far through its circular mask, cutting off the face. GesturePortrait.kt now reduces travel and scales the portrait to keep it visible and brings the badge inside sooner. ScreenTest records 2 dp pointer steps over a real photo, checks no early dispatch and checks one fake call after right swipe release. Recheck updated renders before commit.

### Reviewed render checkpoint
Reran ./gradlew testDebugUnitTest --tests flow.ScreenTest.slowDrag after scale and alpha adjustments. Passed. Inspected up-22, up-38, up-56, right-60 and return frames in Hebrew. Gesture captures under docs/screenshots/gestures/. Next check custom mappings, run the full suite and verify the APK and demo. No hardware available.
