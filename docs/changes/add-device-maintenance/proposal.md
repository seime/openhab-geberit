# Proposal: Device Maintenance and PIN Join

## Intent

Three remaining features of the source integration matter to openHAB users of a DuoFresh module:

- The device clock drifts; the source corrects it automatically when it is off by more than 60 seconds.
- A module protected by a PIN in the official Geberit app rejects unknown clients until they "join" with that PIN.
- Users want to find a module with its "locate" function.

This change adds them on top of `add-secure-session` and `add-duofresh-channels`.

## Scope

In scope:

- Automatic RTC synchronisation once per session.
- JOIN with optional PIN during session initialization, with status texts for each failure.
- A `device#locate` command channel.
- English status description texts for the new OFFLINE reasons, as custom keys in the default i18n file (needs explicit approval when written).

Out of scope:

- Reset, factory reset, restart, start bootloader, disable radio interfaces, test mode and self-test.
- Unlocking protected writes (Bluetooth id, device number, operation time offset).
- Changing the PIN or revoking access from openHAB.

## Open Questions

- The source sends the JOIN on data point 543 (with progress 545 and error 546), while its catalog describes JOIN data points at 32543–32546 with gateway semantics. Hardware must confirm whether the DuoFresh has DP 543 in its inventory and how it reacts.
- The PIN payload uses the first 4 UTF-8 bytes of the PIN; it is not known whether non-numeric PINs exist.
- Resolved on hardware: the DuoFresh Automatic has DP 15, 270 and 763 but no DP 543, so it needs no join; RTC synchronisation uses DP 15.
