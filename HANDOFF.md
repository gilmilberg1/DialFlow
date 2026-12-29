# DialFlow handoff
Read this first. Updated 2026-12-29.

## State
- Branch `claude/premium-design-drag-ydkes5`, from main 7476a0c. **main is untouched**, merging waits for the owner's approval.
- **The owner brought a design of their own** (docs/design/concept) and it is built: curved bar with five items, action ring on hold, liquid bridge, snap with label, reordering after three seconds, recent calls, every other screen and the dark theme in the same language. DESIGN_SYSTEM.md has the measurements, DECISIONS.md, "The owner's concept", what was settled.
- 0.3.0 is delivered. The owner then asked for a glassier bridge, which is 0.3.1.
- Codex's favorites import is preserved. Its only change is reading PHOTO_URI for sharper pictures.
- Every push runs unit tests, lint, the release build and two emulator walks. See the latest run of "Android checks".

## Next steps
1. Go over the side by sides with the owner (scripts/compare.py, docs/design/VISUAL_REVIEW.md). They compare the same moment with the same people, because a comparison of different states confused them.
2. Deliver, then the owner checks on a Galaxy S25 FE: gesture comfort, haptics, frame rate, Samsung favorites, call log, dual SIM call handoff, TalkBack. TEST_PLAN.md has the list.
3. Ask for approval to merge to main.
4. Later: baseline profile, R8.

## Known limits
- Never run on a physical phone. The emulator has no Samsung apps, WhatsApp or vibration motor, and renders about 5 frames per second, so its video shows states, not smoothness.
- Favorites that Samsung keeps outside the public contacts provider cannot be read.
- Android may hold back call log access for apps installed from a file until "Allow restricted settings" is chosen on the app's info page. Not checked on a phone.
- A phone with the Codex debug build must remove it once before installing, because its signing key is not available here.
- The hosted emulator crashed with `-gpu swiftshader_indirect` while drawing blur, so both walks use lavapipe.

## Environment notes
The Claude container cannot reach dl.google.com or the Actions artifact storage. Builds run on GitHub Actions, captures come back through `[captures]` commits and builds through `[deliver]`. Job logs are readable with `gh api`. A push cancels the run before it.

## Last delivered build
DialFlow 0.3.0, versionCode 4, source commit c98bbdf, APK SHA-256 `da39ea84c74f57ddf4d8c770a3dbf3678fec5d440814245b954790bde29d6345`. 43 local tests, lint, the instrumentation tests and three emulator walks passed on it. BUILD.txt on the `downloads` branch always names the current one.
