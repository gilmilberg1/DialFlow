# DialFlow handoff

## Current correction checkpoint
Branch work. Last prior checkpoint 2fb8379 (continuity contract). This commit implements P1. Book.kt and exported schema 2 add active, hidden and automatic states with v1 migration. Directory.kt queries public starred phone rows first, then reconciles the full list on resume and provider changes. People.kt honors local hides, revision-aware thumbnails and permission gating. FavoritesTest.kt covers a read-only provider, notifications, restart, unstar, deletion and upgrade. README, architecture, decisions, test plan and roadmap describe behavior. No unrelated changes.

Focused ./gradlew testDebugUnitTest runs with --tests flow.BookTest --tests flow.ReadinessTest and separately --tests flow.FavoritesTest passed (4 + 3). Next capture legacy baseline screens, run full regression and package. Samsung hardware not connected. Awaiting original image under docs/design/ before design extraction and comparison. No visual acceptance. See ROADMAP.md.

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
