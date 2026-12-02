# Tasks: Reconnect Grace Period

## 1. Implementation

- [x] 1.1 Grace period after connection loss, `initialize()` and bridge ONLINE; retry every 2 s within it
- [x] 1.2 OFFLINE COMMUNICATION_ERROR with the last failure when the grace period ends; 10 s reconnect loop afterwards
- [x] 1.3 No grace period for a session in which the device never answered
- [x] 1.4 Grace period cancelled on dispose, bridge OFFLINE and CONFIGURATION_ERROR
- [x] 1.5 Attempt running at the end of the grace period completes first; status text is the last error or "No connection within 45 s"

## 2. Tests

- [x] 2.1 Short connection loss: Thing stays ONLINE
- [x] 2.2 Long connection loss: OFFLINE after the grace period, ONLINE when the device is back
- [x] 2.3 Slow first connect: Thing stays UNKNOWN until ONLINE
- [x] 2.4 Dispose during the grace period: no status update afterwards
- [x] 2.5 Device stops answering reads: Thing still goes OFFLINE
- [x] 2.6 Attempt running at the end of the grace period: no OFFLINE before it ends
- [x] 2.7 Status text after the grace period is the last error

## 3. Documentation

- [x] 3.1 ADR-003 and ADR-004 updated
- [x] 3.2 README: reconnect behaviour

## 4. Hardware

- [ ] 4.1 ESPHome bridge restart: Things go from UNKNOWN to ONLINE without OFFLINE
- [ ] 4.2 Proxy powered off for less than 20 s: Thing stays ONLINE
- [ ] 4.3 Proxy powered off for more than 45 s: OFFLINE COMMUNICATION_ERROR after about 45 s, ONLINE when it is back
- [ ] 4.4 A few days of operation: no "Connection lost" status changes in `events.log` while `esphome.log` still shows `error=8` drops
