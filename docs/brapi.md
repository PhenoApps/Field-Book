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
The Sync card shows when the field was last synced and how many observations on the device have not been synced yet.
Observations the server does not accept, for example new observations on a server that only allows downloads, are counted separately because no sync can send them.
Fields can also be synced automatically, see [Sync Settings](./settings/settings-brapi.md#sync-settings).
The top card shows a summary of transfers to the BrAPI database including uploaded observations and images.

<!-- TODO: replace joined_brapi_sync_intro.png, its Field Detail screen still shows the old Data card and the old Sync card text. Show the Insights card, and a Sync card with an unsynced observation count. -->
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

Observations edited only on the device are uploaded, and observations changed only on the server are downloaded.
An observation is a conflict when it was edited on the device and also changed on the server since the last sync.
Field Book compares the server's observation time with the time the observation was last synced to tell whether the server copy changed.

The observation time is when the value was recorded or edited, on whichever device did it, not when it reached the server.
An edit made on another device while it was offline, and uploaded after this device last synced, can carry an earlier time.
That edit is then not seen as a server change, and an edit made on this device replaces it without a conflict.
A device clock that is set wrong has the same effect.

### Needs Review

When the sync screen opens, Field Book checks the server for observations that need a decision and lists them in a **Needs Review** card.
They are not uploaded until they are resolved, everything else is still uploaded.
There are two kinds:

- Conflicts, observations changed on both the device and the server since the last sync.
Press **Resolve Conflicts** to choose which values to keep.
- New observations that match observations already on the server.
They were probably uploaded before without the device recording it, for example if the app closed during an upload.
Press **Review Matches** to link them to the server copies, or to upload them again as separate observations.
If a value was edited after that upload, linking it replaces the server value in the next upload.

Choosing to keep a local value, or to upload a match again, is remembered until the observation is uploaded, so it is not asked again.
A kept local value is asked about again if the server copy changes once more.
Automatic syncs follow these choices too.

Conflicts can be resolved with several different merge options:

- Server: replace local observations with the remote values
- Local: keep local observation values
- Recent: keep the most recent observation value.
Conflicts without an observation time on both sides stay in the list to be resolved with another option.
- Manual: decide for each conflict

Uploading also checks the server for conflicts first, so an edit is not uploaded over a server change that Field Book can detect.

<!-- TODO: replace joined_brapi_sync_conflict.png, it's missing the Needs Review card. Show the sync screen with both kinds of review items, the Resolve Conflicts dialog with Manual selected, and the Re-sync Match Found dialog. -->
<figure class="image">
  <img class="screenshot" src="./_static/images/brapi/joined_brapi_sync_conflict.png" alt="BrAPI sync main screen" width="1100px">
  <figcaption class="screenshot-caption"><i>Resolving observations that need review</i></figcaption>
</figure> 

### Uploading observations

<figure class="image">
  <img class="screenshot" src="./_static/images/brapi/joined_brapi_sync_upload.png" alt="BrAPI sync main screen" width="1100px">
  <figcaption class="screenshot-caption"><i>Uploading Field Book (local) observations to the server</i></figcaption>
</figure>

A summary of new observations is displayed in the last card.
These observations can be uploaded to the connected BrAPI database.
Images can be optionally skipped during upload to decrease upload time.

Field Book checks which calls the server lists in its BrAPI server information before uploading.
If the server does not accept new observations, edited observations, or images, that part of the upload is skipped and the upload card explains why, and the upload button is disabled when nothing else can be sent.
Automatic syncs skip the same uploads.
A server that does not provide this information is not restricted.
Only a call the server lists without the method Field Book needs counts as not accepted.
A call left out of the list entirely is tried anyway, since many servers leave calls out of it.
See [Check Compatibility](./settings/settings-brapi.md#check-compatibility) for the full list of calls.