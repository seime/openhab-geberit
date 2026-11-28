# Tasks: Verify on Hardware

Test rig: DuoFresh Automatic through the ESPHome Bluetooth proxy on the pi5, with the official Geberit app at hand.
The Thing must be disabled while the app is connected (one Bluetooth connection at a time).

## 1. Secure session (from `add-secure-session`)

- [ ] 1.1 Thing properties match the values shown in the official Geberit app (was 8.2)
- [ ] 1.2 Disable the Thing, confirm the official app can connect, re-enable and confirm ONLINE again (was 8.3)

## 2. Channels (from `add-duofresh-channels`)

- [ ] 2.1 Read the current values of all setting data points and compare with the app to resolve the open questions (was 0.3)
- [ ] 2.2 Every channel shows the value the app shows (was 7.1)
- [ ] 2.3 Walk past the sensor and confirm `motion`, `fan` and `ambient-light` update by push within seconds (was 7.2)
- [ ] 2.4 Change mode, intensity, runtime and light brightness from openHAB and confirm in the app (was 7.3)
- [ ] 2.5 Change the same settings in the app, re-enable the Thing and confirm the channels show the new values (was 7.4)
- [ ] 2.6 Resolve the open questions in `proposal.md`; spec changes go into a new change (was 7.5)

## 3. Device maintenance (from `add-device-maintenance`)

- [ ] 3.1 Confirm `diagnostics#locate` makes the module signal; this also shows whether writes work without the pairing secret (was 7.3)
- [ ] 3.2 Confirm the device clock in the official app matches openHAB time after a reconnect (was 7.4)
- [ ] 3.3 On a unit that joins (DP 543): confirm OFFLINE "PIN required" without `pin`, ONLINE with the correct `pin`, OFFLINE "wrong PIN" with a wrong one (was 7.2; the DuoFresh Automatic does not join)
