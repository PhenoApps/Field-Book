<link rel="stylesheet" type="text/css" href="_styles/styles.css">

# Breeding API (BrAPI)

## Overview

BrAPI is an application programming interface for plant breeding.
It allows Field Book to directly communicate with compatible databases to import fields and traits, and export collected data.
This eliminates the need to manually transfer files and enables Field Book to offer more sophisticated features including field, trait, and data syncing.
BrAPI can be set up in the <img class="icon" src="_static/icons/settings/main/server-network.png"> [Brapi settings](./settings/settings-brapi.md).

## Import fields

To import a field using BrAPI, press the <img class="icon" src="_static/icons/fields/plus-circle.png"> button in the bottom righthand corner of the Fields screen.
The authorized server will be listed in the New Field dialog.

Field Book will load and display a list of fields (known as `studies` in BrAPI) from the BrAPI server.
The fields list will take some time to retrieve when first accessed or when the cache is refreshed.

<!-- TODO: replace brapi_field_import_joined.png, its last screen still shows the old Level and Sort tabs. Show a study with several observation levels, with more than one selected. -->
<figure class="image">
  <img src="_static/images/brapi/brapi_field_import_joined.png" width="1100px" class="screenshot"> 
  <figcaption class="screenshot-caption"><i>The BrAPI field import process</i></figcaption> 
</figure>

Select one or more fields from the list to import using the checkbox on the right of each listed field.
You can search for specific fields using the search bar at the top of the screen.
Fields can be filtered by `program`, `season`, `trial`, or `crop` by pressing <img class="icon" src="_static/icons/settings/brapi/filter-variant.png"> in the top toolbar.
If your BrAPI server has lists of studies, they can also be filtered by `list` to show only the studies in the chosen lists.
Studies in a list that Field Book has not cached, such as inactive studies, are shown by their ID.

The number of selected fields is displayed on the <img class="icon" src="_static/icons/settings/brapi/tray-remove.png"> icon in the toolbar.
Press this icon to clear your selections.
If your field was recently created in your database, you may need to reset the cache from the menu in the top toolbar.
Resetting the cache also clears any filters.
Press the import button on the bottom of the screen to continue to the final screen.

The final screen has a card for each selected field, showing its location, trial, and observation levels (such as `plot` or `plant`).
Each level shows its number of entries and associated traits.
Press a level to select or unselect it.
The `plot` level is selected by default, or the first level if the field has no plots.
Each selected level is imported as its own field, so several levels of the same field can be imported at once.
The level is added to the field name used for exported files and media folders, such as `MyField_plot`.
If a field can't be imported, its card shows the reason, and the other fields can still be imported.

Press the **Import** button at the bottom of the screen to import the selected levels into Field Book.
The fields and any linked traits will be saved for use in Field Book.
The sort order can be changed after importing from the [field details](fields.md#field-details) page.

A field stays in the import list until all of its levels have been imported, so the remaining levels can be added later.
To see fields that are already fully imported, choose **Show Imported Studies** from the menu in the top toolbar of the import list.
If levels have been added on the server since a field was imported, select the field and press <img class="icon" src="_static/icons/settings/system/refresh.png"> on the final screen to download its details again.

Field Book can also download the observations already collected for the fields on the server.
The number of observations on the server is shown next to each observation level.
If the server can't count observations by level, the total for the whole field is shown next to its location and trial instead.
By default, you are asked whether to download them each time you import.
Choosing **Never** in this prompt skips the download and stops the prompt from appearing again.
This can be changed with the **Download Observations** option in [BrAPI Transmission Settings](settings/settings-brapi.md#transmission-settings).
If the download fails, the fields are still imported, and their observations can be downloaded later with [Sync](#sync).

!> Any field can be exported locally, but only fields that have been imported via BrAPI are able to export data via BrAPI.
And only if that data is also collected using BrAPI-imported traits.

## Import traits

Depending on the BrAPI server, fields may have linked traits that are imported with the field.
Additional traits can be imported via BrAPI in the Traits screen.
Ensure BrAPI is enabled and configured in the <img class="icon" src="_static/icons/settings/main/server-network.png"> [Brapi settings](settings-brapi.md)

When creating a new trait, your BrAPI server name will be included as a format choice.

<figure class="image">
  <img src="_static/images/brapi/brapi_trait_import_joined.png" width="1100px" class="screenshot"> 
  <figcaption class="screenshot-caption"><i>The BrAPI trait import process</i></figcaption> 
</figure>

Field Book will load and list the available traits (known as `observationVariables` in BrAPI) from your BrAPI server.
The traits list will take some time to retrieve when first accessed or when the cache is refreshed.

Select one or more traits from the list using the checkbox on the right of the each listed trait.
You can search for specific traits using the search bar at the top of the screen.
Traits can also be filtered by `trial`, `study`, or `crop` by pressing <img class="icon" src="_static/icons/settings/brapi/filter-variant.png"> in the top toolbar.

The number of selected traits is displayed on the the <img class="icon" src="_static/icons/settings/brapi/tray-remove.png"> icon in the toolbar.
Press this icon to clear your selections.
If your trait was recently created in your database, you may need to reset the cache from the menu in the top toolbar.
Resetting the cache also clears any filters.

When you are finished with your selections, press the import button on the bottom of the screen to download the traits to Field Book.
The final step provides an opportunity to modify trait details like format.
Select a trait to open the trait parameters and press back to access the different trait format options.
Select the desired format, edit any additional parameters as desired, and press save.

<figure class="image">
  <img src="_static/images/brapi/brapi_trait_import_change_joined.png" width="1100px" class="screenshot"> 
  <figcaption class="screenshot-caption"><i>Changing a trait format from text to categorical</i></figcaption> 
</figure>

Once you are satisified with the traits, press the Import button at the bottom of the screen to save them for use in Field Book.

## Sync

Fields imported using BrAPI include a <img class="icon" src="./_static/icons/fields/sync.png"> **Sync** option in the field detail page to transfer data between Field Book and BrAPI-compatible databases.
The top card shows a summary of transfers to the BrAPI database including uploaded observations and images.

<!-- TODO: replace joined_brapi_sync_intro.png, its Field Detail screen still shows the old Data card. Show the Insights card in its place. -->
<figure class="image">
  <img class="screenshot" src="./_static/images/brapi/joined_brapi_sync_intro.png" alt="BrAPI sync main screen" width="700px">
  <figcaption class="screenshot-caption"><i>BrAPI Sync with no observations</i></figcaption>
</figure>

### Importing and merging observations

<figure class="image">
  <img class="screenshot" src="./_static/images/brapi/joined_brapi_sync_download.png" alt="BrAPI sync main screen" width="1100px">
  <figcaption class="screenshot-caption"><i>Downloading observations from the server</i></figcaption>
</figure>

Remote observations can be imported into Field Book in the second card.
If observations have been collected on different devices, this is a good way to synchronize data across users.

If there are conflicts between local and remote observations, there are several different merge options:

- Server: replace local observations with the remote values
- Local: keep local observation values
- Recent: keep the most recent observation value
- Manual: decide for each conflict

<figure class="image">
  <img class="screenshot" src="./_static/images/brapi/joined_brapi_sync_conflict.png" alt="BrAPI sync main screen" width="1100px">
  <figcaption class="screenshot-caption"><i>Resolving conflicts during download</i></figcaption>
</figure> 

### Uploading observations

<figure class="image">
  <img class="screenshot" src="./_static/images/brapi/joined_brapi_sync_upload.png" alt="BrAPI sync main screen" width="1100px">
  <figcaption class="screenshot-caption"><i>Uploading Field Book (local) observations to the server</i></figcaption>
</figure>

A summary of new observations is displayed in the last card.
These observations can be uploaded to the connected BrAPI database.
Images can be optionally skipped during upload to decrease upload time.