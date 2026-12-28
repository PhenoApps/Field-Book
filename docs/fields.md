<link rel="stylesheet" type="text/css" href="_styles/styles.css">

# Fields

## Overview

Experiments in Field Book are called `Fields`.
Fields can be imported from a file, downloaded from a BrAPI-enabled database, or created from scratch.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/fields_framed.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>The Fields screen layout with sample fields loaded</i></figcaption> 
</figure>

Each field is displayed in the list with an icon that matches its import source, its name, and the number of `entries` (experimental units) on which data will be collected (e.g., plots, plants).
Pressing the left icon marks the field as the active field.
Any other part of the field list item can be pressed to open the field details view.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/fields_list_item.png" width="325px"> 
  <figcaption class="screenshot-caption"><i>A sample field with a name, number of entries, and csv import icon</i></figcaption> 
</figure>

When importing a file, each row of the file reprents an `entry`.

Each entry within a field must have a `unique identifier`.
The `unique identifier` is used to associate data with the specific entry and must be unique across all of your fields.
Every row with data must have a `unique identifier`, and `unique identifiers` cannot contain `/` or `\`.
If a file breaks any of these rules, Field Book does not import it and lists each problem with the row it is on so the file can be corrected.
The sample field import file shown below contains a unique identifier called **plot_id** (highlighted in red).

Additional data columns can be included to provide contextual information on the Collect screen.
Values from two additional columns can be displayed as the primary and secondary ID between the entry navigation arrows, and any number of additional columns can be displayed in the Infobar section.
These choices can be customized or used for for Quick GoTo, as documented in <img class="icon" src="_static/icons/home/barley.png"> [Collect](collect.md).

Examples of useful columns for navigation include layout numbers like `plot_number`, `row`, `column`, `rep`, or `block`.
The sample field import file contains columns called `row` and `plot` (highlighted in blue) which are used as the primary and secondary identifiers in this documentation.

Other useful context columns like `variety_name`, `pedigree`, or `treatment` are optional, but can be included and viewed in the InfoBars or in the Summary dialog in Collect.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/fields_import_format.png" width="900px"> 
  <figcaption class="screenshot-caption"><i>A sample field import file</i></figcaption> 
</figure>

<figure class="image">
  <img class="screenshot" src="_static/images/fields/fields_framed.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>The Fields screen layout with sample fields loaded</i></figcaption> 
</figure>

Field Book includes a set of sample field files: `field_sample.csv`, `field_sample2.csv`, and `field_sample3.csv` represent typical wheat breeding fields and `rtk_sample.csv` demonstrates the import format for entry location data (an additional `geo_coordinates` column).
Imported entry coordinates can then be used with the <img class="icon" src="_static/icons/settings/main/map-search.png"> [Geonav](geonav.md) feature.

## Adding a field

New fields can be added by pressing the <img class="icon" src="_static/icons/fields/plus-circle.png"> button in the bottom right corner of the Fields screen.
This opens a dialog where you can select whether to import from a local file, from cloud storage (Dropbox, Google Drive, etc.), create a new field from scratch, or import via a <img class="icon" src="_static/icons/settings/main/server-network.png"> [Brapi](brapi.md) connection (if enabled).
A default import source can be set in <img class="icon" src="_static/icons/settings/main/cog-outline.png"> [System Settings](settings-system.md) to skip this dialog, and long-pressing the <img class="icon" src="_static/icons/fields/plus-circle.png"> button will override the default choice.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/fields_import_joined.png" width="1100px"> 
  <figcaption class="screenshot-caption"><i>The Field import process from local storage</i></figcaption>
</figure>

#### Local storage

Selecting local will display a list of files in the `field_import` folder.
Files can be added to the import folder by downloading or [transferring from a computer](storage.md#file-transfer).
Only `.csv`, `.xls`, or `.xlsx` files will appear in the import dialog.

!> Filenames and column headers must exclude the following special characters: `/ ? < > * | "`

A column cannot be named `id` (in upper or lower case), because Field Book uses that name internally.
Column names that differ only by case, such as `Plot` and `plot`, are treated as duplicates, and only the first one is imported.

Once a file has been selected, the dropdown menu is used to select which column from the file should be used as the `unique_identifier`.

Pressing **Import** will complete the import process.

#### Cloud storage

If you choose to import from cloud storage, Field Book will open the device file manager.
Using the file manager you can select a file anywhere on the device, including from cloud utilities like Google Drive.
The <img class="icon" src="_static/icons/fields/menu.png"> menu icon in the upper left of the file manager will display the installed cloud applications that can be used to load files.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/cloud_import_joined.png" width="700px"> 
  <figcaption class="screenshot-caption"><i>Cloud import file manager view</i></figcaption> 
</figure>

#### Create New

Creating a new field directly in Field Book requires a field name, dimensions, starting corner for entry ordering, walking direction and pattern.
Universal unique IDs will be generated for all entries.

Press the <img class="icon" src="_static/icons/fields/chevron-left.png"> left icon or <img class="icon" src="_static/icons/fields/chevron-right.png"> right icon to move between steps in the creation process.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/field_create_stepper.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Stepper</i></figcaption> 
</figure>

Entry numbers indicate the sequence you'll follow when collecting data in the field.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/field_create1.png" width="700px"> 
  <figcaption class="screenshot-caption"><i>Input field name, dimensions and starting corner</i></figcaption> 
</figure>

Direction determines whether entries progress horizontally or vertically, and pattern determines whether they follow a linear or serpentine path.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/field_create2.png" width="700px"> 
  <figcaption class="screenshot-caption"><i>Choose direction and pattern</i></figcaption> 
</figure>

Use the <img class="icon" src="_static/icons/fields/expand-all.png"> expand icon to see the full preview, and <img class="icon" src="_static/icons/fields/collapse-all.png"> collapse icon to see collapsed preview of the field when available.
Confirm the planned settings are as expected, then press <img class="icon" src="_static/icons/fields/check-bold.png"> to save the field.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/field_create3.png" width="700px"> 
  <figcaption class="screenshot-caption"><i>Review field</i></figcaption> 
</figure>

<figure class="image">
  <img class="screenshot" src="_static/images/fields/field_create4.png" width="700px"> 
  <figcaption class="screenshot-caption"><i>Newly created field</i></figcaption> 
</figure>

#### Breeding API (BrAPI)

To import a field using BrAPI, ensure BrAPI is enabled and configured in the <img class="icon" src="_static/icons/settings/main/server-network.png"> [Brapi settings](settings-brapi.md)

Once your device is authenticated with a compatible database, the BrAPI server will be displayed as an option for field import.
The [BrAPI](brapi.md) section of the documentation has more details about the import, sync, and export process.

!> Any field can be exported locally, but only fields and traits that have been imported via BrAPI are able to export data via BrAPI.

## Managing fields

To set or switch your active field, press the import source icon on the left side of the field item.

If your fields have location data, pressing the <img class="icon" src="_static/icons/fields/compass-outline.png"> icon in the top toolbar will set the nearest active field.

Pressing the <img class="icon" src="_static/icons/fields/sort.png"> icon in the top toolbar will display a dialog with different attributes that can be selected to sort the list of fields. If grouping is enabled, sorting by name will sort both the group headers and the fields within each group.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/fields_sort_framed.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Field list sort options</i></figcaption> 
</figure>

For batch operations, long pressing a field opens an action menu on the top toolbar.
Use the action menu icons to <img class="icon" src="_static/icons/fields/check-all.png"> select all, <img class="icon" src="_static/icons/fields/file-export-outline.png"> export all, <img class="icon" src="_static/icons/fields/delete.png"> delete all, <img class="icon" src="_static/icons/fields/grouping-options.png"> create a group, or <img class="icon" src="_static/icons/fields/archive.png"> archive all selected fields.
A confirmation dialog message will be displayed prior to field deletion.
Deleted fields cannot be recovered.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/fields_delete_framed.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Delete fields confirmation</i></figcaption> 
</figure>

### Grouping

Fields can be grouped for better organization.
When grouping is enabled, fields are displayed under expandable group headers in the fields list.
The number of fields in each group is displayed in parentheses in the group header.

Once a group exists, the <img class="icon" src="_static/icons/fields/group.png"> or <img class="icon" src="_static/icons/fields/ungroup.png"> toolbar options will toggle groups visibility.
Use the expand all or collapse all options from the toolbar to manage the field visibility across groups.
Individual groups can be expanded or collapsed by tapping the group header.
Long pressing the group header will expand the group and select all fields within the group.

#### Assigning and managing groups:

- Select one or more fields with a long press, then tap the <img class="icon" src="_static/icons/fields/grouping-options.png"> grouping options icon.
- Choose to assign fields to an existing group or create a new group.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/assign_new_group_joined.png" width="1100px"> 
  <figcaption class="screenshot-caption"><i>Assign a new group</i></figcaption> 
</figure>

<figure class="image">
  <img class="screenshot" src="_static/images/fields/assign_existing_group_joined.png" width="1100px"> 
  <figcaption class="screenshot-caption"><i>Assign an existing group</i></figcaption> 
</figure>

- Fields imported via BrAPI are automatically assigned to a group with their trial name.
- Fields can be removed from groups by selecting them and choosing the "Remove from group" option.
- Groups that do not have any fields assigned to them are automatically deleted.
- Fields without an assigned group appear under an "Ungrouped" header when grouping is enabled.

### Archiving

Fields that are no longer active can be archived to reduce clutter in the main fields list while preserving all data.
Archived fields cannot be set as the active field and their location data be not searched when the <img class="icon" src="_static/icons/fields/compass-outline.png"> icon is pressed to find the nearest field.

#### Archiving and accessing archived fields:

- Select one or more fields and tap the <img class="icon" src="_static/icons/fields/archive.png"> archive icon. If the currently active field is selected for archiving, a prompt will be displayed to confirm or select which fields to archive.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/archive_active_field_warning.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Archive active field warning</i></figcaption> 
</figure>

- Archived fields are moved to an archived header at the bottom of the fields list which shows the number of archived studies in parentheses.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/archived_header.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Archived header</i></figcaption> 
</figure>

- Tap the archived fields item to view and manage archived studies.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/archived_fields_screen.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Archived fields screen</i></figcaption> 
</figure>

- From the archived screen, fields can be unarchived, exported, or permanently deleted. Unarchived fields return to their original group if they were previously assigned a group.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/archived_screen_options.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Archived fields screen batch options</i></figcaption> 
</figure>

- Since archived fields cannot be set as active, you will be prompted to unarchive the field when trying to collect data or set it as active.

<figure class="image">
  <img class="screenshot" src="_static/images/fields/archived_field_active.png" width="700px"> 
  <figcaption class="screenshot-caption"><i>Setting an archived field as active</i></figcaption> 
</figure>

## Field details

Pressing a field item in the fields list opens a Field Detail screen.
The **<img class="icon" src="_static/icons/fields/delete.png">** in the toolbar can be used to delete the field.
A confirmation dialog message will be displayed prior to field deletion.

<!-- TODO: replace field_detail_framed.png, it still shows the old Data card. Show the Insights card in its place. -->
<figure class="image">
  <img class="screenshot" src="_static/images/fields/field_detail_framed.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Field detail view</i></figcaption> 
</figure>

The top card includes metadata about the field (import source, entry count, attribute count).
**Renaming** fields will change the name displayed for the field throughout the app.
**Sorting** displays a dialog to modify the entry order.
<img class="icon" src="_static/icons/fields/barcode-scan.png"> **Search ID** displays a dialog to choose which unique attribute a barcode search will check against (default is the unique identifer selected on import).

The sort dialog is populated by pressing **Add column** and selecting from the dialog listing the available columns.
Entries are sorted by the first column, then ties are sorted by the second column, and so on.
Column priority for sorting can be modified by using the <img class="icon" src="_static/icons/traits/drag_handle.png"> icon to drag and reorder them.
Each column has its own direction, and the <img class="icon" src="_static/icons/fields/sort.png"> icon toggles that column between ascending and descending.
The <img class="icon" src="_static/icons/settings/sounds/delete.png"> icon will remove a column, and **Clear** removes them all.

Every column after the first has a serpentine toggle (the U-turn arrow icon).
A serpentine column reverses its direction for every other value of the column above it.
For example, sorting by row and then a serpentine column visits row 1 from left to right, row 2 from right to left, and so on, following the path walked through the field.
When there are more columns above it, the alternation restarts in each group, so sorting by block, row, and a serpentine column starts the first row of every block in the same direction.

Values are sorted naturally, so numbers inside values are compared by their value (A2 comes before A10) and letter case is ignored.
Blank values are always placed last.

A preview table below the columns lists the first entries in their new order, with the unique ID and a column for each sort column.
Alternating groups of the first sort column are shaded, which makes serpentine ordering easy to check.
Changes only take effect after pressing Save.

<!-- TODO: replace field_detail_sort_joined.png, it still shows the old sort dialog. Show the Add column list, and a row then serpentine column sort with its preview table. -->
<figure class="image">
  <img class="screenshot" src="_static/images/fields/field_detail_sort_joined.png" width="1100px"> 
  <figcaption class="screenshot-caption"><i>Sorting entries by ascending row, then serpentine column</i></figcaption> 
</figure>

The Search ID dialog displays a list of attributes that are unique within the field.
By default barcode searches check against the unique identifer that was selected on import.
Selecting a different attribute will modify the behavior to check against the selected Search ID first, then fall back to checking against the unique identifier if no match is found.
This choice can be applied to all fields that have the same attribute by selecting the checkbox.

<!-- TODO: replace field_detail_search_id.png, it still shows the old Data card behind the dialog. Show the same dialog over the current Field Detail screen. -->
<figure class="image">
  <img class="screenshot" src="_static/images/fields/field_detail_search_id.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>The Search ID dialog</i></figcaption> 
</figure>

The <img class="icon" src="_static/icons/home/barley.png"> [Collect](collect.md) card will navigate to the Collect screen where data can be collected.

The <img class="icon" src="_static/icons/home/save.png"> [Export](export.md) card will export data that has been collected.

The <img class="icon" src="_static/icons/home/chart-bar.png"> **Insights** card opens a screen for exploring the field's data in more depth.
Below its title, the card shows how many observations have been recorded, leaving out those recorded as NA, and how many traits they cover.
A trait with only NA values is still counted as a trait.
Its tabs show the data in different ways, and can be switched by tapping a tab or swiping sideways:

- **Summary** shows where the field stands: how complete it is, how many entries have been recorded, and how many observations and traits it has.
Complete is the share of every entry and trait pairing that has been recorded.
Its **Trait averages** card shows each trait's mean and standard deviation, median date, or most common category, with its number of observations and NAs and how complete it is.
- **Progress** shows how collection went: the days it took place, who collected, coverage and observations per day over the period, and, when more than one person collected, how much each recorded.
- **Statistics** summarizes one trait, shows the spread of its values, and plots numeric and date values against the time they were recorded to reveal drift.
Values that can't be read as a number or date are left out, and a note shows how many.
- **Map** lays the trait out by the field's row and column attributes, with a box plot of the values in each row and column and how much of the trait's variation the rows and the columns each explain.
Values are shaded light to dark, or, with **Mean scaled**, colored red to green by how far they fall below or above the field mean, with each side scaled to the lowest or highest value recorded.
The rows, columns, and coloring are chosen with the gear button on the map card.
When entries share the same row and column only one of them is shown, and a note below the map shows how many are not.
- **Variation** ranks every way of grouping the field, by its attributes such as rep or treatment and by collector and collection day, by how much of a trait's variation each one explains.
The measure allows for the number of groups, so a grouping made of many small groups is not ranked highly by chance.
Tapping a grouping shows its groups side by side.
- **Correlations** shows the correlations between numeric and date traits as a matrix, with the traits numbered and named across the top and numbered down the side.
The upper half shows each pair's correlation, and the lower half its significance: * for p < 0.05, ** for p < 0.01, and *** for p < 0.001.
Pairs sharing fewer than 10 entries are left blank, since a correlation from so few is mostly chance.
Tapping a cell plots that pair of traits against each other below it, with the correlation's p-value.

<!-- TODO: add field_insights_overview_joined.png, showing the Summary, Progress, and Statistics tabs side by side. Use the generated sample field so the charts have data. -->

<!-- TODO: add field_insights_analysis_joined.png, showing the Map, Variation, and Correlations tabs side by side. Use the generated sample field, where height and lodging are correlated. -->

Values recorded as NA count toward completeness, since the entry was assessed, but are left out of the charts and statistics.
Dates are compared by day of the year, and when a trait's dates cross New Year within one season, January is placed after December.
Tapping a chart shows the values behind the point, bar, cell, or group that was tapped, below the chart.
On the map and scatter plots, pressing and holding opens a magnifier that follows your finger, and lifting it selects what is at its center.