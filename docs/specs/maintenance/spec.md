# Maintenance Specification

## Purpose

Device clock synchronisation, the locate command, and the commands the binding never sends.

Merged from the archived changes `add-device-maintenance` (`../../changes/archive/`).

## Requirements

### Requirement: RTC synchronisation

Once per session, after the initial read, the binding SHALL compare the device clock with the openHAB clock when DP 270 (set RTC time) is in the inventory:

1. When DP 15 (RTC time, UTC) is in the inventory, the device time is DP 15 and the expected time is the current UTC epoch seconds.
1. Otherwise, when DP 763 (local time) is in the inventory, the device time is DP 763 and the expected time is `now + DP 705 (time zone offset, signed s) + daylight saving offset`, where the daylight saving offset is DP 706 if it has no instances, else 3600 if DP 548 is 1, else 0.
1. Otherwise no synchronisation takes place.

When the difference between device time and expected time is more than 60 seconds, the binding SHALL write DP 270 with the current UTC epoch seconds as u32.
The result SHALL be logged at debug level; failures SHALL NOT affect the Thing status.

Rationale: the DuoFresh Automatic reports DP 706 with 20 instances (one per year), so a scalar daylight saving offset is not available; DP 15 avoids time zone handling altogether (`../../changes/archive/2026-11-28-add-duofresh-channels/hardware-inventory.md`).

#### Scenario: Clock drifted

- GIVEN DP 15 is 300 seconds behind the current UTC time
- WHEN the session is initialized
- THEN DP 270 is written with the current UTC epoch seconds

#### Scenario: Clock within tolerance

- GIVEN DP 15 is 30 seconds off the current UTC time
- WHEN the session is initialized
- THEN DP 270 is not written

#### Scenario: Only local time available

- GIVEN a device without DP 15, with DP 705 = 3600, DP 706 without instances = 0, and DP 763 300 seconds behind the expected local time
- WHEN the session is initialized
- THEN DP 270 is written with the current UTC epoch seconds

#### Scenario: Device without clock data points

- GIVEN a device whose inventory contains neither DP 15 nor DP 763
- WHEN the session is initialized
- THEN no clock data point is read or written
- AND the Thing goes ONLINE

#### Scenario: Clock write rejected

- GIVEN a device that answers the DP 270 write with a write error
- WHEN the clock is synchronised
- THEN the Thing stays ONLINE

### Requirement: Locate

The Thing type SHALL have a command-only channel `diagnostics#locate` (Switch) when DP 300 is in the inventory.
(The `device` group of the original proposal became `diagnostics` in `add-duofresh-channels`.)
On `ON` the binding SHALL write DP 300 with value 1 and set the channel back to OFF.

#### Scenario: Locate the module

- GIVEN an ONLINE Thing with DP 300 in the inventory
- WHEN `ON` is sent to `diagnostics#locate`
- THEN DP 300 is written with value 1
- AND `diagnostics#locate` returns to OFF

#### Scenario: Device without locate

- GIVEN a device whose inventory does not contain DP 300
- WHEN the Thing goes ONLINE
- THEN the Thing has no channel `diagnostics#locate`

### Requirement: No destructive commands

The binding SHALL NOT write DP 62 (reset), DP 63 (factory reset), DP 64 (test mode), DP 83 (start bootloader), DP 153 (restart), DP 373 (disable radio interfaces) or send the unlock command (`0x40`) under any circumstances.

#### Scenario: Destructive data points in inventory

- GIVEN a device whose inventory contains DP 62, 63 and 153
- WHEN the Thing goes ONLINE
- THEN no channel writes any of these data points
