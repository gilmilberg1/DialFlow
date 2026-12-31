# Visual review
Same moment, same people, same window shape (384 x 683 dp): the owner's concept on the left, the release build on an emulator on the right. Made by `scripts/compare.py docs/screenshots/device/concept <out>`.

| Moment | Comparison |
| --- | --- |
| Ring open | [ring.jpg](comparison/ring.jpg) |
| Drag, bridge stretched | [bridge.jpg](comparison/bridge.jpg) |
| Ready to release | [snap.jpg](comparison/snap.jpg) |

## What still differs, on purpose
- Five items in the bar instead of three. The owner asked for recent calls, settings joined to keep both sides even.
- The label at the snap stands above the picture, not below it, where the thumb would hide it.
- The picture gives way by a tenth of the drag, so the bridge is a few dp shorter than drawn.
- No blur over the page at the snap. The people next to the target fade instead.
- The one blurred man, the repeated names and the iPhone status bar of the images are not design.
- Image 4 was called off by the owner.

## What the owner said and what changed
- "The circle in the bar is lit too much in green around it": the light is now a faint tone inside the dip.
- "The drawings are finer, a little less dark and thinner": icons, ring lines, dashes and labels were measured on five times enlarged crops and redrawn. See "Delicacy" in DESIGN_SYSTEM.md.
- "The white tube is thicker, more curved and has a glowing white highlight": the bridge has a new geometry (`bridge`, `neck`) and edges made of light.
- "Look at the transparency, it is like a white tube, ours looks flat" (0.3.0): the strokes and the fill are gone. The bridge is clear glass with light that starts at the wall and fades inward, see [bridge-zoom.jpg](comparison/bridge-zoom.jpg).

- "The settings screen is the lowest level": rebuilt after four images of its own, see [settings-page.jpg](comparison/settings-page.jpg) and [settings-sheets.jpg](comparison/settings-sheets.jpg), captured from 0.4.2. Left on purpose: three stops instead of five, one marked theme, our own travelling dip, the page keeps its help and reset icons while scrolling.

## Not judged here
Motion. The emulator renders about 5 frames per second, so smoothness, haptics and thumb comfort need a phone.

## 0.5.3, rows and the strait (2026-12-30)
Emulator captures beside docs/design/rows: `comparison/rows-drawing-beside-app.jpg` and `comparison/all-to-missed.jpg`. Same states: at rest, half way to the call, to WhatsApp and to a message.
- Capsule, bubble, neck, open color, tint and sign follow the drawing. Dark is derived.
- Known difference: the picture is 48 dp instead of 50 and the text starts where the capsule has it, because the owner asked that nothing moves between rest and pull.
- The strait has no drawing. It was built from the dip of the bottom bar and the bridge.

## Call glass — native review
Robolectric native Compose captures used a fixture portrait and synthetic call. Hebrew 384 × 832 shows off, filling, active and drained. English dark 360 × 640 shows off and active. The initial capture clipped the Hebrew mute label and let the waveform show through the disabled Bluetooth target. After widening diagonal labels and making the disabled surface opaque, both defects were absent from the reviewed Hebrew renders. Active mute shows a coral wave and warning with speaker still green. Remaining differences include the test portrait, whitespace on taller screens, missing system bars in the harness and unverified physical animation timing. These captures do not validate Samsung call delivery or lock-screen visibility.

## Preview 7
Reviewed both styles at Hebrew 360 light, English 411 light and Hebrew 411 dark. The final artwork uses a fixed pearl capsule and feathered moving drop for A, and a continuous moving wave with reflected tails for C. ScreenTest renders Favorites and the Settings edge for both styles. Glyphs and spacing follow the Android layout. Verify motion, contrast and system insets on device.

### In-call liquid motion
Compared native CallScreenTest frames 200–205 in Hebrew light and compact English dark with the existing 0.7.0 call layout. Speaker and mute surfaces and three submerged highlights move. The rims, glyph positions and neck stay aligned. Six speaker interior crops were distinct in each configuration, with constant semantic bounds. These are synthetic calls, not hardware or owner approval.
