# Pairing Specification

## Purpose

Joining protected devices during session initialization, with the PIN printed inside the unit (the pairing secret), and the resulting Thing status.

Merged from the archived changes `add-device-maintenance` (`../../changes/archive/`).

## Requirements

### Requirement: Join during session initialization

When DP 543 (join device) is in the inventory, the binding SHALL join the device as the last session initialization step, before the Thing goes ONLINE.
When DP 543 is not in the inventory, the binding SHALL skip the join.

The join payload SHALL be built from DP 0 (series), DP 1 (variant) and DP 236 (unique device number, u32), using the inventory version `v` of DP 543:

- `v` = 0: `[series][variant][uniqueDeviceNumber: 4]`.
- `v` ≥ 1: `[series][variant][uniqueDeviceNumber: 4][pin: 4]`, plus one `0x00` byte when `v` ≥ 2, where `pin` is the first 4 bytes of the UTF-8 encoded PIN, padded with `0x00`. Without PIN these 4 bytes are `0x00`.

The binding SHALL enable notifications for DP 545 (join progress) and DP 546 (join error) before writing DP 543, then wait at most 15 seconds for progress 3 (done) or 4 (failed).

#### Scenario: Join without PIN succeeds

- GIVEN a device with DP 543 version 1 and an empty `pin`
- WHEN the session is initialized
- THEN DP 543 is written with 10 bytes ending in four `0x00` bytes
- AND after progress 3 the Thing goes ONLINE

#### Scenario: Device without join data point

- GIVEN a device whose inventory does not contain DP 543
- WHEN the session is initialized
- THEN no join is attempted
- AND the Thing goes ONLINE

#### Scenario: Join write rejected

- GIVEN a device that answers the DP 543 write with a write error
- WHEN the session is initialized
- THEN the join is treated as skipped
- AND the Thing goes ONLINE

### Requirement: PIN retry and join errors

The first join attempt SHALL be sent without PIN.
When it fails, the binding SHALL read DP 546 (with the session request timeout) and act on the error code:

| Error | Meaning | Action |
|---|---|---|
| `0x02` | protected | retry once with the configured PIN; without PIN → OFFLINE CONFIGURATION_ERROR "PIN required" |
| `0x04` | wrong PIN | OFFLINE CONFIGURATION_ERROR "wrong PIN" |
| `0x08` | too many devices registered | OFFLINE CONFIGURATION_ERROR "too many devices registered" |
| `0x10` | device not supported | OFFLINE CONFIGURATION_ERROR "join not supported" |
| other or timeout | unknown | OFFLINE COMMUNICATION_ERROR and reconnect after 10 s |

After a CONFIGURATION_ERROR the binding SHALL NOT reconnect until the Thing configuration changes or the Thing is re-initialized.
The PIN SHALL NOT appear in any log message.

#### Scenario: Protected device with correct PIN

- GIVEN a protected device and `pin` = `1234`
- WHEN the first join attempt fails with error `0x02`
- THEN a second join is sent whose PIN bytes are `0x31 0x32 0x33 0x34`
- AND after progress 3 the Thing goes ONLINE

#### Scenario: Protected device without PIN

- GIVEN a protected device and an empty `pin`
- WHEN the first join attempt fails with error `0x02`
- THEN the Thing goes OFFLINE with status detail CONFIGURATION_ERROR and a status text asking for the PIN
- AND no further connection attempt is made

#### Scenario: Wrong PIN

- GIVEN a protected device and `pin` = `0000`
- WHEN the retry with PIN fails with error `0x04`
- THEN the Thing goes OFFLINE with status detail CONFIGURATION_ERROR and a status text saying the PIN is wrong

#### Scenario: PIN corrected

- GIVEN a Thing OFFLINE because of a wrong PIN
- WHEN the user changes `pin` to the correct value
- THEN the Thing reconnects, joins and goes ONLINE
