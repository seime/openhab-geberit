# Delta for Discovery

## ADDED Requirements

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

## REMOVED Requirements

### Requirement: Geberit AquaClean Thing type

(The undocumented `bluetooth:geberit` Thing type labelled "Geberit AquaClean" never exposed any functionality and is replaced by `bluetooth:duofresh`. AquaClean shower toilets are out of scope.)
