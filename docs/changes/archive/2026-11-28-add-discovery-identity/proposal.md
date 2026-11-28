# Proposal: Distinguishable Discovery Results

## Intent

A household with three DuoFresh modules saw three identical inbox entries `Geberit DuoFresh` and could not tell which is which.
The user asked for the name set in the Geberit app.

## Scope

In scope:

- Reading series, variant, device number, unique device number and the user-defined name (DP 16) once per discovered module.
- An inbox label made of the name, or the model, and the unique device number.
- The user-defined name as Thing property `name` when the device stores it.

Out of scope:

- Writing or changing the name.
- `device#locate` (stays in `add-device-maintenance`).
- Names stored only in the Geberit app or cloud.

## Findings

- The Geberit catalog defines DP 16 `DP_NAME`, "User defined name of the product", String 0..32, Nvm.
- The inventory of the DuoFresh Automatic used for testing does not list DP 16 (see `add-duofresh-channels/hardware-inventory.md`), so the app name may not be stored on the device.
- Core's connection-based discovery waits one second for a connection; through the ESPHome proxy it took 11 seconds (ADR-007).

## Open Questions

- Hardware: does any DuoFresh answer a read of DP 16, or expose a non-generic GATT Device Name? If not, the app name is not obtainable from the device, and the unique device number is the identifier.
