# ADR-004: Error Escalation Strategy

## Status

Accepted

## Context

`rules/java-coding-rules.md` requires each binding to document how errors propagate.
Change `add-secure-session` defines OFFLINE reasons for handshake failures, unsupported devices and connection loss.

## Decision

| Error | Handling |
|---|---|
| Invalid configuration (address, poll interval) | OFFLINE CONFIGURATION_ERROR in `initialize()`, no connection attempt |
| Bridge offline | OFFLINE BRIDGE_OFFLINE, session stopped; restarted when the bridge comes ONLINE |
| Connect, service discovery or notification setup fails | OFFLINE COMMUNICATION_ERROR, disconnect, reconnect after 10 s |
| Handshake timeout, bad CMAC, malformed handshake message (`GeberitProtocolException`) | OFFLINE COMMUNICATION_ERROR with the step in the status text, disconnect, reconnect after 10 s |
| Request timeout during session setup | Same as handshake failure |
| Unsupported device series (`UnsupportedDeviceException`) | OFFLINE CONFIGURATION_ERROR, disconnect, no reconnect until re-initialization |
| Read error for an identity data point | Logged at debug, property skipped, Thing still goes ONLINE |
| Corrupted, duplicate or out-of-order link frame | Logged at trace, frame dropped, session continues |
| Connection lost while ONLINE | OFFLINE COMMUNICATION_ERROR, reconnect after 10 s |
| `InterruptedException` | Session task ends immediately; interrupt flag restored |
| Unexpected `RuntimeException` in the session task | Logged at warn with stack trace (bug), handled like a communication error |

Protocol errors use the checked exception `GeberitProtocolException`; read/write errors reported by the device use `Ble20StatusException` (a subclass carrying the device status code).
The first failure after being ONLINE is logged at info; repeated reconnect failures only at debug, because the status text already informs the user.

## Consequences

### Positive

- Users see the reason in the Thing status, and logs are not flooded while the device is out of range.

### Negative

- Detailed failure causes during reconnect loops are only visible at debug level.
