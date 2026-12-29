# Mandatory visual contract
Blocked. No reference image arrived with the available Markdown attachment. Store the unmodified original under docs/design/ when received. No measured tokens or matched screens yet.

## Audit against written requirements
MainActivity.kt sets green accents, stock Material typography, top app bar and bottom navigation. People.kt uses an outlined search field, FilterChips and hardcoded 68/92/112 dp circular sizes. Tile.kt switches to a solid action overlay. These legacy choices are unapproved. An image comparison remains necessary.

## Required measurements and implementation
Sample the warm ivory canvas, cream surfaces, foregrounds, accents, navigation and selected states directly from the original. Record source dimensions and convert measured sizes to dp and scalable text to sp. Centralize light and corresponding dark palettes, English and Hebrew font families, weights, tracking, line heights, spacing, grid margins, avatar diameters, label gaps, corner radii, icon geometry and stroke widths, shadows, elevation and navigation in shared Compose tokens. Disable dynamic colors. Preserve large circular portraits with names below and generous whitespace. No contact cards, generic green accents, stock component appearance or permanent gesture controls.

Measure header, group selector, navigation and grid against the reference. Mirror layout in Hebrew while keeping physical swipe directions fixed. Define directional animation distance, easing, duration, armed state and cancellation with one optional haptic. Keep touch targets at least 48 dp. Validate actual app captures for light/dark, English/Hebrew, large fonts, compact/large screens, realistic authorized photos and empty states. Save under docs/screenshots/ with device, dimensions, scale, locale and commit. Compare side by side at equal scale and iterate before acceptance.

## Rendered baseline at 7f5e599
See docs/screenshots/baseline/. These captures use the production Shell and People components in Robolectric API 35 native graphics at mdpi with isolated fixture data and one NASA portrait. They omit the physical device system bars. The Hebrew header, tabs and grid mirrored. The search hint was clipped after "או" at 360 dp. Current chips have strong outlines, avatars use green fills and the empty state has a stock button. The original image is still required for comparison. Do not use this baseline as a golden design.

The sync build captures in docs/screenshots/sync/ repeat the same matrix after shortening both search hints. The 360 dp Hebrew capture now displays the full hint. Reference comparison, animation design and hardware validation remain blocked.

## Progressive drag feedback
The user separately authorized slow drag interaction before reference delivery. GestureStyle centralizes the interaction geometry and action colors. Keep the resting portrait intact. Move the image behind a circular mask in physical pointer direction, exposing a mapped icon at the trailing edge. Grow the progress arc with distance. The caption is outside the touch region. No background pulse or animation runs at rest. The visual reference for the surrounding shell is still missing.

Reviewed the actual Hebrew 360 dp captures in docs/screenshots/gestures/. The upward badge is visible at 22 dp, larger at 38 dp and fully revealed at 56 dp. The portrait stays visible within the mask. Rightward motion exposes the call badge on the left. Captures document gesture behavior only. The legacy page palette and chrome still await reference matching.
