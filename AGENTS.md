# DialFlow development contract
Read HANDOFF.md first, then only what the task needs: DESIGN_SYSTEM.md for anything visual, DECISIONS.md before changing behavior, SIGNING.md before delivering. PRODUCT_SPEC.md, ARCHITECTURE.md, TEST_PLAN.md and ROADMAP.md hold the rest. The owner's own brief is in docs/brief; START_HERE.md there overrides the older specification.

## Rules
- Resume, do not restart. Preserve user changes and unrelated work. Commit small checkpoints and update HANDOFF.md with each.
- Never publish to a store or merge to main without the owner's approval.
- The Android favorites import in Directory.kt and Book.kt works. Preserve it. Never write to the contacts provider from the app.
- [DialFlow_REFERENCE.png](docs/design/DialFlow_REFERENCE.png) and [GESTURE_REFERENCE.png](docs/design/GESTURE_REFERENCE.png) define the look. **The drag in both images is retired.** The owner tried it, found it exaggerated and chose the calm drag instead (DECISIONS.md, "Calm drag"). Do not restore the dark overlay, blur, fan, extra targets, glow or arrows. For everything else open the images, do not trust their names. Compare real captures with them and record the result in docs/design/VISUAL_REVIEW.md. A passing test is not visual approval.
- Take every color from Look.kt. No dynamic color, no stock green, no rectangular contact tiles. Never draw a cross in any artwork.
- Only GestureReducer decides what a release does. Nothing may dispatch from drawing, animation or preview code.
- Tests use synthetic contacts and never place a call or send a message. scripts/device-check.sh refuses physical devices.
- English for code comments and technical documents. Every user-facing string in values and values-iw.
- Report what actually ran. Say what was not checked on a real phone.

## Working loop
Builds run on GitHub Actions (.github/workflows/android.yml): `apk`, `tests`, `lint` and `device`, an emulator that drives the release build. Put `[captures]` in a commit message to have its screenshots committed to docs/screenshots/device, then run `python3 scripts/compare.py docs/screenshots/device <out>`. Put `[deliver]` in it to hand the build over for signing. With an SDK at hand the same commands work locally: `./gradlew assembleDebug testDebugUnitTest lintDebug`.
