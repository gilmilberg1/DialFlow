# Roadmap
M0–M3 implemented. M4 local checks passed at 736f8ee. Hardware acceptance remains open.
- P0 Continuity documents established.
- P1 Implemented. Focused provider, migration, restart and permission tests passed. Samsung exposure pending.
- P2–P4 Blocked by missing original. Four legacy baseline captures inspected. Compare, extract tokens, rebuild favorites and motion, render, compare and iterate.
- P5 Local regression passed 26 of 26. Connected tests and Samsung validation pending. No unrelated features before corrections.
- P6 Debug sync APK built and signature verified. Final design build pending. No release or publication.

## Gesture follow-up
Implemented and locally verified progressive portrait motion, mapped icons, distance ring, cancellation and return. 30 local tests passed. Verified debug APK. Next validate on hardware and integrate with the full visual system after receiving the mandatory reference. P2 and overall P3/P4 visual acceptance remain open.

## Signing continuity
Verified the pinned debug signer on a fresh local clone. Keep a durable private backup outside Git before retiring this machine. On a trusted phone, compare the installed certificate and check an authorized in-place update without uninstalling. See SIGNING.md.
