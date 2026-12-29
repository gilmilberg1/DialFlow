# DialFlow handoff
Read this first. Updated 2026-12-29.

## State
- Branch `claude/premium-design-drag-ydkes5`, from main 7476a0c. **main is untouched**, merging waits for the owner's approval.
- **The drag was redesigned after 0.2.1.** The owner found the overlay exaggerated and chose the calm drag (DESIGN_SYSTEM.md). It is on the branch, last changed in d382855, and not delivered yet. 35 local tests, lint and both emulator walks passed on it. The owner has not tried it on a phone.
- The owner also finds things missing in the screens (density, amount of gold, recent calls are being discussed). Do not change the screens before that is settled.
- The cream and gold identity and all screens are implemented. Codex's favorites import is preserved. Its only change is reading PHOTO_URI for sharper pictures.
- Every push runs unit tests, lint, the release build and an emulator walk through the app. See the latest run of "Android checks".
- Delivery: the `downloads` branch, permanent link in README.md. New signing identity, read SIGNING.md before delivering.

## Results
See "Verified build" at the end of this file.

## Next steps
1. Owner checks on a Galaxy S25 FE: gesture comfort, haptic strength, frame rate, Samsung favorites, dual SIM call handoff, TalkBack. TEST_PLAN.md has the list.
2. Settle and build the screens with the owner, then deliver one version with both.
3. Ask for approval to merge to main.
4. Later: baseline profile, R8, contact list title panel.

## Known limits
- Never run on a physical phone. The emulator has no Samsung apps, WhatsApp or vibration motor.
- Favorites that Samsung keeps outside the public contacts provider cannot be read.
- A phone with the Codex debug build must remove it once before installing, because its signing key is not available here.
- The hosted emulator crashed with `-gpu swiftshader_indirect` while it drew the old blurred overlay, so the drag job uses lavapipe. The emulator renders about 5 frames per second, so its video shows states, not smoothness.

## Environment notes
The Claude container cannot reach dl.google.com or the Actions artifact storage. Builds run on GitHub Actions, captures come back through `[captures]` commits and builds through `[deliver]`. Job logs are readable with `gh api`.

## Verified build (delivered, still with the old drag)
DialFlow 0.2.1, versionCode 3, source commit ddfdadb, APK SHA-256 `47751c6315b47dc1a835a3d1a3e8410801c46b4c955d9bf10f7463b121f65036`.
- 34 local tests passed, 0 failed, 0 skipped. Codex left 30. One old assertion was replaced on purpose, because direction may now change before release (DECISIONS.md).
- Lint job passed. Three instrumentation tests passed on the emulator.
- Two emulator walks, 37 captures, no crash logged. Every cancelled drag stayed in the app. An armed release upwards produced exactly one browser question, since WhatsApp is not installed there. A call gesture was never released.
- A contact starred and unstarred in the provider while the app was open appeared and disappeared.
- The `downloads` branch checks the delivered file separately: official signature check, install and start. See its "Verify download" run.

Nothing is uncommitted. Not run on a physical phone.
