# Protocol Specification

## Purpose

This domain describes the wire protocol the binding must speak, as an external constraint imposed by the device.
All multi-byte integers are little-endian unless stated otherwise.
Source: decoded from `custom_components/geberit_toilet/protocol.py` of [dwd1/geberit_toilet](https://github.com/dwd1/geberit_toilet) v1.4 (MIT).

Merged from the archived changes `add-secure-session` (`../../changes/archive/`).

## Requirements

### Requirement: GATT transport

The binding MUST send all outgoing bytes to characteristic `559eb001-2390-11e8-b467-0ed5f89f718b` and receive all incoming bytes as notifications from characteristic `559eb002-2390-11e8-b467-0ed5f89f718b`, both in service `0000fd48-0000-1000-8000-00805f9b34fb`.
Outgoing byte streams MUST be split into writes of at most 20 bytes, sent in order, one write at a time.
Incoming notifications MUST be treated as a continuous byte stream; a frame may span several notifications and one notification may contain several frames.

#### Scenario: Long frame is chunked

- GIVEN an encoded link frame of 45 bytes
- WHEN it is sent
- THEN three writes of 20, 20 and 5 bytes are made in that order

#### Scenario: Frame split across notifications

- GIVEN the bytes of one link frame arrive in two notifications
- WHEN the second notification is received
- THEN exactly one frame is decoded

### Requirement: Link frame encoding

A link frame MUST be encoded as `0x00 ‖ COBS(control ‖ payload ‖ CRC) ‖ 0x00`.
CRC MUST be CRC-16/KERMIT (reflected polynomial 0x8408, initial value 0, no final XOR) over `control ‖ payload`, appended low byte first.
COBS MUST be standard Consistent Overhead Byte Stuffing including the 254-byte block case.
Received frames that fail COBS decoding, fail the CRC check or are shorter than 3 bytes after decoding MUST be discarded without affecting the session.

#### Scenario: CRC test vector

- GIVEN the ASCII input `123456789`
- WHEN CRC-16/KERMIT is computed
- THEN the result is 0x2189

#### Scenario: Corrupted frame

- GIVEN an established session
- WHEN a frame with a wrong CRC is received
- THEN the frame is discarded
- AND the next valid frame is processed normally

### Requirement: Link control

The binding MUST use these control bytes:

| Frame | Control byte |
|---|---|
| SABM (link setup request) | `0x2F` |
| UA (link setup answer) | `0x63` |
| I-frame (information) | `(rxAck << 5 & 0xE0) \| (txSeq << 1 & 0x0E)`, bit 0 = 0 |
| RR (receive ready, acknowledgement) | `(rxAck << 5 & 0xE0) \| 0x01` |

`txSeq` MUST start at 0 and increase modulo 8 after every sent I-frame.
A received I-frame MUST be accepted only when its sequence number `(control >> 1) & 7` equals the expected value; then the expected value and `rxAck` become `(sequence + 1) % 8`.
Out-of-order and duplicate I-frames MUST be discarded.
After the handshake, the binding MUST send one RR frame after receiving I-frames; several pending acknowledgements MAY be combined into one RR.
Received S-frames MUST be ignored.

#### Scenario: Duplicate I-frame

- GIVEN the expected receive sequence is 3
- WHEN an I-frame with sequence 2 is received
- THEN it is discarded and no payload is delivered

### Requirement: Secure handshake

The binding MUST perform this handshake after connecting, waiting at most 5 seconds for each answer. Security payloads travel inside I-frames; the first payload byte is the message type.

1. Reset `txSeq`, `rxAck` and the expected receive sequence to 0; send SABM and wait for UA.
1. Send `[0x00]` (version request); wait for a message of type `0x01`.
1. Send `[0x10]` (nonce request); wait for `[0x11][nonce1: 16][nonce2: 16][keySetMask: 2, optional]`. A response shorter than 33 bytes is an error.
1. Compute `psk = HKDF-SHA256(ikm = d1218a89f60ac2942d442079745097be, salt = nonce1, info = empty, length = 16)`.
1. Generate an ephemeral X25519 key pair; send `[0x12][clientPublic: 32][AES-CMAC(psk, clientPublic): 16][0x00]`.
1. Wait for `[0x13][serverPublic: 32][cmac: 16]`; a response shorter than 49 bytes is an error. `cmac` MUST equal `AES-CMAC(psk, serverPublic)`, otherwise the handshake fails.
1. Compute `shared = X25519(clientPrivate, serverPublic)` and `okm = HKDF-SHA256(ikm = shared, salt = nonce1, info = empty, length = 32)`; `rxKey = okm[0..15]`, `txKey = okm[16..31]`.
1. Send an RR frame. The session is established.

X25519 public keys are exchanged as the raw 32-byte little-endian u-coordinate (RFC 7748 encoding).

#### Scenario: Short nonce response

- GIVEN the handshake is waiting for the nonce response
- WHEN a type `0x11` message of 20 bytes is received
- THEN the handshake fails with a protocol error

### Requirement: Session encryption

After the handshake every data-point frame MUST be sent as an I-frame with payload `[0x20] ‖ AES-CTR(txKey)(0x00 ‖ COBS(ble20 ‖ CRC16(ble20)) ‖ 0x00)`, where CRC16 is CRC-16/KERMIT appended low byte first.
Received I-frames of type `0x20` MUST be decrypted with `rxKey`, appended to a persistent inner byte stream, split on `0x00`, COBS-decoded and CRC-checked; each valid result is one Ble20 frame.
Both AES-CTR ciphers MUST use `nonce2` as initial counter block; after each 16-byte block, bytes 12–15 of the counter are incremented as a big-endian 32-bit integer.
The key stream position of each direction MUST continue across messages for the whole session and MUST reset only on a new handshake.

#### Scenario: Two consecutive messages

- GIVEN an established session
- WHEN two Ble20 frames are sent
- THEN the second frame is encrypted with the key stream continuing where the first one ended

### Requirement: Ble20 frames and addressing

A Ble20 frame MUST be `[command: 1][address][value: rest of frame]`.
A data point without instance MUST be addressed as `[dp & 0xFF][(dp >> 8) & 0x7F]`; with instance as `[dp & 0xFF][((dp >> 8) & 0x7F) | 0x80][instance]`.
Data point ids range from 0 to 32767, instances from 0 to 255.
Responses MUST be matched to requests by command and address.

The binding MUST support these commands:

| Request | Success answer | Error answer |
|---|---|---|
| Inventory `0x00` (sent as `[0x00, 0x00]`) | `0x01` count (u16), then `count` × `0x02` entries | — |
| Read `0x10` | `0x11` address, value | `0x12` address, status |
| Write `0x20` | `0x21` address | `0x22` address, status |
| Notify enable `0x30` | `0x32` address | `0x33` address, status |
| Capabilities `0xFD` | `0xFE` flags | — |
| Event storage inventory `0x50` (`[0x50, 0x01]` when capability bit 2 is set) | `0x51` count (u16), then `count` × `0x52` | — |

Notification data arrives as `0x34` address, value.
A request without answer MUST time out: inventory after 30 seconds overall, all other requests after 5 seconds.
A capabilities timeout MUST be treated as flags 0.

#### Scenario: Address with instance

- GIVEN data point 405, instance 2
- WHEN the address is encoded
- THEN the bytes are `0x95 0x81 0x02`

#### Scenario: Read error

- GIVEN a read request for DP 999
- WHEN the device answers `0x12` with status 1 (InvalidId)
- THEN the read fails with status InvalidId

### Requirement: Inventory entries

Each inventory entry `0x02` MUST be parsed as `[address][version: 1][datatype: 1][min: 4][max: 4][flags: 1]`, where the instance byte of the address, if present, carries the number of instances, bit 7 of `flags` marks an internal data point and bits 0–6 carry the behavior.
Frames that do not match this layout MUST be skipped.

Datatypes: 0 Unused, 1 Binary, 2 MilliSeconds, 3 Seconds, 4 Minutes, 5 Hours, 6 Permill, 7 Percent, 8 String, 9 Counter, 10 Enum, 11 OffOn, 12 OffOnAuto, 13 TimeStampUtc, 14 TimeStampLocal, 15 Signed.
Behaviors: 0 Info, 1 Status, 2 Command, 3 Nvm, 4 Protected, 5 CommandLocked.
Status codes: 0 Ok, 1 InvalidId, 2 InvalidInstance, 3 OutOfRange, 4 InvalidStorage, 5 Locked, 6 NotNotifiable, 7 OptionNotSupported, 8 InvalidLength, 9 InvalidType, 10 InvalidBehavior, 11 AlreadyInUse.

#### Scenario: Inventory with three entries

- GIVEN the device answers the inventory request with count 3 and three valid entries
- WHEN the inventory is read
- THEN the inventory contains three data points with their datatype, behavior, minimum, maximum and instance count

### Requirement: Value decoding

Values MUST be decoded by datatype: Signed as signed integer; MilliSeconds, Seconds, Minutes, Hours, Permill, Percent, Counter, Enum, OffOn, OffOnAuto, TimeStampUtc and TimeStampLocal as unsigned integer; Binary of length 1 as unsigned integer and longer as raw bytes; String as UTF-8 up to the first `0x00`.
TimeStampUtc values are seconds since the Unix epoch in UTC.

#### Scenario: Percent value

- GIVEN DP 20 with datatype Percent
- WHEN the value bytes are `0x3C`
- THEN the decoded value is 60
