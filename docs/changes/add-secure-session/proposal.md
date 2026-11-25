# Proposal: Secure Session with Geberit DuoFresh

## Intent

The binding is a skeleton: it discovers devices by name prefix, connects, and only logs raw GATT traffic.
Geberit DuoFresh modules (series 252) expose all their values and settings through an encrypted data-point protocol ("Ble20" over an "Arendi" secure link).
This change makes the binding discover a DuoFresh module, set up the secure session, identify the device, and bring the Thing ONLINE.
It is the foundation that the channel and maintenance changes build on.

The protocol is ported from the Home Assistant integration [dwd1/geberit_toilet](https://github.com/dwd1/geberit_toilet) (MIT license, v1.4).
Its protocol module is obfuscated in the published source; the facts used here were decoded from it and are captured in `specs/protocol/spec.md` so that no one has to repeat that work.

## Scope

In scope:

- Discovery of DuoFresh modules through the openHAB Bluetooth binding (any bridge, including the ESPHome Bluetooth proxy).
- A `duofresh` Thing type that replaces the current `geberit` ("Geberit AquaClean") Thing type.
- Thing configuration: `address`, `pin`, `pollInterval`.
- Link layer (COBS framing, CRC-16/KERMIT, HDLC-style sequencing and acknowledgements) on the Variant A GATT service `0000fd48-…`.
- Secure handshake (X25519 key exchange authenticated by AES-CMAC with a pre-shared key, AES-CTR session encryption).
- Ble20 request/response client: inventory, read, read error handling, capabilities, event storage inventory drain.
- Device identification (series/variant) and Thing properties from identity data points.
- Reconnect after connection loss and clean shutdown on dispose.

Out of scope:

- Channels, polling, notifications and writes (change `add-duofresh-channels`).
- JOIN with PIN, RTC synchronisation and locate (change `add-device-maintenance`). The `pin` parameter is defined here but only used there.
- AquaClean shower toilets (series 248/250) and all other Geberit families. The source integration has no metadata for them and its data-point path does not work on AquaClean (upstream issue #2).
- The legacy "standard" channel `3334429d-…` and the plain GATT diagnostic mode.
- Home Assistant diagnostic tooling: JSON reports, report comparison, include/exclude DPID lists, extended discovery, instance limits, "keep last known values", "BLE connection" switch and "integration ready" sensor. Thing status and disabling the Thing cover the last two.

## Open Questions

- Thing type rename `geberit` → `duofresh` breaks existing Things. Acceptable because the binding has never exposed functionality, but `$Architect` should confirm (ADR).
- Crypto primitives: X25519, AES-ECB and HMAC-SHA256 are in the JDK; AES-CMAC and HKDF are not. Hand-written (about 80 lines, test vectors from RFC 4493/5869) vs. a dependency — `$Architect` decision, `pom.xml` is protected.
- Threading model for the request/response pipeline on top of the single-operation `BluetoothDevice` API — `$Architect` decision.
- Error escalation (which failures map to which Thing status) — `$Architect` ADR as required by `rules/java-coding-rules.md`.
- Whether the DuoFresh advertises the manufacturer id 1538 and service `0000fd48-…` consistently through the ESPHome proxy, or only the name — to be confirmed on hardware.
- Meaning of the version response, the key-set mask and capability bits other than bit 2 is unknown; they are logged only.
