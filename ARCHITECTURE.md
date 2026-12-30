# Architecture
One edge-to-edge ComponentActivity hosts Shell: navigation host, BottomBar and, above all of them, StageLayer. Each Page, Settings included, is a tab and a Compose navigation destination. Favorites roots the back stack. Android selects English or Hebrew resources and supplies layout direction. Shell exposes a composable content slot for the state owner.

Model owns a Directory and Room Library. DeviceDirectory reads phone rows on IO and groups by lookup URI. An observer refreshes the resumed activity after provider changes. When a lookup URI changes, the repository resolves the old URI and migrates membership transactionally. Unresolvable entries stay hidden to avoid deleting favorites on temporary provider failure. Room stores URI, order, optional selected number and local groups only. Backup is disabled. Coil loads provider thumbnails asynchronously.

Each avatar creates a GestureReducer per pointer sequence. Displacements use screen X/Y in dp. A single release emits a Motion, mapped through DataStore preferences. ActionHost owns ephemeral chooser and permission state. Model reserves one action per 900 ms across tabs. ActionResolver requires a fresh matching lookup URI and number before AndroidDispatcher can hand off to another app. No pending call is persisted.

People observes lifecycle-aware snapshots. Search and keypad matching run on Default after a delay. Details and menu track lookup keys. Keypad works without contacts access. Settings edits typed DataStore keys and Room groups. Contact gestures are off on the arrange screen. The screen uses stable item keys and exposes accessibility actions separately from pointer handling.

An ancestor consumes multi-touch at the initial pointer pass, covering separate avatar hit paths. A change to the query, collection, filter or membership discards old results before recomputation. Cloud and device-transfer rules exclude databases and files, in addition to disabling legacy backup. There is no polling service or network permission.

## Public favorites
DeviceDirectory reads Contacts.STARRED and CONTACT_LAST_UPDATED_TIMESTAMP on joined phone rows. Cold start queries only starred phone rows first. A partial result may add favorites but cannot retire them. Full queries group rows by aggregate lookup URI and deduplicate phone values. The resumed Model observes the ContactsContract authority including descendants. It cancels stale work, resolves changed lookup URIs, then reconciles Room transactionally. On revocation the visible snapshot is cleared. Room persists membership, positions and overrides. The in-memory snapshot avoids an empty screen on warm refresh. Coil caches thumbnails by URI and contact revision. Names, photos and the full phone book are not copied to disk by Room.

## Drag overlay
Tile owns the pointer stream and a GestureReducer. The reducer turns displacement and time into a phase and an immutable Reveal (direction, progress, armed) and is the only source of a Motion on release. Tile forwards displacement and Reveal to Stage, which Shell provides through LocalStage. Stage holds the picked up Session, the ring geometry and the animations, and nothing that could dispatch. StageLayer draws everything above the page in two draw passes around the picture, so a drag redraws without recomposing or measuring. Every Tile reads Stage.others in its own layer. Every exit from the pointer loop, including disposal, a second finger, a consumed event and a lifecycle change, runs the same finally block that closes the overlay or drops the lifted person.

Shuffle holds the order while a person is carried. The grid shows it at once, saves it on drop and returns to the stored order when Room has caught up. Finger positions are window coordinates, because the slot under the finger moves.

Shell records the page into a GraphicsLayer. The bottom bar draws a blurred copy of it, clipped to its own outline.

Model.arranging is the switch for the arrange screen, Model.group the filter chosen there. LocalGo lets a page switch tabs. LocalBottom tells lists how much of their end lies under the bar.

## Recent calls
Model owns a History. DeviceHistory reads up to 400 rows of CallLog.Calls on IO while the page is open, and an observer refreshes it. `fold` joins repeated calls with one number on one day, `directoryOf` finds the person and the exact stored line by the last nine digits. A tap goes through ActionHost like every other call, including the confirmation setting.

## Full dialer
Off by default: the door Android needs for the phone role (`flow.PhoneDoor`) is a disabled alias, and the service is bound only by the holder of the role. Telecom binds CallService, which turns calls into an immutable `Board`. CallScreen draws a Board and answers through `Hand`, it knows nothing of Telecom. docs/CALLS.md has the rest.
