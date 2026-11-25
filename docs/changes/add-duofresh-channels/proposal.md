# Proposal: DuoFresh Channels

## Intent

With a secure session in place (change `add-secure-session`), users need to see and change what the DuoFresh module does, the way the official Geberit app shows it: odour extraction settings, orientation light settings, filter status and reset, and the live sensor values.
This change adds a fixed set of channels mapped to the data points the device actually reports (`hardware-inventory.md`), keeps them up to date by polling and push notifications, and writes settings back to the device.

## Scope

In scope:

- Channel groups `odour-extraction`, `orientation-light`, `filter`, `sensors` and `diagnostics` as listed in `specs/channels/spec.md`, matching the app settings "Activation", "Intensity", "Sensor sensitivity", "Runtime", "Switching on/off in the dark", "Brightness", "Distance for activation", "Illumination time" and "Filter status".
- Filter reset after replacement.
- Fan and orientation light override commands.
- Removing channels whose data point is not in the device inventory.
- Initial read after session setup, polling every `pollInterval`, push notifications for status data points, REFRESH handling.
- Writing settings with range checks based on the inventory.

Out of scope:

- Firmware update.
- Statistics counters (DP 405, 688, 689, 711), Doppler radar threshold (DP 593), IDC/GBUS diagnostics (DP 271, 302, 333, 354), the odour extraction service command (DP 427, 428) and time zone configuration (DP 547, 548, 705-707).
- Locate, clock synchronisation and join (change `add-device-maintenance`).
- Reset, restart, bootloader and other destructive commands.

## Resolved Questions

- "Intensity" has 5 steps in the app, matching DP 27 range 0..4.
- "Illumination time" shows 2 minutes and cannot be changed in the app; DP 50 defaults to step 2 and uses the same step table as the odour extraction runtime, so it is read-only with the runtime labels.
- Filter status labels: the catalog of dwd1/geberit_toilet only names the ends, `0 (fresh)` and `4 (worn out)`; the app shows "New" for 0.
- DP 67 is the fan running time since the last filter reset and DP 80 the filter lifetime in operation (default 180 h); `filter#remaining` is derived from both.
- DP 26 and DP 47 take the fan and light out of local control ("overridden by another system"); they are advanced channels.
- DP 88 is a bit field: bit 0 fan under-current, bit 1 fan over-current.

## Open Questions

- Labels of the "Switching on/off in the dark" levels (DP 35, 56) and sensor levels; the step tables (DP 36, 52, 54) are not in this device's inventory, so the spec uses "Level n".
- Whether the device accepts writes to DP 50 although the app does not offer it (not needed while the channel is read-only).
- What exactly happens while an override is ON, and whether OFF restores local control; to be tested on hardware.
