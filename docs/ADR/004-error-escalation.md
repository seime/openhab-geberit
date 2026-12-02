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
| Connect, service discovery or notification setup fails | Disconnect and retry; OFFLINE COMMUNICATION_ERROR and reconnect after 10 s outside a grace period |
| Handshake timeout, bad CMAC, malformed handshake message (`GeberitProtocolException`) | Same as connect failure, with the step in the status text |
| Request timeout during session setup | Same as handshake failure |
| Unsupported device series (`UnsupportedDeviceException`) | OFFLINE CONFIGURATION_ERROR, disconnect, no reconnect until re-initialization |
| Read error for an identity data point | Logged at debug, property skipped, Thing still goes ONLINE |
| Corrupted, duplicate or out-of-order link frame | Logged at trace, frame dropped, session continues |
| Connection lost or no answer while ONLINE | Grace period: status unchanged, reconnect every 2 s for 45 s; then OFFLINE COMMUNICATION_ERROR, reconnect after 10 s. Without a grace period when the device never answered in the lost session |
| `InterruptedException` | Session task ends immediately; interrupt flag restored |
| Unexpected `RuntimeException` in the session task | Logged at warn with stack trace (bug), handled like a communication error |

Protocol errors use the checked exception `GeberitProtocolException`; read/write errors reported by the device use `Ble20StatusException` (a subclass carrying the device status code).
A grace period of 45 s follows a connection loss, `initialize()` and the bridge coming ONLINE (change `reconnect-grace-period`): the ESPHome proxies report short link drops (supervision timeout) about once a day per module, and the first reconnect succeeds.
A connection attempt still running when the grace period ends sets the status itself: ONLINE on success, OFFLINE with its error on failure. Without any failed attempt, the status text is "No connection within 45 s".
The first failure that sets the Thing OFFLINE is logged at info; reconnects within the grace period and repeated reconnect failures only at debug, because the status text already informs the user.

## Consequences

### Positive

- Users see the reason in the Thing status, and logs are not flooded while the device is out of range.

### Negative

- Detailed failure causes during reconnect loops are only visible at debug level.
- During a grace period the Thing can be ONLINE without a session; commands sent then are dropped (logged at debug).
- A real outage is reported up to 45 s later, or later when a connection attempt is still running then (up to the connect and setup timeouts).
