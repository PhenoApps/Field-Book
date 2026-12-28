<link rel="stylesheet" type="text/css" href="_styles/styles.css">

# System Settings

<figure class="image">
  <img class="screenshot" src="_static/images/settings/system/settings_system_framed.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>System settings screen layout</i></figcaption> 
</figure>

## Defaults

#### <img class="icon" src="_static/icons/settings/system/application-import.png"> Import Source

Set the default field and trait import source to one of the provided options.

<figure class="image">
  <img class="screenshot" src="_static/images/settings/system/settings_system_import_sources.png" width="325px"> 
  <figcaption class="screenshot-caption"><i>Default import options</i></figcaption> 
</figure>

#### <img class="icon" src="_static/icons/settings/system/application-export.png"> Export Source

Sets the default export location to one of the provided options.

<figure class="image">
  <img class="screenshot" src="_static/images/settings/system/settings_system_export_sources.png" width="325px"> 
  <figcaption class="screenshot-caption"><i>Default export options</i></figcaption> 
</figure>

#### <img class="icon" src="_static/icons/settings/system/share.png"> Enable File Sharing

Turns off the share dialog that opens by default when data is exported.

## Settings

#### <img class="icon" src="_static/icons/settings/system/refresh.png"> Reset Settings

Returns all Field Book settings to defaults.

## Debugging

#### Debug Log

Records app logs for 1, 3, or 5 minutes to help the development team troubleshoot a problem.
Select a duration, then repeat the steps that cause the problem.
Recording stops automatically when the time is up, or earlier if the setting is changed to `Off`.
If the app closes or crashes while recording, it continues in the same file when the app is reopened before the time is up.

The log is saved as a text file starting with `fb_log_` in the main Field Book storage folder.
Logs can include field, entry, and trait data, so review the file before sharing it.

## Crashlytics

#### <img class="icon" src="_static/icons/settings/profile/card-account-details-outline.png"> Unique ID

Creates a unique ID for use in generating more specific crash logs.
This helps the development team when troubleshooting and improving Field Book.