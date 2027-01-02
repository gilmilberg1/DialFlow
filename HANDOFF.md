# DialFlow handoff
## 0.9.0: people are edited, created and deleted in DialFlow
The owner asked for it on 2027-01-02 ("everything must be built, with the most impressive UI and UX"). Drawing: docs/design/person/contact-editor.png. Nothing leads to the phone's contact editor any more.

**The card** (Card.kt) has one window and seven sides (`Side`): details, message, edit, delete, an unknown number, someone new, and choosing who gets a number. The picture stays and everything under it turns. Only its editor side and the crop make it grow or step back. ContactEditor.kt holds the lines of the form (`FormLine`), the drop a new line comes from, the wheels of the birthday and the picture that is moved in its circle (`Crop`). The `Draft` lives in the model, so a turned phone or the gallery loses nothing.

**Writing** (Pen.kt). These are somebody's real contacts, so:
- `steps` turns a form into operations for exactly the fields that changed. What the form does not show is never mentioned. A row shared by two fields goes only when nothing at all is left in it.
- Every batch begins by asking Android whether each part that will change still has the version that was read. If not, nothing is written, the form takes over what is new (`Draft.rebase`) and keeps what was typed, and says so.
- `Shelf.writes` lists the accounts that take changes. What only another app keeps (WhatsApp, a SIM card, anything unknown) is shown locked and never written. Someone who has no part of their own gets one, joined to the others (`AggregationExceptions`).
- The same number in two writable accounts is one line, and both rows follow.
- The key of a contact that no account syncs changes with its name. `Model.settle` takes favorite, order, groups, chosen number, SIM and message along at once.
- WRITE_CONTACTS is asked for at the first save, after a sentence of our own. Android usually gives it without a question to whoever has READ_CONTACTS.
- Someone new goes to the phone's default account (`shelves`), or to the one most people are in when the phone names none.

Proof: PenTest (the steps, without a phone) and PenOnDevice (androidTest, started by the drag walk), which compares every row of the phone's table before and after on joined, read-only, changed-meanwhile, new and deleted contacts. Not tried on a real phone: Samsung's own accounts, and a Google account that really syncs.

Found by the walk on 2027-01-02 and fixed here: after a card that was typed in, the focus went to the search field of the page behind it and the keyboard rose over the list (`Sheet` clears it now, 0.8.2 still has it). `flow.Home` is singleTop, because a number that was handed over while DialFlow was open could be taken by the old screen under the new one.

A change of scripts/device-check.sh alone is walked with `[walk]` in the commit message, over the builds of the run that .github/walk.txt names (walk.yml).

## 0.8.2: a personal message in everyone's card
The owner asked on 2027-01-02 why nobody can choose a message for each person: it stood only in the settings. Drawing: docs/design/person/message.png. PersonCard has two sides now (`Side`), and the card never closes between them: the picture stays, the line of the message opens into the glass that is written on (`sharedBounds`) and closes into it again. Editor.kt has the parts: `MessageEditor` (also used by the list in the settings), `glassField`, `Footer`, and `Pour` in Controls.kt is the button whose liquid rises when there is something to save. `Gate` is the one way out: back, a touch beside the card and its sign all ask it first, so nothing unsaved is lost without a question. The long press menu leads to the message too. `followReplies` moves the message when Android gives the contact a new key. `Sheet` is a window over the whole screen now, so that the card stands in what the keyboard leaves free.

## 0.8.1: the closed bubble is small and see-through
The owner tried 0.8.0 on a Samsung on 2027-01-02: the closed bubble was huge and hid what was under it. Approved the same day: docs/design/calls/floating-closed.png. At rest the ball has .56 of its size and .58 of its color (`Drift.REST`, `VEIL`), all of it as one layer, 38 dp from the edge. The time keeps its own size and is a little more solid. Under a finger it fills (`solid`) and grows to .66 (`grown`), and goes back softly when it is let go. The open disc is as before, its ground and the picture grow out of the small ball (`scale`, `seat`). The small window is 88 x 94 dp instead of 128 x 128, so the app below gets more of its touches.

Two see-through windows over each other would flash, so `FloatWindow.hand` passes the picture on only while the bubble is filled: the large window is made ready at the first touch and shows nothing yet, and the bubble fades only when the small one has it back (`Drift.lent`). `docked` keeps a drag from moving the picture inside the small window.

## 0.8.0: a bubble for the running call, and five app icons
At the link since 2027-01-01, version code 33, from 5cf8050, over 0.7.5. 0.7.6 was never delivered, its note about missed calls is part of this. Walks on the emulator: `float` in scripts/calls-check.sh, pictures in docs/screenshots/device/calls-float. Not tried on a real phone yet.

**Bubble.** Drawing approved by the owner on 2027-01-01: docs/design/calls/floating.html. CallFloat.kt holds the motion (`Drift`, plain numbers in dp, tested without Android), the drawing and the finger. It uses `glass` and `hangGlass` of the call screen for the buttons. FloatWindow.kt holds the two windows: a small one at rest, so that the app below keeps its touches, and one over the whole screen while it is carried or open. They hand over only when both show the same picture, so no window moves or changes its size while something moves: `hand` passes the picture on, the bubble waits for a few frames (`Drift.waits`) and then catches up with the finger. `CallService.float` decides: a call goes on, nobody rings, the call screen is not in front, Android's leave is there (`SYSTEM_ALERT_WINDOW`, which Android 15 gives together with the role of the phone app), and the call screen has not crashed lately. Without the leave everything is as before. `FloatDoor` in FullDialer.kt explains it once by itself when DialFlow is the phone app and leads to Android's own page; later it is a switch in the settings. The green capsule inside DialFlow rests while the bubble is up.

**Icons.** Chosen by the owner on 2027-01-01: the glass ball is the default, the handset, the bridge, the color ring and the old fine line can be picked in the settings. docs/design/icons has the drawings, scripts/render-icons.py makes the layers. Each icon is an activity alias with a LAUNCHER filter, and exactly one is enabled (AppIcon.kt). **The alias of the default must keep the name `flow.MainActivity`**: it is the component that icons on home screens point to. What really runs is `flow.Home`, never disabled, and everything inside the app starts that. The change waits until the app is left and never happens during a call, because Android closes a task whose alias is disabled. Some launchers drop a placed icon when its alias goes, the settings say so.

**A repair.** After animations were turned off or on between two calls, a call screen that was used again showed no answer button, because remembered values still looked at the states of before. CallActivity now starts a new page then (`key(still)`).

## 0.7.6: our own note about missed calls
Drawing approved by the owner on 2027-01-01: docs/design/calls/missed.html and missed.png. While DialFlow is the phone app, Android sends `SHOW_MISSED_CALLS_NOTIFICATION` to `MissedReceiver` and posts nothing itself. Missed.kt reads who is still waiting from the call log (`unanswered`), draws the faces and posts one note: face, large name, call back, WhatsApp (only for whoever surely has it) and message; several callers together; the number of calls for the icon, whose look belongs to the launcher. Android puts its own small header above it. It pops up without a sound, and never for an old call. Opening the calls page, a swipe or a button clears it, here and in Telecom. Telecom leaves marking the calls as seen to the phone app, and this app only reads the call log, so `NOTE_SEEN` keeps up to which call everything was seen. When our notifications are off, `Missed.door` disables the receiver, so that the phone shows its own note again. The buttons go through `BackActivity`, which makes Android ask for the lock first.

## 0.7.5: the button that hangs up is liquid, and the end leaves sooner
Drawing approved by the owner on 2027-01-01: docs/design/calls/hang-up.html (open it in a browser). `hangGlass`, `hangHint` and `hangNeck` in CallGlass.kt draw it, `Bottom` in CallScreen.kt moves it. Tap, threshold and guard are as before. The page of an ended call stays 1.5 s (`END_MS`), and 4 s after a touch on it (`END_TOUCHED_MS`), so that "call again" can still be reached.

## 0.7.4: the name of the caller is large
92 units while it rings and 84 during a call, up to 690 wide, see docs/CALLS.md. Pictures and buttons stay where they were.

## 0.7.3: the bridge between decline and answer is liquid
The owner found it too static on 2026-12-31, saw an animation of three strengths and chose the gentle one (`FLOW` .55 in CallRibbon.kt). At rest it flows towards the answer, in a pull it thins, swells and trails, after the release it settles softly. `Ribbon` holds the springs and the outline, `flowing` draws it in the colors of `band`, and `band` itself stays as the still picture for LocalStill. The ends lie under both circles in every frame, also on the way back and while the call is being answered: see RibbonTest. Frames of rest, pull and return come from CallScreenTest (`bridgeFlows`, `darkBridgeFlows`) as sheets in build/screens/bridge, and `[frames]` in a commit message prints them to the log of the tests. Version code 28 and the name 0.7.2 belong to a stronger motion of the round buttons that was called off and never left the machine.

0.7.4 also takes along: the call screen asks whether animations are off each time it comes up. A screen whose call ended behind another app is used again for the next caller and kept the answer from before, so the liquid went on moving after they had been turned off.

## Selected call controls
Shared-clock liquid motion only. See docs/CODEX_LIQUID_MOTION_HANDOFF.md and CallScreenTest frames 200–205.
0.7.1 takes this in from codex/call-liquid-motion (208e2ff) unchanged. The walk of the calls measures it: "Liquid in the buttons that are on" in scripts/calls-check.sh, results in docs/screenshots/device/calls/liquid.txt.

## 0.7.0: the work of Codex is merged into this branch
The owner decided on 2026-12-31: the version of Codex rules for the call screen and the bar. Nothing older comes back and the design stays as it is. From this branch came the strip under the titles that takes no touch (`Veil`), its test, and the tap points of the bubble in scripts/calls-check.sh. The three drawings of in-call buttons from docs outside the repo are superseded. Signing stays as SIGNING.md has it, preview builds are a package of their own and never an update.

## Codex continuation through Preview 7 and the approved A/C artwork

This single handoff commit starts at 75b4489, immediately after Claude's 321e718 and its two emulator capture commits. It contains the cumulative source and test changes through local Preview 7 (23b8a91) plus the final A/C patch. The intermediate private history and reference media are not needed to build.

- Call delivery: preserve Home behavior, quiet on-screen alerts, late and locked recovery, notification coverage and stale-call checks. See docs/CALLS.md.
- Active call: six glass controls use actual audio state. Keep the two-call layout and keypad. Incoming green drags right/up, red left/up, even in RTL. The light bridge follows the moving handset. Hang-up drags up. Preserve tap, cancellation and accessibility.
- Preview builds: opt-in debug package via -PsidePreview=true. Star plus four digits uses existing safety checks. Per-contact replies support drafts and optional SMS on completed swipe. Keep the default off, manual fallback and lock-screen checks.
- Navigation: Settings persists wave_navigation. Chrome and NavigationArt move clean artwork with the existing gesture coordinate. The three nav_*.png textures contain no labels or portraits. Keep live icons and touch targets separate.
- Previously verified on this source tree: 33/33 focused navigation tests with native Robolectric rendering. See TEST_PLAN.md. No device, upgrade or live call claims. Repeat checks after integration.
- Integrate on a new branch from the intended Claude tip. Preserve newer version numbers, header gesture fixes, tests and emulator tap locations. Use the extracted check-call-overlay.py helper when reconciling top_free. Keep both sets of handoff notes. Do not change signing or release settings.

## Earlier project notes at the fork
Read this first. Updated 2026-12-30.

## State
- Branch `claude/premium-design-drag-ydkes5`, from main 7476a0c. **main is untouched**, merging waits for the owner's approval.
- **The owner brought a design of their own** (docs/design/concept) and it is built: curved bar with five items, action ring on hold, liquid bridge, snap with label, reordering after three seconds, recent calls, every other screen and the dark theme in the same language. DESIGN_SYSTEM.md has the measurements, DECISIONS.md, "The owner's concept", what was settled.
- 0.3.2 added side columns that glide to the middle, the hint for reordering, trading places, WhatsApp only for people who have it, and the owner's icon. 0.3.4 asks for a number once. 0.4.0 is the settings page of docs/design/settings, 0.4.1 fits its controls to the images and turns the remaining dialogs into its sheets. 0.4.2 lets a change of theme dissolve. The motion section of the concept has been checked line by line: everything is built except the message card (called off) and the blur of neighboring pictures (they fade).
- 0.4.3 shows the recent calls under the favorites. 0.4.4 pulls rows to both sides in every list (Swipe.kt). 0.4.5 does the same with the numbers of a person, which are also called with a tap, and the keypad vibrates, erases all on a hold and brings the last dialed number back. 0.4.6 opens the color of a pull along the whole row, see DESIGN_SYSTEM.md, "Pulling a row".
- **The full dialer** is a switch in the settings, off by default, built on `claude/full-dialer-estqus` and approved by the owner on 2026-12-30. Read docs/CALLS.md before touching any file whose name starts with Call, or FullDialer.kt: it has the map, the safety rules, what an emulator cannot prove and the test calls for the owner.
- 0.6.4 lets nothing be hit in the top 12 dp of a list, where a picture or row has almost dissolved under the title (`Veil`). A drag of the screen that began there could call the person who had just scrolled out of sight.
- 0.6.3 opens the call screen itself on every incoming call, over any app and without a bubble over it, after the owner had tried real calls with 0.6.1 on the phone (good sound on both sides). See docs/CALLS.md. New in-call buttons are being drawn and wait for the choice of the owner.
- 0.6.2 moves between the screens by dragging them (Strip.kt). A body given to `Shell` is composed for all five pages, so whatever it does by itself has to ask `LocalHere`. See DESIGN_SYSTEM.md, "Dragging a screen".
- 0.6.1: when Android refuses the full dialer ("restricted settings", for apps installed from a file), the steps wait in a sheet until the owner is back (Barred in FullDialer.kt). The walk of the calls plays it with the app op ACCESS_RESTRICTED_SETTINGS.
- 0.6.0 brings in the full dialer from claude/full-dialer-estqus, a switch in the settings that is off. See docs/CALLS.md. Before it went to the link, the signed file itself was installed over 0.5.4 on an emulator (branch downloads, .github/upgrade.sh, workflow "Check a candidate"): favorites, order, groups, chosen numbers and settings stay, no permission or phone app changes while the switch is off, and with it on a call is shown both in use and locked. Use that way for every version that touches calls. No real phone has taken a call with it yet.
- 0.5.4 turns R8 on (app/rules.pro) and lightens the titles of the cards.
- 0.5.3 replaces the all or missed control above the calls with the strait (Strait.kt), and the stock controls in cards and lists with our own (`Mark`, `Tag`, `MenuRow`, the history as a thread). See DESIGN_SYSTEM.md, "The bar for everything".
- 0.5.2 gives the rows of every list their shape: capsules at rest, bubble and bridge in the pull. See DESIGN_SYSTEM.md, "Pulling a row".
- 0.5.1 sticks a pulled row to the finger one to one, reads a flick, lets the row leave in its direction, and ships a baseline profile (app/src/main/baselineProfiles).
- 0.5.0 closes the six gaps of 2026-12-30: cards from a call, saving and copying numbers, new contacts, missed calls alone and marked on the bar, history with length, SIM per person, voicemail. See DECISIONS.md, "The six gaps". SIM choice and voicemail need a phone, the emulator has one card and no voicemail.
- After a sheet is closed its window catches fingers until its exit has ended. On the slow emulator that takes seconds, so the walk waits for the window (`back` in scripts/device-check.sh) instead of a fixed time.
- The owner wants small, quick versions: deliver when unit tests, lint and the release build pass, let the emulator walk run after it, and report what it finds.
- Codex's favorites import is preserved. Its only change is reading PHOTO_URI for sharper pictures.
- Every push runs unit tests, lint, the release build and two emulator walks. See the latest run of "Android checks".

## Next steps
1. Go over the side by sides with the owner (scripts/compare.py, docs/design/VISUAL_REVIEW.md). They compare the same moment with the same people, because a comparison of different states confused them.
2. Deliver, then the owner checks on a Galaxy S25 FE: gesture comfort, haptics, frame rate, Samsung favorites, call log, dual SIM call handoff, TalkBack. TEST_PLAN.md has the list.
3. Ask for approval to merge to main.
4. Later: baseline profile, R8. Measure the first opening of the settings page on a phone: on the slow emulator one capture 1.5 s after the tap still showed the page before it.

## Known limits
- Never run on a physical phone. The emulator has no Samsung apps, WhatsApp or vibration motor, and renders about 5 frames per second, so its video shows states, not smoothness.
- Favorites that Samsung keeps outside the public contacts provider cannot be read.
- Android may hold back call log access for apps installed from a file until "Allow restricted settings" is chosen on the app's info page. Not checked on a phone.
- A phone with the Codex debug build must remove it once before installing, because its signing key is not available here.
- The hosted emulator crashed with `-gpu swiftshader_indirect` while drawing blur, so both walks use lavapipe.

## Environment notes
The Claude container cannot reach dl.google.com or the Actions artifact storage. Builds run on GitHub Actions, captures come back through `[captures]` commits and builds through `[deliver]`. Job logs are readable with `gh api`. A push cancels the run before it.

## Last delivered build
See BUILD.txt on the `downloads` branch. It names the version, the source commit and the hash of the file at the permanent link.
