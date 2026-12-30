# Row shapes for the lists, drawings for gil (Dec 30, 2026). gil picked shape 3 on Dec 30 (09:37 his time) for every list. Measurements for the build are at the end.
overview.png: today beside 1 to 3, at rest and in the middle of a pull. 0-today, 1-capsule, 2-sheet, 3-bubble: whole screens (rest, right, left, contacts beside the letters).
What is wrong today (our reading, not gil's words): the row has no body. At rest only a half line, in a pull a colored box appears that belongs to nothing.
1 capsule: every row a frosted capsule, the picture is its round end. 2 sheet: one frosted card for the whole list, as in gil's settings; the pulled row lifts out of it. 3 bubble: big picture bubble joined to a slim strip by the soft neck of gil's bridge; the sign opens as a bubble too.
In all: the row travels with the finger with a light tint along its length, rich color opens behind it, its own phone button gives way to the sign on a right pull. In the calls it leaves at the edge of the glass; beside the letter index it slides away inside its own space. Row pitch as today, so as many rows on the screen.
On a right pull the picture leaves the screen first, in every shape: the pull that arms has to stay short.
Source: source/ (python3 rows.py OUT; node render.js SCALE OUT/*.svg with @resvg/resvg-js). Heading and bar are the app's own screenshots; portraits are unaltered crops of gil's concept pictures; names and number are invented. Units: 648 px = 381 dp.

## Shape 3, bubble and bridge: measurements for the build
Converted from source/rows.py (1 dp = 1.7 px) and rounded. The drawing (3-bubble.png) leads if a number looks off. Only the light theme was drawn; dark is not designed.

Row, at rest
- Row pitch 67 dp, as today. No divider lines. Strip and bubble share one centre line.
- Strip: 46 dp high, left end fully round (radius 23). Calls: left end 13 dp from the screen edge, bubble edge 12 dp from the right edge. Contacts: strip starts 45 dp from the left (after the letters), bubble edge 15 dp from the right.
- Bubble: 59 dp across; picture 50 dp inside it (ring about 4 dp). Gap between bubbles 8 dp, between strips 21 dp.
- Neck: strip and bubble are one outline. On each side a concave arc of radius 27 dp touches the strip edge 26 dp before the bubble centre and the bubble at 14 dp before / 26 dp above (below) its centre. General: d = sqrt((R+f)^2 - (q+f)^2), R bubble radius, f arc radius, q half strip height; f stays at 27 dp when the strip grows.
- Fill vertical #ffffff to #faf9f6, white edge 1 dp. Shadow #4a4a40 at 13 %, 2.4 dp down, blur sigma 4 dp, of the whole outline.
- Text starts 40 dp from the bubble centre. Name 17 sp, baseline 2 dp above the centre line; second line 13 sp, baseline 15.5 dp below it; its arrow 11 dp, then the text 17 dp from the text start. Contact: name alone, centred. Colors as in Look.kt (ink, muted, missed, accent, call ink).
- Phone glyph 20 dp, stroke 1.4 of 24, #3d6791, centre 26 dp from the strip's left end. No circle behind it.
- With a large font the strip must grow and the bubble with it (our note, not drawn).

Pulled (drawn at 59 dp of travel)
- The whole outline moves with the finger, above its neighbours. Its place opens in color behind it.
- Left (chat, sms): the open shape is the resting outline itself, sign in the bubble's old centre. Right (call): mirrored, a 54 dp bubble grows at the left end, sign 27 dp from that end, the other end is a plain round strip end.
- Sign 27 dp (WhatsApp 29), white, stroke 1.5 of 24, no disc and no label. Over the open color a white light from the top, 34 % to 0 a little below the centre.
- The moving row is tinted along its length, white edge 1.2 dp; all its text and the arrow turn to ink #0f1214. On a right pull its phone glyph is gone.
- Calls: the row leaves at the screen edge. Contacts: on a left pull it is clipped at the strip's own left end, round, never over the letters.
Colors (from the tones in Look.kt):
- call: open color #73aeed at the sign to #96c4f6 at 90 % of the length; row tint #cae3fc beside the sign to #e1eefc at the far end
- chat: open color #48de73 at the sign to #7aef9b at 90 % of the length; row tint #b6f7c6 beside the sign to #dcfae6 at the far end
- sms: open color #be90db at the sign to #d4adeb at 90 % of the length; row tint #e9d7f5 beside the sign to #f3e8f9 at the far end
