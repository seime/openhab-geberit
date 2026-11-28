# ADR-007: Discovery-Time Identity Probe

## Status

Accepted

## Context

DuoFresh modules advertise only manufacturer id 1538, no name and no serial number.
With several modules in a household, all inbox entries were labelled `Geberit DuoFresh` and could not be told apart.
The identity (series, variant, unique device number, and DP 16 "user-defined name" where the device stores it) is only readable through the secure session (ADR-003).

openHAB core offers connection-based discovery (`BluetoothDiscoveryParticipant.requiresConnection`): it connects, reads the GATT Device Name and Device Information strings and calls `createResult` while connected.
Core waits only one second for the connection; through the ESPHome Bluetooth proxy a discovery-time connection to a DuoFresh took 11 seconds on hardware.
When the connection times out, core creates a generic `beacon` result instead of asking the participant.

## Decision

- The participant does not use `requiresConnection`. It connects itself inside `createResult`, with the handler's connect and service discovery timeouts, opens a secure session, reads DP 0, 1, 2, 236 and 16 and the GATT Device Name, and disconnects again if it connected.
- DP 16 is read even when the inventory does not list it; a status error means "no name". A GATT Device Name is used as name only when it is neither blank nor starts with `Geberit`.
- A failed probe is retried after 5, 10 and 20 seconds within the same discovery: a scan makes core connect to many devices at once, which took every connection slot of all ESPHome proxies on hardware.
- Results are cached per MAC address for the lifetime of the participant; probes of the same address never run in parallel. A probe that failed all retries is repeated no earlier than 10 minutes later.
- Devices for which a bridge reports a handler (`hasHandlerForDevice`) are never probed.
- Label: `<name> <unique number>` or `Geberit <model> <unique number>`; without an identity `Geberit DuoFresh (<last 5 characters of the MAC>)`.
- A Geberit device whose series is not 252 gets no `duofresh` result.

## Consequences

### Positive

- Inbox entries are distinguishable, and the unique device number can be matched with the Geberit app.
- No device falls back to a beacon because of slow proxy connections.

### Negative

- Each new module is connected once per openHAB start (and after failures every 10 minutes); for those seconds the official app cannot connect.
- `createResult` blocks a core discovery thread for the duration of the probe and its retries, at worst a few minutes when the proxies never answer.
