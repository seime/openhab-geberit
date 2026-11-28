# Connection Specification

## Purpose

Connecting to a DuoFresh through a Bluetooth bridge, establishing the secure session, device identity and properties, reconnecting, and shutting down.

Merged from the archived changes `add-secure-session` (`../../changes/archive/`).

## Requirements

### Requirement: Fast initialization

The binding SHALL return from Thing initialization without waiting for the Bluetooth connection and SHALL set the Thing status to UNKNOWN until the session is established.

#### Scenario: Initialize with a valid configuration

- GIVEN a `duofresh` Thing with a valid configuration and an online bridge
- WHEN the Thing is initialized
- THEN the Thing status is UNKNOWN when initialization returns
- AND connecting happens in the background

#### Scenario: Bridge offline

- GIVEN a `duofresh` Thing whose bridge is OFFLINE
- WHEN the Thing is initialized
- THEN the Thing goes OFFLINE with status detail BRIDGE_OFFLINE
- AND no connection attempt is made until the bridge is ONLINE

### Requirement: Establish a secure session

The binding SHALL connect to the device, subscribe to notifications on characteristic `559eb002-2390-11e8-b467-0ed5f89f718b`, perform the link setup and secure handshake defined in the Protocol spec, and initialize the data-point session in this order: read series (DP 0) and variant (DP 1), read the inventory, read the capabilities, drain the event storage inventory.
The Thing SHALL go ONLINE only after all of these steps succeeded.

#### Scenario: Successful session

- GIVEN a reachable DuoFresh module
- WHEN the binding connects
- THEN the handshake completes
- AND the inventory is read
- AND the Thing goes ONLINE

#### Scenario: Variant A service missing

- GIVEN a connected device that has no service `0000fd48-0000-1000-8000-00805f9b34fb` with write characteristic `559eb001-…` and notify characteristic `559eb002-…`
- WHEN services have been discovered
- THEN the Thing goes OFFLINE with status detail COMMUNICATION_ERROR and a status text saying the Geberit service was not found

#### Scenario: Handshake step times out

- GIVEN a connected device that does not answer the key-exchange request within 5 seconds
- WHEN the handshake is running
- THEN the Thing goes OFFLINE with status detail COMMUNICATION_ERROR and a status text naming the handshake step
- AND the device is disconnected
- AND a new connection attempt starts 10 seconds later

#### Scenario: Key-exchange authentication fails

- GIVEN a device whose key-exchange response carries a CMAC that does not match the expected value
- WHEN the response is received
- THEN the session is not established
- AND the Thing goes OFFLINE with status detail COMMUNICATION_ERROR
- AND no data-point request is sent

### Requirement: Supported device check

The binding SHALL accept only devices that report series 252 (DuoFresh) in DP 0.

#### Scenario: DuoFresh module

- GIVEN a session is established
- WHEN DP 0 returns 252
- THEN session initialization continues

#### Scenario: Other Geberit device

- GIVEN a session is established
- WHEN DP 0 returns 250 (AquaClean)
- THEN the Thing goes OFFLINE with status detail CONFIGURATION_ERROR and a status text saying the device series is not supported
- AND the binding does not reconnect until the Thing is re-initialized

### Requirement: Device properties

After session initialization the binding SHALL set these Thing properties from the listed data points, skipping any data point that is absent from the inventory or returns a read error:

| Property | Source |
|---|---|
| `vendor` | constant `Geberit` |
| `modelId` | series and variant name, `DuoFresh Manual` (variant 0) or `DuoFresh Automatic` (variant 1) |
| `deviceNumber` | DP 2 |
| `productionDate` | DP 3 |
| `sapNumber` | DP 4 |
| `serialNumber` | DP 5 (PCB serial number) |
| `firmwareVersion` | DP 9 (firmware TS version) |
| `firmwareRsVersion` | DP 8 |
| `hardwareVersion` | DP 10 |
| `uniqueDeviceNumber` | DP 236 |

#### Scenario: All identity data points readable

- GIVEN a DuoFresh Automatic module whose inventory contains DP 2–5, 8–10 and 236
- WHEN the session is initialized
- THEN the Thing has properties `vendor` = `Geberit`, `modelId` = `DuoFresh Automatic` and all other listed properties set

#### Scenario: Identity data point missing

- GIVEN a module whose inventory does not contain DP 236
- WHEN the session is initialized
- THEN property `uniqueDeviceNumber` is not set
- AND the Thing still goes ONLINE

### Requirement: Reconnect after connection loss

The binding SHALL detect a lost Bluetooth connection, set the Thing OFFLINE with status detail COMMUNICATION_ERROR, and start a new connection and session setup 10 seconds later, repeating until it succeeds or the Thing is disposed.
Repeated failures SHALL NOT be logged above `debug` level after the first one.

#### Scenario: Device goes out of range

- GIVEN an ONLINE Thing
- WHEN the Bluetooth connection is lost
- THEN the Thing goes OFFLINE with status detail COMMUNICATION_ERROR
- AND a reconnect is attempted 10 seconds later

#### Scenario: Device comes back

- GIVEN an OFFLINE Thing after a connection loss
- WHEN the device is reachable again at the next reconnect attempt
- THEN a new session is established
- AND the Thing goes ONLINE

### Requirement: Clean shutdown

When the Thing is disposed, the binding SHALL cancel all scheduled tasks, fail all pending requests, and disconnect from the device.

#### Scenario: Thing disabled while connected

- GIVEN an ONLINE Thing
- WHEN the user disables the Thing
- THEN the Bluetooth connection is closed
- AND no further connection attempt is made
- AND the device can be used by the official Geberit app
