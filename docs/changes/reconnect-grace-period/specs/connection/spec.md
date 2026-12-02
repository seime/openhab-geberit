# Delta for Connection

## MODIFIED Requirements

### Requirement: Reconnect after connection loss

The binding SHALL detect a lost Bluetooth connection and a device that no longer answers, and start a new connection and session setup.

For 45 seconds after the loss (the grace period), the binding SHALL keep the Thing status unchanged and retry every 2 seconds.
When no session is established within the grace period, the binding SHALL set the Thing OFFLINE with status detail COMMUNICATION_ERROR and the last failure as status text ("No connection within 45 s" when no attempt has failed yet), and retry every 10 seconds until it succeeds or the Thing is disposed.

A connection attempt still running when the grace period ends SHALL complete first; its outcome sets the status.

The same grace period SHALL apply to the first connection after the Thing is initialized and after the bridge comes ONLINE; the Thing stays UNKNOWN during it.

A session in which the device did not answer a single request or send a notification SHALL NOT start a grace period; its loss sets the Thing OFFLINE immediately.

A disposed Thing, an OFFLINE bridge and a CONFIGURATION_ERROR end the grace period without a status update from it.

Repeated failures SHALL NOT be logged above `debug` level after the first one; reconnects within the grace period are logged at `debug` level only.

Rationale: the ESPHome proxies report short link drops (Bluetooth disconnect reason 0x08, supervision timeout) about once a day per module, and the first reconnect succeeds (`../../proposal.md`).

#### Scenario: Short connection loss

- GIVEN an ONLINE Thing whose device answered in the current session
- WHEN the Bluetooth connection is lost
- AND a new session is established within 45 seconds
- THEN the Thing stays ONLINE

#### Scenario: Device goes out of range

- GIVEN an ONLINE Thing whose device answered in the current session
- WHEN the Bluetooth connection is lost
- AND no session can be established for 45 seconds
- THEN the Thing goes OFFLINE with status detail COMMUNICATION_ERROR after 45 seconds
- AND a reconnect is attempted every 10 seconds

#### Scenario: Device comes back

- GIVEN an OFFLINE Thing after a connection loss
- WHEN the device is reachable again at the next reconnect attempt
- THEN a new session is established
- AND the Thing goes ONLINE

#### Scenario: Slow first connection

- GIVEN a Thing being initialized
- WHEN the first connection attempts fail
- AND a session is established within 45 seconds
- THEN the Thing goes from UNKNOWN to ONLINE without going OFFLINE

#### Scenario: Attempt running when the grace period ends

- GIVEN a Thing in a grace period
- WHEN the grace period ends while a connection attempt is still running
- THEN the Thing status is not changed until the attempt ends
- AND the Thing goes ONLINE if the attempt succeeds, or OFFLINE with status detail COMMUNICATION_ERROR and the attempt's error otherwise

#### Scenario: Device connects but does not answer

- GIVEN an ONLINE Thing whose device has not answered since the session was established
- WHEN all reads of a poll cycle time out
- THEN the Thing goes OFFLINE with status detail COMMUNICATION_ERROR immediately
