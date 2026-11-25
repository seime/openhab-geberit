# Tasks: Secure Session with Geberit DuoFresh

## 0. Architecture (before `$Dev`)

- [x] 0.1 `$Architect`: ADR for Thing type rename `geberit` → `duofresh`
- [x] 0.2 `$Architect`: ADR for crypto primitives (JDK X25519/AES/HMAC plus own HKDF and AES-CMAC, or a dependency)
- [x] 0.3 `$Architect`: ADR for the request/response threading model on top of the single-operation `BluetoothDevice` API
- [x] 0.4 `$Architect`: ADR for error escalation (exception → Thing status mapping)
- [x] 0.5 `$Architect`: ADR recording the protocol source (dwd1/geberit_toilet, MIT) and NOTICE entry

## 1. Discovery and Thing type

- [x] 1.1 Replace Thing type `geberit` with `duofresh` in `OH-INF/thing/`, with `address`, `pin`, `pollInterval`
- [x] 1.2 Discovery participant: match manufacturer id 1538 with service `fd48`, or name prefix `Geberit`
- [x] 1.3 Validate `pollInterval` range at initialization (CONFIGURATION_ERROR)

## 2. Link layer

- [x] 2.1 CRC-16/KERMIT with test vector `123456789` → 0x2189
- [x] 2.2 COBS encode/decode, including the 254-byte block case
- [x] 2.3 Link frame encode/decode with control bytes (SABM, UA, I, RR), sequence and acknowledgement handling
- [x] 2.4 Stream reassembly across notifications and 20-byte write chunking

## 3. Secure handshake and encryption

- [x] 3.1 HKDF-SHA256 (RFC 5869 test vectors) and AES-CMAC (RFC 4493 test vectors)
- [x] 3.2 X25519 key pair and shared secret with raw 32-byte little-endian encoding (RFC 7748 test vector)
- [x] 3.3 AES-CTR with continuing key stream and big-endian counter in bytes 12–15
- [x] 3.4 Handshake state machine with 5 s step timeouts and CMAC verification
- [x] 3.5 Inner framing for type `0x20` messages (encrypt, decrypt, COBS, CRC)

## 4. Ble20 client

- [x] 4.1 Address encoding with and without instance
- [x] 4.2 Request/response matching by command and address, with timeouts
- [x] 4.3 Inventory parsing (datatype, behavior, min, max, instance count, internal flag)
- [x] 4.4 Read, capabilities and event storage inventory drain
- [x] 4.5 Value decoding per datatype

## 5. Thing handler

- [x] 5.1 Initialize fast with UNKNOWN; connect and set up session in the background
- [x] 5.2 Session init order: DP 0/1 → inventory → capabilities → event storage → ONLINE
- [x] 5.3 Reject series other than 252 with CONFIGURATION_ERROR
- [x] 5.4 Thing properties from identity data points
- [x] 5.5 Connection loss detection and reconnect after 10 s; log repeated failures at debug only
- [x] 5.6 Dispose: cancel tasks, fail pending requests, disconnect
- [x] 5.7 TRACE logging of decrypted Ble20 frames (hex) for hardware comparison

## 6. Tests (one test per Scenario, named after it)

- [x] 6.1 Discovery scenarios
- [x] 6.2 Protocol scenarios (CRC, COBS, chunking, duplicate I-frame, address with instance, inventory, value decoding)
- [x] 6.3 Handshake against a simulated device (happy path, short nonce response, bad CMAC, timeout)
- [x] 6.4 Connection scenarios with `CallbackMock` from `rules/test-fixtures/`

## 7. Documentation

- [x] 7.1 README: supported device, Thing configuration, credits to dwd1/geberit_toilet

## 8. Hardware verification

- [x] 8.1 Build, copy jar to `seime@pi5:/home/seime/openhab/addons`, add the DuoFresh via the ESPHome Bluetooth proxy
- [ ] 8.2 Thing goes ONLINE and properties match the values shown in the official Geberit app
- [ ] 8.3 Disable the Thing, confirm the official app can connect, re-enable and confirm ONLINE again
