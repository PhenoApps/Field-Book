<link rel="stylesheet" type="text/css" href="../_styles/styles.css">

# <img class="icon-title" src="../_static/icons/formats/leaf-circle.png"> MultispeQ Trait

## Overview

The MultispeQ trait format connects to a MultispeQ device over Bluetooth to measure photosynthesis, relative chlorophyll, and environmental conditions.
All values are calculated on the Android device, so an internet connection is not needed.

?> This is an experimental format.
Turn on `Experimental Traits` in the [Experimental settings](settings/settings-experimental.md) to see it when creating a trait.

## Creation

#### Parameters
- `Name` assign a value for trait name.
- `Details` text is displayed under the trait name on the Collect screen.
- `Measurement Parameters` sets which values are saved from each measurement.
- `Automatically Switch to Next Plot` toggles immediately moving to next entry when the user records an observation for an entry in the Collect screen.
- `Repeated Measures` toggles repeated measure for the trait.

#### Measurement parameters

| Group                    | Parameters                                                                      |
|--------------------------|---------------------------------------------------------------------------------|
| Environment              | PAR, Temperature, Humidity, Pressure, Leaf Temp, Angle                          |
| Chlorophyll Fluorescence | Phi2, PhiNPQ, PhiNO, NPQt, qL, LEF                                              |
| ECS / PMF                | ECSt, vH+, gH+                                                                  |
| P700 / PS1               | PS1 Active Centers, Open Centers, Oxidized Centers, Over-reduced Centers        |
| Relative Chlorophyll     | SPAD, Leaf Thickness                                                            |

The environment parameters are saved if none are selected.

The selected parameters determine which protocol is run on the device.
Only the following selections can use a short protocol:

- PAR
- SPAD
- any combination of Phi2, LEF, and PAR

Any other selection runs the full Photosynthesis RIDES protocol, which takes longer.

<!-- TODO: add create_multispeq.png, showing the trait creation dialog and the Measurement Parameters list side by side. -->

## Connect

Pair the MultispeQ in the Android Bluetooth settings before using it in Field Book.

On the Collect screen, press the <img class="icon" src="../_static/icons/formats/connection.png"> connect button and select the device from the list.
The device name, battery level, and firmware version are displayed once it is connected.

Press `Disconnect` to end the connection, or `Power Off` to turn off the device.
The connection also ends when leaving the Collect screen.

## Collect

Press the <img class="icon" src="../_static/icons/formats/leaf-circle.png"> measure button to start a measurement.
The results are displayed and saved when the measurement finishes.

It is possible to move to another entry or trait during a measurement.
The results are saved to the entry and trait where the measurement was started.
Leaving the Collect screen or disconnecting the device cancels the measurement.

Parameters that could not be calculated are saved as `N/A`.
If none of the parameters could be calculated, nothing is saved and any earlier measurement is kept.

<!-- TODO: add collect_multispeq_joined.png, showing the Collect screen disconnected, connected, and with results side by side. -->

## Export

All parameters from a measurement are exported together as a single JSON value.

| plot_id    | value                                         | trait     |
|------------|-----------------------------------------------|-----------|
| 13RPN00001 | {"PAR":"346.791","Phi2":"0.668","LEF":"4.33"} | MultispeQ |
