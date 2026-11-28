# Discovery Specification

## Purpose

Discovery of Geberit DuoFresh modules, the `duofresh` Thing type and its configuration, and how discovery results are labelled so several modules can be told apart.

Merged from the archived changes `add-discovery-identity`, `add-secure-session` (`../../changes/archive/`).

## Requirements

### Requirement: Discover DuoFresh modules

The binding SHALL propose a `duofresh` Thing for every Bluetooth device that advertises manufacturer id 1538 (0x0602, Geberit), or whose advertised name starts with `Geberit`.
The device series is only known after connecting; a Geberit device that is not a DuoFresh goes OFFLINE as defined in the Connection spec, Requirement "Supported device check".
The discovery result SHALL carry the device MAC address in the `address` property, use `address` as representation property, and be bound to the Bluetooth bridge that saw the device.

Rationale: a DuoFresh advertises neither a name nor, through the ESPHome Bluetooth proxy, the data channel service UUID (observed on hardware).

#### Scenario: Device advertises Geberit manufacturer id without name

- GIVEN a Bluetooth bridge is online
- WHEN a device with manufacturer id 1538 and no name is seen
- THEN a discovery result of Thing type `bluetooth:duofresh` is created
- AND its `address` property equals the device MAC address in `XX:XX:XX:XX:XX:XX` format
- AND its Thing UID is derived from the bridge UID and the MAC address without colons, in lower case

#### Scenario: Device advertises only a Geberit name

- GIVEN a Bluetooth bridge is online
- WHEN a device without manufacturer data advertises the name `Geberit 252`
- THEN a discovery result of Thing type `bluetooth:duofresh` is created

#### Scenario: Unrelated device

- GIVEN a Bluetooth bridge is online
- WHEN a device with manufacturer id 76 and name `SBHT-003C` is seen
- THEN no discovery result is created

#### Scenario: Device without name or manufacturer data

- GIVEN a Bluetooth bridge is online
- WHEN a device advertises neither a name nor manufacturer data
- THEN no discovery result is created

### Requirement: DuoFresh Thing type and configuration

The binding SHALL provide Thing type `bluetooth:duofresh` (label "Geberit DuoFresh") with these configuration parameters:

| Parameter | Type | Required | Default | Range |
|---|---|---|---|---|
| `address` | text, context `network-address` | yes | — | `XX:XX:XX:XX:XX:XX` |
| `pin` | text, context `password` | no | empty | 4 digits |
| `pollInterval` | integer, unit `s` | no | 60 | 5–3600 |

#### Scenario: Thing created from discovery

- GIVEN a discovery result for a DuoFresh module
- WHEN the user approves it
- THEN the Thing has `address` set, `pin` empty and `pollInterval` 60

#### Scenario: Poll interval out of range

- GIVEN a Thing with `pollInterval` 2
- WHEN the Thing is initialized
- THEN the Thing goes OFFLINE with status detail CONFIGURATION_ERROR

### Requirement: Device identity probe

For a discovered Geberit device without a Thing, the binding SHALL connect, open a secure session and read the device series (DP 0), variant (DP 1), device number (DP 2), unique device number (DP 236) and user-defined name (DP 16), and SHALL disconnect afterwards if it opened the connection.
DP 16 SHALL be read even when the inventory does not list it; a status error SHALL mean that the device stores no name.
When DP 16 gives no name, a GATT Device Name (0x2A00) that is neither blank nor starts with `Geberit` SHALL be used as name.

#### Scenario: Device stores a name

- GIVEN a DuoFresh whose DP 16 holds `Bad 1. etg` and whose DP 236 holds 460620
- WHEN the identity is probed
- THEN the identity has name `Bad 1. etg` and unique number `460620`

#### Scenario: Device has no name data point

- GIVEN a DuoFresh that answers a read of DP 16 with status InvalidId
- WHEN the identity is probed
- THEN the identity has no name
- AND the unique number is still read

#### Scenario: Probe disconnects

- GIVEN a DuoFresh that is not connected
- WHEN the identity is probed
- THEN the device is connected once and disconnected once

#### Scenario: Device does not answer

- GIVEN a DuoFresh that does not answer the nonce request
- WHEN the identity is probed
- THEN the probe fails
- AND the device is disconnected

#### Scenario: Generic GATT name

- GIVEN a GATT Device Name `Geberit DuoFresh`, or a blank one
- WHEN it is considered as name
- THEN it is not used

### Requirement: Inbox label

The discovery result label SHALL be `<name> <unique number>` when a name is known, `Geberit <model> <unique number>` otherwise, and `Geberit DuoFresh (<last 5 characters of the MAC>)` when the identity could not be read.
The result SHALL carry the properties `name`, `deviceNumber`, `uniqueDeviceNumber` and `modelId` when known.
A Geberit device whose series is not 252 SHALL NOT get a `duofresh` result.

#### Scenario: Name and unique number

- GIVEN a probed identity with name `Bad 1. etg` and unique number 460620
- WHEN the discovery result is created
- THEN its label is `Bad 1. etg 460620`
- AND its properties contain `name`, `deviceNumber` and `uniqueDeviceNumber`

#### Scenario: No name

- GIVEN a probed DuoFresh Automatic without name and with unique number 460620
- WHEN the discovery result is created
- THEN its label is `Geberit DuoFresh Automatic 460620`

#### Scenario: Probe failed

- GIVEN the probe of device `E4:85:01:04:25:9B` failed
- WHEN the discovery result is created
- THEN its label is `Geberit DuoFresh (25:9B)`

#### Scenario: Other Geberit series

- GIVEN a probed Geberit device of series 7
- WHEN the discovery result is created
- THEN no result is created

### Requirement: Probe once per device

The binding SHALL retry a failed probe after 5, 10 and 20 seconds, SHALL probe each address at most once while it has its identity, SHALL NOT probe the same address in parallel, SHALL NOT retry a failed probe within 10 minutes, and SHALL NOT probe a device for which a bridge has a handler.

#### Scenario: Repeated discovery

- GIVEN a device whose identity was read
- WHEN it is discovered again
- THEN it is not probed again

#### Scenario: Probe succeeds on retry

- GIVEN a probe that fails once, for example because no proxy has a free connection slot
- WHEN the device is discovered
- THEN the probe is retried
- AND the label is built from the identity read by the retry

#### Scenario: Retry after failure

- GIVEN a probe that failed in all retries
- WHEN the device is discovered again within 10 minutes
- THEN it is not probed
- AND when it is discovered after 10 minutes it is probed again

#### Scenario: Device with a Thing

- GIVEN a bridge has a handler for the device address
- WHEN the device is discovered
- THEN it is not probed
