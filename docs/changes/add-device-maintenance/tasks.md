# Tasks: Device Maintenance and PIN Join

## 0. Preparation

- [ ] 0.1 Hardware: confirm DP 543/545/546, 763, 270, 705, 706, 548 and 300 in the DuoFresh inventory (TRACE log)
- [ ] 0.2 Request approval for the new status description keys in the default i18n file (`# thing status descriptions`)

## 1. Join

- [ ] 1.1 Join payload builder for inventory versions 0, 1 and 2
- [ ] 1.2 Join flow: notify enable, write, wait for progress, read error, single PIN retry
- [ ] 1.3 Error code → Thing status mapping; no reconnect after CONFIGURATION_ERROR; PIN never logged

## 2. RTC synchronisation

- [ ] 2.1 Expected local time from DP 705/706 (fallback DP 548) and 60 s tolerance check
- [ ] 2.2 Write DP 270 once per session; failures logged at debug

## 3. Locate

- [ ] 3.1 `device#locate` channel in the Thing type, removed when DP 300 is missing
- [ ] 3.2 Write DP 300 = 1 and reset the channel to OFF

## 4. Safety

- [ ] 4.1 Guard that rejects writes to DP 62, 63, 64, 83, 153, 373 and the unlock command

## 5. Tests (one test per Scenario, named after it)

- [ ] 5.1 Join scenarios with a simulated device (success, skipped, write rejected, protected with and without PIN, wrong PIN, PIN corrected)
- [ ] 5.2 RTC scenarios with a fixed clock
- [ ] 5.3 Locate and destructive-command guard scenarios

## 6. Documentation

- [ ] 6.1 README: `pin` parameter, clock synchronisation, locate channel, OFFLINE reasons

## 7. Hardware verification

- [ ] 7.1 Deploy to `seime@pi5:/home/seime/openhab/addons` (ESPHome Bluetooth proxy)
- [ ] 7.2 Set a PIN in the official app; confirm the Thing goes OFFLINE "PIN required" without `pin`, ONLINE with the correct `pin`, OFFLINE "wrong PIN" with a wrong one
- [ ] 7.3 Confirm `device#locate` makes the module signal
- [ ] 7.4 Confirm the device clock in the official app matches openHAB time after a reconnect
