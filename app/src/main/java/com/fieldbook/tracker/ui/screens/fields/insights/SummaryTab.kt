package com.fieldbook.tracker.ui.screens.fields.insights

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fieldbook.tracker.R
import com.fieldbook.tracker.insights.FieldInsightsData
import com.fieldbook.tracker.insights.InsightStats
import com.fieldbook.tracker.insights.InsightTrait
import com.fieldbook.tracker.insights.InsightTraitKind
import com.fieldbook.tracker.ui.theme.AppTheme

/** One trait's line in the Summary tab, worked out off the main thread. */
private class TraitSummary(
    val trait: InsightTrait,
    /** Share of entries with a value or NA: assessed, as completeness counts them. */
    val coverage: Float,
    /** Observations with a value. */
    val n: Int,
    val na: Int,
    /**
     * The trait's typical value: the mean for numbers, the median date, or the most common
     * category with its share. Null when the trait's values can't be summed up that way.
     */
    val headline: String?
)

@Composable
fun SummaryTab(
    data: FieldInsightsData,
    onOpenTrait: (String) -> Unit
) {
    val resources = LocalResources.current
    val palette = LocalInsightColors.current

    val computed = rememberOffMain(data, resources) { overview(data, resources) to traitSummaries(data) }
    if (computed == null) {
        ComputingIndicator()
        return
    }
    val (overview, summaries) = computed

    LazyColumn(contentPadding = PaddingValues(8.dp)) {

        item {
            InsightSection(title = stringResource(R.string.field_insights_overview)) {
                StatTileGrid(overview.tiles)
            }
        }

        item {
            InsightSection(title = stringResource(R.string.field_insights_trait_averages)) {
                summaries.forEachIndexed { index, summary ->
                    if (index > 0) HorizontalDivider(color = palette.gridline)
                    TraitRow(summary) { onOpenTrait(summary.trait.id) }
                }
            }
        }
    }
}

/**
 * Laid out like the collect screen's summary: the trait name over the value that sums it up, then
 * how much was collected. Completeness sits to the side as a pie, as on the field detail page.
 */
@Composable
private fun TraitRow(summary: TraitSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = summary.trait.name,
                style = AppTheme.typography.bodyStyle,
                color = AppTheme.colors.text.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            summary.headline?.let {
                Text(
                    text = it,
                    style = AppTheme.typography.titleStyle,
                    color = AppTheme.colors.text.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = pluralStringResource(
                    R.plurals.field_insights_observations_with_na,
                    summary.n,
                    InsightFormat.count(summary.n),
                    InsightFormat.count(summary.na)
                ),
                style = axisTextStyle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        CompletenessPie(summary.coverage, size = 48.dp)
        // Tapping opens the trait on the Statistics tab, as the collect summary's rows lead on.
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = AppTheme.colors.surface.iconTint
        )
    }
}

/**
 * The overview's tiles. Completeness leads: the same share of entry and trait pairings with a
 * value that Progress shows for all traits.
 */
private class Overview(val tiles: List<StatTile>)

private fun overview(data: FieldInsightsData, resources: Resources): Overview {

    val units = data.unitIds.size
    val recorded = data.recorded(null)
    val coveredUnits = recorded.mapTo(HashSet()) { it.unitId }.size
    val days = data.observations.mapNotNullTo(HashSet()) { it.collectedOn }.size
    val collectors = data.observations.mapNotNullTo(HashSet()) { it.collector.ifBlank { null } }.size
    val coverage = (units * data.traits.size).let { total ->
        if (total == 0) 0f else InsightStats.filledCells(recorded).toFloat() / total
    }

    return Overview(
        tiles = listOf(
            StatTile.completeness(resources.getString(R.string.field_insights_complete), coverage),
            StatTile(
                resources.getString(R.string.field_insights_plots_with_data),
                "${InsightFormat.count(coveredUnits)} / ${InsightFormat.count(units)}"
            ),
            StatTile(resources.getString(R.string.field_insights_observations), InsightFormat.count(data.observations.size)),
            StatTile(resources.getString(R.string.field_insights_traits), InsightFormat.count(data.traits.size)),
            StatTile(resources.getString(R.string.field_insights_collection_days), InsightFormat.count(days)),
            StatTile(resources.getString(R.string.field_insights_collectors), InsightFormat.count(collectors)),
        )
    )
}

private fun traitSummaries(data: FieldInsightsData): List<TraitSummary> =
    data.traits.map { trait ->

        val observations = data.observationsByTrait[trait.id].orEmpty()

        val headline = when (trait.kind) {
            InsightTraitKind.NUMERIC -> InsightStats.summarize(observations.mapNotNull { it.numeric })
                ?.let { "${InsightFormat.traitValue(trait, it.mean)} ± ${InsightFormat.number(it.sd)}" }

            // The median rather than the mean: a few late or early plots pull a mean date off
            // the day most of the field reached it, and it matches the Statistics tab's marker.
            InsightTraitKind.DATE -> InsightStats.summarize(observations.mapNotNull { it.numeric })
                ?.let { InsightFormat.traitValue(trait, it.median) }

            InsightTraitKind.CATEGORICAL -> {
                val counts = observations.flatMap { it.categories }.groupingBy { it }.eachCount()
                counts.maxByOrNull { it.value }?.let { mode ->
                    "${mode.key} (${InsightFormat.percent(mode.value * 100.0 / counts.values.sum())})"
                }
            }

            InsightTraitKind.OTHER -> null
        }

        TraitSummary(
            trait = trait,
            // NA counts as assessed here, though it adds nothing to n or the headline.
            coverage = if (data.unitIds.isEmpty()) 0f
            else data.recorded(trait.id).mapTo(HashSet()) { it.unitId }.size.toFloat() / data.unitIds.size,
            n = observations.size,
            na = data.naFor(trait.id).size,
            headline = headline
        )
    }
