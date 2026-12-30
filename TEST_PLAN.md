# Validation
## Automated on every push
| Job | Covers |
| --- | --- |
| tests | Reducer (progress, all directions, retreat, direction change, hysteresis, diagonals, origin, hold, lift, shorter way at the edge), ring geometry in every column, reordering, recent calls, remapping, exactly-once dispatch, provider import, migrations, permissions, search, groups, native renders |
| lint | Android lint on the debug variant |
| device | scripts/device-check.sh on an API 35 emulator at 1080x2340, 384 dp wide, Hebrew, with nine synthetic starred contacts in the real contacts provider: import, ring, drag stages in all four directions, retreat, cancel, outer columns, armed release, menu, reordering that survives a restart, recent calls before and after the permission, arrange screen, all tabs, dark theme, a contact starred and unstarred while open, English, large text, landscape, revoked permission, crash log, instrumentation |

The emulator has no WhatsApp, no Samsung apps and no vibration motor. Its timing says nothing about frame rate on a phone. The device script never releases a call gesture.

## Focused notes
Run the README commands from a clean checkout. ShellTest checks tab order and distinct labels. Inspect Shell preview in Android Studio and verify Back from Settings returns to Favorites. For device checks record model, Android version, build and result. Never place a call in automation.

NumberTest covers punctuation, mixed scripts, IL and international conversion, service rejection and stale selections. BookTest uses Robolectric API 35 with a disk database. On hardware deny contacts, retry, deny permanently, open Settings and grant, add two people, assign a group and preferred number, force stop and reopen. Edit, merge and delete contacts outside the app and revoke access while away. Verify no stale numbers are used.

GestureTest checks defaults, custom mapping, axis lock, thresholds, retreat, hold, cancellation, disabled vertical input, edit exclusion, stale targets, fake dispatch count and WhatsApp URL. Repeat in both languages with confirmation enabled. Interrupt touches with Home, second finger and rotation. Verify no confirmation appears after cancellation. Test denied CALL_PHONE, missing handlers and multi-number chooser. Never use an emergency number for validation.

UiTest hosts Compose with a synthetic Directory, actual Room storage, RTL composition, dark palette and increased font scale on Robolectric API 35. Check favorite creation and removal, name filtering, family chip, settings access, accessibility actions, physical swipes and label scrolling. T9Test covers English and Hebrew plus final forms. On a phone rotate in edit mode, drag between slots and reopen, test long-zero plus, backspace, clipboard, regional prefixes and large fonts.

## M4 verification
Run `./gradlew clean`, then `./gradlew assembleDebug testDebugUnitTest lintDebug`. Build device tests with `./gradlew assembleDebugAndroidTest`. Run `./gradlew connectedDebugAndroidTest` only on a connected test device. DeviceTest covers activity recreation under current permissions and isolated database reopen. Repeat after granting and revoking Contacts in system settings. ReadinessTest exercises simulated denied/granted/revoked access with an injected directory, real activity recreation and unavailable external handlers. ScaleTest times three scans of 5,000 synthetic entries over 20 iterations, without UI or IO. Device latency should be measured separately after debounce.

## Physical checklist

Target Samsung Galaxy S25 FE. Android version, One UI version and build ID unknown. No device connected. All rows below are **not run**.

| Check | Expected evidence |
| --- | --- |
| Install debug APK, switch English/Hebrew, rotate, increase font | Insets, system bars, button sizes, RTL order, readable names and physical gestures |
| Grant/revoke Contacts, test restricted profile, edit multi-number contact | Permission recovery, matching thumbnail and label, no stale action |
| Change theme, grid and group, reorder, kill process and restart | Persisted preferences, memberships and order |
| Hold, then drag; hold 3 s and carry a person to a hidden row | Ring opens calmly, the line fills from 1 s, double pulse, the two trade places with a tick, order kept after restart |
| Call and message people in both side columns with the thumb of either hand, starting on every part of the picture | Easy, no back gesture, the picture glides to the middle and home again |
| People with and without WhatsApp, with WhatsApp Business only, with two numbers | The button shows only for those who have it, and the chat opens on the right number |
| Recent calls: allow, make a call, return | New row on top with the right person, missed calls red, no change to the phone's own log |
| Swipe diagonally, retreat, scroll by labels, use two fingers and TalkBack | No unintended action, one haptic when armed, usable custom actions |
| Deny calling then retry, test a device without telephony | Explicit dialer handoff or readable error |
| Only with user consent call a consenting recipient | Exactly one call, Samsung UI and Android SIM selection, unchanged default dialer |
| Full dialer switched on: the test calls of docs/CALLS.md, in their order | Every call rings, shows and can be ended, and the switch gives the role back |
| Open SMS, WhatsApp, Business and missing-app fallback | Intended compose destination, no message sent automatically |
| 5,000 synthetic contacts on test phone | Measure post-debounce search against 300 ms target and inspect frame pacing |
| Background and idle battery | No sustained work, polling, wake locks or network activity |

Record actual device, OS, build ID, checks and failures here when available.

## Provider correction
Run `./gradlew testDebugUnitTest --tests flow.FavoritesTest --tests flow.ReadinessTest`. FavoritesTest uses a read-only ContactsContract fixture, observer notifications, duplicate rows, multiple numbers, contact revision changes, actual SQLite reopen, active/hidden state and a v1 schema migration. ReadinessTest covers denied, granted and revoked access.

Samsung validation remains **not run**. On a consented test phone use Contacts to star one disposable record and Phone to star another. Grant READ_CONTACTS on a fresh install and compare visible entries with both lists. If missing, inspect the public STARRED bit for only the test records using a debug session without logging personal data. Record model, Android and One UI versions, app commit and which app exposed which change. Test unstar, delete, re-star, thumbnail replacement at same URI, background/resume, relaunch, custom order, preference, local hide and no provider writes. Check denied, revoked, no phone rows and empty provider. Never access private Samsung storage.

Run `./gradlew testDebugUnitTest --tests flow.ScreenTest --rerun-tasks` to generate native Robolectric Compose captures under app/build/screens. Inspect PNGs and preserve reviewed captures under docs/screenshots. Four configurations cover 360 and 411 dp, actual Hebrew resources, English, dark, light and empty state. The portrait source is recorded in app/src/test/resources/portraits/README.md. Require separate comparisons with the user image and real-device checks. No live contact data in repository screenshots.

### Slow gesture regression
Run `./gradlew testDebugUnitTest --tests flow.ScreenTest.slowDrag`. Inspect app/build/screens/up-22.png, up-38.png, up-74.png and right-76.png at native size. The 360 dp Hebrew test uses a real Compose pointer stream with 48 ms per 2 dp movement. It retreats after arming WhatsApp and releases below threshold, then drags physically right and releases once to a fake callback. No external intents. Inspect 3/4/5 column layouts, haptic strength, smoothness and scroll arbitration on Galaxy hardware separately.

UiTest.remappedDragAndDisabledDirection verifies a disabled right swipe and message preview when upward action is reassigned. The demo in docs/screenshots/gestures/DialFlow-drag.mp4 combines 90 native capture frames with brief pauses for review. Frame timing in this video cannot establish real device performance.
