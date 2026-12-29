# DialFlow handoff

## Signing continuity takes priority
Development branch work, target github.com/gilmilberg1/DialFlow main. Latest signing implementation 9fb0d0b. Read SIGNING.md before delivering any APK. Check git log -1 and git ls-remote origin refs/heads/main for the current tip. No credentials are in Git.

Verified all three previous deliveries and a fresh local Git clone built with ./scripts/build-update.sh. All have application ID app.dialflow.android and the same signer. A missing key and an unrelated test key both stopped before Gradle. Rebuilding can change the APK file digest. No physical upgrade test was run. No app logic changed after the 30-test gesture run.

The original debug key has a restricted copy on this machine only at /workspace/.dialflow-signing/debug.keystore. A new environment must restore it from owner-controlled secure storage. Durable external backup is still outstanding. Never regenerate it for an in-place update. No release or production signing authorized. Continue the visual and device checks below.

## Current checkpoint on work
Latest interaction implementation 51c6b70, visual correction and native captures 0c64d46. This checkpoint adds UiTest custom mapping regression and the demonstration video. No pending edits expected after commit. Confirm git status -sb and git log -3 --oneline. System favorites sync from 7f5e599 remains enabled.

Gesture.kt exposes progressive Reveal while locking and arming separately. Tile.kt handles rebound, haptics and release. GesturePortrait.kt owns interaction styling and geometry. People.kt leaves name and caption outside touch handling. The initial translation cropped faces. The reviewed version shrinks and offsets the photo while revealing a mapped icon and progress arc. English and Hebrew labels use existing resources. See DESIGN_SYSTEM.md, DECISIONS.md and docs/screenshots/gestures/ for the stills and DialFlow-drag.mp4. ScreenTest.slowDrag exercises physical up, retreat and right in Hebrew with fake dispatch. The video includes pauses and is not a device recording.

### Latest checks
From repository root use JDK 21 and Android SDK 37. In the current cloud instance export JAVA_HOME=/tmp/jdk GRADLE_USER_HOME=/tmp/gh ANDROID_USER_HOME=/tmp/androiduser if still available. Run ./gradlew assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest. Passed with 30 local tests, 0 failures, 0 skips. Lint reported 0 errors, 3 dependency notices. APK v2 signature verified. Debug SHA-256 cfd6390cce6f6523783592daf6f68eb7c93bf76c159fb5b7750d0a2bb2ff753e. Two connected tests built and not executed. No device listed by adb devices. No real calls or messages.

### Next priorities
1. Original screen reference still missing. Only DialFlow_SPEC.md was attached. User previously asked for reference fidelity. Save original in docs/design/ when received. Use the existing renders only for comparison. Replace legacy green shell, chips, typography and navigation using measured reference tokens. Retain the progressive interaction, integrate its palette, render both locales and compare again.
2. On Samsung hardware check slow drags, haptics, photo visibility in 3/4/5 columns, font scaling, scroll cancellation and TalkBack. Rerun connectedDebugAndroidTest only when connected. Check public favorites from Samsung Phone and Contacts, calling handoff with consent, dual SIM, permissions, performance and battery per TEST_PLAN.md.
3. Update the roadmap, handoff, screenshots and verified debug artifact after corrections. Do not publish.

## Historical milestones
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
