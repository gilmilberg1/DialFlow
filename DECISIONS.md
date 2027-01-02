# Decisions
Use Gradle 9.3.1 with AGP 9.1.1 and built-in Kotlin 2.2.10. Compile and target Android 17 (API 37), min 26. Use the stable base API without minor extension APIs. No Play submission. Distribution would require a release key, signed app bundle, privacy and permission disclosures and verification of current Play target and testing policies before submission.

Room starts at schema 1 with exported JSON. Require explicit migrations for future schema versions. Keep preferred numbers verbatim so a change forces the chooser. Use the Android legacy Hebrew resource qualifier values-iw. A read-only phone-row query intentionally omits contacts with no phone number.

Use libphonenumber validity for international links. The illustrative Israeli 054-1 prefix failed metadata validation and is retained as a negative fixture. Service codes go to the system UI.

Use touch slop, 24 dp axis lock, 1.25 dominance ratio, 56 dp release and 500 ms hold. Retreat disarms, re-crossing can arm again, crossing back inside the lock cancels. Haptics fire at most once. Thresholds need device tuning. Short and service numbers use the dialer even with direct-call permission. Keep WhatsApp visibility scoped to consumer and Business packages.

T9 follows ABC/DEF/GHI/JKL/MNO/PQRS/TUV/WXYZ on 2–9. Hebrew uses אבג / דהו / זחט / יכל / מנס / עפצ / קרש / ת on 2–9. Final letters use their ordinary forms. The keypad preserves telephone digit order and physical gestures in RTL. Region uses uppercase two-letter ISO identifiers. Edit mode supports drops on visible tiles and accessibility moves.

Avoid persisting deferred external actions. If Android destroys the screen during a permission request the user should initiate the action again. Native gestures use physical coordinates even when the layout is mirrored. A grid-wide multi-touch veto complements per-avatar reduction. Keep the same Kotlin compiler version as the Android plugin. Evaluate dependency upgrades separately from this tested build.

Schema v2 treats all v1 favorites as local pins because their original source cannot be inferred. Newly discovered system stars append in provider order. Unstarring hides an automatic record without losing order, memberships or number preference. A disappeared phone row also deactivates a local pin. Explicit DialFlow removal clears local customization and hides a current system star until explicit re-add or an observed unstar followed by re-star. Avoid rewriting the list on every refresh, which would erase curated order. Android exposes no guaranteed Samsung-specific priority or private favorites list.

## Slow drag
The 24 dp direction lock and 56 dp commit remain separate from continuous preview. Interpolate directly from touch slop to commit so slow moves stay synchronized without animation lag. Use a 210 ms ease on release or cancellation only. First render with 38 percent portrait travel clipped the subject. Reduce maximum travel to 15.1 percent and shrink by up to 34 percent inside a fixed hit target. Apply opacity to badge colors directly because the native software capture lost intermediate graphics layer alpha. Keep vibration tied to the reducer transition and never trigger an intent from a drawing or animation callback.

## Design references and the overlay (2026-12-29)
Continue on `claude/premium-design-drag-ydkes5`, branched from main at 7476a0c. Main is untouched until the owner approves a merge.

Replace the in-tile portrait motion with an overlay owned by the shell, because the reference dims the whole page including the bars and enlarges the avatar. The reducer stays the only authority: Stage has no access to a dispatcher.

Direction may change before release. Supersedes the earlier rule that leaving the locked axis or falling below 24 dp cancels the whole gesture. Now the preview follows the finger, the 1.25 dominance ratio doubles as hysteresis, ambiguous diagonals are shown disarmed, and a release anywhere but in an armed state cancels. Armed state is kept down to 50 dp so a trembling finger does not flicker. One haptic pulse per crossing into an armed direction, which replaces one per gesture.

Long press remains exclusive. A finger that rests 500 ms and then moves cancels instead of starting a drag.

Settings moved to the bottom bar and call history was left out, both as the gesture reference and the brief say. The gap at its old position is in the reference too. Search opens from the header. Reordering moved from a permanent header button to the actions menu and Settings, since the reference header has no room for it. The favorite star left the contact rows for a call button. Adding and removing stay in contact details and in the add screen.

The Hebrew label of the built-in friends group is קרובים, as in the reference. The stored id is still @friends. Call, SMS and WhatsApp use the reference wording.

Portraits read PHOTO_URI, which the provider resolves to the thumbnail when no larger picture exists. This is the only change to the favorites import. At 124 dp the thumbnail is visibly soft.

Deliver a non-debuggable release variant without shrinking. Debuggable Compose skips compiler optimizations and drops frames in exactly the animation this app is about. No R8 yet, so no keep rules to get wrong.

Build and test on GitHub Actions. The development container cannot reach Google's Maven and SDK hosts.

## Calm drag (2026-12-29)
The owner tried 0.2.1 on a phone, found the gestures exaggerated and chose "direction 1" from a sketch: only the chosen action appears. This supersedes "Design references and the overlay" above for everything visual about the drag. The gesture rules did not change: directions, thresholds, hysteresis, release decides, one action, long press for details.

The pill sits above the picture for every direction, not on the side the finger moves to. At 384 dp a side pill fits only from one column, and below the picture the hand covers it. The picture is limited to the screen, so in an outer column it stops while the finger slides a little further. Other people fade through their own layers instead of a wash over the page, so header and bar stay steady.

## The owner's concept (2026-12-29)
The owner supplied four images and a specification made with another tool and asked for exactly that. It supersedes "Design references and the overlay" and "Calm drag" for everything visual. The images lead over the text.

Said by the owner on top of it:
- No message card. Releasing on WhatsApp opens the chat at once, so image 4 is not built.
- Holding for more than three seconds without moving lets a person be dragged to a new place.
- Recent calls belong in the bottom bar. This lifts the exclusion of call history in PRODUCT_SPEC.md and docs/brief.

Settled while building:
- The ring opens on hold and as soon as a drag starts. Holding used to open the contact's details, so they moved to "more actions" and `Motion.Hold` is gone. A stored mapping for it is ignored.
- Armed at 72 dp instead of 56, so the bridge has room to be seen and the snap reads as one pull. Beside a screen edge the way shrinks to what the finger can reach, at least 36 dp.
- Until the snap the picture gives way by only 10 % of the finger's travel. Images 2 and 3 are read as two moments of one drag: held at its origin with the bridge stretched, then pulled into the target. A first build let the picture follow the finger exactly, and it covered the target and the bridge.
- The target is 135 dp above or below, as in image 2, and 118 dp beside the picture, always in the direction of the finger.
- Side columns, from the owner's phone: "those at the sides can hardly be called". Until 0.3.1 the picture stayed in its column and the finger had 64 dp to the glass for a way of 52. The owner chose that the picture moves to the middle, and that the ring closes at once when the finger lifts. This replaces "the picture never jumps to another column".
- The launcher icon is the owner's own drawing (docs/design/concept/5-app-icon.jpg), traced as vectors in `mark.xml`.
- Reordering is a trade of two places, not an insertion. The owner asked for "a beautiful gesture of swapping", and with an insertion half the page moves.
- WhatsApp is offered only to people who have it ("whoever has no WhatsApp should not see the option"). WhatsApp and WhatsApp Business add a row to each contact they know (`vnd.android.cursor.item/vnd.com.whatsapp.profile` and `...w4b.profile`, the number in DATA1 and DATA3). `Chats` compares those with the person's numbers. Installed but no row at all means that WhatsApp has no contacts permission: nothing is known, so nothing is hidden. Not installed hides it everywhere. The row format comes from public descriptions, not from WhatsApp's own documentation, and has not been checked against the real app.
- The label of image 3 stands above the picture instead of below it. Below, the thumb hides it.
- Five bar items, right to left in Hebrew: contacts, calls, favorites, keypad, settings. The concept draws three.
- The dip travels with the selection. 0.3.0 kept it in the middle, and the owner said it was a drawing and not something with motion: "the dip moves with the choice, and the chosen one becomes the place with the dip". Read every concept image as one moment of something that moves.
- Groups left the main page. The arrange screen offers the filter, and the title shows the chosen group. Data is unchanged.
- The microphone uses the phone's own speech screen and needs no permission. It is hidden where no app offers one.
- Reordering writes the existing `position` column through `Library.reorder`, which the favorites import never rewrites. With a group shown, only that group's people trade places. Screen readers get "move earlier" and "move later" on every person, the arrange screen has arrows.
- The background blur of image 3 is not built. Fading the neighbors reads the same and costs nothing on slower phones.

READ_CALL_LOG is asked for only from the button on the recent calls page and from the line under the favorites, never by itself. Calls are read on demand while one of the two is open, never stored or logged. Google Play restricts this permission to default dialers and a few approved uses, so a Play release would need a decision about this page.

## One question about the number (2026-12-29)
From the owner's phone: the choice of a number opened on every call, for one number stored in two spellings. "It has to be one time, only the first time."
- `merge` joins spellings of one number per contact while the directory loads. All spellings stay in `Line.also`, so older answers still match.
- With numbers that really differ, the answer to the first question is kept in `Star.preferred` for call, message and chat. People who are no favorites get a silent row (`position` -1, inactive, automatic) that never shows and joins the favorites normally if they are added later.
- The phone's own default number counts as an answer. If the stored number leaves the contact, the question returns once.
- "Ask each time" is now stored as an empty text. Before 0.3.4 it was stored like no answer at all, so an old choice of it cannot be told apart and is asked once more.
- A chat goes to a number that has WhatsApp, even when the person's number has none.

## Settings page (2026-12-29)
The owner called the old page "the lowest level" and supplied four images. Where they disagree:
- One theme is marked, in mint. "System" has a half filled circle instead of a second sun.
- Sliders have three stops, because three sizes exist. The help and reset icons stay visible on the whole page, the images show them only at the top.
- The down pill is grey, as in image 2. Pills and the tap row open the action sheet for their direction.
- Members of a group are edited in its sheet and written with the save button. Only favorites can be added, because groups filter the favorites page. Deleting a group asks first.
- Countries come from the phone number library, names from the phone. The stored value is still the two letter region.
- All preference keys are unchanged.

## Calls under the favorites, and the full dialer (2026-12-30)
- The owner asked for the recent calls below the favorites as well, on the same scrolling page, after a line with a heading. It shows the newest eight, folded as on the calls page, and a way to the whole list. It is one item under the grid, so carrying a favorite never scrolls into it.
- The owner decided that Samsung's dialer stays the default. A full default dialer is a switch in the settings, off by default. He approved the drawings and the start the same day.
- What the full dialer does and leaves out is in docs/CALLS.md. Left out on purpose: the line about today's meeting (it needs the calendar) and any sign that somebody is speaking (the app cannot hear the call, the waves are a calm animation).
- The owner after his first real calls, 2026-12-30: he wants the call screen itself every time, not a notification, and nothing over it. See docs/CALLS.md, "Safety".

## Pulling a row (2026-12-30)
- The owner: rows in the lists and in the recent calls are pulled too. Right calls, left opens WhatsApp, and without WhatsApp left is a message. The sides are those of the glass. In the favorites ring left stays a message, that difference is wanted.
- One component does it for every list: `ListRow(swipe = ...)` with `Swipe.kt`. A new list of people or numbers gets it as well, without being asked.
- Nobody can know whether a number outside the contacts has WhatsApp, so left is a message there. For a contact the chat goes to the number of that call if WhatsApp has it, otherwise to the one it has.
- The first clear movement decides between row and page. A slanted one belongs to nobody. It arms at 84 dp, lets go below 70 dp, and a clear quick flick is enough (0.5.1). Pulls that begin in the system's own edge zone are left to the way back.
- **Shape (2026-12-30).** The owner saw three drawings and chose: at rest separate capsules, in the pull the bubble with the bridge, on release a capsule again. Do not bring back dividers or flat rows.
- The owner should not have to ask for gestures or motion that the app already has elsewhere. Carry them to every screen they fit.

## The six gaps (2026-12-30)
The owner approved building all six from HANDOFF.md, in that order and in small versions.
- **The picture opens the card**, in every list. The rest of a call row still calls. Card.kt holds the card of a person and the card of a number outside the contacts, and every page opens them through `rememberCards`.
- ~~Saving, adding to a contact and creating one hand over to the phone's own contact editor.~~ Changed by the owner on 2027-01-02: everything is written inside DialFlow, see HANDOFF.md, 0.9.0.
- The card of an unknown number offers WhatsApp where it is installed, as a choice. Pulling its row left stays a message.
- All or missed is chosen with the strait, not with the settings control (the owner asked for a beautiful bar with a stunning transition). The count on it is of every missed call in the log, the mark on the bottom bar only of the unseen ones.
- No plus sign for a new contact: a person with a pencil.
- **Missed calls.** The calls page shows all or only the missed ones. The bar marks callers nobody has seen: missed according to the phone's own log, newer than the last look at the calls page (`SEEN`), and not called back since. DialFlow cannot mark a call as seen for the phone, only a default dialer may, so it keeps its own moment. The call log is therefore read whenever the app is open and access was given, once for all pages (`LocalLog`).
- **History** stands in the cards, with the length of each call. It is read when a card opens and kept nowhere.
- **SIM.** The row appears only with two cards in use, which needs no permission to know. Names need READ_PHONE_STATE, asked for when the row is touched. DialFlow never asks before a call: without a choice the phone's own setting decides. The choice is stored per person in the options, not in the database, and follows a contact whose key changes.
- **Voicemail** is a long press on 1. The phone knows the number.

## Dragging the screens (2026-12-30)
The owner: "I want to drag the screens with drag gestures and not only through the bar". Own strip instead of the navigation library or a pager: the bar has to follow the same number as the screens, and the rows' and faces' first claim on a finger has to be certain, not a race between touch slops. The navigation library is gone. Screens keep their state because they stay composed.

## Call window and glass controls
Use Android audio state as the source of truth for speaker, Bluetooth and microphone. The finger may light the glass immediately but cannot commit a route. Hold follows the leg state. Keep the existing two-call card and swap/merge positions so accepting a second caller does not lose those controls. A deliberate exit while ringing permits a heads-up alert only. A full-screen intent is reserved for an unseen caller. This reduces surprise re-entry while retaining the locked-screen and missed-window recovery paths.
