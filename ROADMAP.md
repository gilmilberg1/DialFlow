# Roadmap
| Item | State |
| --- | --- |
| M0 to M3, bootstrap to accessibility | Done by Codex, regression tests kept |
| P0 durable handoff | Done, kept current |
| P1 Android starred favorites | Done by Codex in 7f5e599, preserved |
| P2 the owner's concept: bar, ring, bridge, snap | Implemented, see docs/design/VISUAL_REVIEW.md for what still differs |
| P3 reorder by holding, recent calls | Implemented |
| P4 emulator captures and regression | Automated in .github/workflows/android.yml |
| Galaxy S25 FE acceptance | Open. Needs the owner's phone, see TEST_PLAN.md |
| Merge to main | Open. Needs the owner's approval |

Afterwards: baseline profile for the first launch, R8, performance numbers on hardware. Cloud sync stays out of scope. The default dialer role came in as a switch, see docs/CALLS.md.
## Active work — call window fallback, then glass orbit and device validation
Single live call orbit and glass controls implemented. Native capture review in progress. Hardware and emulator validation still pending.
Native call captures reviewed and corrected. Full debug suite 148/148 and archived overlays 11/11 passed. Remaining gates are emulator, Samsung and authorized delivery signing.
Side-by-side debug Preview added for testing while delivery signing remains in the original environment. Device verification pending.
Direct calls for four-digit star service numbers implemented. Carrier validation pending.
Incoming call replies implemented in Preview.3. 57 focused checks passed. Samsung and messaging app integration pending.
SMS swipe preview implemented. Carrier and device checks remain open.
Preview 5 handset dragging implemented. 57 call checks passed, device verification pending.
Preview 6 planned: replace Preview 5 inward pulls with outward/upward moving light bridge. See HANDOFF.md first.
Preview 6 implemented. 57 call tests passed and native frames reviewed. Samsung checks pending.
Preview 7 Liquid Glass and Living Wave implemented and reviewed in native renders. Focused tests passed. Samsung upgrade and gesture checks pending.
