# Geberit Bluetooth Binding for openHAB

[<img src="logo.png" width="200" alt="Geberit"/>](https://www.geberit.com)

[<img src="https://github.com/seime/support-me/blob/main/openHAB_workswith.png" alt="Works with openHAB" width=300>](https://www.openhab.org)

[<img src="https://github.com/seime/support-me/blob/main/beer_me.png" alt="Buy me a beer" width=150>](https://buymeacoffee.com/arnes)

This binding adds support for the Geberit DuoFresh odour extraction and orientation light module over Bluetooth.
The DuoFresh is the first supported device; support for other Geberit Bluetooth devices is planned.

**Work in progress** - tested with a DuoFresh Automatic through an ESPHome Bluetooth proxy.

## Installation

Requires the openHAB Bluetooth binding and a configured Bluetooth bridge (adapter or proxy, for example an ESPHome Bluetooth proxy).

Copy the jar file
<https://github.com/seime/openhab-geberit/releases/latest/download/no.seime.openhab.binding.bluetooth.geberit.jar> into
your `addons` folder (see [Releases](#releases) for other versions).

## Releases

Every change to `main` is built and published as a
[GitHub release](https://github.com/seime/openhab-geberit/releases) for openHAB 4.1 and newer (including 5.x), named
after the bundle version, e.g. `4.1.0.202611231545`. The newest one is marked _Latest_. Older ones are kept
for 90 days (the newest 5 are always kept), so you can pin or roll back to a specific build.

The release name is the same as the version openHAB reports, so you can find the release you are running with
`bundle:list | grep Geberit` in the openHAB console.

## Supported Things

| Thing type | Description |
|------------|-------------|
| `duofresh` | Geberit DuoFresh odour extraction and orientation light module (Manual and Automatic) |

Other Geberit Bluetooth devices, such as AquaClean shower toilets, are not supported.

## Discovery

DuoFresh modules are discovered automatically by the Bluetooth bridge.
The modules advertise no name, so the binding connects once to each new module to read its identity.
The inbox label is the name set for the module, when the module stores one, or the model, followed by the unique device number, for example `Geberit DuoFresh Automatic 460620`.
The unique device number is also shown as a property, so modules can be matched with the device information in the Geberit app.
If the identity cannot be read, even after retries 5, 10 and 20 seconds later, the label ends with the last part of the MAC address, for example `Geberit DuoFresh (25:9B)`; the binding tries again after 10 minutes.
Modules that already have a Thing are not contacted by discovery.

The device accepts only one Bluetooth connection at a time: while the Thing is enabled, or for a few seconds while discovery reads the identity, the official Geberit app cannot connect.
Disable the Thing to use the app.

Bluetooth connections through a proxy drop now and then.
The binding then reconnects at once and keeps the Thing ONLINE, as long as the connection is back within 45 seconds; commands sent during that time are ignored.
Only after 45 seconds without a connection, and once a connection attempt still running then has failed, does the Thing go OFFLINE.

## Thing Configuration

| Parameter | Description | Default |
|----------------|-----------------------------------------------------------------------------|---------|
| `address` | MAC address of the device (`XX:XX:XX:XX:XX:XX`) | |
| `pin` | PIN printed inside the unit, behind the front plate (the code the Geberit app asks for); only needed by units that require it to join | empty |
| `pollInterval` | How often values that the device does not push are read, in seconds (5-3600) | 60 |

### PIN and joining

Some modules join their clients during connection. The binding first joins without PIN. If the module is protected, it
retries once with the configured `pin`: the pairing secret printed inside the unit, behind the front plate, which is
also the code the Geberit app asks for. The Thing goes OFFLINE with a configuration error
when the PIN is missing or wrong, when too many devices are registered, or when the module does not support joining.
It then stays OFFLINE until the configuration changes. The PIN is never written to the log.
Modules without the join data point, such as the DuoFresh Automatic, connect without joining and without the PIN;
on those only the Geberit app asks for it.

### Clock

Once per connection the binding compares the module clock with the openHAB clock and sets it when it is more than
60 seconds off.

The binding never sends reset, factory reset, restart, bootloader, test mode or radio-off commands.

## Thing Properties

After connecting, the Thing shows the model (`DuoFresh Manual` or `DuoFresh Automatic`), device number, production date, SAP number, serial number, firmware and hardware versions, the unique device number and, if the module stores one, its user-defined name (`name`).

## Channels

Channels are grouped like the settings in the Geberit app.
Channels whose data the device does not provide are removed automatically, so a DuoFresh Manual has fewer channels than a DuoFresh Automatic.
Settings of the odour extraction and the orientation light are in separate `-config` groups (their channels are advanced), next to the groups with live state.
Level settings have the values 0 to 4, shown as the five steps of the app.

### Odour Extraction (`odour-extraction`)

| Channel | Type | Read/Write | Description |
|----------------------|----------------------|------|------------------------------------------------------------------|
| `fan` | Number:Dimensionless | R | Current fan speed |
| `motion` | Switch | R | Presence detected |
| `dark` | Switch | R | Ambient light below the darkness level |
| `override` | Switch | W | Takes the fan out of local control (advanced) |

### Odour Extraction - Configuration (`odour-extraction-config`, channels advanced)

| Channel | Type | Read/Write | Description |
|----------------------|----------------------|------|------------------------------------------------------------------|
| `mode` | String | RW | "Activation": `OFF`, `ON` or `AUTO` |
| `intensity` | Number | RW | "Intensity", 0-4 |
| `sensor-sensitivity` | Number | RW | "Sensor sensitivity", 0-4 |
| `runtime` | Number | RW | "Runtime": 0 = 30 s, 1 = 1 min, 2 = 2 min, 3 = 5 min, 4 = 10 min |
| `dark-activation` | Switch | RW | "Switching on/off in the dark" |
| `dark-threshold` | Number | RW | Darkness level for "Switching on/off in the dark", 0-4 |
| `sensor-distance` | Number | RW | Detection distance, 0-4 (advanced) |
| `sensor-dependent` | Switch | RW | Triggered by the presence sensor (advanced) |
| `manual-timeout` | Number | RW | Fan timeout in manual mode (advanced) |

### Orientation Light (`orientation-light`)

| Channel | Type | Read/Write | Description |
|----------------------|--------|------|--------------------------------------------------------------|
| `motion` | Switch | R | Presence detected |
| `dark` | Switch | R | Ambient light below the darkness level |
| `override` | Switch | W | Takes the light out of local control (advanced) |

### Orientation Light - Configuration (`orientation-light-config`, channels advanced)

| Channel | Type | Read/Write | Description |
|----------------------|--------|------|--------------------------------------------------------------|
| `mode` | String | RW | "Activation": `OFF`, `ON` or `AUTO` |
| `brightness` | Number | RW | "Brightness", 0-4 |
| `sensor-distance` | Number | RW | "Distance for activation", 0-4 |
| `illumination-time` | Number | R | "Illumination time", same steps as the odour extraction runtime |
| `dark-activation` | Switch | RW | "Switching on/off in the dark" |
| `dark-threshold` | Number | RW | Darkness level, 0-4 |
| `sensor-sensitivity` | Number | RW | Sensor sensitivity, 0-4 (advanced) |

### Filter (`filter`)

| Channel | Type | Read/Write | Description |
|-------------|-------------|------|-------------------------------------------------------------|
| `status` | Number | R | Filter wear: 0 = new ... 4 = worn out |
| `uptime` | Number:Time | R | Fan running time since the last filter reset |
| `remaining` | Number:Time | R | Fan running time left until the filter is worn out |
| `lifetime` | Number:Time | R | Fan running time after which the filter is worn out (advanced) |
| `reset` | Switch | W | Switch ON after replacing the filter |

### Sensors (`sensors`)

| Channel | Type | Read/Write | Description |
|-----------------|--------------------|------|-------------------------------------------------------|
| `ambient-light` | Number:Illuminance | R | Current ambient light, the brightness guide of the app |
| `door` | Contact | R | Maintenance door |

### Diagnostics (`diagnostics`, advanced)

| Channel | Type | Read/Write | Description |
|----------------------|-------------|------|------------------------------|
| `operation-time` | Number:Time | R | Total time the device has had power, counted from manufacture; not the fan running time (see filter `uptime`) |
| `fan-under-current` | Switch | R | Fan draws too little current |
| `fan-over-current` | Switch | R | Fan draws too much current |
| `power-supply-error` | String | R | Raw power supply error bits |
| `locate` | Switch | W | Switch on to make the module signal, so you can find it; returns to off |

The Thing also has the `rssi` channel of the Bluetooth binding.

## Full Example

### Thing Configuration

```java
Bridge bluetooth:esphome:proxy "ESPHome Bluetooth Adapter" [backgroundDiscovery=false] {
    duofresh wc "Geberit WC" [address="E4:85:01:AA:BB:CC", pollInterval=60]
}
```

### Item Configuration

The device reports times in seconds; `unit="h"` on the `Number:Time` items shows them as hours.

```java
// Odour extraction - configuration
String WC_Odour_Mode "Odour extraction mode [%s]" <fan> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#mode" }
Number WC_Odour_Intensity "Odour extraction intensity [%d]" <fan> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#intensity" }
Number WC_Odour_SensorSensitivity "Odour sensor sensitivity [%d]" <motion> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#sensor-sensitivity" }
Number WC_Odour_SensorDistance "Odour sensor distance [%d]" <motion> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#sensor-distance" }
Switch WC_Odour_SensorDependent "Odour sensor dependent" <motion> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#sensor-dependent" }
Number WC_Odour_Runtime "Odour extraction runtime [%d]" <time> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#runtime" }
Switch WC_Odour_DarkActivation "Odour switching in the dark" <light> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#dark-activation" }
Number WC_Odour_DarkThreshold "Odour darkness threshold [%d]" <light> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#dark-threshold" }
Number WC_Odour_ManualTimeout "Odour manual timeout [%d]" <time> { channel="bluetooth:duofresh:proxy:wc:odour-extraction-config#manual-timeout" }

// Odour extraction - state
Number:Dimensionless WC_Odour_Fan "Fan speed [%d %%]" <fan> { channel="bluetooth:duofresh:proxy:wc:odour-extraction#fan" }
Switch WC_Odour_Override "Fan override" <fan> { channel="bluetooth:duofresh:proxy:wc:odour-extraction#override" }
Switch WC_Odour_Motion "Odour sensor motion" <motion> { channel="bluetooth:duofresh:proxy:wc:odour-extraction#motion" }
Switch WC_Odour_Dark "Odour sensor dark" <light> { channel="bluetooth:duofresh:proxy:wc:odour-extraction#dark" }

// Orientation light - configuration
String WC_Light_Mode "Orientation light mode [%s]" <light> { channel="bluetooth:duofresh:proxy:wc:orientation-light-config#mode" }
Number WC_Light_Brightness "Orientation light brightness [%d]" <light> { channel="bluetooth:duofresh:proxy:wc:orientation-light-config#brightness" }
Number WC_Light_SensorDistance "Orientation light distance [%d]" <motion> { channel="bluetooth:duofresh:proxy:wc:orientation-light-config#sensor-distance" }
Number WC_Light_SensorSensitivity "Orientation light sensor sensitivity [%d]" <motion> { channel="bluetooth:duofresh:proxy:wc:orientation-light-config#sensor-sensitivity" }
Number WC_Light_IlluminationTime "Orientation light illumination time [%d]" <time> { channel="bluetooth:duofresh:proxy:wc:orientation-light-config#illumination-time" }
Switch WC_Light_DarkActivation "Orientation light switching in the dark" <light> { channel="bluetooth:duofresh:proxy:wc:orientation-light-config#dark-activation" }
Number WC_Light_DarkThreshold "Orientation light darkness threshold [%d]" <light> { channel="bluetooth:duofresh:proxy:wc:orientation-light-config#dark-threshold" }

// Orientation light - state
Switch WC_Light_Override "Orientation light override" <light> { channel="bluetooth:duofresh:proxy:wc:orientation-light#override" }
Switch WC_Light_Motion "Orientation light motion" <motion> { channel="bluetooth:duofresh:proxy:wc:orientation-light#motion" }
Switch WC_Light_Dark "Orientation light dark" <light> { channel="bluetooth:duofresh:proxy:wc:orientation-light#dark" }

// Filter
Number WC_Filter_Status "Filter status [%d]" <flow> { channel="bluetooth:duofresh:proxy:wc:filter#status" }
Number:Time WC_Filter_Uptime "Filter uptime [%.1f %unit%]" <time> { channel="bluetooth:duofresh:proxy:wc:filter#uptime", unit="h" }
Number:Time WC_Filter_Lifetime "Filter lifetime [%.1f %unit%]" <time> { channel="bluetooth:duofresh:proxy:wc:filter#lifetime", unit="h" }
Number:Time WC_Filter_Remaining "Filter time remaining [%.1f %unit%]" <time> { channel="bluetooth:duofresh:proxy:wc:filter#remaining", unit="h" }
Switch WC_Filter_Reset "Reset filter" <flow> { channel="bluetooth:duofresh:proxy:wc:filter#reset", autoupdate="false" }

// Sensors
Number:Illuminance WC_Sensors_AmbientLight "Ambient light [%d %unit%]" <light> { channel="bluetooth:duofresh:proxy:wc:sensors#ambient-light" }
Contact WC_Sensors_Door "Maintenance door [%s]" <door> { channel="bluetooth:duofresh:proxy:wc:sensors#door" }

// Diagnostics
Number:Time WC_Diagnostics_OperationTime "Powered-on time [%.1f %unit%]" <time> { channel="bluetooth:duofresh:proxy:wc:diagnostics#operation-time", unit="h" }
Switch WC_Diagnostics_FanUnderCurrent "Fan under-current" <error> { channel="bluetooth:duofresh:proxy:wc:diagnostics#fan-under-current" }
Switch WC_Diagnostics_FanOverCurrent "Fan over-current" <error> { channel="bluetooth:duofresh:proxy:wc:diagnostics#fan-over-current" }
String WC_Diagnostics_PowerSupplyError "Power supply error [%s]" <error> { channel="bluetooth:duofresh:proxy:wc:diagnostics#power-supply-error" }
```

## Credits

The Bluetooth protocol is based on the Home Assistant integration [dwd1/geberit_toilet](https://github.com/dwd1/geberit_toilet) (MIT license).
This binding is not affiliated with or endorsed by Geberit.
The Geberit name and logo are trademarks of Geberit and are used only to identify the supported devices.
