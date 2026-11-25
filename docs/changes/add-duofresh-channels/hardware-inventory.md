# Hardware Inventory: DuoFresh Automatic

Captured 2026-11-24 from a DuoFresh Automatic (series 252, variant 1, firmware TS version 111) through the ESPHome Bluetooth proxy, with TRACE logging of the binding.
77 inventory entries; `xN` marks data points with N instances.

## Inventory

| DP | Name | Version | Datatype | Behavior | Range |
|---|---|---|---|---|---|
| 0 | DEVICE_SERIES | 0 | Counter | Info | 0..255 |
| 1 | DEVICE_VARIANT | 0 | Counter | Info | 0..255 |
| 2 | DEVICE_NUMBER | 0 | Counter | Protected | 0..9999999 |
| 3 | DEVICE_PRODUCTION_DATE | 0 | TimeStampUtc | Protected | - |
| 4 | DEVICE_SAP_NUMBER | 0 | String | Protected | 0..12 |
| 8 | FW_RS_VERSION | 0 | String | Info | 2..2 |
| 9 | FW_TS_VERSION | 0 | Counter | Info | 0..65535 |
| 10 | HW_RS_VERSION | 0 | String | Protected | 2..2 |
| 12 | PAIRING_SECRET | 0 | String | Protected | 0..4 |
| 13 | ACCESS_CODE | 0 | String | Nvm | 0..6 |
| 14 | ACCESS_REVOCATION | 0 | Counter | Nvm | - |
| 15 | RTC_TIME | 0 | TimeStampUtc | Status | - |
| 20 | ODOUR_EXTRACTION_FAN | 0 | Percent | Status | 0..100 |
| 23 | ODOUR_EXTRACTION_MODE | 0 | OffOnAuto | Nvm | 0..2 |
| 24 | ODOUR_EXTRACTION_SENSOR_DEPENDENT | 0 | OffOn | Nvm | 0..1 |
| 25 | ODOUR_EXTRACTION_AMBIENT_DEPENDENT | 0 | OffOn | Nvm | 0..1 |
| 26 | ODOUR_EXTRACTION_FAN_OVERRIDE | 0 | OffOn | Command | 0..1 |
| 27 | ODOUR_EXTRACTION_POWER | 0 | Enum | Nvm | 0..4 |
| 29 | ODOUR_EXTRACTION_FOLLOW_UP_TIME | 0 | Enum | Nvm | 0..4 |
| 30 | ODOUR_EXTRACTION_SENSOR_DIST | 0 | Enum | Nvm | 0..4 |
| 32 | ODOUR_EXTRACTION_SENSOR_SENS | 0 | Enum | Nvm | 0..4 |
| 34 | ODOUR_EXTRACTION_SENSOR_MOVE | 0 | OffOn | Status | 0..1 |
| 35 | ODOUR_EXTRACTION_AMBIENT_SENS | 0 | Enum | Nvm | 0..4 |
| 37 | ODOUR_EXTRACTION_AMBIENT_DARK | 0 | OffOn | Status | 0..1 |
| 39 | ODOUR_EXTRACTION_FILTER_USAGE | 0 | Enum | Status | 0..4 |
| 44 | ORIENTATION_LIGHT_MODE | 0 | OffOnAuto | Nvm | 0..2 |
| 45 | ORIENTATION_LIGHT_SENSOR_DEPENDENT | 0 | OffOn | Nvm | 0..1 |
| 46 | ORIENTATION_LIGHT_AMBIENT_DEPENDENT | 0 | OffOn | Nvm | 0..1 |
| 47 | ORIENTATION_LIGHT_LED_OVERRIDE | 0 | OffOn | Command | 0..1 |
| 48 | ORIENTATION_LIGHT_INTENSITY | 0 | Enum | Nvm | 0..4 |
| 50 | ORIENTATION_LIGHT_FOLLOW_UP_TIME | 0 | Enum | Nvm | 0..4 |
| 51 | ORIENTATION_LIGHT_SENSOR_DIST | 0 | Enum | Nvm | 0..4 |
| 53 | ORIENTATION_LIGHT_SENSOR_SENS | 0 | Enum | Nvm | 0..4 |
| 55 | ORIENTATION_LIGHT_SENSOR_MOVE | 0 | OffOn | Status | 0..1 |
| 56 | ORIENTATION_LIGHT_AMBIENT_SENS | 0 | Enum | Nvm | 0..4 |
| 58 | ORIENTATION_LIGHT_AMBIENT_DARK | 0 | OffOn | Status | 0..1 |
| 59 | AMBIENT_LIGHT_STATUS | 0 | Counter | Status | 0..4000 |
| 62 | RESET | 1 | Enum | Command | 0..4 |
| 67 | ODOUR_EXTRACTION_FILTER_UPTIME | 0 | Seconds | Nvm | - |
| 71 | ODOUR_EXTRACTION_FILTER_CHANGE | 0 | Unused | Command | - |
| 72 | DOOR_STATUS | 0 | Enum | Status | 0..2 |
| 80 | ODOUR_EXTRACTION_FILTER_LIFETIME_OP | 1 | Seconds | Nvm | - |
| 81 | ODOUR_EXTRACTION_MAN_TIMEOUT | 0 | Enum | Nvm | 0..4 |
| 83 | START_BOOTLOADER | 1 | Enum | Command | 0..1 |
| 88 | ODOUR_EXTRACTION_ERROR_STATUS | 1 | Binary | Status | 4..4 |
| 93 | POWER_SUPPLY_ERROR_STATUS | 1 | Binary | Status | 4..4 |
| 148 | OPERATION_TIME_TOTAL | 0 | Seconds | Status | - |
| 149 | OPERATION_TIME_SINCE_POWER_UP | 0 | Seconds | Status | - |
| 153 | RESTART | 0 | Unused | Command | - |
| 236 | UNIQUE_DEVICE_NUMBER | 0 | Counter | Info | - |
| 270 | SET_RTC_TIME | 0 | TimeStampUtc | Command | 946684800..4102358400 |
| 271 x2 | IDC_ADDRESSES | 0 | Counter | Status | - |
| 300 | LOCATE | 0 | OffOn | Command | 0..1 |
| 302 | IDC_ID_HASH | 0 | Counter | Info | 0..65535 |
| 313 | SALES_SAP_NUMBER | 0 | String | Protected | 0..20 |
| 333 | GBUS_STATUS | 0 | Binary | Status | 1..1 |
| 337 | BOOTLOADER_VARIANT | 0 | Counter | Info | 0..255 |
| 354 | IDC_ERROR_STATUS | 0 | Binary | Status | 1..1 |
| 405 x16 | STATISTIC_COUNTER_SINCE_POWER_UP | 0 | Counter | Status | 0..999999999 |
| 422 | RTC_POWER_RESERVE | 0 | Minutes | Info | - |
| 427 | ODOUR_EXTRACTION_SERVICE | 0 | Enum | Command | 0..2 |
| 428 | ODOUR_EXTRACTION_SERVICE_USED | 0 | Enum | Status | 0..1 |
| 431 | OPERATION_TIME_OFFSET | 0 | Seconds | Protected | - |
| 547 | TIME_ZONE | 0 | String | Nvm | 0..32 |
| 548 | TIME_DAYLIGHT_SAVING | 0 | OffOn | Nvm | 0..1 |
| 593 | DOPPLER_RADAR_SENSOR_AMPLITUDE_THRESHOLD | 0 | Counter | Nvm | 0..200 |
| 688 x16 | STATISTIC_COUNTER_SINCE_RESET | 0 | Counter | Status | 0..999999999 |
| 689 x16 | STATISTIC_COUNTER_TOTAL | 0 | Counter | Status | 0..999999999 |
| 705 | TIME_ZONE_OFFSET | 0 | Signed | Nvm | -43200..50400 |
| 706 x20 | DAYLIGHT_SAVING_OFFSET | 0 | Signed | Nvm | -3600..10800 |
| 707 x20 | DAYLIGHT_SAVING_CHANGE_OVER_MOMENT | 0 | TimeStampUtc | Nvm | - |
| 710 | STATISTIC_FULL_TIMESTAMP | 0 | OffOn | Nvm | 0..1 |
| 711 | STATISTIC_COUNTER_SINCE_POWER_UP_SUM | 0 | Counter | Status | - |
| 763 | LOCAL_TIME | 0 | TimeStampLocal | Status | - |
| 785 x3 | FUS_VERSION | 0 | Counter | Info | - |
| 786 x2 | GEBERIT_LOADER_VERSION | 0 | Counter | Info | - |
| 787 x3 | WIRELESS_STACK_VERSION | 0 | Counter | Info | - |

## Differences to `specs/channels/spec.md`

Absent on this device, so the following channels would always be removed: `fan` command DP 21, `fan-current` (22), `filter#operating-time` (38), `filter#installation-date` (40), `filter#lifetime` (41), orientation light state and command (42, 43), `sensors#distance` (60), all of group `power` (17, 18, 19, 357), and all step data points (28, 31, 33, 36, 49, 52, 54, 57, 65).

Present but not in the channel set: fan and light overrides (26, 47, OffOn Command), manual timeout (81), filter uptime and filter lifetime in operation (67, 80, seconds), odour extraction service (427 command, 428 status), orientation light motion and darkness (55, 58), odour extraction darkness (37), operation time (148, 149) and power supply error status (93).

Datatype differences: `sensors#ambient-light` (59) is a Counter 0..4000 (lx); `sensors#door` (72) is an Enum 0..2; `odour-extraction#fan` (20) is read-only Percent (Status), so it cannot be a writable Dimmer without DP 21.

Maintenance impact: DP 543 (join) is absent, so no PIN join takes place on this device; RTC data points 15, 270, 705, 548 and 763 are present, but DP 706 has 20 instances (one per year), so the RTC rule in `add-device-maintenance` must select the current instance instead of reading a scalar.
