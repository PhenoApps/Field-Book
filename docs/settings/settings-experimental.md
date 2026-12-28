<link rel="stylesheet" type="text/css" href="_styles/styles.css">

# Experimental Settings

<!-- TODO: replace settings_experimental.png, it still shows the old layout. Show the Stable, Beta, and Alpha sections. -->

<figure class="image">
  <img class="screenshot" src="../_static/images/settings/experimental/settings_experimental.png" width="350px"> 
  <figcaption class="screenshot-caption"><i>Experimental settings screen layout</i></figcaption> 
</figure>

## Stable

#### <img class="icon" src="_static/icons/settings/experimental/server.png"> New BrAPI Import UI

Replaces the old BrAPI field and trait import screens with a streamlined version that includes search and an additional step for identifier/format selection.
This setting is on by default.

## Beta

#### <img class="icon" src="_static/icons/settings/experimental/microphone-message.png"> Enable Field Audio

Adds an icon to the Collect toolbar for recording audio at the field level.
Turning this on also turns on [Geonav](geonav.md) with limited logging.

## Alpha

#### <img class="icon" src="_static/icons/settings/features/grid.png"> Generate Sample Field

Creates a field named `field_sample` and fills it with artificial observations for the loaded traits.
Traits that need sensor or location data, such as GNSS, are not given values.
Sample traits are loaded first if there are no traits.
Observation timestamps are spread randomly over the last three months.

!> If a field named `field_sample` already exists, all of its observations are replaced.

#### <img class="icon" src="_static/icons/settings/experimental/flask-outline.png"> Experimental Traits

Adds an experimental category to the format list when creating a trait.
The category includes trait formats that are still being tested, such as [MultispeQ](traits/trait-multispeq.md).