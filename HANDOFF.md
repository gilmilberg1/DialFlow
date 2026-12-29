# DialFlow handoff
Read this first. Updated 2026-12-29.

## State
- Branch `claude/premium-design-drag-ydkes5`, from main 7476a0c. **main is untouched**, merging waits for the owner's approval.
- The cream and gold identity, all screens and the continuous drag overlay are implemented. Codex's favorites import is preserved. Its only change is reading PHOTO_URI for sharper pictures.
- Every push runs unit tests, lint, the release build and an emulator walk through the app. See the latest run of "Android checks".
- Delivery: the `downloads` branch, permanent link in README.md. New signing identity, read SIGNING.md before delivering.

## Results
See the bottom of this file for the verified commit, counts and file checksum.

## Next steps
1. Owner checks on a Galaxy S25 FE: gesture comfort, haptic strength, frame rate, Samsung favorites, dual SIM call handoff, TalkBack. TEST_PLAN.md has the list.
2. Tune LOCK_DP, ARM_DP, DISARM_DP in Gesture.kt and the springs in Stage.kt from that feedback.
3. Ask for approval to merge to main.
4. Later: baseline profile, R8, contact list title panel.

## Known limits
- Never run on a physical phone. The emulator has no Samsung apps, WhatsApp or vibration motor.
- Favorites that Samsung keeps outside the public contacts provider cannot be read.
- A phone with the Codex debug build must remove it once before installing, because its signing key is not available here.
- The hosted emulator crashes with `-gpu swiftshader_indirect` while it draws the blurred overlay. The drag job uses lavapipe. The emulator renders about 5 frames per second, so its video shows states, not smoothness.

## Environment notes
The Claude container cannot reach dl.google.com or the Actions artifact storage. Builds run on GitHub Actions, captures come back through `[captures]` commits and builds through `[deliver]`. Job logs are readable with `gh api`.
