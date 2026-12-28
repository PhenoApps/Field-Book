<link rel="stylesheet" type="text/css" href="_styles/styles.css">

# Labels Settings

<!-- TODO: add settings_labels_framed.png, showing the Labels settings screen with a printer and default template chosen. -->

Labels settings are used by the [Zebra Label Print](../traits/trait-zebra.md) trait.

#### <img class="icon" src="_static/icons/settings/labels/tag-multiple-outline.png"> Label templates

Opens the list of label templates, which shows the default template and how many traits use each one.
Tap a template to open it in the [label editor](../traits/trait-zebra.md#label-editor), or press the add button to create a new one.

Press the menu button on a template for more options:

- **Set as default** uses the template for every trait that doesn't have its own.
- **Duplicate** makes a copy of the template.
- **Export** saves the template as a `.zpl` file.
- **Delete** permanently removes the template.

Traits that used a deleted template print with the default template instead.
If the default template is deleted, another template becomes the default.

<!-- TODO: add settings_labels_templates_framed.png, showing the Label templates list with the options menu open on one template. -->

#### <img class="icon" src="_static/icons/settings/labels/connection.png"> Connect to printer

Chooses the default printer from the list of paired Bluetooth devices.
The printer can also be changed from the Collect screen.
