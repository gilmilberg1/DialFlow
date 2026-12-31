# Selected in-call liquid

Base `a5494633bc2b544d552cb72a2d8ecde76b990873` on claude/premium-design-drag-ydkes5. Its diff from the 0.7.0 source `ae2bbddb5c4a5dcde57cd9dbb58ce6d83143eac0` is confined to docs/screenshots.

CallScreen passes its existing frame clock into the button canvas. Only enabled, selected drops read it while filled and motion is allowed. CallGlass blends the original surface into two traveling waves across the liquid chord at the end of filling. The three existing highlights drift inside the original liquid and glass clips. LocalStill keeps the static drawing. CallActivity supplies LocalStill when Android animators are off. No service, command, gesture, geometry, tint, level target, version or signing changes.

## Integration

Fetch codex/call-liquid-motion and review the implementation commit below. Cherry-pick it on the current Claude working branch after checking for intervening changes. Preserve newer work. The separate documentation commit is optional. Recheck speaker, mute, hold and Bluetooth on a test phone, including disabled animations and long calls. No physical calls, carrier, audio or device performance tests were performed.

For the next regular delivery increment versionCode beyond 26 (0.7.0) and any later delivered code. Keep app.dialflow.android and the original DialFlow delivery certificate SHA-256 f433722b9365cce55d06a2f4f4fd84f8e27b88e19af2f05dcb13cb812137e366. Verify the signed package against the installed regular build. Do not use Preview or TransferFlow keys.

Implementation commit: f81083644dddf3f5d683d52a8aeefe89f12f0c6f

Ran offline testDebugUnitTest with debug signing disabled. CallScreenTest.glassOrbit, compactDarkOrbit, draggableIncomingControls and dragUpToHangUpNeverRedials passed (4/4). Native frames 200–205 sample the settled selected state at 416 ms intervals. Speaker hit bounds are asserted at each sample. No signed build or real calls.
