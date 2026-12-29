# Visual contract
[DialFlow_REFERENCE.png](docs/design/DialFlow_REFERENCE.png) and panel 1 of [GESTURE_REFERENCE.png](docs/design/GESTURE_REFERENCE.png) are the owner's originals for the screens. Their drag stages are retired, see below. Phone frames, status bar glyphs and captions in them are not app UI. Comparisons and open differences live in [docs/design/VISUAL_REVIEW.md](docs/design/VISUAL_REVIEW.md).

## Where things are
| File | Owns |
| --- | --- |
| Look.kt | Palettes (`Cream`, `Night`), `Gold`, action colors, typography, `FlowTheme` |
| Glyphs.kt | Line icons on a 24 unit grid |
| Chrome.kt | Backdrop waves, logo, header, pills, bottom bar |
| People.kt | `Avatar`, `Portrait` (gold ring), grid, contact rows, letter rail, dialogs |
| Stage.kt | Picture under the finger, action pill, fading of the others |

Screens take colors from `LocalLook`, never from literals. There is no dynamic color.

## Measurements
Reference phones are about 502 px (favorites), 470 px (idle targets) and 466 px (gesture stages) wide. Each was scaled to 360 dp.

| Element | Reference | Token |
| --- | --- | --- |
| Avatar with ring, three columns | 117 px of 502 | 76.5 % of the column, 84 dp at 360 dp |
| Ring | 4 px | 2.6 dp |
| Name | letter height 15.5 px | 18 sp semibold |
| Group pill | 49 px high, 11 px gap | 36 dp visual in a 48 dp target, 8 dp gap |
| Bottom bar | 126 px, raised 30 px in the middle | 72 dp plus 21 dp hump |
| Keypad button | 88 px | 64 dp |
| Contact row / avatar / call button | 92 / 73 / 56 px | 70 / 56 / 43 dp |

## Color samples
Canvas `#F9F2EA` to `#F4EAE0`, card `#FBF5EE`, selected row `#F3E7D9`, call button `#F1E7DD`, gold `#DBA95D` / `#B88541` / `#9E6E31`. Active navigation text is `#80521A` instead of the sampled `#9C692B` so it keeps a 4.5:1 contrast. White on the gold pill follows the reference at about 3.2:1.

Green appears only as action feedback (WhatsApp, call), purple only for SMS, gold for everything else. The dark palette is a warm charcoal derived from the same hues. The reference shows no dark mode.

Type is Noto Sans Hebrew (SIL OFL, license packaged in assets/licenses). Of five open families compared against the names in the reference it was the closest. Other scripts fall back to the system font.

## Drag interaction
Chosen by the owner on 2026-12-29 after trying version 0.2.1. It replaces the stages in GESTURE_REFERENCE.png and the right panel of DialFlow_REFERENCE.png. The sketch is [docs/design/CALM_DRAG.png](docs/design/CALM_DRAG.png), middle panel.

1. **Touch.** The picture shrinks 3 %. A long press darkens its ring.
2. **Drag.** The picture keeps its size and stays under the finger, from its own place. It stops at the screen edge so that it is always whole. Its slot stays empty and its name stays put.
3. **One pill.** Only the action in the finger's direction is named, icon and text, above the picture where the hand does not cover it. It leans 28 dp towards a sideways movement, stays on screen, and drops below the picture only when there is no room above. It is pale with colored text on the way.
4. **Ready.** At 56 dp the pill turns solid and one haptic pulse fires. Retreating past 50 dp undoes it.
5. **Everyone else** fades by up to 45 % with the same distance, eased, so the first few dp change almost nothing. Header, groups and bottom bar do not change.
6. **Release.** Ready dispatches exactly once. Anything else returns the picture to its place.

No scrim, blur, glow, extra targets or release captions. Everything the finger controls follows displacement. Time only smooths the 90 ms catch-up after touch slop, the color of the pill and the way home.

Never draw a cross in any illustration. The header plus is the owner's own reference glyph.
