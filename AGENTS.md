# DialFlow development contract
Read HANDOFF.md first, then only what the task needs: DESIGN_SYSTEM.md for anything visual, DECISIONS.md before changing behavior, SIGNING.md before delivering. PRODUCT_SPEC.md, ARCHITECTURE.md, TEST_PLAN.md and ROADMAP.md hold the rest. The owner's own brief is in docs/brief; START_HERE.md there overrides the older specification.

## Rules
- Resume, do not restart. Preserve user changes and unrelated work. Commit small checkpoints and update HANDOFF.md with each.
- Never publish to a store or merge to main without the owner's approval.
- The Android favorites import in Directory.kt and Book.kt works. Preserve it. Contacts are written only through Pen.kt (owner, 2027-01-02): only fields that were changed, only after the save button, as one batch that first asks whether the contact is still as it was read. Any change to `steps` needs PenOnDevice to pass.
- The four images in [docs/design/concept](docs/design/concept) define the look and the gestures, see DESIGN_SYSTEM.md. The owner brought them himself. **DialFlow_REFERENCE.png, GESTURE_REFERENCE.png and CALM_DRAG.png are superseded**: do not restore cream and gold, the dark overlay, the fan or the lone pill. Image 4 (message card) was called off, never build it. Open the images, do not trust their names. Compare real captures with them and record the result in docs/design/VISUAL_REVIEW.md. A passing test is not visual approval.
- The settings page follows its own four images in [docs/design/settings](docs/design/settings).
- **The owner's bar for everything (2026-12-30): a beautiful bar, a stunning transition, an amazing design.** Before delivering, look at every new control and every change of state and ask both questions: is it beautiful, and is its transition. No stock controls, no cuts. See DESIGN_SYSTEM.md, "The bar for everything".
- Take every color from Look.kt. No dynamic color, no rectangular contact tiles, no effects beyond the images. Never draw a cross in any artwork.
- Only GestureReducer decides what a release does. Nothing may dispatch from drawing, animation or preview code.
- The call log is read only while the app is open, after the owner of the phone allows it there: for the calls, the mark on the bar and the history in a card. Never store, log or send it.
- **The full dialer answers real calls, so a missed one is the worst failure.** Follow the safety rules in docs/CALLS.md. While its switch is off, nothing of it may run and the app behaves as before.
- Tests use synthetic contacts and calls and never place a call or send a message. scripts/device-check.sh refuses physical devices.
- English for code comments and technical documents. Every user-facing string in values and values-iw.
- Report what actually ran. Say what was not checked on a real phone.

## Working loop
Builds run on GitHub Actions (.github/workflows/android.yml): `apk`, `tests`, `lint` and `device`, an emulator that drives the release build. Put `[captures]` in a commit message to have its screenshots committed to docs/screenshots/device, then run `python3 scripts/compare.py docs/screenshots/device <out>`. Put `[deliver]` in it to hand the build over for signing. With an SDK at hand the same commands work locally: `./gradlew assembleDebug testDebugUnitTest lintDebug`.
