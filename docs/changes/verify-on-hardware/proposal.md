# Proposal: Verify on Hardware

## Intent

The changes `add-secure-session`, `add-duofresh-channels`, `add-discovery-identity` and `add-device-maintenance` are implemented, tested against the simulated device, merged and archived on 2026-11-28.
Their hardware checks against the official Geberit app were still open at that point; archived changes are immutable, so the open checks continue here.

## Scope

In scope:

- The open hardware verification tasks of the archived changes, unchanged in content.
- The open questions from `add-duofresh-channels`.

Out of scope:

- New behaviour. When a check shows that a spec is wrong, the fix goes into a new change with a delta spec.

## Open Questions

From `add-duofresh-channels`:

- Labels of the "Switching on/off in the dark" levels (DP 35, 56) and sensor levels; the step tables (DP 36, 52, 54) are not in the DuoFresh Automatic inventory, so the spec uses "Level n".
- Whether the device accepts writes to DP 50 although the app does not offer it (not needed while the channel is read-only).
- What exactly happens while an override is ON, and whether OFF restores local control.

From `add-device-maintenance`:

- Whether the DuoFresh accepts writes without the pairing secret (PIN printed inside the unit); `diagnostics#locate` (task 3.1) answers it.

## Sources

- `../archive/2026-11-28-add-secure-session/tasks.md` (section 8)
- `../archive/2026-11-28-add-duofresh-channels/tasks.md` (0.3, section 7) and `hardware-inventory.md`
- `../archive/2026-11-28-add-device-maintenance/tasks.md` (section 7)
