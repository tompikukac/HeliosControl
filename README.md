# Helios

**English** | [Magyar](README.hu.md)

Android app for controlling Helios KWL heat recovery ventilation units with an easyControls 2.x controller.

The app talks directly to the unit over your home network, using Modbus TCP. It needs no cloud service, registration or separate server.

<p>
  <img src="docs/main.png" width="250" alt="Main screen: fan level, temperatures, filter, bypass">
  <img src="docs/booster-start.png" width="250" alt="Starting the booster: level and duration">
  <img src="docs/booster-running.png" width="250" alt="Booster running: time remaining and stop button">
</p>

*The screenshots show data from a simulated unit.*

## Features

- **Fan level:** can be set from 0 to 4.
- **Booster:** runs at a chosen level for 5 to 180 minutes, shows the time remaining, and can be stopped at any time.
- **Temperatures:** outdoor, supply, extract and exhaust air, plus the calculated heat recovery.
- **Filter:** days left until the next change, which can be confirmed once done.
- **Bypass:** state, period and temperature limits.
- **Errors:** the unit's errors in plain text, with an option to clear them.
- **Status:** fan speed, preheater, operating time, firmware.
- English and Hungarian, light and dark mode, following the phone's settings.

## Requirements

- A Helios KWL unit with an easyControls 2.x controller and Modbus TCP enabled. The app has been tested with firmware 2.27.
- Android 8.0 or later.
- The phone must be on the same network as the ventilation unit.

Set the unit's IP address in the app, using the gear icon in the top right corner. The default address is `192.168.1.123`.

## Safety

- **Do not expose port 502 to the internet.** Modbus does not ask for a password, so anyone could control the unit.
- The app deliberately **does not write the fan voltages** (`v00012`–`v00019`) and has no factory reset. These could upset the balanced air flow, which is a carbon monoxide hazard where there is an open-flued appliance.

## Building

Open the project in Android Studio, or use the command line:

```sh
./gradlew :app:assembleDebug       # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest   # tests
./gradlew :app:installDebug        # install on the connected phone
```

The tests run against a simulated unit, so no real ventilation unit is needed.

## Structure

Kotlin and Jetpack Compose. The source is in `app/src/main/java/com/tompi/helioscontrol`.

| Location | Purpose |
|---|---|
| `helios/` | Modbus client and data types, with no Android dependency |
| `HeliosViewModel.kt` | state and operation queue |
| `ui/` | screens and colours |

The unit exchanges variables as text through a single shared buffer (for example `v00104=5.3`). The app therefore sends one query at a time, checks the variable name in every response, and retries after a collision. If several programs use the unit at once, the message "The unit is busy" may appear.

## Logger

The [`logger/`](logger/README.md) folder holds a separate, read-only Docker program that writes the temperatures to InfluxDB.

## Legal notice

This is a private, unofficial project. It is not affiliated with Helios Ventilatoren; the names "Helios" and "easyControls" belong to their respective owners. Use at your own risk.
