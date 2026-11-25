
# ADR-006: Channel Mapping, Channel Availability and Polling

## Status

Accepted

## Context

Change `add-duofresh-channels` defines a fixed channel set mapped to data points (Requirement "Channel set"), removes channels the device does not support (Requirement "Remove unsupported channels"), and keeps values current by polling and push notifications.
All Thing types of Bluetooth add-ons share the binding id `bluetooth`, so channel type ids must not collide with other Bluetooth bindings.
Requests to the device are serialized by the Ble20 client (ADR-003); `handleCommand` must not block the framework thread for the duration of a Bluetooth round trip.

## Decision

- One enum, `DuoFreshChannel`, is the single source of the mapping: group id, channel id, channel type id, state data point, command data point, value kind and whether the data point is pushed. Conversion between raw values and openHAB states lives in `ChannelValueMapper`, keyed by value kind.
- Channel type and group type ids are prefixed with `geberit-` (for example `bluetooth:geberit-level`).
- Channel availability is decided once per session from the inventory. Unsupported channels are removed with `editThing()`; channels that become supported again are re-created with `ThingHandlerCallback.createChannelBuilder` from their channel type.
- After the session is set up the handler reads the state data points of all linked channels, enables notifications for pushed data points, and schedules a poll every `pollInterval` seconds on the handler's `scheduler`. Each data point is read once per cycle, even if several channels use it.
- Notifications are mapped to states on the notification thread; mapping is non-blocking.
- Commands, REFRESH and writes are executed on the `scheduler`, never on the calling thread.
- The last raw value of every data point is kept for the session: it gives the byte length for writes (as in the source integration) and the inputs for the derived `filter#remaining` channel.

## Consequences

### Positive

- Adding a channel is one enum entry plus the XML definition.
- No framework thread waits for Bluetooth.

### Negative

- The XML and the enum must be kept in sync; a test checks that every enum entry has a channel in the Thing type XML.
