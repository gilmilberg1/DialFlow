# Signing
There are two signing identities. They cannot update each other.

| Identity | Certificate SHA-256 | Key location | Used by |
| --- | --- | --- | --- |
| Delivery (current) | `f433722b9365cce55d06a2f4f4fd84f8e27b88e19af2f05dcb13cb812137e366` | Project shared folder, `dialflow/signing/` (delivery.p12 and delivery.pass). Never in Git, never sent. In GitHub only as the environment secrets below, once the owner has saved them. | Every APK from versionCode 2 on |
| Codex debug (retired) | `a5ae7cb849b7422fffc07985036afd6bcda756ab440c4935098df098aa9f67a1` | Only on the Codex machine, `/workspace/.dialflow-signing/debug.keystore` | versionCode 1 builds |

**Why a second identity exists.** On 2026-12-29 development moved to an environment that does not have the Codex key. Nothing in Git can recreate it. A phone that has a Codex build refuses the new one until the old app is removed once, which erases DialFlow's own order, groups and number choices. Android contacts and their stars are not touched. If the Codex key ever turns up and an in-place update of such a phone matters, use the historical procedure below.

**Which one is pinned.** On 2026-12-31 the owner asked for the key that updates the installed app. The published versions carry the delivery certificate, so that is the pin. "Preview 7" (branch codex/handoff-preview7-ac) is a debug build of another package, `app.dialflow.android.preview`. It installs beside the app and cannot update it, and no APK of it is in this repository, so its certificate was never compared.

## Signing in GitHub Actions
Status on 2026-12-31: written and tested with throwaway keys. **Not in use yet**: it needs the setup below. The jobs `sign` and `hand-over` have never run, because they need the real secrets. Until then deliver with "Deliver a build".

It lives on the branch `claude/ci-signing-iniekj`, "the signing branch" below. Nothing has to be merged to main. Keep that branch: deleting it stops signing.

`.github/workflows/sign.yml` ("Sign a version") builds one commit without any secret, then a second job that runs nothing from that commit signs it. `scripts/ci-sign.sh` compares the certificate with `EXPECTED_CERTIFICATE` at the top of sign.yml before and after signing. It stops with a clear message when a secret is missing, the keystore does not open or the certificate is another one. The key is on the runner's disk only while the script runs, and is never uploaded or printed.

### Setup, once, by the owner
This repository is public. Its Actions logs and artifacts are public too, the secrets are not. Sessions cannot read or write secrets or environments here (GitHub answers through the proxy: 403), so these steps are his:
1. In the repository's Settings, Environments: create `signing`. Under "Deployment branches and tags" choose "Selected branches and tags" and add `claude/ci-signing-iniekj` alone. **Do this before adding secrets.** Without it, a workflow pushed to any branch could read them. Do not use repository secrets, every branch can read those.
2. In that environment add the secrets:

| Secret | Value | Needed |
| --- | --- | --- |
| `DIALFLOW_KEYSTORE_BASE64` | the keystore file as base64 text | yes |
| `DIALFLOW_KEYSTORE_PASSWORD` | its password | yes |
| `DIALFLOW_KEY_ALIAS` | name of the key | only when the file holds more than one key |
| `DIALFLOW_KEY_PASSWORD` | password of the key | only when it differs from the keystore password |

On the machine that holds the key, with the GitHub CLI signed in as the owner, nothing passes through a screen or a chat:

```
base64 < KEYSTORE_FILE | gh secret set DIALFLOW_KEYSTORE_BASE64 --env signing --repo gilmilberg1/dialflow
gh secret set DIALFLOW_KEYSTORE_PASSWORD --env signing --repo gilmilberg1/dialflow < PASSWORD_FILE
```

Do not start the workflow before step 1. GitHub would create the environment by itself, open to every branch.

Forks and their pull requests get no secrets. Whoever can push to the signing branch can change what the signing job does, so only trusted accounts and sessions may have write access. Being on main would not change that, main is not protected either. Moving to main later means adding it to the environment instead of this branch, and changing `SIGNING_BRANCH` and the push trigger in sign.yml.

### Sign a version, from any session
1. Increase versionCode, push, and let Android checks pass on the commit. It can be on any branch.
2. Start it with the full commit id, always on the signing branch:

```
gh api -X POST repos/gilmilberg1/dialflow/actions/workflows/sign.yml/dispatches -f ref=claude/ci-signing-iniekj -f 'inputs[commit]=FULL_COMMIT_ID'
```

3. When it has passed, `incoming/` on `downloads` holds `signed.apk` and `BUILD.txt`. This does not change the permanent link.
4. In a checkout of `downloads`, `git mv incoming/signed.apk incoming/candidate.apk`, commit with a message that starts with "Candidate" and push. "Check a candidate" installs it over the present version.
5. When that has passed, move the file to `DialFlow.apk` and `incoming/BUILD.txt` to `BUILD.txt`, commit and push. "Verify download" checks the link.

### Change the pinned identity
Only on the owner's word: it decides which phones can update. Change `EXPECTED_CERTIFICATE` in sign.yml, `EXPECTED` in verify.yml and upgrade.yml on `downloads`, and the table above, then replace the secrets.

### Tests
`scripts/ci-sign-test.sh <apk>` makes its own keys and runs on every push of these files to the signing branch, on a real release build: a match signs; another key, a missing secret, a wrong password, a broken file and an ambiguous key all fail, leave no file behind and print no secret.

## Deliver a build
The way in use until signing in Actions is adopted.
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
The owner needs a durable protected backup of the original keystore, for example in an encrypted private vault. This workspace is not such a backup. Never use this debug key for production. Play App Signing or a new release key cannot be assumed to update these sideloaded debug APKs. Plan production enrollment and data migration separately. No publication is part of this check.
