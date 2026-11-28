# Tasks: Device Maintenance and PIN Join

## 0. Preparation

- [x] 0.1 Hardware: DP 543/545/546 absent; 15, 270, 300, 548, 705, 706 (20 instances) and 763 present (`add-duofresh-channels/hardware-inventory.md`)
- [x] 0.2 Status description keys: the user chose plain English status texts for now; moving all status texts to i18n is a separate task

## 1. Join

- [x] 1.1 Join payload builder for inventory versions 0, 1 and 2
- [x] 1.2 Join flow: notify enable, write, wait for progress, read error, single PIN retry
- [x] 1.3 Error code → Thing status mapping; no reconnect after CONFIGURATION_ERROR; PIN never logged

## 2. RTC synchronisation

- [x] 2.1 Expected local time from DP 705/706 (fallback DP 548) and 60 s tolerance check
- [x] 2.2 Write DP 270 once per session; failures logged at debug

## 3. Locate

- [x] 3.1 `diagnostics#locate` channel in the Thing type, removed when DP 300 is missing
- [x] 3.2 Write DP 300 = 1 and reset the channel to OFF

## 4. Safety

- [x] 4.1 Guard that rejects writes to DP 62, 63, 64, 83, 153, 373 and the unlock command

## 5. Tests (one test per Scenario, named after it)

- [x] 5.1 Join scenarios with a simulated device (success, skipped, write rejected, protected with and without PIN, wrong PIN, PIN corrected)
- [x] 5.2 RTC scenarios with a fixed clock
- [x] 5.3 Locate and destructive-command guard scenarios

## 6. Documentation

- [x] 6.1 README: `pin` parameter, clock synchronisation, locate channel, OFFLINE reasons

## 7. Hardware verification

- [x] 7.1 Deploy to `seime@pi5:/home/seime/openhab/addons` (ESPHome Bluetooth proxy); the DuoFresh Automatic has no join data point and comes ONLINE in about 5 s
- [ ] 7.2 Set a PIN in the official app; confirm the Thing goes OFFLINE "PIN required" without `pin`, ONLINE with the correct `pin`, OFFLINE "wrong PIN" with a wrong one
- [ ] 7.3 Confirm `diagnostics#locate` makes the module signal
- [ ] 7.4 Confirm the device clock in the official app matches openHAB time after a reconnect
