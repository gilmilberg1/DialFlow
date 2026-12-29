# DialFlow development contract
Read HANDOFF.md first, then ROADMAP.md, PRODUCT_SPEC.md, DESIGN_SYSTEM.md, ARCHITECTURE.md, DECISIONS.md, TEST_PLAN.md and README.md. Check branch, working tree and attachments before editing. Preserve user changes. Keep each checkpoint small, update handoff and roadmap as work changes and commit separately. Use English for code comments and technical documentation. Localize UI in English and Hebrew.

DialFlow is a native favorites-first companion. Automatically read public Android starred contacts without writing back. Preserve local customization, privacy and default Samsung telephony. Never place calls or send messages in tests. Test both languages and physical gestures. Run focused tests then assembleDebug testDebugUnitTest lintDebug. Run connectedDebugAndroidTest only with a device. Report actual results, outstanding risks and uncommitted changes.

The supplied visual reference is mandatory. Keep the original in docs/design and rendered app captures in docs/screenshots. If missing, ask for it and record the blocker. Never invent a replacement or treat a preview or test pass as visual approval. Resolve sync and visual corrections before new features.

For any APK intended to update an existing installation, read SIGNING.md first. Use scripts/build-update.sh from a clean committed checkout. Never deliver an unverified local build as an update, replace the signing identity, commit a keystore or advise uninstalling to bypass a mismatch.
