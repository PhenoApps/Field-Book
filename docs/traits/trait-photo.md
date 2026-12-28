<link rel="stylesheet" type="text/css" href="../_styles/styles.css">

# <img class="icon-title" src="../_static/icons/formats/camera.png"> Photo Trait

## Overview

The photo trait formats are used to capture images.
Field Book allows photos to be captured from different camera sources including the device camera, <img class="icon" src="_static/icons/formats/webcam.png"> USB cameras, <img class="icon" src="_static/icons/formats/camera-gopro.png"> GoPro cameras, and <img class="icon" src="_static/icons/formats/shutter.png"> [compatible](https://developercommunity.usa.canon.com/s/article/CCAPI-Supported-Cameras) Canon cameras.

## Creation

#### Parameters
- `Name` assign a value for trait name.
- `Details` text is displayed under the trait name on the Collect screen.
- `Crop` when enabled, define a crop region through the <img class="icon" src="_static/icons/formats/cog.png"> in Collect to apply to all future pictures for the trait.
- `Record video` (GoPro only) records video kept on the camera instead of taking photos, see [GoPro video](#gopro-video).
- `Automatically Switch to Next Plot` toggles immediately moving to next entry when the user records an observation for an entry in the Collect screen.
- `Resource File` sets an image for the trait that will be opened by default when accessing resources from Collect.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/joined_create_photo_format.png" width="700px">
  <figcaption class="screenshot-caption"><i>Photo trait creation (system camera)</i></figcaption> 
</figure>

## Collect layout

<!-- TODO: replace collect_photo_joined.png, it still shows the old System Photo Settings dialog. Show the zoom chip on the preview, and the new settings dialog with the Default camera selected. -->
<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/collect_photo_joined.png" width="700px">
  <figcaption class="screenshot-caption"><i>Photo trait collection interface and settings (system camera)</i></figcaption> 
</figure>

On the Collect Screen, pressing the <img class="icon" src="_static/icons/formats/shutter.png"> icon captures an image from the camera.
Pressing the <img class="icon" src="_static/icons/formats/cog.png"> icon opens a settings dialog, where the resolution, preview, and other options can be adjusted.

If crop region was enabled when creating the trait, the "Set Crop Region" option will be displayed in the settings and can be pressed to capture a photo and adjust cropping dimensions to be applied to all captured photos. 

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/crop_region_joined.png" width="1100px">
  <figcaption class="screenshot-caption"><i>Setting a photo trait's crop region</i></figcaption> 
</figure>

Multiple photos can be captured for each entry.

Captured photos are stored in `.jpg` format, and named by using underscores to join the entry's `unique id`, the trait name, the photo number, and a timestamp.
The resulting files are stored in a picture folder within a field-specific subfolder of `plot_data`.
An example photo filepath would be `plot_data/FIELD_NAME/picture/PHOTO_FILE_NAME.jpg`.
If RAW capture is enabled, a `.dng` file with the same name is saved next to each `.jpg`.

### Advanced camera settings

When the Default camera is selected, the settings dialog includes additional options for consistent, comparable photos.
These settings are saved for the current trait and are included when the trait is exported and imported.
They do not apply to the Android camera app, which controls its own exposure and white balance.
Options that the device's camera doesn't support are hidden.

- `Exposure` controls how image brightness is chosen.
  - `Auto` lets the camera adjust exposure for every shot.
  - `Locked` measures exposure the first time the camera starts for the trait, then holds it.
    The locked exposure is remembered for the trait while Field Book is open, so it stays the same when the preview is expanded or collapsed, or when moving between entries and traits.
    Long-press the preview to measure and lock exposure again; in the expanded camera, exposure is measured at the point that was pressed.
    Changing the exposure setting, or closing Field Book, also starts a fresh measurement.
    On devices without manual sensor control, the exposure is measured again each time the camera starts.
  - `Manual` sets a fixed ISO and shutter speed using sliders, and they stay the same across sessions.
    It is only available on devices that support manual sensor control.
    Long-press `Manual` to reset both sliders to their defaults.
- `Lock white balance` measures white balance the first time the camera starts for the trait and holds it, so colors don't shift between photos.
  Like locked exposure, it is remembered while Field Book is open, and a long-press on the preview measures it again.
  On devices without manual color control, white balance is measured again each time the camera starts.
- `Capture RAW (DNG)` saves an unprocessed `.dng` file alongside each `.jpg`.
  It is only available on devices that support RAW capture.
  The `.jpg` is still the recorded observation, and the `.dng` is included in media exports and deleted along with its photo.
  DNG files are large, often 10 to 25 MB each.

<!-- TODO: add collect_photo_advanced_joined.png, showing the settings dialog with Exposure set to Locked and to Manual side by side. Use a device that supports manual sensor control and RAW, so the ISO and shutter speed sliders and the RAW option are visible. -->

### Zoom

When the Default camera is selected, a zoom chip such as `1x` appears at the bottom of the preview, and tapping it moves to the next zoom level.
The expanded camera shows every zoom level in a bar above the shutter, with the current level highlighted, and tapping a level selects it.
The levels offered depend on the device's lenses, for example `0.7x`, `1x`, and `2x`, and the zoom controls are hidden on cameras with only one level.
Levels below `1x` use the ultrawide lens, and telephoto lenses are offered at their own magnification.
The zoom level is saved for the current trait, so every photo for the trait has the same framing, and it is included when the trait is exported and imported.
On another device, or after switching between the front and back cameras, the closest available level is used.
Set the crop region at the zoom level the trait will use, because the crop is applied to the zoomed photo.
Digital zoom does not crop `.dng` files, which always contain the full image from the lens in use.

<!-- TODO: add collect_photo_zoom_framed.png, showing the expanded camera with the zoom bar above the shutter. Use a device with several lenses, so there is more than one zoom level. -->

## External devices

Capturing photos using external cameras requires initial connection setup using the <img class="icon" src="_static/icons/formats/connection.png"> button.
The process of capturing images from external cameras is the same as with the the system camera.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/collect_gopro_framed.png" width="350px">
  <figcaption class="screenshot-caption"><i>Photo trait collection interface (GoPro)</i></figcaption> 
</figure>

### Canon Cameras

Field Book can only communicate with Canon cameras over WiFi.

To connect to a compatible camera, open the `Wi-Fi/Bluetooth connection` menu and choose `Connect to smartphone`.
Some cameras will have "Advanced connection" which may work as well.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_smartphone_connect.png" width="350px">
  <figcaption class="screenshot-caption"><i>Put the camera into smartphone connect / camera connect mode</i></figcaption>
</figure>

Choose the `Camera access point mode` for the network, this creates a WiFi access point on the camera.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_select_camera_access_point_mode_network.png" width="350px">
</figure>

When using a new camera for the first time with Field Book, choose the `Add a device to connect to` option.
Once a connection has been established, Field Book will be listed as an option on this screen.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_add_device_to_connect.png" width="350px">
</figure>

In the `Camera access point mode` select `Manual connection`.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_manual_setup.png" width="350px">
</figure>

Rename the camera's SSID to `Canon`.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_rename_network.png" width="350px">
</figure>

Set the encryption to None.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_encryption_settings.png" width="350px">
</figure>

Choose `Auto setting` for the channel and IP options.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_auto_channel.png" width="350px">
</figure>

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_auto_ip_setting.png" width="350px">
</figure>

The camera display should be similar to the screenshot below, indicating that it is waiting for Field Book to connect to its network.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_wait_for_network.png" width="350px">
  <figcaption class="screenshot-caption"><i>Device may show a "waiting for network" or similar while the app binds the network</i></figcaption>
</figure>

Press the connect button (<img class="icon" src="_static/icons/formats/connection.png">) on the Canon trait.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_fieldbook_connect_button.png" width="350px">
  <figcaption class="screenshot-caption"><i>Tap Connect to begin the connection flow</i></figcaption>
</figure>

If the network isn't found immediately, close the dialog and repress the connect button.
Once the network is detected, Field Book will display a dialog with the name of the camera SSID (`Canon`).
Press the `Canon` network option on the Field Book screen to finish pairing the devices.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_fieldbook_select_network.png" width="350px">
  <figcaption class="screenshot-caption"><i>Field Book lists the camera SSID</i></figcaption>
</figure>

The camera will display an IP address and the Field Book screen will display a live preview streamed from the camera.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_post_fieldbook_accept.png" width="350px">
  <figcaption class="screenshot-caption"><i>Camera shows it is connected to Field Book</i></figcaption>
</figure>

If this is the first time connecting the camera to Field Book, an additional prompt on the camera will need to be accepted.

<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/canon/canon_accept_fieldbook.png" width="350px" alt="On the camera, accept the connection from Field Book if prompted">
  <figcaption class="screenshot-caption"><i>On the camera, accept the connection from Field Book</i></figcaption>
</figure>

### GoPro Cameras

Field Book can capture images from GoPro cameras via Bluetooth.
Field Book can either copy the full image to the Android device or save the name of the image stored in the GoPro memory.
If photos are copied to the Android device, they are stored in `.jpg` format, and named with entry's unique_id, the trait name, the photo number, and a timestamp.
The resulting files are stored in a gopro folder within a field-specific subfolder of `plot_data`.
An example photo filepath would be `plot_data/FIELD_NAME/gopro/PHOTO_FILE_NAME.jpg`.
If photos are not copied, the observation is the camera's serial number followed by the photo's name on the GoPro, for example `C3501324500711/GOPR0001.JPG`.
The serial number tells apart photos with the same name from different cameras, or from before the memory card was formatted.

#### GoPro video

GoPro traits can record video instead of photos.
Tap the `Photo` chip in the trait's options to switch it to `Video`, or turn on `Record video` when creating the trait.
Videos stay on the GoPro memory card and are never copied to the Android device.
Field Book saves the camera's serial number followed by the name of each video file as the observation, for example `C3501324500711/GX010001.MP4`.
When a long recording is split into several files, Field Book saves the name of the first file.
The remaining files share its four digit number, for example `GX020001.MP4`.
Field Book switches the camera into video or photo mode to match the trait when it connects.

Press the record button to start recording and press it again to stop.
Moving to another plot is blocked while recording, so the video is saved to the plot where the recording started.
Leaving the trait or disconnecting stops the recording and saves its file name.

Photo or video cannot be changed once data has been collected with the trait.