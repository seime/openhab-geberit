# Tasks: Distinguishable Discovery Results

## 1. Implementation

- [x] 1.1 `GattDataChannel`: shared connect, characteristic lookup, notification enabling and writer creation; handler refactored onto it
- [x] 1.2 `DeviceIdentityProbe`: session over the discovery device, DP 0/1/2/236/16 and GATT Device Name, disconnect afterwards
- [x] 1.3 `GeberitDiscoveryParticipant`: label rule, properties, cache, retry delay, no probe when a handler exists, non-DuoFresh series rejected
- [x] 1.4 Handler: Thing property `name` from DP 16 when in the inventory
- [x] 1.5 Probe retries after 5, 10 and 20 s (proxy connection slots exhausted during scans)

## 2. Tests (one test per Scenario, named after it)

- [x] 2.1 Probe scenarios with the simulated device
- [x] 2.2 Participant scenarios with a fake probe and clock

## 3. Documentation

- [x] 3.1 README: discovery and Thing properties
- [x] 3.2 ADR-007

## 4. Hardware verification

- [x] 4.1 Deploy to `seime@pi5:/home/seime/openhab/addons`; the configured Thing comes ONLINE and is not probed
- [x] 4.2 Remove the inbox entries and scan; each module gets a distinct label (Geberit DuoFresh Automatic 456629 and 528944)
- [x] 4.3 Record whether DP 16 or the GATT Device Name returned a name: neither; none of the three units stores a name
