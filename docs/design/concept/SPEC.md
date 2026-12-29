# Concept specification supplied by the product owner (Dec 29, 2026)

A condensed copy of the text that came with the four images in this folder, with every value kept. Where the text and the
images differ, the images lead. Decisions that override parts of it (no message card, five bar items, reorder after
three seconds) are in `DECISIONS.md`. Every value the author could not read from the images was marked "(estimate)";
that covers all dp, sp, ms, spring, blur and color values below except the hairline border of the pills.

## 1. Canvas
- Width 384.dp. Height 683.dp to 832.dp; y positions relative to a 384 × 832 dp canvas.
- `LayoutDirection.Rtl` at root.
- Status bar height ~40.dp, gesture bar bottom inset ~16.dp.

## 2. Layout (top to bottom)
- **A. Status bar:** y 0, height 40.dp, time 12:45 at x 24.dp on the left, signal, 5G and battery ending at x 360.dp.
- **B. Search bar:** y 54.dp, margin 20.dp (width 344.dp), height 42.dp, radius 21.dp (full pill). Start (right):
  magnifying glass, 14.dp padding. Text `חפש איש קשר או מספר...`. End (left): microphone, 14.dp padding.
- **C. Header row:** y 114.dp (18.dp below search), margin 20.dp, height 34.dp. Start (right): title `מועדפים`.
  End (left): `עריכה` + edit square/pencil icon, 6.dp gap.
- **D. 3×3 circular grid:** y 166.dp (18.dp below header), margin 20.dp, horizontal spacing ~36 to 42.dp, row pitch
  ~136.dp. Avatar 78.dp circle. Label 8.dp below, centered single-line name.
- **E. Screen 01, orbital gesture ring** (centered on אמא): concentric translucent glow rings ~12 to 46.dp outside the
  avatar. Four curved directional arrow arcs between the nodes.
  - Top `וואטסאפ`: pill 72 × 34.dp, radius 17.dp, green icon inside, label directly above (6.dp gap).
  - Right `שיחה`: pill 84 × 34.dp, blue phone icon + label.
  - Left `הודעה`: pill 84 × 34.dp, purple chat bubble icon + label.
  - Bottom `פעולות נוספות`: pill 68 × 34.dp, ••• icon, label below (6.dp gap).
- **Screen 02, fluid upward drag:** avatar anchored at its origin inside a dashed ring (~112.dp, 1.dp stroke). Green
  circular WhatsApp target ~82.dp centered above. Fluid vertical tapered liquid bridge from the top of the avatar to
  the bottom of the target. Surrounding avatars remain visible; left middle avatar is blurred.
- **Screen 03, magnetic snap and tooltip:** avatar moves into the target slot (~84.dp) inside concentric glowing green
  rings (~104, 124, 144.dp). Origin shows an empty dashed circle (~76.dp, 1.dp dashed). Tooltip pill below the snapped
  avatar (8.dp gap), pointer 10 × 6.dp, ~142 × 48.dp, radius 14.dp, two centered lines `שחרר להודעה / בוואטסאפ`.
- **Screen 04, quick-message modal card:** background blurred. Card 196 to 236 × 250 to 270.dp, radius 24.dp. × icon
  18.dp, 16.dp inset. Photo 84.dp, 28.dp top margin, WhatsApp badge 28.dp at bottom end. Title 14.dp below:
  `הודעת וואטסאפ עם אמא` (2 lines). Input pill 20.dp below, height 40.dp, radius 20.dp, green circular send button
  36.dp with white paper plane at the end (left), placeholder `הקלד הודעה...`, smiley at the start (right).
- **F. Curved bottom arc bar:** flush to the bottom edge, y = bottom - 96.dp. Sweeping concave/convex wave arc peaking
  in the center around the elevated מועדפים node. Right to left: `אנשי קשר` recessed frosted circle 48.dp, label 4.dp
  below; `מועדפים` elevated frosted circle 64.dp, label 6.dp below; `חייגן` recessed frosted circle 48.dp, label 4.dp.

## 3. Colors (with opacity)
- Background `#F7F6F2`. Search bar `#EAEAE6` 85%, placeholder and icons `#6B7280`.
- Primary text `#111827`. Secondary text `#4B5563`.
- Orbital gradient: radial/sweep soft glow of `#FFFFFF` 65%, `#E6F7EC` 50%, `#E3F0FC` 45%, `#F2EAFB` 45%.
- Pills: WhatsApp `#E8F8EE` 90% / `#1EB954`; call `#EAF3FC` 90% / `#2563A8`; message `#F3ECFA` 90% / `#7E47A3`;
  more `#EFEFEE` 90% / `#4B5563`.
- Drag target and rings: center `#25D366`, outer glow `#4ADE80` 30 to 45% radial fade.
- Bridge: vertical `#E6F7EC` 85% → `#FFFFFF` 60%. Dashed origin ring `#CBD5E1`.
- Tooltip `#F0FDF4` 96%, text `#166534`.
- Modal card `#ECFDF5` 88% → `#FFFFFF` 92% → `#E6F9EE` 88%; input `#F8FAFC` 95%, smiley/placeholder `#64748B`, send
  `#16A34A`, plane `#FFFFFF`.
- Bar `#FFFFFF` 78 to 86% frosted, top edge highlight `#FFFFFF` 95%. Active node `#FFFFFF` 88%, mint glow `#A7F3D0`
  45%, star `#16A34A`. Inactive nodes `#F3F4F6` 85%, icon `#6B7280`.

## 4. Typography
Clean Hebrew sans-serif (Heebo or system sans-serif matching the mockup). Size / weight / line height in sp:
status time 14/600/16, search 14/400/18, title 24/700/28, edit 14/400/18, names 14/500/18, pill labels 12/500/15,
tooltip 13/500/17, modal title 18/700/22, modal input 13/400/16, bar labels 11/500/14.

## 5. Icons
Outline: magnifier 18.dp (1.8), microphone 18 (1.6), edit square with diagonal pencil 16 (1.6), phone receiver 18 (1.7),
speech bubble 18 (1.7), modal × 18 (1.8), smiley 18 (1.5), star 26 (2.0), person inside circle 22 (1.6).
Filled: WhatsApp glyph 20 in the pill, 42 in the target, 16 in the badge; three dots 20 wide; paper plane 18; keypad 3×3
dots 20.

## 6. Shadows, blur, borders
- Pills: shadow (0, 4.dp), blur 12.dp, black 8%; border 0.5.dp white 80%.
- Drag target: radial outer glow, blur 20.dp, `#25D366` 35%.
- Background blur 8.dp on the grid in screen 03 (partial outer blur), 14 to 18.dp on everything in screen 04.
- Tooltip: (0, 4.dp), blur 12.dp, black 10%. Modal card: (0, 10.dp), blur 28.dp, black 14%, border 1.dp white 75%.
- Bar: backdrop blur 16 to 20.dp, top hairline 1.dp white 80%, upward shadow (0, -4.dp), blur 16.dp, black 6%.

## 7. Bottom bar
~96.dp total arc height including the elevated center node (~70.dp at the sides). Selected: elevated circle, `#16A34A`
outline icon, faint `#A7F3D0` outer glow, darker label `#111827`. Unselected: recessed circle, `#6B7280` icon and label.
Pressed: scale down to 0.94f and slight tint darkening.

## 8. Motion
- **Touch and hold → ring open:** rings scale 0.6f → 1.0f and fade 0 → 1, pills translate outward 16.dp → 0.dp; 220 ms,
  spring(0.72f, 380f).
- **Fluid drag:** finger drag moves target node/bridge with elastic tension; the grid fades/blurs slightly; immediate
  tracking (0 ms lag).
- **Magnetic snap:** within 24.dp of the target center the avatar snaps to the exact target, triggers
  `HapticFeedbackType.LongPress`, tooltip fades/scales in (0.9f → 1.0f, 160 ms, FastOutSlowInEasing).
- **Release and launch (screen 04):** background blurs 0 → 16.dp in 240 ms, card scales 0.88f → 1.0f and fades in
  (260 ms, spring(0.8f, 350f)).
- **Cancel / release before threshold:** avatar springs back to origin, rings collapse (200 ms, spring(0.75f, 400f)).
- **Tab change:** active node indicator cross-fades and translates along the arc (220 ms, FastOutSlowInEasing).

## 9. States
Selected as drawn on מועדפים. Pressed not drawn; match a soft scale-down (0.94f to 0.96f). Empty, no photo and dark theme are
not shown in the images.

## 10. Key details
1. Warm off-white canvas paired with translucent frosted white surfaces rather than pure flat white.
2. Sweeping curved ergonomic bottom arc with the elevated center מועדפים node and subtle mint halo.
3. Concentric soft glowing orbital rings around the active contact with 4 pastel-tinted action pills.
4. Elastic liquid bridge + concentric green snap rings with the `שחרר להודעה בוואטסאפ` tooltip during the upward drag.
5. Blurred full-screen backdrop beneath the soft mint-tinted floating quick-message modal card.

**Must not appear:** phone frames, bezels, notches or outer shadows; floating hands or fingers; captions, step numbers or
headings outside the app canvas; heavy flat bottom rectangles or thick colored pills on inactive tabs; phone numbers,
timestamps or SIM badges inside the 3×3 grid.
