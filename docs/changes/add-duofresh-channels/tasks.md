# Tasks: DuoFresh Channels

## 0. Preparation

- [x] 0.1 Hardware: dump the DuoFresh inventory (`hardware-inventory.md`)
- [x] 0.2 Map app settings to data points (`specs/channels/spec.md`)
- [ ] 0.3 Hardware: read the current values of all setting data points and compare with the app to resolve the open questions in `proposal.md`
- [x] 0.4 `$Architect`: ADR on channel definitions (data point mapping table in code), removing/re-adding channels from the inventory, and the polling/notification threading

## 1. Thing type XML

- [x] 1.1 Channel groups and channel types per `specs/channels/spec.md`, with units, read-only flags, state options and `advanced` flags
- [x] 1.2 Semantic tags where applicable (e.g. `Measurement`/`Illuminance`, `Status`/`OpenState`, `Control`/`Mode`)

## 2. Ble20 client

- [x] 2.1 Write request (`0x20` → `0x21` / `0x22`)
- [x] 2.2 Notify enable request (`0x30` → `0x32` / `0x33`)

## 3. Value codec and mapping

- [x] 3.1 Value encoding per datatype and inventory byte length, with range check
- [x] 3.2 Mapping to openHAB types (String modes, Switch, Number levels, QuantityType, Contact, hex String, UNDEF cases)

## 4. Handler

- [x] 4.1 Channel removal and re-adding from the inventory at session init
- [x] 4.2 Initial read of linked channels and polling every `pollInterval`
- [x] 4.3 Notify enable for push data points and state updates on notifications
- [x] 4.4 REFRESH handling
- [x] 4.5 Write path: range check, write, read-back, write-error read-back, ignore when not ONLINE
- [x] 4.6 Override and filter reset commands
- [x] 4.7 Read error handling: permanent errors mark data points unreadable for the session; full timeout → connection loss

## 5. Tests (one test per Scenario, named after it)

- [x] 5.1 Parameterized mapping tests for all value mappings
- [x] 5.2 Encoding and range check tests
- [x] 5.3 Handler scenarios against the device simulator with `CallbackMock`

## 6. Documentation

- [x] 6.1 README: channel table with app names, example `.things` and `.items`

## 7. Hardware verification

- [ ] 7.1 Deploy to `seime@pi5:/home/seime/openhab/addons` (ESPHome Bluetooth proxy) and confirm every channel shows the value the app shows
- [ ] 7.2 Walk past the sensor and confirm `motion`, `fan` and `ambient-light` update by push within seconds
- [ ] 7.3 Change mode, intensity, runtime and light brightness from openHAB and confirm in the app (Thing disabled while the app is connected)
- [ ] 7.4 Change the same settings in the app, re-enable the Thing and confirm the channels show the new values
- [ ] 7.5 Resolve the open questions in `proposal.md` and update the spec through a new change if needed
