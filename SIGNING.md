# Signing
There are two signing identities. They cannot update each other.

| Identity | Certificate SHA-256 | Key location | Used by |
| --- | --- | --- | --- |
| Delivery (current) | `f433722b9365cce55d06a2f4f4fd84f8e27b88e19af2f05dcb13cb812137e366` | Project shared folder, `dialflow/signing/` (delivery.p12 and delivery.pass). Never in Git, never in CI, never sent. | Every APK from versionCode 2 on |
| Codex debug (retired) | `a5ae7cb849b7422fffc07985036afd6bcda756ab440c4935098df098aa9f67a1` | Only on the Codex machine, `/workspace/.dialflow-signing/debug.keystore` | versionCode 1 builds |

**Why a second identity exists.** On 2026-12-29 development moved to an environment that does not have the Codex key. Nothing in Git can recreate it. A phone that has a Codex build refuses the new one until the old app is removed once, which erases DialFlow's own order, groups and number choices. Android contacts and their stars are not touched. If the Codex key ever turns up and an in-place update of such a phone matters, use the historical procedure below.

## Deliver a build
1. Increase versionCode. Push a commit with `[captures]` in its message and review the Android checks workflow, which builds the release variant and drives exactly that file on an emulator.
2. Push a commit with `[deliver]` in its message. The workflow puts the build, still signed with a throwaway CI key, in `incoming/` on the `downloads` branch.
3. In a checkout of `downloads`, run `python3 <main checkout>/scripts/sign-apk.py <signing folder> incoming/app-release.apk DialFlow.apk`. Only the signing block changes. Write the source commit and both checksums to BUILD.txt, delete `incoming/`, commit and push.
4. The workflow on `downloads` verifies the certificate with the official apksigner, installs the file on an emulator and starts it. Hand out the link only after it passed.

The permanent link is https://github.com/gilmilberg1/dialflow/raw/downloads/DialFlow.apk

Never generate a new key while the delivery key exists. The shared folder is the only copy, so the owner should also keep one in private storage. This is a sideloading key. A Play release would need its own enrollment and approval.

## Historical procedure for the Codex identity
1. Start with the intended trusted Git commit and a clean checkout. Keep the same application ID. Increase versionCode for new deliveries and never downgrade an installed version.
2. Use JDK 21, Bash, sha256sum, ANDROID_HOME pointing at SDK 37 with build tools 36.0.0. The current machine has a private working copy at /workspace/.dialflow-signing/debug.keystore. It may disappear with the workspace. On another machine restore the original debug.keystore from private storage outside Git, restrict it to the build user and set DIALFLOW_DEBUG_KEYSTORE to its absolute path. Preserve the Android debug alias and standard credentials. Never send it in chat, publish it, include it in a bundle or expose it to untrusted build scripts.
3. Run `./scripts/build-update.sh`. It checks the key before Gradle, then verifies the APK certificate and package. Deliver only the successful build/verified/<commit>/DialFlow-debug.apk and provenance.txt. Plain assembleDebug may use a machine-specific debug key. A fresh clone alone cannot sign a compatible update.
4. Before installing on a test phone, inspect the installed version with adb shell dumpsys package app.dialflow.android. Use adb shell pm path app.dialflow.android, pull the reported base.apk and verify its signer with apksigner verify --print-certs. Stop on a mismatch. Never uninstall or clear storage to resolve signing errors. Use adb install -r only for an authorized compatible update and check local data afterwards.

## Storage and scope
The owner needs a durable protected backup of the original keystore, for example in an encrypted private vault. This workspace is not such a backup. A future CI build needs a restricted secret mounted only for trusted builds. Never use this debug key for production. Play App Signing or a new release key cannot be assumed to update these sideloaded debug APKs. Plan production enrollment and data migration separately. No publication is part of this check.
