# Mandatory visual contract
Blocked. No reference image arrived with the available Markdown attachment. Store the unmodified original under docs/design/ when received. No measured tokens or matched screens yet.

## Audit against written requirements
MainActivity.kt sets green accents, stock Material typography, top app bar and bottom navigation. People.kt uses an outlined search field, FilterChips and hardcoded 68/92/112 dp circular sizes. Tile.kt switches to a solid action overlay. These legacy choices are unapproved. An image comparison remains necessary.

## Required measurements and implementation
Sample the warm ivory canvas, cream surfaces, foregrounds, accents, navigation and selected states directly from the original. Record source dimensions and convert measured sizes to dp and scalable text to sp. Centralize light and corresponding dark palettes, English and Hebrew font families, weights, tracking, line heights, spacing, grid margins, avatar diameters, label gaps, corner radii, icon geometry and stroke widths, shadows, elevation and navigation in shared Compose tokens. Disable dynamic colors. Preserve large circular portraits with names below and generous whitespace. No contact cards, generic green accents, stock component appearance or permanent gesture controls.

Measure header, group selector, navigation and grid against the reference. Mirror layout in Hebrew while keeping physical swipe directions fixed. Define directional animation distance, easing, duration, armed state and cancellation with one optional haptic. Keep touch targets at least 48 dp. Validate actual app captures for light/dark, English/Hebrew, large fonts, compact/large screens, realistic authorized photos and empty states. Save under docs/screenshots/ with device, dimensions, scale, locale and commit. Compare side by side at equal scale and iterate before acceptance.
