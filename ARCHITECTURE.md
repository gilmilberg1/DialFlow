# Architecture
One edge-to-edge ComponentActivity hosts a Material 3 scaffold. Each Page maps to a Compose navigation destination. Favorites roots the back stack. Settings is pushed above the current tab. Android selects English or Hebrew resources and supplies layout direction. Shell exposes a composable content slot for the state owner.

Model owns a Directory and Room Library. DeviceDirectory reads phone rows on IO and groups by lookup URI. An observer refreshes the resumed activity after provider changes. When a lookup URI changes, the repository resolves the old URI and migrates membership transactionally. Unresolvable entries stay hidden to avoid deleting favorites on temporary provider failure. Room stores URI, order, optional selected number and local groups only. Backup is disabled. Coil loads provider thumbnails asynchronously.

Each avatar creates a GestureReducer per pointer sequence. Displacements use screen X/Y in dp. A single release emits a Motion, mapped through DataStore preferences. ActionHost owns ephemeral chooser and permission state. Model reserves one action per 900 ms across tabs. ActionResolver requires a fresh matching lookup URI and number before AndroidDispatcher can hand off to another app. No pending call is persisted.

People observes lifecycle-aware snapshots. Search and keypad matching run on Default after a delay. Details and menu track lookup keys. Keypad works without contacts access. Settings edits typed DataStore keys and Room groups. Gesture callbacks never run in reorder mode. The screen uses stable item keys and exposes accessibility actions separately from pointer handling.

An ancestor consumes multi-touch at the initial pointer pass, covering separate avatar hit paths. A change to the query, collection, filter or membership discards old results before recomputation. Cloud and device-transfer rules exclude databases and files, in addition to disabling legacy backup. There is no polling service or network permission.
