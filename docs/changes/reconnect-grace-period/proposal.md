# Proposal: Reconnect Grace Period

## Intent

On hardware, all three DuoFresh Things went OFFLINE COMMUNICATION_ERROR "Connection lost" about once a day each, and came back ONLINE about 14 seconds later at the first reconnect attempt.
The ESPHome proxy log shows the cause for every spontaneous loss: `esphome error=8`, the Bluetooth HCI disconnect reason 0x08 (connection supervision timeout).
The radio link between the proxy and the module timed out; neither the module nor the binding closed the session.
This happened on three different proxies (`stueac`, `kjellerstueac`, `soveromac`) at random times, so it is a property of the 2.4 GHz link, not of the protocol.

After each restart of the ESPHome bridge, all Things also went OFFLINE "Failed to start connecting" for about 15 seconds, because the proxies were not ready yet when the bridge reported ONLINE.

The binding cannot prevent these drops, but the user does not need to see them: reconnecting quickly and only reporting OFFLINE when no session is back within 45 seconds hides the short drops and still reports real outages.

## Scope

In scope:

- A 45 second grace period (not configurable) after a connection loss, after `initialize()` and after the bridge comes ONLINE, during which the Thing keeps its status and reconnects every 2 seconds.
- OFFLINE COMMUNICATION_ERROR with the last failure as status text when the grace period ends without a session, then the existing reconnect every 10 seconds.
- A connection attempt still running when the grace period ends completes first and sets the status.
- No grace period for a session in which the device never answered, so a device that connects but does not answer still goes OFFLINE.

Out of scope:

- Reducing the drops themselves (proxy placement, connection parameters).
- A configuration parameter for the grace period.

## Hardware Feedback

The first deployment used 30 seconds. One Thing's first attempt after a bundle update took longer than that, so it went OFFLINE with the placeholder text "Connecting" while the attempt was still running. The user then asked for 45 seconds, for a running attempt to complete first, and for a status text naming the real error.

## Open Questions

None.
