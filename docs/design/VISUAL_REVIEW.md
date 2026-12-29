# Visual review
Captures come from scripts/device-check.sh on an API 35 emulator, 1080x2340 at 450 dpi (384x832 dp), release build, synthetic contacts whose faces are cropped from the owner's mockups. Side by side sheets are made with `python3 scripts/compare.py docs/screenshots/device docs/design/comparison`.

| Sheet | Reference panel |
| --- | --- |
| [comparison/favorites.jpg](comparison/favorites.jpg) | DialFlow_REFERENCE, middle |
| [comparison/contacts.jpg](comparison/contacts.jpg) | DialFlow_REFERENCE, left |

The drag is no longer compared with the mockups. It follows [CALM_DRAG.png](CALM_DRAG.png), captures are in docs/screenshots/device/drag. Rows below about the fan, targets, glow and blur describe version 0.2.1.

## Found in captures and fixed
| Discrepancy | Fix |
| --- | --- |
| Waves hidden behind the bar on a phone with a navigation inset | Placed relative to the bar and the inset |
| Avatar covered the arrow, and in the armed call state the start of the label | Shorter travel, arrow and beam start at the moving picture, label shifted outward, release hint moved under the name |
| Armed side targets touched the screen edge | 14 dp side margin |
| Glow had a hard edge | Quadratic falloff |
| Fan had sharp corners | Explicit rounded corners |
| Rivals stayed gray when armed | They regain muted color, as in panel 3 |
| Page too blurred and dark behind the overlay | Blur 14 to 10 dp, scrim 80 to 77 % |
| Lifted avatar showed initials for a moment | Fixed decode size, so the copy hits the memory cache on its first frame |
| Page content sat higher than in the reference | Header and first row moved down, rows breathe on tall phones |
| "No contacts" flashed while a list was being computed | Nothing is shown until the first result |
| Name, arrow and dots piled up in the downward fan | The name moves above the picture while the finger goes down |
| Navigation labels collided at 130 % text | Labels follow text size up to 112 % |
| Landscape showed half a row | More columns, lower header, picture bounded by height |

## Remaining differences
| Difference | Why |
| --- | --- |
| No call history item, its place stays empty | Brief: do not show unimplemented navigation. GESTURE_REFERENCE panel 1 shows the same gap |
| Contacts title has no faint panel of its own, waves are simpler | Low value, not started |
| Family icon is a two-person glyph, not the tiny illustrated couple | The mockup glyph is not legible at that size |
| Page is taller than the mockup | Real phones are 19.5:9, the mockup is about 17:9 |
| Ring and shadows are softer than in the mockup | Brief: slightly soften shadows and metallic effects |

Not verified anywhere: a real Galaxy S25 FE, its frame rate, haptics and display color.
