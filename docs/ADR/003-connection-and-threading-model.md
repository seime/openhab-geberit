# ADR-003: Connection Handling and Threading Model

## Status

Accepted

## Context

The device protocol is a request/response protocol with push notifications, layered on one write characteristic and one notify characteristic (change `add-secure-session`, Requirements "Establish a secure session", "Reconnect after connection loss" and "GATT transport").
Constraints from the openHAB Bluetooth API:

- `BluetoothDevice` allows only one GATT operation at a time; a second concurrent call fails.
- Notifications arrive on a thread owned by the Bluetooth bridge (for the ESPHome proxy: its connection reader thread). Blocking that thread while waiting for a GATT write that needs the same thread deadlocks.
- `ConnectedBluetoothHandler` sets the Thing ONLINE as soon as the GATT link is up and runs its own reconnect job. The spec requires ONLINE only after the secure session is set up.

## Decision

- The handler extends `BeaconBluetoothHandler` (not `ConnectedBluetoothHandler`) and owns connect, service discovery, notification setup, status and reconnect. It overrides the RSSI-based status logic so RSSI only updates the `rssi` channel.
- Outgoing bytes go through an ordered writer that chains `writeCharacteristic` futures (20-byte chunks, 5 s timeout per chunk). Callers never block the notification thread; the chain guarantees one GATT operation at a time and preserves order.
- The writer always calls `writeCharacteristic` on the handler's scheduler (`thenComposeAsync`), never on the calling thread. Callers hold protocol locks, and the ESPHome proxy takes one lock both for writes and while delivering notifications; calling it under a protocol lock deadlocked the notification thread against a sending thread on hardware (2026-11-24, thread dump: link layer lock versus the ESPHome packet lock).
- Encryption, link sequence numbers and enqueueing to the writer happen under one session lock, so the AES-CTR key stream and the sequence numbers stay in send order.
- Incoming notifications are parsed on the notification thread without blocking: link decoding, decryption and inner framing run there, and complete frames are put on a queue (handshake messages) or handed to the Ble20 client (responses and notifications). Acknowledgements (RR) are enqueued to the writer.
- The Ble20 client allows one outstanding request at a time (request lock). The requesting thread waits on a response queue with a deadline.
- Session setup, polling and reconnect run on the handler's `scheduler`. Reconnect is a one-shot task scheduled 10 s after a failure, or 2 s within the 45 s grace period of ADR-004; the grace period ends with a one-shot task as well. Within the grace period the Thing can stay ONLINE without a session.

```mermaid
sequenceDiagram
    participant S as scheduler (session task)
    participant C as Ble20 client
    participant W as ordered writer
    participant D as BluetoothDevice
    participant N as notification thread

    S->>C: read(dp)
    C->>W: encrypt + link frame (session lock)
    W->>D: writeCharacteristic(chunk) chained
    D-->>N: onCharacteristicUpdate(bytes)
    N->>C: decode, decrypt, offer frame
    C-->>S: response from queue
```

## Consequences

### Positive

- No deadlock on bridges that deliver notifications on their I/O thread.
- No extra threads; ordering is guaranteed by the future chain.
- Thing status follows the session state, not the raw GATT link.

### Negative

- Connection handling duplicates part of `ConnectedBluetoothHandler`.
- A session task blocks a shared scheduler thread for up to the inventory timeout (30 s) during setup.
