# The full dialer
A switch in the settings, off by default. With it on, DialFlow is Android's phone app and shows every call. The owner keeps Samsung's dialer as the default because it records calls, and turns ours on to try it (2026-12-30).

## What the owner settled
- The pictures in [design/calls](design/calls) lead over any text. 1 and 2 are the owner's, the `state-` ones were drawn in the same style and approved on 2026-12-30.
- Ways out of a caller's picture follow the favorites ring: up WhatsApp, left message, right answers, down declines. Picture 2 shows it otherwise and is overruled here.
- The waves are a calm animation. Android gives an app no sound of a call, so nothing says who is speaking.
- No plus signs. "Waiting for today's meeting" in picture 2 needs calendar access and is left out.
- No recording of our own.

## Files
| File | Owns |
| --- | --- |
| CallState.kt | The rules: `Leg`, `Board`, `CallPull`, `PocketGuard`. No Android call objects, tested in CallStateTest |
| CallService.kt | `InCallService`, the only writer of `Desk.board`. Also `Crash` |
| CallNotice.kt | The call notification and its two buttons |
| Caller.kt | Who is calling, step by step |
| CallActivity.kt | The screen's window, `PlainCallActivity` for after a crash |
| CallScreen.kt, CallArt.kt | Layout and drawing. All numbers are units of the pictures, 756 wide (`Paper`) |
| CallReturn.kt | The capsule that leads back to a running call, and numbers handed over by other apps |
| FullDialer.kt | The switch and the role, and `FloatDoor`, the way to the bubble |
| CallFloat.kt, FloatWindow.kt | The bubble over other apps: motion, drawing and finger, then its two windows |
| Missed.kt | The note about missed calls, its receiver and its buttons |

Touched outside: the manifest, one row in Settings.kt, three lines in MainActivity.kt, one in Keypad.kt, one in Actions.kt.

## Off means off
`flow.PhoneDoor`, the activity alias with the DIAL filters, is disabled in the manifest. Without it Android does not see DialFlow as a possible phone app. The switch enables it and starts Android's own question. Nothing is stored: the switch shows who holds the role. Turning it off disables the alias, and Android gives the role back to the phone's own dialer. If a phone does not do that within three seconds, the page of default apps opens with words that explain the one step. The switch cannot be turned off during a call.

## Safety
A missed incoming call is the worst failure. Therefore:
- Android rings and vibrates. We do not declare `IN_CALL_SERVICE_RINGING`.
- The caller is shown with the bare number first. Name, picture and WhatsApp follow, each on its own, and every failure ends in fewer details (`quietly`).
- Each step of the service stands alone (`step`), so a refused notification does not stop the screen.
- **The call screen opens at once on every incoming call**, whatever is on the phone (the owner, 2026-12-30, after his first real calls). Android allows it because Telecom binds the service with the right to start activities from the background. Before that a phone in use got a bubble at the top, as Android's guide for dialers suggests, and Samsung kept it standing over the call screen.
- The bubble (`Bubble` in CallState.kt) is only for a caller who would not be seen: the screen did not come up within 1.5 s, or somebody left it while it rings. Nobody is pulled back who left. Over the call screen it never stands: the notification then uses the quiet channel. On a sleeping or locked phone the loud one goes out too, as a second way to the screen, until the screen is there. After the power button nothing lights the phone up again.
- Because the screen comes by itself, under a finger that may be scrolling or typing, touches and pulls count only 0.9 s after its first drawn picture (`arrival`).
- `onBind` returns Android's own binder, never null.
- If our process dies during a call, Android goes on with the phone's own dialer. `Crash` remembers it, and for a day, or until the next version, calls use `PlainCallActivity`: a name and Android's own buttons.
- The service and its screens are aware of direct boot, for a call between a restart and the first unlock. Nothing is read from storage then.
- Emergency numbers, service codes and short numbers are handed to the phone's own dialer by name (`ownDialer`), as before.
- In a pocket: with the sensor beside the earpiece covered, the two round buttons take no touch and the screen says to pull the picture. Pulling always stays possible, because a sensor can be stuck. Declining takes 104 dp and a clearly vertical pull, everything else 84 dp.
- The red button takes no touch for 0.9 s after it has got another meaning (call again, or the other call), so a double tap neither calls somebody nor ends the wrong call.
- Where the finger leaves the glass counts for a pull, because a busy phone may skip the last movements.

## States
Choosing (two SIMs, no standing choice: a sheet asks, closing it ends the call), Dialing, Ringing, Active, Held, Ending, Ended. Whoever rings comes first on the screen. `Board.drop` decides whether an end is shown: not for missed and declined callers, not while another call goes on. "End and answer" waits until the line is free, three seconds at most, then answers anyway.

A merged call arrives as one parent with children. The children leave the board and their names stand under "conference call".

## Tests
CallStateTest (rules), CallScreenTest (buttons, pulls, broken lookups), CallActivitiesTest (both screens open, also on Android 9). On the emulator `scripts/calls-check.sh` with calls simulated by its modem: `calls` turns the switch on through Android's own question, takes calls on a phone in use, uses every button, a second call, swap, end and answer, the dark theme, and turns the switch off. `float` has the bubble over other apps, the note about missed calls and the choice of icons. `locked` does it behind a PIN, without permissions, with the process killed, after a restart before the first unlock, and with a crash in the middle of a call. Telecom's own state is what counts there, not the app's.

Put `[captures-calls]` in the last commit of a push to have the pictures of both walks committed. A merge commit on top hides the marker. The walk stands still (animations off) except for its film, because this renderer draws only a few pictures a second; `drawn=` in the log says what has really reached the screen.

An emulator cannot prove: sound, Bluetooth and a car, two SIMs, merging in a real network, the sensor beside the earpiece, Samsung's own behavior.

## Calls to make on the phone, easiest first
1. Turn the switch on. On gil's phone Android refused by itself, because the app came from a file (0.6.0, Dec 30). The sheet that opens then has the steps, and stays until he is back from the page of the app (0.6.1).
2. Unlocked, in any app: have someone call. The call screen opens by itself. Answer there. Next time go home while it rings and answer from the top. Hear and be heard, hang up.
3. Locked, phone on the table: answer with the button, next time by pulling right.
4. Decline once with the button, once by pulling down. Let one ring out and look for the missed call.
5. In a call: speaker, mute, hold, keys (a bank or a service line), phone at the ear and away.
6. Call out from the favorites. Hang up before the other side answers.
7. Leave a call for another app, come back through the capsule or the notification.
8. Bluetooth headset, then the car.
9. A second person calls during a call: answer, swap, merge, end one.
10. In a pocket while it rings. Before the first unlock after a restart.
11. Turn the switch off in the settings and check that a call opens in Samsung's dialer and is recorded again.

If anything goes wrong: phone settings, Apps, Choose default apps, Phone app, and choose Samsung's Phone.

### Window regression checkpoint
When the screen was already seen and the user leaves for Home, keep the high-priority answer/decline notification but omit the full-screen intent. Reserve that intent for an unseen call on lock/sleep or timeout. A delayed timeout checks the current screen owner before attempting recovery. Failed rich and plain posts must not poison the last successful post cache. The archived nine top-edge failures do not establish that an overlay occurred. Re-run the emulator scenarios after the Pillow environment correction and check on Samsung before delivery.

### Incoming replies
Settings → Call replies opens the shared default and a searchable list of contacts. Personal replies are indexed by Android contact lookup key in the private call_replies DataStore. Clearing an override follows the latest default, clearing the default restores the localized first reply. Unresolved callers use the default. A lookup key change can require reassigning an override. No contacts are modified.

SMS opens the response sheet after unlock. Choosing a row explicitly invokes Android Telecom reject-with-message if the call still rings and messaging is available. The free-form composer stays blank. WhatsApp declines after unlock and opens a URL-encoded draft, with a prefilled SMS composer fallback if WhatsApp cannot launch. Neither draft sends automatically. Regular messages and post-call actions do not include the screening text. Delivery depends on device, carrier and installed apps.

### Preview 4 — optional SMS on release
The call replies switch defaults off in the separate reply store. When enabled, an unlocked caller-photo left pull previews the resolved SMS (up to three lines). A valid release with unchanged text requests a single Telecom reject-with-message. Never send from preview, cancellation, another pointer, or a locked screen. If the draft is missing or changed, fall back to the chooser. The message button and accessibility action still open the chooser, and WhatsApp remains manual.

### Preview 5 — drag from the handset
The two incoming circles accept a tap, an upward drag or a pull toward the center. The live hang-up control accepts a tap or upward drag. Redial remains tap only. All drags require 72 dp at release. Ignore canceled, consumed, multi-pointer or covered incoming touches. Keep the hit area fixed while drawing the moving circle, progress rim and tether. Guard changes cancel tracking when the caller or button duty changes. The portrait gestures remain independent.

### Preview 6 — supersedes Preview 5 incoming directions
**The name of the caller** is 92 units while it rings and 84 in every other state but the keypad (38). The owner found 56 and 52 too small and chose this from pictures on 2026-12-31. It shrinks only when it would pass 690 of the 756 units of width, by its measured width and never by counting letters, and ends in dots below 36. The lines under it give way by 26 units, by 22 with two calls. CallScreenTest (`largeNames`) checks that nothing touches it in any state, also on the lowest screen.

Answer moves right or up, decline left or up, independent of language. An elliptical threshold uses 56 dp of horizontal travel or 72 dp of upward travel. This leaves room before the screen edge. Visual travel is bounded independently so a wider red glow stays on-screen. Both circles and the liquid bridge between them (CallRibbon.kt, `band` when animations are off) share HandleMotion offsets through drag and return. The incoming controls use no separate stub. Live hang-up and redial behavior remain unchanged.
