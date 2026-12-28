<link rel="stylesheet" type="text/css" href="../_styles/styles.css">

# <img class="icon-title" src="../_static/icons/formats/printer.png"> Zebra Label Print Trait

## Overview

The Zebra Label Print trait format is used to print labels from an external printer.
Each label is laid out by a template, which can be customized in the app.
The trait is designed to work with the Zebra [ZQ500 Series](https://www.zebra.com/us/en/products/printers/mobile/zq500.html).

### Parameters
- `Name` assign a value for trait name.
- `Details` text is displayed under the trait name on the Collect screen.
- `Automatically Switch to Next Plot` toggles immediately moving to next entry when the user records an observation for an entry in the Collect screen.
- `Template` sets the label template the trait prints with, or creates a new one.
- `Resource File` sets an image for the trait that will be opened by default when accessing resources from Collect.
- `Attach Media` allows photos, audio, or video to be attached to the observation.

<!-- TODO: replace joined_zebra_label_print_format.png, it still shows the old creation dialog and collect format. Show the Template parameter in the creation dialog, and the label preview with its print button in Collect. -->
<figure class="image">
  <img class="screenshot" src="../_static/images/traits/formats/joined_zebra_label_print_format.png" width="700px"> 
  <figcaption class="screenshot-caption"><i>Zebra Label Print trait creation dialog and collect format</i></figcaption> 
</figure>

## Printing labels

To use this trait, the Zebra printer must first be paired with the device in the Android Bluetooth settings.
Press the <img class="icon" src="_static/icons/settings/labels/connection.png"> button in Collect to choose the printer from the list of paired devices.
Field Book remembers the printer and shows the <img class="icon" src="_static/icons/formats/printer.png"> print button from then on.

A preview shows the label as it will print for the current entry.
Pressing the print button prints the label.
The number of labels printed is saved as the observation, and printing again for the same entry adds to it.

The <img class="icon" src="_static/icons/formats/cog.png"> button opens the label configuration:

- **Copies** sets how many labels are printed at once, up to ten.
- **Label Fields** chooses the data printed in each part of the label.
- **Calibrate** has the printer measure the loaded labels, which is useful after changing the roll.
- **Disconnect** or **Connect to printer** stops using the current printer or chooses a different one.

<!-- TODO: add zebra_label_configuration_joined.png, showing the Label Configuration and Label Fields dialogs side by side. Use a detailed template so several fields are listed. -->

### Label fields

Templates contain placeholders, such as `{text1}` or `{qrcode1}`, that are filled in for each entry.
Tap the label preview, or press **Label Fields** in the label configuration, to choose what each placeholder prints.
A placeholder can print the field name, any entry attribute, or the value collected for another trait.

If any placeholders haven't been assigned, Field Book asks for them before printing.
Placeholders left empty print blank, and empty QR codes and barcodes are left off the label.

Assignments are saved for each template and field.
A field that hasn't been set up yet starts with the choices last saved for that template.

## Templates

Field Book includes simple and detailed templates for 3×2 and 2×1 inch labels.
Simple templates have a QR code and one line of text, and detailed templates have a QR code and four text fields.

Templates are managed in the [Labels settings](../settings/settings-labels.md).
A trait without its own template prints with the default template.
Exporting traits includes the templates they print with, and importing the file on another device adds them there.

### Label editor

The label editor is used to create a template or change an existing one.
Tap an element to select it, then drag it to move it or use the sliders to change its size.
Guides appear when an element lines up with the center of the label or with another element.

- **Add element** adds text, the current date, a QR code, or a Code 128 barcode.
- **Edit selected** changes the selected element, including text to print before and after its value.
- **Delete selected** removes the selected element.
- **Label Settings** sets the label size, printer resolution, media type, and media tracking.
- **Show ZPL** displays the template's ZPL code, which can be edited or replaced with code from another program.
- **Reset** discards changes made since the template was opened.
- **Export** saves the template as a `.zpl` file.

<!-- TODO: add zebra_label_editor_joined.png, showing the label editor with an element selected, the Label Settings dialog, and the ZPL code side by side. -->

In the label settings, **Read from printer** fills in the values from the connected printer.
**Use printer setting** leaves the media type or media tracking as configured on the printer, and is the best choice unless a template needs something different.

The visual editor doesn't support every ZPL command.
If a change would remove or alter part of the template, Field Book lists the affected commands and asks before continuing.
To keep them, edit the ZPL code instead.

## Troubleshooting

Issues with label printing are often caused by incompatible Zebra mobile printer configurations.
To troubleshoot, install the [Zebra Printer Setup Utility](<https://play.google.com/store/apps/details?id=com.zebra.printersetup>) and try the following steps:

1. Download the latest firmware for the mobile printer model from the [Zebra support page](<https://www.zebra.com/us/en/support-downloads/printers.html>), unzip it, and send the unzipped `.zpl` file to the printer using the `Available Files` option in the Zebra Printer Setup Utility.
2. With the firmware updated, ensure the media type settings in **Media Settings** is correct for the type of label being used (usually **MARK**).
3. Check that **Media Tracking** in the template's label settings is **Use printer setting**, or matches the labels being used, since any other choice overrides the printer.

If the above steps don't fix the problem, printing a configuration label using `Printer Actions` in the Zebra Printer Setup Utility can help with further troubleshooting.