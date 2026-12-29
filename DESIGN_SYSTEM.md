# Visual contract
The owner's originals are mandatory: [DialFlow_REFERENCE.png](docs/design/DialFlow_REFERENCE.png) for identity and [GESTURE_REFERENCE.png](docs/design/GESTURE_REFERENCE.png) for interaction stages. Phone frames, status bar glyphs and captions in them are not app UI. Comparisons and open differences live in [docs/design/VISUAL_REVIEW.md](docs/design/VISUAL_REVIEW.md).

## Where things are
| File | Owns |
| --- | --- |
| Look.kt | Palettes (`Cream`, `Night`), `Gold`, action hues, dim layer, typography, `FlowTheme` |
| Glyphs.kt | Line icons on a 24 unit grid |
| Chrome.kt | Backdrop waves, logo, header, pills, bottom bar |
| People.kt | `Avatar`, `Portrait` (gold ring), grid, contact rows, letter rail, dialogs |
| Stage.kt | Drag overlay geometry, drawing and springs |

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
| Lifted avatar | 162 px of 470 | 124 dp |
| Resting target | 107 px | 82 dp |
| Target distance side / up / down | 163 / 177 / 205 px | 125 / 136 / 157 dp |
| Fan reach and half angle | 264 px, 32 degrees | up to 212 dp, 32 degrees |
| Armed circle | 190 px | up to 146 dp |

## Color samples
Canvas `#F9F2EA` to `#F4EAE0`, card `#FBF5EE`, selected row `#F3E7D9`, call button `#F1E7DD`, gold `#DBA95D` / `#B88541` / `#9E6E31`, dimmed page `#55504A` (a `#2C2823` scrim at 80 % over the canvas). Active navigation text is `#80521A` instead of the sampled `#9C692B` so it keeps a 4.5:1 contrast. White on the gold pill follows the reference at about 3.2:1.

Green appears only as action feedback (WhatsApp, call), purple only for SMS, gold for everything else. The dark palette is a warm charcoal derived from the same hues. The reference shows no dark mode.

Type is Noto Sans Hebrew (SIL OFL, license packaged in assets/licenses). Of five open families compared against the names in the reference it was the closest. Other scripts fall back to the system font.

## Drag interaction
1. **Touch.** Ring brightens, halo appears, avatar grows 5 %.
2. **Lift.** Past touch slop the avatar leaves its slot, the slot stays reserved, the page blurs (Android 12+) and dims, four targets appear. The overlay is centered on the avatar and moved only as far as needed to keep every target on screen. Finger coordinates are never warped.
3. **Drag.** The avatar follows with bounded travel (20 dp vertical and 14 dp horizontal asymptote). The leading target turns into a fan, its reach, label and arrow grow with displacement from slop to 56 dp. The others turn gray.
4. **Armed.** At 56 dp the fan becomes a glowing circle tied to the avatar by a beam, one haptic pulse fires, and a line under the name says what a release does. Retreating past 50 dp disarms.
5. **Release.** Armed dispatches exactly once. Anything else springs back.

Springs smooth what the finger asks for, they never advance progress by themselves. With system animations off, the same states appear without motion.

Never draw a cross in any illustration. The header plus is the owner's own reference glyph.
