# Decisions
Use Gradle 9.3.1 with AGP 9.1.1 and built-in Kotlin 2.2.10. Compile and target Android 17 (API 37), min 26. Use the stable base API without minor extension APIs. No Play submission. Distribution would require a release key, signed app bundle, privacy and permission disclosures and verification of current Play target and testing policies before submission.

Room starts at schema 1 with exported JSON. Require explicit migrations for future schema versions. Keep preferred numbers verbatim so a change forces the chooser. Use the Android legacy Hebrew resource qualifier values-iw. A read-only phone-row query intentionally omits contacts with no phone number.

Use libphonenumber validity for international links. The illustrative Israeli 054-1 prefix failed metadata validation and is retained as a negative fixture. Service codes go to the system UI.

Use touch slop, 24 dp axis lock, 1.25 dominance ratio, 56 dp release and 500 ms hold. Retreat disarms, re-crossing can arm again, crossing back inside the lock cancels. Haptics fire at most once. Thresholds need device tuning. Short and service numbers use the dialer even with direct-call permission. Keep WhatsApp visibility scoped to consumer and Business packages.

T9 follows ABC/DEF/GHI/JKL/MNO/PQRS/TUV/WXYZ on 2–9. Hebrew uses אבג / דהו / זחט / יכל / מנס / עפצ / קרש / ת on 2–9. Final letters use their ordinary forms. The keypad preserves telephone digit order and physical gestures in RTL. Region uses uppercase two-letter ISO identifiers. Edit mode supports drops on visible tiles and accessibility moves.

Avoid persisting deferred external actions. If Android destroys the screen during a permission request the user should initiate the action again. Native gestures use physical coordinates even when the layout is mirrored. A grid-wide multi-touch veto complements per-avatar reduction. Keep the same Kotlin compiler version as the Android plugin. Evaluate dependency upgrades separately from this tested build.

Schema v2 treats all v1 favorites as local pins because their original source cannot be inferred. Newly discovered system stars append in provider order. Unstarring hides an automatic record without losing order, memberships or number preference. A disappeared phone row also deactivates a local pin. Explicit DialFlow removal clears local customization and hides a current system star until explicit re-add or an observed unstar followed by re-star. Avoid rewriting the list on every refresh, which would erase curated order. Android exposes no guaranteed Samsung-specific priority or private favorites list.

## Slow drag
The 24 dp direction lock and 56 dp commit remain separate from continuous preview. Interpolate directly from touch slop to commit so slow moves stay synchronized without animation lag. Use a 210 ms ease on release or cancellation only. First render with 38 percent portrait travel clipped the subject. Reduce maximum travel to 15.1 percent and shrink by up to 34 percent inside a fixed hit target. Apply opacity to badge colors directly because the native software capture lost intermediate graphics layer alpha. Keep vibration tied to the reducer transition and never trigger an intent from a drawing or animation callback.
