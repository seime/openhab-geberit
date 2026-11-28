# Channels Specification

## Purpose

The channels of the `duofresh` Thing: which data points they map to, how values are read, pushed, mapped and written.

Sources: the inventory of a DuoFresh Automatic (`../../changes/archive/2026-11-28-add-duofresh-channels/hardware-inventory.md`) and the settings shown by the official Geberit app.
App names are given in quotes so the channels can be matched to what users know.

Merged from the archived changes `add-duofresh-channels` (`../../changes/archive/`).

## Requirements

### Requirement: Channel set

The `duofresh` Thing type SHALL define these channels. "State" is the data point read for the channel state; "Command" is the data point written on a command. Read-only channels have no command data point.

| Group | Channel | App name | Item type | State | Command | Push |
|---|---|---|---|---|---|---|
| `odour-extraction-config` | `mode` | "Activation" | String (`OFF`, `ON`, `AUTO`) | DP 23 | DP 23 | no |
| `odour-extraction-config` | `intensity` | "Intensity" | Number (level) | DP 27 | DP 27 | no |
| `odour-extraction-config` | `sensor-sensitivity` | "Sensor sensitivity" | Number (level) | DP 32 | DP 32 | no |
| `odour-extraction-config` | `sensor-distance` | - | Number (level), advanced | DP 30 | DP 30 | no |
| `odour-extraction-config` | `sensor-dependent` | - | Switch, advanced | DP 24 | DP 24 | no |
| `odour-extraction-config` | `runtime` | "Runtime" | Number (level) | DP 29 | DP 29 | no |
| `odour-extraction-config` | `dark-activation` | "Switching on/off in the dark" | Switch | DP 25 | DP 25 | no |
| `odour-extraction-config` | `dark-threshold` | "Switching on/off in the dark" level | Number (level) | DP 35 | DP 35 | no |
| `odour-extraction-config` | `manual-timeout` | - | Number (level), advanced | DP 81 | DP 81 | no |
| `odour-extraction` | `fan` | - | Number:Dimensionless (%), read-only | DP 20 | - | yes |
| `odour-extraction` | `override` | - | Switch, advanced | - | DP 26 | no |
| `odour-extraction` | `motion` | - | Switch, read-only | DP 34 | - | yes |
| `odour-extraction` | `dark` | - | Switch, read-only | DP 37 | - | yes |
| `orientation-light-config` | `mode` | "Activation" | String (`OFF`, `ON`, `AUTO`) | DP 44 | DP 44 | no |
| `orientation-light-config` | `brightness` | "Brightness" | Number (level) | DP 48 | DP 48 | no |
| `orientation-light-config` | `sensor-distance` | "Distance for activation" | Number (level) | DP 51 | DP 51 | no |
| `orientation-light-config` | `sensor-sensitivity` | - | Number (level), advanced | DP 53 | DP 53 | no |
| `orientation-light-config` | `illumination-time` | "Illumination time" | Number (level), read-only | DP 50 | - | no |
| `orientation-light-config` | `dark-activation` | "Switching on/off in the dark" | Switch | DP 46 | DP 46 | no |
| `orientation-light-config` | `dark-threshold` | "Switching on/off in the dark" level | Number (level) | DP 56 | DP 56 | no |
| `orientation-light` | `override` | - | Switch, advanced | - | DP 47 | no |
| `orientation-light` | `motion` | - | Switch, read-only | DP 55 | - | yes |
| `orientation-light` | `dark` | - | Switch, read-only | DP 58 | - | yes |
| `filter` | `status` | "Filter status" | Number (level), read-only | DP 39 | - | yes |
| `filter` | `uptime` | - | Number:Time (s), read-only | DP 67 | - | no |
| `filter` | `lifetime` | - | Number:Time (s), read-only, advanced | DP 80 | - | no |
| `filter` | `remaining` | - | Number:Time (s), read-only | DP 80 - DP 67 | - | no |
| `filter` | `reset` | "Reset filter" | Switch, command only | - | DP 71 | no |
| `sensors` | `ambient-light` | current brightness guide | Number:Illuminance (lx), read-only | DP 59 | - | yes |
| `sensors` | `door` | - | Contact, read-only | DP 72 | - | yes |
| `diagnostics` | `operation-time` | "Powered-On Time" (total time with power since manufacture, not fan runtime) | Number:Time (s), read-only, advanced | DP 148 | - | no |
| `diagnostics` | `fan-under-current` | - | Switch, read-only, advanced | DP 88 bit 0 | - | yes |
| `diagnostics` | `fan-over-current` | - | Switch, read-only, advanced | DP 88 bit 1 | - | yes |
| `diagnostics` | `power-supply-error` | - | String (hex), read-only, advanced | DP 93 | - | yes |

"Push" marks data points with behavior Status, which the device notifies. DP 148 is a Status data point too, but counts seconds, so it is polled only to avoid a notification every second.
"Level" channels are Number channels with state options for each value in the inventory range (0..4 on the DuoFresh Automatic).
The `rssi` channel of the Bluetooth binding SHALL stay available.

#### Scenario: Channels present on a DuoFresh Automatic

- GIVEN a DuoFresh Automatic whose inventory matches `../../changes/archive/2026-11-28-add-duofresh-channels/hardware-inventory.md`
- WHEN the Thing goes ONLINE
- THEN the Thing has every channel in the table plus `rssi`

### Requirement: Remove unsupported channels

When the session is initialized, the binding SHALL remove every channel whose state data point (or, for command-only channels, command data point) is not in the device inventory, and SHALL keep all other channels.
A channel removed this way SHALL be added back when a later session finds its data point in the inventory.

#### Scenario: Module without ambient light sensor

- GIVEN a module whose inventory does not contain DP 59
- WHEN the Thing goes ONLINE
- THEN the Thing has no channel `sensors#ambient-light`
- AND all channels whose data points are in the inventory are present

### Requirement: Level labels

Level channels SHALL offer state options for every value from the inventory minimum to maximum.
The labels SHALL be:

| Channel | Labels for 0, 1, 2, 3, 4 |
|---|---|
| `odour-extraction#runtime`, `orientation-light#illumination-time` | 30 s, 1 min, 2 min, 5 min, 10 min |
| `filter#status` | New, 1, 2, 3, Worn out |
| all other level channels ("5 steps" in the app) | Level 1, Level 2, Level 3, Level 4, Level 5 |

#### Scenario: Runtime label

- GIVEN DP 29 reads 2
- WHEN the channel is updated
- THEN `odour-extraction#runtime` is 2, shown as `2 min`

#### Scenario: New filter

- GIVEN DP 39 reads 0
- WHEN the channel is updated
- THEN `filter#status` is 0, shown as `New`

### Requirement: Initial read and polling

After the session is initialized the binding SHALL read the state data point of every linked channel and update its state.
It SHALL then repeat these reads every `pollInterval` seconds while the session is up.

#### Scenario: Initial values

- GIVEN a linked `sensors#ambient-light` channel
- WHEN the session is initialized and DP 59 reads 120
- THEN the channel state is `120 lx`

#### Scenario: Poll cycle

- GIVEN an ONLINE Thing with `pollInterval` 60 and a linked `filter#uptime` channel
- WHEN 60 seconds pass
- THEN DP 67 is read again and the channel is updated

#### Scenario: Unlinked channel

- GIVEN `device#operation-time` is not linked
- WHEN a poll cycle runs
- THEN DP 148 is not read

### Requirement: Push notifications

After the initial read the binding SHALL enable notifications for every state data point marked "Push" that is in the inventory with behavior Status, and SHALL update the channel state whenever a notification for it arrives.
Notifications addressed with instance 0 SHALL be treated as notifications of the scalar data point; the DuoFresh addresses all its notifications this way (observed on hardware, for example `34 3b 80 00 45 00 00 00` for DP 59).
A notification that repeats the last known value SHALL NOT update the channel; the DuoFresh sends the ambient light about five times per second, mostly unchanged (observed on hardware).
A notify-enable error SHALL be logged at debug level and SHALL NOT affect the Thing status; the channel is then updated by polling only.

#### Scenario: Motion detected

- GIVEN an ONLINE Thing with notifications enabled for DP 34
- WHEN the device sends a notification for DP 34 with value 1
- THEN `odour-extraction#motion` becomes ON without waiting for the next poll

#### Scenario: Notification not supported

- GIVEN the device answers the notify-enable request for DP 59 with status NotNotifiable
- WHEN notifications are being enabled
- THEN the Thing stays ONLINE
- AND `sensors#ambient-light` is still updated by polling

### Requirement: Value mapping

The binding SHALL map values as follows:

- OffOn → `OnOffType` (0 = OFF, otherwise ON).
- OffOnAuto → `OFF` (0), `ON` (1), `AUTO` (2) for mode channels.
- Enum and Counter levels → `DecimalType`.
- Percent → `QuantityType` in %.
- Seconds → `QuantityType` in s.
- DP 59 → `QuantityType` in lx.
- DP 72 door: 0 → CLOSED, 1 → OPEN, any other value → UNDEF.
- Binary values longer than one byte → `StringType` with lower-case hex.
- DP 88 bits (little-endian bit field): bit 0 → `fan-under-current`, bit 1 → `fan-over-current`, set = ON.
- `filter#remaining` → DP 80 minus DP 67 in s, never below 0; UNDEF if either value is unknown.

#### Scenario: Door undefined

- GIVEN a linked `sensors#door` channel
- WHEN DP 72 reads 2
- THEN the channel state is UNDEF

#### Scenario: Fan over-current

- GIVEN linked `device#fan-under-current` and `device#fan-over-current` channels
- WHEN DP 88 reads `02 00 00 00`
- THEN `device#fan-under-current` is OFF
- AND `device#fan-over-current` is ON

#### Scenario: Filter remaining time

- GIVEN DP 80 reads 648000 and DP 67 reads 36000
- WHEN the filter channels are updated
- THEN `filter#remaining` is `612000 s` (170 h)

### Requirement: REFRESH

On a REFRESH command the binding SHALL read the channel's state data point and update the channel.
REFRESH on a command-only channel SHALL be ignored.

#### Scenario: Refresh a sensor

- GIVEN an ONLINE Thing
- WHEN REFRESH is sent to `sensors#ambient-light`
- THEN DP 59 is read and the channel is updated

### Requirement: Write settings

On a command for a writable setting channel the binding SHALL encode the value with the datatype and byte length from the inventory, check it against the inventory minimum and maximum, and write it to the command data point.
A value outside the range SHALL be rejected with a debug log and no write.
After a write acknowledgement the binding SHALL read the state data point and update the channel.
After a write error the binding SHALL log the status at debug level and read the state data point, so the channel shows the device value.
Commands while the Thing is not ONLINE SHALL be ignored with a debug log.

#### Scenario: Change odour extraction runtime

- GIVEN an ONLINE DuoFresh
- WHEN the command `3` is sent to `odour-extraction#runtime`
- THEN DP 29 is written with the 1-byte value 3
- AND DP 29 is read afterwards and the channel shows `5 min`

#### Scenario: Value out of range

- GIVEN DP 48 has inventory minimum 0 and maximum 4
- WHEN the command `7` is sent to `orientation-light#brightness`
- THEN no write is made

#### Scenario: Write rejected by device

- GIVEN an ONLINE Thing
- WHEN the device answers a write to DP 23 with status Locked
- THEN DP 23 is read and `odour-extraction#mode` shows the device value
- AND the Thing stays ONLINE

### Requirement: Override and reset commands

`odour-extraction#override` and `orientation-light#override` SHALL write 1 to their command data point on `ON` and 0 on `OFF`, and keep the commanded state, because the device cannot report it.
While an override is ON, the device does not control the fan or light locally (catalog description of DP 26 and DP 47); the channels are advanced for this reason.
`filter#reset` SHALL write an empty value to DP 71 on `ON` and return to OFF afterwards; `OFF` SHALL be ignored.

#### Scenario: Run the fan manually

- GIVEN an ONLINE Thing
- WHEN `ON` is sent to `odour-extraction#override`
- THEN DP 26 is written with value 1
- AND `odour-extraction#override` stays ON

#### Scenario: Reset the filter after replacement

- GIVEN an ONLINE Thing
- WHEN `ON` is sent to `filter#reset`
- THEN DP 71 is written with an empty value
- AND `filter#reset` returns to OFF
- AND `filter#status` is read again

### Requirement: Read errors

A read answered with InvalidId, InvalidInstance or InvalidBehavior SHALL mark that data point as unreadable for the rest of the session, set its channel to UNDEF and stop reading it.
Other read errors and timeouts SHALL be logged at debug level and SHALL leave the channel state unchanged.
A poll cycle in which all reads time out SHALL be treated as a connection loss.

#### Scenario: Permanent read error

- GIVEN DP 81 answers InvalidId
- WHEN the next poll cycle runs
- THEN DP 81 is not read again
- AND `odour-extraction#manual-timeout` is UNDEF

#### Scenario: All reads time out

- GIVEN an ONLINE Thing
- WHEN every read in a poll cycle times out
- THEN the Thing goes OFFLINE with status detail COMMUNICATION_ERROR and a reconnect follows
