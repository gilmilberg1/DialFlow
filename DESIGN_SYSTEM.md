# Visual contract
The four images in [docs/design/concept](docs/design/concept) are the owner's design, supplied on 2026-12-29 and the only current reference. Their text is in [SPEC.md](docs/design/concept/SPEC.md). **Where text and image differ, the image leads.** Phone status bars, repeated names and the one blurred man are artifacts of image generation. Image 4 (message card) was called off by the owner. Everything older (DialFlow_REFERENCE, GESTURE_REFERENCE, CALM_DRAG, cream and gold) is superseded. Comparisons live in [docs/design/VISUAL_REVIEW.md](docs/design/VISUAL_REVIEW.md).

The settings page has its own four images in [docs/design/settings](docs/design/settings), also from the owner, with the same rule: the image leads. The bottom bar in them is flattened by the image generator, ours with the travelling dip stays.

## Where things are
| File | Owns |
| --- | --- |
| Look.kt | Palettes (`Day`, `Night`), one `Tone` per action, typography, `FlowTheme` |
| Glyphs.kt | Line icons on a 24 unit grid |
| Chrome.kt | Press response, search bar, title row, pills, `Sheet`, `Arc` geometry and the bottom bar |
| Grid.kt | Favorites grid, `Shuffle` (live reordering), arrange screen |
| Tile.kt | Pointer stream of one favorite |
| Stage.kt | Ring, bridge, snap, label, lifted picture and all their geometry (`aim`, `bridge`, `tipCorner`) |
| Calls.kt | Recent calls |
| CallScreen.kt, CallArt.kt | The screens of a call, in units of the 756 px drawings of [docs/design/calls](docs/design/calls), see docs/CALLS.md |
| Controls.kt | `Segments`, `Stops`, `Toggle`, `Field`, `Pick`, `Block` and the bottom sheet `Tray`, which blurs the page through `LocalVeil` |
| Settings.kt | Settings page: live preview, gesture dial, country, groups and their sheets |
| People.kt | `Avatar`, contacts list, letter rail, a person's sheets, notices |

Screens take colors from `LocalLook`, never from literals. There is no dynamic color.

## Measurements
The images are 756 px wide, so 1.97 px are one dp at 384 dp.

| Element | Image | Token |
| --- | --- | --- |
| Search field | 672 x 77 px, microphone right, magnifier left | 344 x 42 dp, full pill, `#EBEAE5` |
| Title / edit | 26 sp, regular weight / icon then text | headlineMedium / 15 sp |
| Picture | 155 px | 61 % of the column, 78 dp |
| Columns / row pitch | centers at 1/6, 3/6, 5/6 / 265 px | plain thirds / 136 dp |
| Name | 28 px letters | 15 sp regular |
| Ring | lines at 110, 146, 202 px, arrows at 225 px | 56, 75, 103, 114 dp |
| Ring buttons | 136 x 77 and 167 x 79 px, 194 px above and 210 px beside the center | 69 x 39 and 85 x 39 dp at 98 and 107 dp |
| Target | 145 px, 265 px above the picture, halos to 210 px | 74 dp at 135 dp, beside 118 dp |
| Snap | thick ring to 97 px, thin at 117, 138, 162 px | rim plus 14, 25, 37 dp |
| Label at the snap | 268 x 102 px, radius 28 px | text plus 40 x 16 dp, radius 15 dp |
| Bar | 189 px high, arc 45 px, notch radius 75 px, nodes 118 and 86 px | `Arc`: 98 dp, 21 dp, 38 dp, 60 and 43 dp |

Type is Noto Sans Hebrew (SIL OFL, license in assets/licenses). Compared with Heebo, Assistant and Open Sans against the title in image 1 it was the closest. The dark theme is ours: same hues on a green charcoal.

## Delicacy
The owner's rule for the whole app (2026-12-29): the drawings are finer, lighter and thinner than the first build, which looked coarse and dark in places. When in doubt choose the thinner line and the lighter color, and check on enlarged crops at the same scale, never by eye alone.

- Line icons are 1.2 to 1.5 dp on screen, the raised star 2 dp. White ring lines 0.9 to 1.4 dp, dashes 0.85 dp.
- Icons use `faint`, text that must be read uses `muted` or darker. Labels are regular weight.
- The WhatsApp sign has a slim handset, about half as wide as its bubble. Do not reuse the call receiver in it.
- Ring buttons are frosted glass at 84 %, with their color spreading softly around them.
- Light is drawn as light: the halo band is several soft strokes over each other, not one line.
- **The bridge is a tube of clear glass, never a white shape and never two lines.** The owner: "a transparent, glossy balloon tube". Nothing fills it, so the page shows through. Light sits on the inner side of the wall (`shine`, `sheen`): pure white on a sharp outline, half gone after 5 dp, clear in the middle, and nothing glows outward. The color of the circle pools at its end and follows the circle's curve. A shade of about 1 % outside lets the wall stand off the page.
- Its outline is one cubic per side that leaves both circles along their tangent near their widest point. The waist is 44 dp across when fully stretched, wider when shorter, never a pipe (`neck`). It hides the dashed circle and the halo behind it.

## Settings
Measured at 1.75 px per dp. Cards 20 dp from the edge with 15 dp padding, headings 15 sp in `leafInk`, rows 56 dp with hairlines. Controls share one width of 210 dp and run from small on the left to large on the right on both page directions, as drawn. A switch is on when its thumb is right. Dial: picture 67 dp, rings at 55 and 73 dp, marks 27 dp at 56 dp, arrows on a circle of 99 dp, side pills flush with the card's content. Sheets: title 23 sp, rows 54 dp with 18 sp, the page behind them blurred by only 3.5 dp so that it stays recognizable, as drawn; the chosen one on `chosen` with a check mark, buttons 48 dp with 12 dp corners, the primary one first.

Every change is animated: the mint field slides, the thumb follows the finger and settles, the preview rearranges itself.

## Gesture
1. **Touch.** The picture steps back to 94 %.
2. **Hold, 400 ms.** The ring opens around the picture: 0.6 to 1 and fade, buttons move out 16 dp, spring 0.72 / 380. The person's neighbors under the ring step back. Letting go closes it and does nothing.
3. **Drag**, from the ring or straight away. The picture resists and gives way by 10 % of the travel. The rest of the ring fades within the first half of the way, the chosen button grows into the solid target and a liquid bridge ties it to the picture. A dashed circle marks the origin. All of it follows distance, not time, and runs backwards when the finger returns.
4. **Snap** at 72 dp, 30 dp towards a near screen edge. The picture springs into the target, rings settle around it, one haptic pulse, and the label says what letting go will do. Retreating 8 dp undoes it.
5. **Release** dispatches exactly once if armed. WhatsApp opens the chat at once.
6. **Hold on for 3 s without moving.** From 1 s on a thin green line fills around the picture and a small label above it says "keep holding to rearrange". Any movement fades both and is an ordinary drag. At 3 s the ring folds, two pulses, the picture lifts and the label becomes "drag to a new place" until the finger moves.
7. **Trade places.** Carried close to someone else's picture (0.42 of a column), the two trade places: that person glides along a gentle arc into the freed place with a small tick. Nobody else moves. Between two pictures nothing happens, so crossing back and forth does not flicker. Letting go settles the picture, saves the order and runs no action.

Someone without WhatsApp has no WhatsApp button. The arrows beside the empty place go too, and a drag that way only meets the picture's resistance.

**Outer columns.** On a hold or at the start of a drag the picture glides with its ring to the middle of the same row, so all four ways have the same room and the finger covers none of them. A dashed circle keeps its place, the person in the middle steps back while covered, and it glides home on release. The finger stays where it is: its movement counts from where it went down. Towards the near screen edge 30 dp arm the action instead of 72, less when the finger starts closer to the glass (`reach`), and the picture answers with the full way. Lock and disarm shrink with it. The tiles are excluded from the system's back gesture.

The label stands above the picture, because a thumb covers the place below it; image 3 has it below. Letting go without a choice closes the ring at once, no ring stays open.

Every color of an action comes from its `Tone`. WhatsApp green, call blue, message purple, more actions gray.

## The bar for everything
The owner, 2026-12-30, about a plain segmented control above the calls: a beautiful bar, a stunning transition, an amazing design, that is how this app is made. So nothing ships that looks like a stock control, and nothing appears, leaves or changes with a cut. Beautiful here still means thin, light and calm.

**The strait** above the calls (`Strait.kt`) is the pattern for choosing between two views of one list. A slim strip of glass, 34 dp high, holds one raised drop of 42 dp that belongs to the chosen side and melts into the strip through a soft neck. On its way the front of the drop leaves first and the back follows (`drop`), it narrows in the middle, and its color leads from mint through pearl to a soft red. It follows a finger one to one and a tap with a calm spring (.78, 170). The list is part of the same movement: the calls that will leave fade with the drop, then the missed ones glide together (`glides`). With nothing missed, soft rings open around a handset.

**The small parts** in Controls.kt and People.kt: `Mark` for chosen or not (a glass bubble that fills with mint while the check mark is written), `Tag` for a group (mint spreads through the capsule from the mark), `MenuRow` for something to do (a sign in a bubble, words that roll over when they change, optionally a value). The history in a card is a thread with one bead for each call. What appears after a card has opened expands softly. Do not use Material's radio button, checkbox or divider.

## Pulling a row
Every list of people or numbers. **The row is stuck to the finger**, one to one in both directions and without a limit, and the color belongs to its whole length (the owner, 2026-12-30: a small tile and a color on its own curve were both rejected; the second did not feel smooth).

**A capsule at rest, a bubble on a bridge in the pull** (the owner's final word, 2026-12-30; docs/design/rows, 1 for rest and 3 for the pull). At rest every row is a white capsule of its own, 58 dp high and 67 dp from the next, with the picture as its round end and no divider. As the pull begins, `swell` thins the strip to 45 dp within 44 dp of travel while the end with the picture stays: that is the bubble, joined by a neck of two arcs of 27 dp (`Path.bridge`). With equal heights that outline is the capsule itself, so there is no step between the two. Picture, name and time keep their places in both.

Behind it the row's own outline opens in the action's color, with the white sign in a bubble of its own at the uncovered end, no disc and no label. The traveling row takes the light tint of the color along its whole length (`tint`), and its text turns to ink. Pulled towards the call its own handset gives way to the sign. At 84 dp one pulse and a small jump of the sign mark the point, back below 70 dp it lets go. In the calls a row leaves over the edge of the glass, beside the letters it slides away inside its own space (`Beside`).

The resting shadow is that of a plain round rectangle, the cheap kind, because every visible row draws it while the list scrolls. The bridge is built only while a row moves.

Letting go reads the finger's speed. Armed, or flicked (1000 dp/s after 32 dp, clearly level), the row leaves in its direction and comes back calmly. Thrown backwards nothing happens. Otherwise it goes home at the finger's speed and never past its place. A row on its way home can be caught.

Right is blue with the handset, left green with WhatsApp or purple with the message, rich where the sign stands and lighter at the other end, a soft light along the top. Dark is derived, not drawn. Everything happens in the draw phase (`Slide` is read nowhere else): a pull composes and measures nothing, and `Signs` are prepared once for all rows.

## Dragging a screen
The five screens stand side by side on one strip in the order of the bar (Strip.kt). One number, `Strip.at`, moves the screens, the dip and the icon in it, so nothing arrives before or after the finger.
- One to one with the finger. More than half a screen, or a flick, goes on by one. Less goes back. The outer screens give way a little and return. A strip that is still moving can be caught anywhere.
- Rows, faces, sliders and the strait keep their own sideways gesture: they claim the finger as it goes down (`keeps`), so the screen never moves under them. Keys take a longer way before the screen moves (`firm`), so fast dialling loses no digit.
- Full lists leave little free room. Two fingers drag the screen from anywhere but a face, and end the pull of a row before it can choose. The dip can also be dragged along the bar.
- Never while someone is being rearranged or a sheet is open, and never from the edges of the glass, which belong to the phone's way back. Back leans towards the favorites while the finger decides.
- Every screen stays composed. Only the chosen one (`LocalHere`) may act by itself, counts calls as seen, takes the back key and is read out.

## Motion
Presses respond with a spring to 94 %. Pages enter from the side of their item in the bar (320 ms, a fifth of the width) and push the old one out. **The bar is alive:** one spring (damping .82, stiffness 260) carries the dip along the arc to the chosen item, the surface reshapes around it on every frame, and the light travels inside it. The large circle rides in the dip all the way, so the dip is never empty. It works like a lens: what it passes shows in it, large and green. The small circles melt into it as it arrives and come back as it leaves. No item owns the dip. A change of theme dissolves: the last picture of the old theme fades over the new one in 360 ms. Sheets of the settings page rise from the bottom; the cards of a person arrive from 88 % with a spring over a blurred page. The bar shows a real blurred copy of the page under it on Android 12 and later, and a nearly solid surface before that.

The owner rejected exaggerated effects once. Add no glow, blur or dimming beyond the images. Never draw a cross in any illustration.

## Single live call
Follow the six-control orbit below. The later Ring and Bridge and Glass Drops designs supersede the original button layout. On the 756 × 1344 canvas, the portrait sits at (378,708), radius 90. Title baseline area starts above the orbit with SIM and state, name, mobile or an explicit muted warning, then duration. Outer orbit radius 270, button radius 48. On tall screens move the portrait by half the additional height. Keep physical positions in RTL.

Look.Drop assigns teal add and amber hold above, violet keys and blue Bluetooth at the sides, green speaker and coral mute below. Resting glass has a tinted lower edge. Press gives a 110 ms halo. Confirmed toggles fill and drain in 560 ms with a curved meniscus, bubbles, white rim and a tapered bridge. Unavailable controls have a dashed rim. Do not invent persistent active states for navigation commands. Keep the two-line swap/merge layout and keypad separate. Check both directions of animation, long labels, disabled controls and touch bounds on hardware.

## Preview 7 — selectable bottom navigation
The five main tabs support A and C. A (Liquid Glass) is the default. Use a floating translucent pearl capsule with a glossy mint droplet rising from a narrow neck and an emerald active glyph. C (Living Wave) is an edge-to-edge pale surface with overlapping transparent mint waves and a raised active glyph on the moving crest, without a circle. Both use quiet unframed inactive icons, aligned labels, mirrored Hebrew navigation, dark equivalents, missed badges and the same drag-following position. No idle loop. Settings must offer both choices, show the change immediately and persist it across launches. Do not change incoming or active call controls.
